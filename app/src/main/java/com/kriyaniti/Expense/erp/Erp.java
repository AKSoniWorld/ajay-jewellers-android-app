package com.kriyaniti.Expense.erp;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Handler;
import android.os.Looper;

import com.kriyaniti.Expense.BuildConfig;
import com.kriyaniti.Expense.database.DatabaseHelper;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/** The app's one connection to the ERP: background work, syncing and billing. Get it with Erp.get(context). */
public class Erp {

    public interface Task<T> { T run() throws Exception; }

    /** Always called on the screen's thread. Check isAdded() / isShowing() first: the screen may be gone. */
    public interface Callback<T> {
        void onDone(T value);
        void onError(String message);
    }

    public interface SyncListener { void onSyncChanged(); }

    private static Erp instance;

    public final Session session;
    public final ErpApi api;
    public final DatabaseHelper db;

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService workers = Executors.newFixedThreadPool(3);
    private final List<SyncListener> listeners = new CopyOnWriteArrayList<>();

    /** Bills and syncs take turns: a download in the middle of a sale could count the sold pieces twice. */
    private final ReentrantLock turn = new ReentrantLock(true);
    private final AtomicInteger billsInLine = new AtomicInteger();
    private volatile SyncEngine running;
    private volatile boolean syncing, syncAgain;
    private volatile String syncError;
    private volatile boolean offline;

    public static synchronized Erp get(Context context) {
        if (instance == null) instance = new Erp(context.getApplicationContext());
        return instance;
    }

    private Erp(Context context) {
        this.context = context;
        session = new Session(context);
        api = new ErpApi(session);
        db = DatabaseHelper.get(context);
        db.requeueInterrupted();
    }

    // ------------------------------------------------------------------ background work

    public <T> void run(final Task<T> task, final Callback<T> callback) {
        workers.execute(() -> {
            try {
                final T value = task.run();
                main.post(() -> callback.onDone(value));
            } catch (Exception e) {
                forgetCopyIfSignedOut();
                final String message = messageOf(e);
                main.post(() -> {
                    callback.onError(message);
                    notifyListeners();
                });
            }
        });
    }

    public static String messageOf(Exception e) {
        if (e instanceof ErpException || e instanceof OfflineException || e instanceof Pricing.PricingException) return e.getMessage();
        android.util.Log.e("Erp", "Unexpected error", e);
        return "Something went wrong: " + e.getClass().getSimpleName();
    }

    /** A hint only. Whether the ERP can be reached is known when a call succeeds. */
    public boolean hasNetwork() {
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo n = cm == null ? null : cm.getActiveNetworkInfo();
        return n != null && n.isConnected();
    }

    // ------------------------------------------------------------------ sign-in

    /** "erp.shop.in/" → "https://erp.shop.in". Plain http is for trying the app against a computer in the shop and works in debug builds only. */
    public static String cleanUrl(String typed) throws ErpException {
        String u = typed == null ? "" : typed.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (u.endsWith("/api/v1")) u = u.substring(0, u.length() - "/api/v1".length());
        if (u.isEmpty()) throw new ErpException(400, "Enter the ERP web address", null);
        if (!u.contains("://")) u = "https://" + u;
        if (u.startsWith("http://") && !BuildConfig.DEBUG) throw new ErpException(400, "The ERP address must start with https://", null);
        if (!u.startsWith("https://") && !u.startsWith("http://")) throw new ErpException(400, "This is not a web address", null);
        return u;
    }

