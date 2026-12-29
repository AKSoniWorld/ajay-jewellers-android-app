package com.kriyaniti.Expense.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.kriyaniti.Expense.erp.Catalogue;
import com.kriyaniti.Expense.erp.Dairy;
import com.kriyaniti.Expense.erp.Instalment;
import com.kriyaniti.Expense.erp.Json;
import com.kriyaniti.Expense.erp.Making;
import com.kriyaniti.Expense.erp.NewItem;
import com.kriyaniti.Expense.erp.Sale;
import com.kriyaniti.Expense.erp.Session;
import com.kriyaniti.Expense.erp.Store;
import com.kriyaniti.Expense.model.Category;
import com.kriyaniti.Expense.model.Customer;
import com.kriyaniti.Expense.model.Item;
import com.kriyaniti.Expense.model.QR;
import com.kriyaniti.Expense.model.WaitingBill;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * This phone's copy of the ERP (products, stock, customers, dairy schemes) plus what exists only here: the cart, the shop's UPI QR and
 * bills waiting to be sent. The ERP is always right; the copy is refreshed by {@link com.kriyaniti.Expense.erp.SyncEngine}.
 *
 * The file is new on purpose. Versions up to 2.7 kept everything in "brand_outlet.db"; that file is left untouched on the phone.
 */
public class DatabaseHelper extends SQLiteOpenHelper implements Store {

    private static final String DATABASE_NAME = "ajay_erp.db";
    private static final int VERSION = 7;

    private static DatabaseHelper instance;

    private final Session session;

    /** One shared connection: several would lock each other out while a sync is writing. */
    public static synchronized DatabaseHelper get(Context context) {
        if (instance == null) instance = new DatabaseHelper(context.getApplicationContext());
        return instance;
    }

    private DatabaseHelper(Context context) {
        super(context, DATABASE_NAME, null, VERSION);
        session = new Session(context);
    }

    /** Items that are not in the ERP, typed for a bill. Kept while they are in the cart or on a bill that may still come back to it. */
    private static final String CREATE_TYPED = "CREATE TABLE typed_items (product_id TEXT PRIMARY KEY, details TEXT)";

