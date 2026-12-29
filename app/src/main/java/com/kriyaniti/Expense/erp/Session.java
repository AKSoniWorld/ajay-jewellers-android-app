package com.kriyaniti.Expense.erp;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Who is signed in, to which ERP, in which branch. Private to the app and left out of phone backups. */
public class Session implements TokenStore {

    private final SharedPreferences p;

    public Session(Context context) {
        p = context.getSharedPreferences("erp_session", Context.MODE_PRIVATE);
    }

    // ---- server ----

    @Override
    public String baseUrl() { return p.getString("base_url", ""); }

    public void setBaseUrl(String url) { p.edit().putString("base_url", url).apply(); }

    /** Photos of the items on invoices: the choice made for the last bill. */
    public boolean printPhotos() { return p.getBoolean("print_photos", true); }

    public void setPrintPhotos(boolean on) { p.edit().putBoolean("print_photos", on).apply(); }

    // ---- tokens ----

    @Override
    public String accessToken() { return p.getString("access", null); }

    @Override
    public String refreshToken() { return p.getString("refresh", null); }

    @Override
    public long accessExpiresAt() { return p.getLong("access_expires", 0); }

    /** commit(), not apply(): a refresh token lost in a crash would sign the user out everywhere. */
    @Override
    public void saveTokens(String access, String refresh, long accessExpiresAt) {
        p.edit().putString("access", access).putString("refresh", refresh).putLong("access_expires", accessExpiresAt).commit();
    }

    @Override
    public void clearTokens() {
        p.edit().remove("access").remove("refresh").remove("access_expires").commit();
    }

    public boolean isSignedIn() { return refreshToken() != null && userId() != null; }

    // ---- user ----