    /** Blocking. Signs in and prepares the phone for this user. */
    public void signIn(String url, String mobile, String password) throws IOException, ErpException {
        String base = cleanUrl(url), oldBase = session.baseUrl(), oldUser = session.userId(), waitingUser = db.waitingUserId();
        if (waitingUser == null && session.pagesWaiting() > 0) waitingUser = oldUser;             // entries made on the ERP's pages
        if (waitingUser != null && !base.equals(oldBase) && !oldBase.isEmpty())
            throw new ErpException(400, "Bills or instalments on this phone are still waiting for " + oldBase + ". Sign in there first.", null);
        session.setBaseUrl(base);
        try {
            org.json.JSONObject me = api.login(mobile, password);
            String id = Json.str(me, "id");
            if (waitingUser != null && !waitingUser.equals(id)) {
                api.logout();
                throw new ErpException(400, "Bills or instalments of another user are still on this phone. That user must sign in and send them first.", null);
            }
            if (!base.equals(oldBase) || !String.valueOf(id).equals(oldUser)) {
                db.clearErpCopy(false);
                session.setBranchId(null);
            }
            session.saveUser(me);
            session.setLastMobile(mobile);
            session.saveBranches(api.getArray("/branches"));
            List<Session.Branch> branches = session.branches();
            if (branches.isEmpty()) {
                api.logout();
                throw new ErpException(400, "No branch is assigned to this user. Ask the admin to set it in the ERP.", null);
            }
            if (session.branch() == null) session.setBranchId(branches.size() == 1 ? branches.get(0).id : null);
        } catch (IOException | ErpException e) {
            if (!session.isSignedIn() && !oldBase.isEmpty()) session.setBaseUrl(oldBase);
            throw e;
        }
        syncError = null;
    }

    /** Refused while bills are waiting, because they can only be sent by the user who made them. */
    public boolean canSignOut() {
        return db.waitingUserId() == null && session.pagesWaiting() == 0;
    }

    public void signOut() {
        if (session.pagesUsed()) forgetPages();
        workers.execute(() -> {
            String refresh;
            stopSync();
            turn.lock();
            try {
                refresh = session.refreshToken();
                session.forgetUser();
                db.clearErpCopy(false);
            } finally {
                turn.unlock();
            }
            main.post(this::notifyListeners);
            api.revoke(refresh);                                         // may take a while without internet, so last
        });
    }

    /** What the ERP's pages keep on the phone (choices, never a sign-in). Only on the screen's thread. */
    private void forgetPages() {
        try {
            android.webkit.WebStorage.getInstance().deleteAllData();
            session.setPagesUsed(false);
        } catch (RuntimeException e) {
            android.util.Log.e("Erp", "The pages' own data could not be removed", e);       // the part of Android that shows web pages is being updated
        }
    }

    /**
     * The ERP ended this sign-in (user switched off, or away too long): its customers and stock do not stay readable on the phone.
     * The cart and bills that are still waiting stay. Signing in downloads the rest again.
     */
    private void forgetCopyIfSignedOut() {
        if (session.refreshToken() != null || session.userId() == null) return;
        turn.lock();                                                     // never in the middle of saving a download
        try {
            if (session.refreshToken() == null) db.clearErpCopy(true);
        } finally {
            turn.unlock();
        }
    }

    /** A page of the ERP inside the app needs a new access token. The answer is what the page understands, see {@link ErpPages#renew}. */
    public void renewForPage(final String rejected, final Callback<String> callback) {
        run(() -> {
            String answer = ErpPages.renew(api, rejected);
            forgetCopyIfSignedOut();
            return answer;
        }, callback);
    }

    // ------------------------------------------------------------------ billing

    public void submit(final Sale sale, final Callback<Billing.Result> callback) {
        inTurn(() -> {
            Billing.Result r = Billing.submit(api, db, sale);
            offline = r.outcome == Billing.Outcome.QUEUED;
            return r;
        }, callback);
    }

    /** Takes an instalment of dairy savings. */
    public void collect(final Instalment instalment, final Callback<Instalment.Result> callback) {
        inTurn(() -> {
            Instalment.Result r = Instalment.submit(api, db, instalment);
            offline = r.outcome == Billing.Outcome.QUEUED;
            return r;
        }, callback);
    }