    private static final String CREATE_DAIRY = "CREATE TABLE dairy (erp_id TEXT PRIMARY KEY, scheme_no TEXT, branch_id TEXT, customer_id TEXT, start_at INTEGER, months INTEGER, "
            + "monthly_paise INTEGER, paid_paise INTEGER, balance_paise INTEGER, bonus INTEGER, bonus_added INTEGER, bonus_lost INTEGER)";
    /** Dairy money on this phone that the ERP does not have yet: instalments taken (paid) and savings used on bills (used). */
    private static final String CREATE_OUTBOX_DAIRY = "CREATE TABLE outbox_dairy (client_uuid TEXT, scheme_id TEXT, paid_paise INTEGER, used_paise INTEGER)";

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE kv (k TEXT PRIMARY KEY, v TEXT)");
        db.execSQL("CREATE TABLE categories (erp_id TEXT PRIMARY KEY, parent_id TEXT, name TEXT, sort INTEGER, active INTEGER, places TEXT, pictures TEXT)");
        db.execSQL("CREATE TABLE products (id INTEGER PRIMARY KEY AUTOINCREMENT, erp_id TEXT UNIQUE, sku TEXT, name TEXT, short_name TEXT, "
                + "description TEXT, category_id TEXT, subcategory_id TEXT, metal TEXT, karat INTEGER, purity_pct REAL, gross_mg INTEGER, "
                + "net_mg INTEGER, making_type TEXT, making_value INTEGER, stone_paise INTEGER, images TEXT, active INTEGER, created_at TEXT, huid_required INTEGER DEFAULT 0, hsn TEXT, vendor_id TEXT, grp TEXT, custom_making INTEGER DEFAULT 1)");
        db.execSQL("CREATE INDEX products_sku ON products (sku)");
        db.execSQL("CREATE TABLE stock (product_id TEXT, branch_id TEXT, qty INTEGER, PRIMARY KEY (product_id, branch_id))");
        db.execSQL("CREATE TABLE customers (erp_id TEXT PRIMARY KEY, name TEXT, mobile TEXT, address TEXT)");
        db.execSQL("CREATE INDEX customers_mobile ON customers (mobile)");
        db.execSQL("CREATE TABLE cart (product_id TEXT PRIMARY KEY, qty INTEGER, added_at INTEGER, photo TEXT)");
        db.execSQL(CREATE_TYPED);
        db.execSQL("CREATE TABLE outbox (client_uuid TEXT PRIMARY KEY, user_id TEXT, branch_id TEXT, payload TEXT, provisional_no TEXT, "
                + "customer_name TEXT, customer_mobile TEXT, amount_paise INTEGER, item_count INTEGER, status TEXT, error TEXT, "
                + "invoice_id TEXT, invoice_number TEXT, made_at INTEGER, kind TEXT DEFAULT 'SALE')");
        db.execSQL("CREATE TABLE outbox_lines (client_uuid TEXT, product_id TEXT, qty INTEGER, photo TEXT)");
        db.execSQL("CREATE TABLE qr (upi_id TEXT, path TEXT)");
        db.execSQL(CREATE_DAIRY);
        db.execSQL(CREATE_OUTBOX_DAIRY);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Add ALTER TABLE steps here when VERSION goes up. Never drop outbox: it holds bills the ERP does not have yet.
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE products ADD COLUMN huid_required INTEGER DEFAULT 0");
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE products ADD COLUMN hsn TEXT");
            db.execSQL("DELETE FROM kv WHERE k = 'since:products'");     // download all products again, now with these details
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE cart ADD COLUMN photo TEXT");
            db.execSQL("ALTER TABLE outbox_lines ADD COLUMN photo TEXT");
            db.execSQL(CREATE_TYPED);
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE products ADD COLUMN vendor_id TEXT");
            db.execSQL("DELETE FROM kv WHERE k = 'since:products'");     // download all products again, now with their vendor
        }
        if (oldVersion < 6) {
            for (String column : new String[]{"places", "pictures"}) db.execSQL("ALTER TABLE categories ADD COLUMN " + column + " TEXT");
            db.execSQL("ALTER TABLE products ADD COLUMN grp TEXT");
            db.execSQL("ALTER TABLE products ADD COLUMN custom_making INTEGER DEFAULT 1");
            db.execSQL("DELETE FROM kv WHERE k IN ('since:categories', 'since:products')");   // download both again, now with these details
        }
        if (oldVersion < 7) {
            db.execSQL("ALTER TABLE outbox ADD COLUMN kind TEXT DEFAULT 'SALE'");
            db.execSQL(CREATE_DAIRY);
            db.execSQL(CREATE_OUTBOX_DAIRY);
        }
    }

    // ------------------------------------------------------------------ bills and dairy instalments on their way to the ERP

    @Override
    public void beginSale(Sale s) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues v = new ContentValues();
            v.put("client_uuid", s.clientUuid);
            v.put("user_id", session.userId());
            v.put("branch_id", s.branchId);
            v.put("payload", s.syncPayload().toString());
            v.put("provisional_no", s.provisionalNo);
            v.put("customer_name", s.customerName);
            v.put("customer_mobile", s.customerMobile);
            v.put("amount_paise", s.totals.finalPayable);
            v.put("item_count", s.items.size());
            v.put("status", "SENDING");
            v.put("made_at", s.madeAt);
            db.insertOrThrow("outbox", null, v);
            for (Sale.Item i : s.items) {
                ContentValues l = new ContentValues();
                l.put("client_uuid", s.clientUuid);
                l.put("product_id", i.productId);
                l.put("qty", i.qty);
                l.put("photo", i.photo);
                db.insertOrThrow("outbox_lines", null, l);
            }
            for (Sale.DairyUse d : s.dairy) keepDairy(db, s.clientUuid, d.schemeId, 0, d.amountPaise);
            db.delete("cart", null, null);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static void keepDairy(SQLiteDatabase db, String clientUuid, String schemeId, long paid, long used) {
        ContentValues v = new ContentValues();
        v.put("client_uuid", clientUuid);
        v.put("scheme_id", schemeId);
        v.put("paid_paise", paid);
        v.put("used_paise", used);
        db.insertOrThrow("outbox_dairy", null, v);
    }

    @Override
    public void beginInstalment(Instalment i) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues v = new ContentValues();
            v.put("kind", INSTALMENT);
            v.put("client_uuid", i.clientUuid);
            v.put("user_id", session.userId());
            v.put("branch_id", i.branchId);
            v.put("payload", i.syncPayload().toString());
            v.put("provisional_no", i.provisionalNo);
            v.put("customer_name", i.customerName);
            v.put("customer_mobile", i.customerMobile);
            v.put("amount_paise", i.amountPaise);
            v.put("item_count", i.count);
            v.put("status", "SENDING");
            v.put("made_at", i.madeAt);
            db.insertOrThrow("outbox", null, v);
            keepDairy(db, i.clientUuid, i.schemeId, i.amountPaise, 0);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    @Override
    public void saleApplied(String clientUuid, String invoiceId, String invoiceNumber) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            // Until the next download brings the ERP's own figure, take the sold pieces out of the copy here.
            db.execSQL("UPDATE stock SET qty = qty - (SELECT SUM(l.qty) FROM outbox_lines l WHERE l.client_uuid = ? AND l.product_id = stock.product_id) "
                            + "WHERE branch_id = (SELECT branch_id FROM outbox WHERE client_uuid = ?) "
                            + "AND product_id IN (SELECT product_id FROM outbox_lines WHERE client_uuid = ?)",
                    new Object[]{clientUuid, clientUuid, clientUuid});
            boolean dairy;
            try (Cursor c = db.rawQuery("SELECT scheme_id, SUM(paid_paise), SUM(used_paise) FROM outbox_dairy WHERE client_uuid = ? GROUP BY scheme_id", new String[]{clientUuid})) {
                dairy = c.getCount() > 0;
                while (c.moveToNext()) db.execSQL("UPDATE dairy SET paid_paise = paid_paise + ?, balance_paise = balance_paise + ? WHERE erp_id = ?",
                        new Object[]{c.getLong(1), c.getLong(1) - c.getLong(2), c.getString(0)});
            }
            // Sent later, it may have been counted in an earlier download already. So all schemes are downloaded once more.
            if (dairy) db.execSQL("DELETE FROM kv WHERE k = 'since:dairy' AND NOT EXISTS (SELECT 1 FROM outbox WHERE client_uuid = ? AND status = 'SENDING')", new Object[]{clientUuid});
            forget(db, clientUuid);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static void forget(SQLiteDatabase db, String clientUuid) {
        for (String table : new String[]{"outbox_lines", "outbox_dairy", "outbox"}) db.delete(table, "client_uuid = ?", new String[]{clientUuid});
        dropUnusedTyped(db);
    }

    @Override
    public void saleSettled(String clientUuid) { forget(getWritableDatabase(), clientUuid); }

    private static void dropUnusedTyped(SQLiteDatabase db) {
        db.delete("typed_items", "product_id NOT IN (SELECT product_id FROM cart) AND product_id NOT IN (SELECT product_id FROM outbox_lines)", null);
    }

    @Override
    public void saleQueued(String clientUuid) {
        setStatus(clientUuid, "PENDING", null, null);
    }

    @Override
    public void saleProblem(String clientUuid, String status, String error, String invoiceId) {
        setStatus(clientUuid, status, error, invoiceId);
        // In review the bill is the ERP's to settle, stock included, so this phone stops counting its pieces as sold.
        // Dairy savings on it stay reserved here, or the customer could use them twice.
        if ("NEEDS_REVIEW".equals(status)) {
            getWritableDatabase().delete("outbox_lines", "client_uuid = ?", new String[]{clientUuid});
            dropUnusedTyped(getWritableDatabase());
        }
    }

    private void setStatus(String clientUuid, String status, String error, String invoiceId) {
        ContentValues v = new ContentValues();
        v.put("status", status);
        v.put("error", error);
        if (invoiceId != null) v.put("invoice_id", invoiceId);
        getWritableDatabase().update("outbox", v, "client_uuid = ?", new String[]{clientUuid});
    }

    @Override
    public void saleRejected(String clientUuid) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("INSERT OR IGNORE INTO cart (product_id, qty, added_at, photo) SELECT product_id, qty, rowid, photo FROM outbox_lines WHERE client_uuid = ?",
                    new Object[]{clientUuid});
            forget(db, clientUuid);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    @Override
    public List<Waiting> waitingSales(int limit) { return sales("PENDING", limit); }

    @Override
    public List<Waiting> heldSales(int limit) { return sales("NEEDS_REVIEW", limit); }

    private List<Waiting> sales(String status, int limit) {
        List<Waiting> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT client_uuid, payload, kind FROM outbox WHERE status = ? AND user_id = ? ORDER BY made_at, rowid LIMIT " + limit,
                new String[]{status, String.valueOf(session.userId())})) {
            while (c.moveToNext()) {
                Waiting w = new Waiting();
                w.clientUuid = c.getString(0);
                try {
                    w.payload = new JSONObject(c.getString(1));
                    w.type = c.getString(2);
                } catch (JSONException e) {
                    continue;
                }
                out.add(w);
            }
        }
        return out;
    }

    private static final String UNSURE = "unsure-payment:";

    @Override
    public void saveUnsurePayment(String customerId, JSONObject payment) {
        SQLiteDatabase db = getWritableDatabase();
        if (payment == null) {
            db.delete("kv", "k = ?", new String[]{UNSURE + customerId});
            return;
        }
        ContentValues v = new ContentValues();
        v.put("k", UNSURE + customerId);
        v.put("v", payment.toString());
        db.insertWithOnConflict("kv", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    @Override
    public JSONObject unsurePayment(String customerId) {
        String kept = since(UNSURE + customerId);
        if (kept == null) return null;
        try {
            return new JSONObject(kept);
        } catch (JSONException e) {
            return null;
        }
    }

    /** At app start: a bill that was being sent when the app closed goes back in the queue. The ERP recognises it if it did arrive. */
    public void requeueInterrupted() {
        ContentValues v = new ContentValues();
        v.put("status", "PENDING");
        getWritableDatabase().update("outbox", v, "status = 'SENDING'", null);
    }

    private static final String INSTALMENT = "DAIRY_PAYMENT";

    /** Bills and dairy instalments. */
    public ArrayList<WaitingBill> getWaitingBills() { return waiting("", null); }

    /** Instalments of this scheme that the ERP does not have yet. */
    public ArrayList<WaitingBill> getWaitingInstalments(String schemeErpId) {
        return waiting("WHERE kind = '" + INSTALMENT + "' AND client_uuid IN (SELECT client_uuid FROM outbox_dairy WHERE scheme_id = ?) ", new String[]{schemeErpId});
    }

    private ArrayList<WaitingBill> waiting(String where, String[] args) {
        ArrayList<WaitingBill> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT client_uuid, provisional_no, customer_name, customer_mobile, amount_paise, "
                + "item_count, status, error, made_at, kind FROM outbox " + where + "ORDER BY made_at DESC, rowid DESC", args)) {
            while (c.moveToNext()) {
                WaitingBill w = new WaitingBill();
                w.client_uuid = c.getString(0);
                w.provisional_no = c.getString(1);
                w.customer_name = c.getString(2);
                w.customer_mobile = c.getString(3);
                w.amount_paise = c.getLong(4);
                w.item_count = c.getInt(5);
                w.status = c.getString(6);
                w.error = c.getString(7);
                w.made_at = c.getLong(8);
                w.is_instalment = INSTALMENT.equals(c.getString(9));
                out.add(w);
            }
        }
        return out;
    }

    public int countWaiting() {
        return count("SELECT COUNT(*) FROM outbox WHERE status IN ('PENDING','SENDING')");
    }

    public int countProblems() {
        return count("SELECT COUNT(*) FROM outbox WHERE status IN ('NEEDS_REVIEW','FAILED')");
    }

    /** User who made bills that are still on this phone, or null. */
    public String waitingUserId() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT user_id FROM outbox LIMIT 1", null)) {
            return c.moveToNext() ? c.getString(0) : null;
        }
    }

    /** Ask the ERP again: a refused bill is tried once more, one in review reports whether it has been settled. */
    public void retryBill(String clientUuid) {
        setStatus(clientUuid, "PENDING", null, null);
    }

    /** Only after staff confirm: the bill then exists on paper alone (FAILED) or in the ERP's review list (NEEDS_REVIEW). */
    public void discardBill(String clientUuid) {
        forget(getWritableDatabase(), clientUuid);
    }

    // ------------------------------------------------------------------ the copy of the ERP

    @Override
    public String since(String key) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT v FROM kv WHERE k = ?", new String[]{key})) {
            return c.moveToNext() ? c.getString(0) : null;
        }
    }

    /** The rows and the "downloaded up to here" mark are saved together, so an interrupted download simply continues. */
    @Override
    public void savePage(String collection, JSONArray items, String sinceKey, String nextSince) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (int i = 0; i < items.length(); i++) {
                JSONObject o = items.optJSONObject(i);
                if (o == null || Json.str(o, "_id") == null) continue;
                switch (collection) {
                    case "categories": saveCategory(db, o); break;
                    case "products": saveProduct(db, o); break;
                    case "customers": saveCustomer(db, o); break;
                    case "stock": saveStock(db, o); break;
                    case "dairy": saveScheme(db, o); break;
                    default: throw new IllegalArgumentException(collection);
                }
            }
            if (nextSince != null) {
                ContentValues v = new ContentValues();
                v.put("k", sinceKey);
                v.put("v", nextSince);
                db.insertWithOnConflict("kv", null, v, SQLiteDatabase.CONFLICT_REPLACE);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static void saveCategory(SQLiteDatabase db, JSONObject o) {
        ContentValues v = new ContentValues();
        v.put("erp_id", Json.str(o, "_id"));
        v.put("parent_id", Json.str(o, "parentId"));
        v.put("name", Json.str(o, "name", ""));
        v.put("sort", o.optInt("order", 0));
        v.put("active", o.optBoolean("active", true) ? 1 : 0);
        JSONArray places = Json.arr(o, "places");
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < places.length(); i++) names.append(i == 0 ? "" : ",").append(places.optString(i));
        v.put("places", names.toString());
        v.put("pictures", o.optJSONObject("pictures") == null ? "" : o.optJSONObject("pictures").toString());
        db.insertWithOnConflict("categories", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private static void saveProduct(SQLiteDatabase db, JSONObject o) {
        String erpId = Json.str(o, "_id");
        ContentValues v = new ContentValues();
        v.put("erp_id", erpId);
        v.put("sku", Json.str(o, "sku", ""));
        v.put("name", Json.str(o, "name", ""));
        v.put("short_name", Json.str(o, "shortName", ""));
        v.put("description", Json.str(o, "description", ""));
        v.put("category_id", Json.str(o, "categoryId"));
        v.put("subcategory_id", Json.str(o, "subcategoryId"));
        v.put("metal", Json.str(o, "metal", ""));
        if (o.isNull("karat")) v.putNull("karat");
        else v.put("karat", o.optInt("karat"));
        v.put("purity_pct", o.optDouble("purityPct", 0));
        v.put("gross_mg", o.optLong("grossMg"));
        v.put("net_mg", o.optLong("netMg"));
        v.put("making_type", Json.str(o, "makingType", "FLAT"));
        v.put("making_value", o.optLong("makingValue"));
        v.put("stone_paise", o.optLong("stoneValuePaise"));
        JSONArray images = Json.arr(o, "images");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < images.length(); i++) b.append(i > 0 ? "\n" : "").append(images.optString(i));
        v.put("images", b.toString());
        v.put("active", o.optBoolean("active", true) ? 1 : 0);
        v.put("created_at", Json.str(o, "createdAt", ""));
        v.put("huid_required", o.optBoolean("huidRequired") ? 1 : 0);
        v.put("hsn", Json.str(o, "hsn", ""));
        v.put("vendor_id", Json.str(o, "supplierId"));
        v.put("grp", Json.str(o, "group"));
        v.put("custom_making", o.optBoolean("customMaking", true) ? 1 : 0);
        // update first: REPLACE would give the item a new row number while a screen is showing it
        if (db.update("products", v, "erp_id = ?", new String[]{erpId}) == 0) db.insertOrThrow("products", null, v);
    }

    private static void saveCustomer(SQLiteDatabase db, JSONObject o) {
        ContentValues v = new ContentValues();
        v.put("erp_id", Json.str(o, "_id"));
        v.put("name", Json.str(o, "name", ""));
        v.put("mobile", Json.str(o, "mobile", ""));
        v.put("address", Json.str(o, "address", ""));
        db.insertWithOnConflict("customers", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private static void saveScheme(SQLiteDatabase db, JSONObject o) {
        Dairy.Scheme s = Dairy.fromErp(o);
        ContentValues v = new ContentValues();
        v.put("erp_id", s.id);
        v.put("scheme_no", s.number);
        v.put("branch_id", s.branchId);
        v.put("customer_id", s.customerId);
        v.put("start_at", s.startAt);
        v.put("months", s.months);
        v.put("monthly_paise", s.monthlyPaise);
        v.put("paid_paise", s.paidPaise);
        v.put("balance_paise", s.balancePaise);
        v.put("bonus", s.bonus ? 1 : 0);
        v.put("bonus_added", s.bonusAdded ? 1 : 0);
        v.put("bonus_lost", s.bonusLost ? 1 : 0);
        db.insertWithOnConflict("dairy", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private static void saveStock(SQLiteDatabase db, JSONObject o) {
        ContentValues v = new ContentValues();
        v.put("product_id", Json.str(o, "productId"));
        v.put("branch_id", Json.str(o, "branchId"));
        v.put("qty", o.optInt("qty"));
        db.insertWithOnConflict("stock", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    /** Shows a product saved a moment ago without waiting for the next download. */
    public void saveProductNow(JSONObject product) {
        if (Json.str(product, "_id") != null) saveProduct(getWritableDatabase(), product);
    }

    public void saveCategoryNow(JSONObject category) {
        if (Json.str(category, "_id") != null) saveCategory(getWritableDatabase(), category);
    }

    @Override
    public void saveScheme(JSONObject scheme) {
        if (Json.str(scheme, "_id") != null) saveScheme(getWritableDatabase(), scheme);
    }

    /** A customer who was added or found in the ERP a moment ago; the next download brings all details. One that is here already stays as it is. */
    public void saveNewCustomer(Customer c) {
        ContentValues v = new ContentValues();
        v.put("erp_id", c.erp_id);
        v.put("name", c.name);
        v.put("mobile", c.mobile);
        v.put("address", text(c.address));
        getWritableDatabase().insertWithOnConflict("customers", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    @Override
    public void saveUser(JSONObject me) { session.saveUser(me); }

    @Override
    public void saveBranches(JSONArray branches) { session.saveBranches(branches); }

    @Override
    public void saveRates(String branchId, JSONObject rates) { session.saveRates(branchId, rates); }

    @Override
    public void saveServerTime(long serverMs) { session.saveServerTime(serverMs); }

    /** Another user, another server, or signed out by the ERP: start with an empty copy. Waiting bills and unconfirmed payments stay. */
    public void clearErpCopy(boolean keepCart) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("kv", "k NOT LIKE '" + UNSURE + "%'", null);
            for (String t : new String[]{"categories", "products", "stock", "customers", "dairy"}) db.delete(t, null, null);
            if (!keepCart) db.delete("cart", null, null);
            dropUnusedTyped(db);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    // ------------------------------------------------------------------ products

    /** Stock of the chosen branch minus pieces on bills the ERP has not received yet. */
    private static final String ITEM_SELECT =
            "SELECT p.id, p.erp_id, p.sku, p.name, p.short_name, p.description, p.category_id, p.subcategory_id, c.name, s.name, p.metal, p.karat, "
                    + "p.purity_pct, p.gross_mg, p.net_mg, p.making_type, p.making_value, p.stone_paise, p.images, "
                    + "COALESCE((SELECT st.qty FROM stock st WHERE st.product_id = p.erp_id AND st.branch_id = ?1), 0) "
                    + "- COALESCE((SELECT SUM(l.qty) FROM outbox_lines l JOIN outbox o ON o.client_uuid = l.client_uuid WHERE l.product_id = p.erp_id "
                    + "AND o.branch_id = ?1 AND o.status IN ('SENDING','PENDING','FAILED')), 0) AS free_qty, COALESCE(cart.qty, 0), p.huid_required, p.hsn, cart.photo, p.vendor_id, p.grp, p.custom_making "
                    + "FROM products p LEFT JOIN categories c ON c.erp_id = p.category_id LEFT JOIN categories s ON s.erp_id = p.subcategory_id "
                    + "LEFT JOIN cart ON cart.product_id = p.erp_id ";

    private ArrayList<Item> items(String tail, String... args) {
        String[] all = new String[args.length + 1];
        all[0] = String.valueOf(session.branchId());
        System.arraycopy(args, 0, all, 1, args.length);
        ArrayList<Item> out = new ArrayList<>();
        String base = session.baseUrl();
        Session.Branch branch = session.branch();
        try (Cursor c = getReadableDatabase().rawQuery(ITEM_SELECT + tail, all)) {
            while (c.moveToNext()) {
                Item i = new Item();
                i.item_id = c.getInt(0);
                i.erp_id = c.getString(1);
                i.sku = c.getString(2);
                i.name = c.getString(3);
                i.short_name = c.getString(4);
                i.description = c.getString(5);
                i.category_erp_id = c.getString(6);
                i.sub_category_erp_id = c.getString(7);
                i.category = c.getString(8);
                i.sub_category = c.getString(9);
                i.metal = c.getString(10);
                i.karat = c.isNull(11) ? null : c.getInt(11);
                i.purity_pct = c.getDouble(12);
                i.gross_mg = c.getLong(13);
                i.net_mg = c.getLong(14);
                i.making_type = c.getString(15);
                i.making_value = c.getLong(16);
                i.stone_paise = c.getLong(17);
                String images = c.getString(18);
                if (images != null) for (String path : images.split("\n")) if (!path.isEmpty()) i.images.add(path.startsWith("/") ? base + path : path);
                i.stock_qty = c.getInt(19);
                i.cart_qty = c.getInt(20);
                i.huid_required = c.getInt(21) == 1;
                i.hsn = c.getString(22);
                setBillPhoto(i, c.getString(23), base);
                i.vendor_erp_id = c.getString(24);
                i.group = c.getString(25);
                i.custom_making = c.getInt(26) == 1;
                if (!i.custom_making) {                                // the branch's standard making charge counts
                    Making standard = branch == null ? null : branch.standardMaking.get(i.metal);
                    i.making_type = standard == null ? "FLAT" : standard.type;
                    i.making_value = standard == null ? 0 : standard.value;
                }
                out.add(i);
            }
        }
        return out;
    }

    private static void setBillPhoto(Item i, String path, String base) {
        i.bill_photo = path;
        i.bill_photo_url = path == null ? null : base + path;
    }

    private static Item first(ArrayList<Item> list) {
        return list.isEmpty() ? null : list.get(0);
    }

    /** null when it is not on this phone or was removed in the ERP. */
    public Item getItem(int rowId) {
        return first(items("WHERE p.id = ?2 AND p.active = 1", String.valueOf(rowId)));
    }

    public Item getItemByErpId(String erpId) {
        return first(items("WHERE p.erp_id = ?2 AND p.active = 1", erpId));
    }

    /** What a scanned tag or typed code means: "AJ:G-000012" from an ERP tag, or the plain SKU. */
    public Item getItemByCode(String code) {
        String sku = code == null ? "" : code.trim().toUpperCase(java.util.Locale.US);
        if (sku.startsWith("AJ:")) sku = sku.substring(3).trim();
        return sku.isEmpty() ? null : first(items("WHERE p.sku = ?2 AND p.active = 1", sku));
    }

    /** group = null: all. Items that belong to no group yet are always shown. */
    public ArrayList<Item> getItemsInCategory(String categoryErpId, String metal, String group) {
        return items("WHERE p.category_id = ?2 AND p.metal = ?3 AND " + OF_GROUP + " AND p.active = 1 ORDER BY p.created_at DESC", categoryErpId, metal, text(group));
    }

    public ArrayList<Item> getItemsInSubCategory(String subCategoryErpId, String metal, String group) {
        return items("WHERE p.subcategory_id = ?2 AND p.metal = ?3 AND " + OF_GROUP + " AND p.active = 1 ORDER BY p.created_at DESC", subCategoryErpId, metal, text(group));
    }

    /** The items of a category that are in none of its sub-categories. */
    public ArrayList<Item> getItemsWithoutSubCategory(String categoryErpId, String metal, String group) {
        return items("WHERE p.category_id = ?2 AND p.metal = ?3 AND " + OF_GROUP + " AND p.active = 1 AND (s.erp_id IS NULL OR s.active = 0) ORDER BY p.created_at DESC", categoryErpId, metal, text(group));
    }

    private static final String OF_GROUP = "(?4 = '' OR p.grp = ?4 OR p.grp IS NULL)";

    private static String text(String s) { return s == null ? "" : s; }

    // ---- what was added last, to fill in a new item

    private static final String RECENT = "recent_items";

    /** Remembers an item that was added on this phone. */
    public void addedHere(String erpId) {
        StringBuilder ids = new StringBuilder(erpId);
        int n = 1;
        for (String id : text(since(RECENT)).split(",")) if (!id.isEmpty() && !id.equals(erpId) && n++ < 10) ids.append(',').append(id);
        ContentValues v = new ContentValues();
        v.put("k", RECENT);
        v.put("v", ids.toString());
        getWritableDatabase().insertWithOnConflict("kv", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    /** The latest items with different metal, group, category, design or purity: first those added on this phone, then the newest of the shop. */
    public ArrayList<Item> recentKinds(int limit) {
        ArrayList<Item> from = new ArrayList<>(), out = new ArrayList<>();
        for (String id : text(since(RECENT)).split(",")) {
            Item i = id.isEmpty() ? null : getItemByErpId(id);
            if (i != null) from.add(i);
        }
        from.addAll(items("WHERE p.active = 1 AND c.active = 1 ORDER BY p.created_at DESC LIMIT 40"));
        Set<String> seen = new HashSet<>();
        for (Item i : from) if (i.category != null && out.size() < limit && seen.add(i.metal + "|" + i.group + "|" + i.category_erp_id + "|" + i.sub_category_erp_id + "|" + i.purityName())) out.add(i);
        return out;
    }

    public ArrayList<Item> searchItems(String text, boolean inStockOnly, int limit) {
        String like = "%" + text.trim().replace("%", "").replace("_", "") + "%";
        return items("WHERE p.active = 1 AND (p.name LIKE ?2 OR p.sku LIKE ?2)" + (inStockOnly ? " AND free_qty > 0" : "")
                + " ORDER BY p.created_at DESC LIMIT " + limit, like);
    }

    public int countItems() {
        return count("SELECT COUNT(*) FROM products WHERE active = 1");
    }

    private int count(String sql) {
        try (Cursor c = getReadableDatabase().rawQuery(sql, null)) {
            return c.moveToNext() ? c.getInt(0) : 0;
        }
    }

    // ------------------------------------------------------------------ categories

    /** Categories that are offered for this metal and group in the ERP, also empty ones, and any other that holds such items. group = null: all. */
    public ArrayList<Category> getCategoriesOf(String metal, String group) {
        return categoriesOf(null, metal, group);
    }

    /** The same for the sub-categories of a category. */
    public ArrayList<Category> getSubCategoriesOf(String categoryErpId, String metal, String group) {
        return categoriesOf(categoryErpId, metal, group);
    }

    /** The groups for which there is something in this metal. */
    public Set<String> getGroupsOf(String metal) {
        Set<String> out = new HashSet<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT places FROM categories WHERE active = 1 AND parent_id IS NULL", null)) {
            while (c.moveToNext()) out.addAll(Catalogue.groupsOf(c.getString(0), metal));
        }
        try (Cursor c = getReadableDatabase().rawQuery("SELECT DISTINCT grp FROM products WHERE active = 1 AND metal = ? AND grp IS NOT NULL", new String[]{metal})) {
            while (c.moveToNext()) out.add(c.getString(0));
        }
        return out;
    }

    private ArrayList<Category> categoriesOf(String parentErpId, String metal, String group) {
        ArrayList<Category> out = new ArrayList<>();
        String of = "FROM products p WHERE p." + (parentErpId == null ? "category_id" : "subcategory_id") + " = c.erp_id AND p.metal = ?1 AND p.active = 1 AND (?2 = '' OR p.grp = ?2)";
        String sql = "SELECT c.erp_id, c.parent_id, c.name, (SELECT COUNT(*) " + of + "), (SELECT p.images " + of + " AND p.images <> '' ORDER BY p.created_at DESC LIMIT 1), "
                + "c.places, c.pictures, m.places FROM categories c LEFT JOIN categories m ON m.erp_id = c.parent_id WHERE c.active = 1 AND c.parent_id "
                + (parentErpId == null ? "IS NULL" : "= ?3") + " ORDER BY c.sort, c.name";
        String g = group == null ? "" : group;
        try (Cursor c = getReadableDatabase().rawQuery(sql, parentErpId == null ? new String[]{metal, g} : new String[]{metal, g, parentErpId})) {
            while (c.moveToNext()) {
                Category x = new Category();
                x.erp_id = c.getString(0);
                x.parent_erp_id = c.getString(1);
                x.name = c.getString(2);
                x.item_count = c.getInt(3);
                x.places = text(c.getString(5));
                boolean offered = Catalogue.has(x.places.isEmpty() && parentErpId != null ? c.getString(7) : x.places, metal, group);
                if (x.item_count == 0 && !offered) continue;
                String images = c.getString(4), own = Catalogue.picture(c.getString(6), metal, group);
                if (own == null && images != null && !images.isEmpty()) own = images.split("\n")[0];
                x.img_url = address(own != null ? own : Catalogue.anyPicture(c.getString(6)));
                out.add(x);
            }
        }
        return out;
    }

    /** Pictures of the ERP are kept without the name of the server. */
    private String address(String path) {
        return path != null && path.startsWith("/") ? session.baseUrl() + path : path;
    }

    /** All of them, also empty ones. parentErpId = null → main categories. */
    public ArrayList<Category> getCategories(String parentErpId) {
        ArrayList<Category> out = new ArrayList<>();
        String sql = "SELECT c.erp_id, c.parent_id, c.name, (SELECT COUNT(*) FROM products p WHERE p.active = 1 AND (p.category_id = c.erp_id OR p.subcategory_id = c.erp_id)), c.pictures, c.places "
                + "FROM categories c WHERE c.active = 1 AND c.parent_id " + (parentErpId == null ? "IS NULL" : "= ?") + " ORDER BY c.sort, c.name";
        try (Cursor c = getReadableDatabase().rawQuery(sql, parentErpId == null ? null : new String[]{parentErpId})) {
            while (c.moveToNext()) {
                Category g = new Category();
                g.erp_id = c.getString(0);
                g.parent_erp_id = c.getString(1);
                g.name = c.getString(2);
                g.item_count = c.getInt(3);
                g.img_url = address(Catalogue.anyPicture(c.getString(4)));
                g.places = text(c.getString(5));
                out.add(g);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ cart

    /** Items of the ERP first, then those that were typed for this bill. */
    public ArrayList<Item> getCart() {
        ArrayList<Item> out = items("WHERE cart.qty > 0 AND p.active = 1 ORDER BY cart.added_at");
        try (Cursor c = getReadableDatabase().rawQuery("SELECT t.product_id, t.details, cart.qty, cart.photo FROM cart JOIN typed_items t ON t.product_id = cart.product_id "
                + "WHERE cart.qty > 0 ORDER BY cart.added_at", null)) {
            while (c.moveToNext()) {
                try {
                    Item i = Item.ofTyped(c.getString(0), NewItem.kept(c.getString(1)));
                    i.cart_qty = c.getInt(2);
                    setBillPhoto(i, c.getString(3), session.baseUrl());
                    out.add(i);
                } catch (JSONException e) {
                    // cannot happen: only this app writes these rows
                }
            }
        }
        return out;
    }

    /** Puts an item that is not in the ERP into the cart, or changes its details there. */
    public void saveTyped(String id, NewItem details, int qty) {
        ContentValues v = new ContentValues();
        v.put("product_id", id);
        v.put("details", details.keep());
        getWritableDatabase().insertWithOnConflict("typed_items", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        setCartQty(id, qty);
    }

    /** A photo for this bill only, as an address in the ERP; null = the item's own one again. */
    public void setCartPhoto(String productErpId, String path) {
        ContentValues v = new ContentValues();
        v.put("photo", path);
        getWritableDatabase().update("cart", v, "product_id = ?", new String[]{productErpId});
    }

    /** qty 0 removes the item. */
    public void setCartQty(String productErpId, int qty) {
        SQLiteDatabase db = getWritableDatabase();
        if (qty <= 0) {
            db.delete("cart", "product_id = ?", new String[]{productErpId});
            dropUnusedTyped(db);
            return;
        }
        ContentValues v = new ContentValues();
        v.put("qty", qty);
        if (db.update("cart", v, "product_id = ?", new String[]{productErpId}) == 0) {
            v.put("product_id", productErpId);
            v.put("added_at", System.currentTimeMillis());
            db.insertOrThrow("cart", null, v);
        }
    }

    public void clearCart() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("cart", null, null);
        dropUnusedTyped(db);
    }

    // ------------------------------------------------------------------ customers

    public ArrayList<Customer> searchCustomers(String text, int limit) {
        String like = "%" + text.trim().replace("%", "").replace("_", "") + "%";
        return customers("WHERE name LIKE ?1 OR mobile LIKE ?1 ORDER BY name COLLATE NOCASE LIMIT " + limit, like);
    }

    public Customer getCustomerByMobile(String mobile) {
        ArrayList<Customer> found = customers("WHERE mobile = ?1", mobile);
        return found.isEmpty() ? null : found.get(0);
    }

    private ArrayList<Customer> customers(String tail, String... args) {
        ArrayList<Customer> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT erp_id, name, mobile, address FROM customers " + tail, args)) {
            while (c.moveToNext()) {
                Customer k = new Customer();
                k.erp_id = c.getString(0);
                k.name = c.getString(1);
                k.mobile = c.getString(2);
                k.address = c.getString(3);
                out.add(k);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ dairy savings

    /** Schemes of one branch, the newest first. text: scheme number, customer or mobile. */
    public ArrayList<Dairy.Scheme> searchSchemes(String text, String branchId, int limit) {
        String like = "%" + text.trim().replace("%", "").replace("_", "") + "%";
        return schemes("WHERE d.branch_id = ?1 AND (d.scheme_no LIKE ?2 OR c.name LIKE ?2 OR c.mobile LIKE ?2) ORDER BY d.start_at DESC, d.scheme_no DESC LIMIT " + limit,
                String.valueOf(branchId), like);
    }

    /** All schemes of a customer, at any branch: the savings can be used on a bill everywhere. The oldest first. */
    public ArrayList<Dairy.Scheme> getSchemesOf(String customerErpId) {
        return schemes("WHERE d.customer_id = ?1 ORDER BY d.start_at, d.scheme_no", customerErpId);
    }

    public Dairy.Scheme getScheme(String erpId) {
        ArrayList<Dairy.Scheme> found = schemes("WHERE d.erp_id = ?1", erpId);
        return found.isEmpty() ? null : found.get(0);
    }

    /** Paid and balance include what is still on this phone. */
    private ArrayList<Dairy.Scheme> schemes(String tail, String... args) {
        ArrayList<Dairy.Scheme> out = new ArrayList<>();
        String waiting = "COALESCE((SELECT SUM(o.%s) FROM outbox_dairy o WHERE o.scheme_id = d.erp_id), 0)";
        try (Cursor c = getReadableDatabase().rawQuery("SELECT d.erp_id, d.scheme_no, d.branch_id, d.customer_id, c.name, c.mobile, d.start_at, d.months, d.monthly_paise, "
                + "d.paid_paise, d.balance_paise, d.bonus, d.bonus_added, d.bonus_lost, " + String.format(waiting, "paid_paise") + ", " + String.format(waiting, "used_paise")
                + " FROM dairy d LEFT JOIN customers c ON c.erp_id = d.customer_id " + tail, args)) {
            while (c.moveToNext()) {
                Dairy.Scheme s = new Dairy.Scheme();
                s.id = c.getString(0);
                s.number = c.getString(1);
                s.branchId = c.getString(2);
                s.customerId = c.getString(3);
                s.customerName = text(c.getString(4));
                s.customerMobile = text(c.getString(5));
                s.startAt = c.getLong(6);
                s.months = c.getInt(7);
                s.monthlyPaise = c.getLong(8);
                s.waitingPaise = c.getLong(14);
                s.paidPaise = c.getLong(9) + s.waitingPaise;
                s.balancePaise = c.getLong(10) + s.waitingPaise - c.getLong(15);
                s.bonus = c.getInt(11) == 1;
                s.bonusAdded = c.getInt(12) == 1;
                s.bonusLost = c.getInt(13) == 1;
                out.add(s);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ the shop's UPI QR picture, saved by versions before 3.6

    public QR getQR() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT upi_id, path FROM qr LIMIT 1", null)) {
            if (!c.moveToNext()) return null;
            QR q = new QR();
            q.upi_id = c.getString(0);
            q.upi_qr = c.getString(1);
            return q;
        }
    }
}
