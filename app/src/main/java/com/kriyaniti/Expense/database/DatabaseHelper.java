package com.kriyaniti.Expense.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.kriyaniti.Expense.erp.Json;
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
import java.util.List;

/**
 * This phone's copy of the ERP (products, stock, customers) plus what exists only here: the cart, the shop's UPI QR and
 * bills waiting to be sent. The ERP is always right; the copy is refreshed by {@link com.kriyaniti.Expense.erp.SyncEngine}.
 *
 * The file is new on purpose. Versions up to 2.7 kept everything in "brand_outlet.db"; that file is left untouched on the phone.
 */
public class DatabaseHelper extends SQLiteOpenHelper implements Store {

    private static final String DATABASE_NAME = "ajay_erp.db";
    private static final int VERSION = 5;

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

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE kv (k TEXT PRIMARY KEY, v TEXT)");
        db.execSQL("CREATE TABLE categories (erp_id TEXT PRIMARY KEY, parent_id TEXT, name TEXT, sort INTEGER, active INTEGER)");
        db.execSQL("CREATE TABLE products (id INTEGER PRIMARY KEY AUTOINCREMENT, erp_id TEXT UNIQUE, sku TEXT, name TEXT, short_name TEXT, "
                + "description TEXT, category_id TEXT, subcategory_id TEXT, metal TEXT, karat INTEGER, purity_pct REAL, gross_mg INTEGER, "
                + "net_mg INTEGER, making_type TEXT, making_value INTEGER, stone_paise INTEGER, images TEXT, active INTEGER, created_at TEXT, huid_required INTEGER DEFAULT 0, hsn TEXT, vendor_id TEXT)");
        db.execSQL("CREATE INDEX products_sku ON products (sku)");
        db.execSQL("CREATE TABLE stock (product_id TEXT, branch_id TEXT, qty INTEGER, PRIMARY KEY (product_id, branch_id))");
        db.execSQL("CREATE TABLE customers (erp_id TEXT PRIMARY KEY, name TEXT, mobile TEXT, address TEXT)");
        db.execSQL("CREATE INDEX customers_mobile ON customers (mobile)");
        db.execSQL("CREATE TABLE cart (product_id TEXT PRIMARY KEY, qty INTEGER, added_at INTEGER, photo TEXT)");
        db.execSQL(CREATE_TYPED);
        db.execSQL("CREATE TABLE outbox (client_uuid TEXT PRIMARY KEY, user_id TEXT, branch_id TEXT, payload TEXT, provisional_no TEXT, "
                + "customer_name TEXT, customer_mobile TEXT, amount_paise INTEGER, item_count INTEGER, status TEXT, error TEXT, "
                + "invoice_id TEXT, invoice_number TEXT, made_at INTEGER)");
        db.execSQL("CREATE TABLE outbox_lines (client_uuid TEXT, product_id TEXT, qty INTEGER, photo TEXT)");
        db.execSQL("CREATE TABLE qr (upi_id TEXT, path TEXT)");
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
    }

    // ------------------------------------------------------------------ bills on their way to the ERP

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
            db.delete("cart", null, null);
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
            db.delete("outbox_lines", "client_uuid = ?", new String[]{clientUuid});
            db.delete("outbox", "client_uuid = ?", new String[]{clientUuid});
            dropUnusedTyped(db);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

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
            db.delete("outbox_lines", "client_uuid = ?", new String[]{clientUuid});
            db.delete("outbox", "client_uuid = ?", new String[]{clientUuid});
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
                "SELECT client_uuid, payload FROM outbox WHERE status = ? AND user_id = ? ORDER BY made_at, rowid LIMIT " + limit,
                new String[]{status, String.valueOf(session.userId())})) {
            while (c.moveToNext()) {
                Waiting w = new Waiting();
                w.clientUuid = c.getString(0);
                try {
                    w.payload = new JSONObject(c.getString(1));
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

    public ArrayList<WaitingBill> getWaitingBills() {
        ArrayList<WaitingBill> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT client_uuid, provisional_no, customer_name, customer_mobile, amount_paise, "
                + "item_count, status, error, made_at FROM outbox ORDER BY made_at DESC, rowid DESC", null)) {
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
        SQLiteDatabase db = getWritableDatabase();
        db.delete("outbox_lines", "client_uuid = ?", new String[]{clientUuid});
        db.delete("outbox", "client_uuid = ?", new String[]{clientUuid});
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
            for (String t : new String[]{"categories", "products", "stock", "customers"}) db.delete(t, null, null);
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
                    + "AND o.branch_id = ?1 AND o.status IN ('SENDING','PENDING','FAILED')), 0) AS free_qty, COALESCE(cart.qty, 0), p.huid_required, p.hsn, cart.photo, p.vendor_id "
                    + "FROM products p LEFT JOIN categories c ON c.erp_id = p.category_id LEFT JOIN categories s ON s.erp_id = p.subcategory_id "
                    + "LEFT JOIN cart ON cart.product_id = p.erp_id ";

    private ArrayList<Item> items(String tail, String... args) {
        String[] all = new String[args.length + 1];
        all[0] = String.valueOf(session.branchId());
        System.arraycopy(args, 0, all, 1, args.length);
        ArrayList<Item> out = new ArrayList<>();
        String base = session.baseUrl();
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

    public ArrayList<Item> getItemsInCategory(String categoryErpId, String metal) {
        return items("WHERE p.category_id = ?2 AND p.metal = ?3 AND p.active = 1 ORDER BY p.created_at DESC", categoryErpId, metal);
    }

    public ArrayList<Item> getItemsInSubCategory(String subCategoryErpId, String metal) {
        return items("WHERE p.subcategory_id = ?2 AND p.metal = ?3 AND p.active = 1 ORDER BY p.created_at DESC", subCategoryErpId, metal);
    }

    /** The items of a category that are in none of its sub-categories. */
    public ArrayList<Item> getItemsWithoutSubCategory(String categoryErpId, String metal) {
        return items("WHERE p.category_id = ?2 AND p.metal = ?3 AND p.active = 1 AND (s.erp_id IS NULL OR s.active = 0) ORDER BY p.created_at DESC", categoryErpId, metal);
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

    /** Categories that hold items of this metal, with the newest item's photo. */
    public ArrayList<Category> getCategoriesWithItems(String metal) {
        return categoriesOf("c.parent_id IS NULL", "category_id", metal);
    }

    public ArrayList<Category> getSubCategoriesWithItems(String categoryErpId, String metal) {
        return categoriesOf("c.parent_id = ?2", "subcategory_id", metal, categoryErpId);
    }

    private ArrayList<Category> categoriesOf(String where, String column, String... args) {
        ArrayList<Category> out = new ArrayList<>();
        String of = "FROM products p WHERE p." + column + " = c.erp_id AND p.metal = ?1 AND p.active = 1";
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM (SELECT c.erp_id, c.parent_id, c.name, (SELECT COUNT(*) " + of + ") AS n, "
                + "(SELECT p.images " + of + " AND p.images <> '' ORDER BY p.created_at DESC LIMIT 1), c.sort FROM categories c WHERE c.active = 1 AND "
                + where + ") WHERE n > 0 ORDER BY sort, name", args)) {
            while (c.moveToNext()) {
                Category g = new Category();
                g.erp_id = c.getString(0);
                g.parent_erp_id = c.getString(1);
                g.name = c.getString(2);
                g.item_count = c.getInt(3);
                String images = c.getString(4);
                if (images != null && !images.isEmpty()) {
                    String path = images.split("\n")[0];
                    g.img_url = path.startsWith("/") ? session.baseUrl() + path : path;
                }
                out.add(g);
            }
        }
        return out;
    }

    /** All of them, also empty ones. parentErpId = null → main categories. */
    public ArrayList<Category> getCategories(String parentErpId) {
        ArrayList<Category> out = new ArrayList<>();
        String sql = "SELECT c.erp_id, c.parent_id, c.name, (SELECT COUNT(*) FROM products p WHERE p.active = 1 AND (p.category_id = c.erp_id OR p.subcategory_id = c.erp_id)) "
                + "FROM categories c WHERE c.active = 1 AND c.parent_id " + (parentErpId == null ? "IS NULL" : "= ?") + " ORDER BY c.sort, c.name";
        try (Cursor c = getReadableDatabase().rawQuery(sql, parentErpId == null ? null : new String[]{parentErpId})) {
            while (c.moveToNext()) {
                Category g = new Category();
                g.erp_id = c.getString(0);
                g.parent_erp_id = c.getString(1);
                g.name = c.getString(2);
                g.item_count = c.getInt(3);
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