    private <T> void inTurn(final Task<T> task, final Callback<T> callback) {
        billsInLine.incrementAndGet();
        stopSync();
        run(() -> {
            turn.lock();
            try {
                return task.run();
            } finally {
                billsInLine.decrementAndGet();
                turn.unlock();
            }
        }, new Callback<T>() {
            @Override
            public void onDone(T r) {
                callback.onDone(r);
                notifyListeners();
                if (!offline) syncNow();
            }

            @Override
            public void onError(String message) {
                db.requeueInterrupted();
                callback.onError(message);
            }
        });
    }

    // ------------------------------------------------------------------ syncing

    private void stopSync() {
        SyncEngine s = running;
        if (s != null) s.requestStop();
    }

    /** Sends waiting bills and refreshes this phone's copy. Safe to call at any time. */
    public synchronized void syncNow() {
        if (!session.isSignedIn()) return;
        if (syncing) {
            syncAgain = true;
            return;
        }
        syncing = true;
        notifyListeners();
        workers.execute(() -> {
            turn.lock();
            boolean complete = false;
            try {
                SyncEngine engine = new SyncEngine(api, db, session.deviceId());
                running = engine;
                if (billsInLine.get() > 0) engine.requestStop();         // a customer is waiting: bill first, sync after
                complete = engine.run(session.branchId());
                if (complete) session.setLastSyncAt(System.currentTimeMillis());
                syncError = null;
                offline = false;
            } catch (IOException e) {
                offline = true;
                syncError = null;
            } catch (Exception e) {
                offline = false;
                syncError = messageOf(e);
                forgetCopyIfSignedOut();
            } finally {
                running = null;
                turn.unlock();
                final boolean finished = complete;
                main.post(() -> afterSync(finished));
            }
        });
    }

    private synchronized void afterSync(boolean complete) {
        syncing = false;
        boolean again = syncAgain && complete;
        syncAgain = false;
        notifyListeners();
        if (again) syncNow();
    }

    public void addListener(SyncListener l) { if (!listeners.contains(l)) listeners.add(l); }
    public void removeListener(SyncListener l) { listeners.remove(l); }

    private void notifyListeners() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(this::notifyListeners);
            return;
        }
        for (SyncListener l : listeners) l.onSyncChanged();
    }

    public boolean isSyncing() { return syncing; }

    /** One line for the top of the screen. */
    public String statusText() {
        int waiting = db.countWaiting(), problems = db.countProblems();
        StringBuilder b = new StringBuilder();
        if (syncError != null) b.append(syncError);
        else if (syncing) b.append("Syncing with ERP…");
        else if (offline || !hasNetwork()) b.append("Offline").append(session.lastSyncAt() > 0 ? ", rates and stock from " + when(session.lastSyncAt()) : "");
        else if (session.lastSyncAt() > 0)
            b.append("Synced ").append(when(session.lastSyncAt()));
        else b.append("Not synced yet");
        if (waiting > 0) b.append(" · ").append(waiting).append(" waiting to be sent");
        if (problems > 0) b.append(" · ").append(problems).append(problems == 1 ? " needs attention" : " need attention");
        if (session.pagesWaiting() > 0) b.append(" · ").append(session.pagesWaiting()).append(session.pagesWaiting() == 1 ? " online entry" : " online entries").append(" not confirmed yet, tap to send");
        return b.toString();
    }

    /** "4:15 PM" today, "21 Dec, 4:15 PM" for another day. */
    private static String when(long ms) {
        java.util.Date at = new java.util.Date(ms);
        java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH), time = new java.text.SimpleDateFormat("h:mm a", java.util.Locale.ENGLISH);
        return (day.format(at).equals(day.format(new java.util.Date())) ? "" : day.format(at) + ", ") + time.format(at);
    }

    public boolean statusIsWarning() {
        return syncError != null || offline || !hasNetwork() || db.countProblems() > 0 || session.pagesWaiting() > 0;
    }
}