    public void saveUser(JSONObject me) {
        JSONArray branches = Json.arr(me, "branchIds");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < branches.length(); i++) b.append(i > 0 ? "," : "").append(branches.optString(i));
        p.edit().putString("user_id", Json.str(me, "id")).putString("user_name", Json.str(me, "name", ""))
                .putString("role", Json.str(me, "role", "STAFF")).putString("branch_ids", b.toString()).apply();
    }

    public String userId() { return p.getString("user_id", null); }
    public String userName() { return p.getString("user_name", ""); }
    public String role() { return p.getString("role", "STAFF"); }
    public boolean isAdmin() { return "ADMIN".equals(role()); }

    public boolean isStaff() { return "STAFF".equals(role()); }

    /** Same as the ERP's rule for product.write, inventory.write, invoice.void and selling on credit. The ERP checks again. */
    public boolean isOwnerOrAdmin() { return !"STAFF".equals(role()); }

    /** The branches of this user; an admin may have none here and works in all of them. */
    public String[] branchIds() {
        String ids = p.getString("branch_ids", "");
        return ids.isEmpty() ? new String[0] : ids.split(",");
    }

    public String lastMobile() { return p.getString("last_mobile", ""); }
    public void setLastMobile(String mobile) { p.edit().putString("last_mobile", mobile).apply(); }

    // ---- branch ----

    public static class Branch {
        public String id, name, address, whatsapp;
        public String upiId, upiName;           // the branch's own UPI ID for the payment QR; null when none is set
        public boolean gstRegistered;
        public final Pricing.StaffLimit staffLimit = new Pricing.StaffLimit();
        /** The making charge of all items without one of their own, by metal. Set by the admin or the owner in the ERP. */
        public final Map<String, Making> standardMaking = new HashMap<>();

        @Override
        public String toString() { return name; }
    }

    public String branchId() { return p.getString("branch_id", null); }
    public void setBranchId(String id) { p.edit().putString("branch_id", id).apply(); }

    public void saveBranches(JSONArray branches) { p.edit().putString("branches", branches.toString()).apply(); }

    /** The active branches this user may work in. */
    public List<Branch> branches() {
        List<Branch> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("branches", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null || !o.optBoolean("active", true)) continue;
                Branch b = new Branch();
                b.id = Json.str(o, "_id");
                b.name = Json.str(o, "name", "");
                b.address = Json.str(o, "address", "");
                b.whatsapp = Json.str(o, "whatsappNumber", "");
                b.gstRegistered = o.optBoolean("gstRegistered", true);
                JSONObject upi = o.optJSONObject("upi"), limit = o.optJSONObject("staffDiscount");
                JSONObject making = o.optJSONObject("standardMaking");
                for (String m : Catalogue.METALS) if (making != null && Making.of(making.optJSONObject(m)) != null) b.standardMaking.put(m, Making.of(making.optJSONObject(m)));
                b.upiId = Json.str(upi, "id");
                b.upiName = Json.str(upi, "name", b.name);
                if (limit != null && !limit.isNull("maxPct")) b.staffLimit.maxPct = limit.optDouble("maxPct", 100);
                if (limit != null && !limit.isNull("maxPaise")) b.staffLimit.maxPaise = limit.optLong("maxPaise");
                out.add(b);
            }
        } catch (org.json.JSONException ignored) {
            // nothing saved yet
        }
        return out;
    }

    /** The branch being worked in, or null when none is chosen or it is no longer allowed. */
    public Branch branch() {
        String id = branchId();
        for (Branch b : branches()) if (b.id != null && b.id.equals(id)) return b;
        return null;
    }

    // ---- this phone ----

    /** Short name of this phone, used in provisional bill numbers like OFF-D7K2Q-0012. */
    public synchronized String deviceId() {
        String id = p.getString("device_id", null);
        if (id == null) {
            String letters = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
            Random r = new java.security.SecureRandom();
            StringBuilder b = new StringBuilder("D");
            for (int i = 0; i < 5; i++) b.append(letters.charAt(r.nextInt(letters.length())));
            id = b.toString();
            p.edit().putString("device_id", id).commit();
        }
        return id;
    }

    public synchronized String nextProvisionalNo() {
        int n = p.getInt("provisional_seq", 0) + 1;
        p.edit().putInt("provisional_seq", n).commit();
        return String.format(java.util.Locale.US, "OFF-%s-%04d", deviceId(), n);
    }

    /** The ERP's clock: a phone with the wrong time must not date bills wrongly. */
    public long erpNow() { return System.currentTimeMillis() + p.getLong("clock_offset", 0); }

    public void saveServerTime(long serverMs) {
        if (serverMs > 0) p.edit().putLong("clock_offset", serverMs - System.currentTimeMillis()).apply();
    }

    public long lastSyncAt() { return p.getLong("last_sync", 0); }
    public void setLastSyncAt(long ms) { p.edit().putLong("last_sync", ms).apply(); }

    // ---- rates ----

    /** Kept per branch, because a branch can have its own selling rate. */
    public synchronized void saveRates(String branchId, JSONObject rates) {
        JSONObject all = allRates();
        Json.put(all, String.valueOf(branchId), rates);
        p.edit().putString("rates", all.toString()).apply();
    }

    private JSONObject allRates() {
        try {
            return new JSONObject(p.getString("rates", "{}"));
        } catch (org.json.JSONException e) {
            return new JSONObject();
        }
    }

    private JSONObject branchRates() {
        JSONObject r = allRates().optJSONObject(String.valueOf(branchId()));
        return r == null ? new JSONObject() : r;                 // not downloaded yet for this branch
    }

    /** kind: SALE | EXCHANGE | MARKET → {GOLD_22K: paise per gram, …}; grades without a rate are left out. */
    public java.util.Map<String, Long> rates(String kind) {
        java.util.Map<String, Long> out = new java.util.HashMap<>();
        JSONObject all = branchRates();
        for (java.util.Iterator<String> it = all.keys(); it.hasNext(); ) {
            String grade = it.next();
            JSONObject kinds = all.optJSONObject(grade);
            JSONObject one = kinds == null ? null : kinds.optJSONObject(kind);
            if (one != null && one.optLong("ratePerGramPaise") > 0) out.put(grade, one.optLong("ratePerGramPaise"));
        }
        return out;
    }

    /** Head office's selling rate for a grade this branch has its own rate for; null when the branch simply follows head office. */
    public Long headOfficeRateIfDifferent(String grade) {
        JSONObject kinds = branchRates().optJSONObject(grade), sale = kinds == null ? null : kinds.optJSONObject("SALE");
        if (sale == null || !"BRANCH".equals(Json.str(sale, "source"))) return null;
        JSONObject global = sale.optJSONObject("global");
        return global == null ? 0L : global.optLong("ratePerGramPaise");
    }

    /** Selling rates of this branch that were last set before today. grades null = all. */
    public List<OldRates.Rate> oldRates(java.util.Collection<String> grades) {
        return OldRates.find(branchRates(), erpNow(), grades);
    }

    // ---- pages of the ERP inside the app (menu, Advanced) ----

    /** Entries made there that the ERP has not confirmed yet. They are kept by the page, which sends them when it is open. */
    public int pagesWaiting() { return p.getInt("pages_waiting", 0); }
    public void setPagesWaiting(int n) { p.edit().putInt("pages_waiting", n).apply(); }

    /** Whether such a page was opened on this phone, so there may be something of it to remove. */
    public boolean pagesUsed() { return p.getBoolean("pages_used", false); }
    public void setPagesUsed(boolean used) { p.edit().putBoolean("pages_used", used).apply(); }

    // ---- printer ----

    /** Bluetooth address of the chosen printer; null = the shop's usual one, found by its name. Stays after signing out. */
    public String printer() { return p.getString("printer", null); }
    public void setPrinter(String address) { p.edit().putString("printer", address).apply(); }

    /** Sign-out: forgets the user but keeps the server, this phone's name and its bill numbers. */
    public void forgetUser() {
        p.edit().remove("access").remove("refresh").remove("access_expires").remove("user_id").remove("user_name").remove("role")
                .remove("branch_ids").remove("branch_id").remove("branches").remove("rates").remove("last_sync").commit();
    }
}
