package com.kriyaniti.Expense.erp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.List;

/**
 * Sends waiting bills and dairy instalments, then refreshes the phone's copy of the ERP (see docs/SYNC_PROTOCOL.md in the ERP repo).
 * The copy is read-only: products, prices and customers are changed in the ERP, never merged back from a phone.
 */
public class SyncEngine {

    private static final int BATCH = 20, PAGE = 500, BIG_PAGE = 2000, MAX_PAGES = 400;

    private final ErpApi api;
    private final Store store;
    private final String deviceId;
    private volatile boolean stop;

    public SyncEngine(ErpApi api, Store store, String deviceId) {
        this.api = api;
        this.store = store;
        this.deviceId = deviceId;
    }

    /** Returns false when it was asked to stop before the end. What was downloaded is kept and the next run continues from there. */
    public boolean run(String branchId) throws IOException, ErpException {
        pushSales();
        if (!stop) askAboutHeld();
        return !stop && pull(branchId);
    }

    /** Ends the run after the request in hand, so a customer at the counter does not wait for a long download. */
    public void requestStop() {
        stop = true;
    }

    /** Oldest first, so invoice numbers follow the order the bills were made in. */
    public void pushSales() throws IOException, ErpException {
        String firstOfLast = null;
        while (!stop) {
            List<Store.Waiting> batch = store.waitingSales(BATCH);
            if (batch.isEmpty() || batch.get(0).clientUuid.equals(firstOfLast)) return;     // nothing moved since the last round: try again later
            firstOfLast = batch.get(0).clientUuid;
            JSONArray results = api.pushSales(deviceId, ops(batch));
            for (int i = 0; i < results.length(); i++) {
                JSONObject r = results.optJSONObject(i);
                String uuid = Json.str(r, "clientUuid"), status = Json.str(r, "status", "");
                if (uuid == null) continue;
                switch (status) {
                    case "APPLIED":
                        store.saleApplied(uuid, Json.str(r, "invoiceId"), Json.str(r, "invoiceNumber", Json.str(r, "receiptNo", "")));
                        break;
                    case "NEEDS_REVIEW":
                    case "FAILED":
                        store.saleProblem(uuid, status, Json.str(r, "error", "The ERP could not finish this"), Json.str(r, "invoiceId"));
                        break;
                    case "RESOLVED":                                                          // the owner settled it in the ERP's review screen
                        store.saleSettled(uuid);
                        break;
                    default:                                                                  // PROCESSING: ask again next time
                }
            }
        }
    }

    private static JSONArray ops(List<Store.Waiting> batch) {
        JSONArray ops = new JSONArray();
        for (Store.Waiting w : batch) ops.put(Json.obj("clientUuid", w.clientUuid, "type", w.type, "payload", w.payload));
        return ops;
    }

    /** The owner may have finished a held bill in the ERP. Sending the same bill again changes nothing there; the answer says how it stands. */
    private void askAboutHeld() throws IOException, ErpException {
        List<Store.Waiting> held = store.heldSales(BATCH);
        if (held.isEmpty()) return;
        JSONArray results = api.pushSales(deviceId, ops(held));
        for (int i = 0; i < results.length(); i++) {
            JSONObject r = results.optJSONObject(i);
            String status = Json.str(r, "status", ""), uuid = Json.str(r, "clientUuid");
            if (uuid == null) continue;
            if (status.equals("APPLIED")) store.saleApplied(uuid, Json.str(r, "invoiceId"), Json.str(r, "invoiceNumber", ""));
            else if (status.equals("RESOLVED")) store.saleSettled(uuid);
        }
    }

    public boolean pull(String branchId) throws IOException, ErpException {
        store.saveUser(api.get("/auth/me"));
        store.saveBranches(api.getArray("/branches"));
        JSONObject rates = api.get("/sync/pull/rates" + (branchId == null ? "" : "?branchId=" + branchId));
        store.saveServerTime(Sale.fromIso(Json.str(rates, "serverTime")));
        JSONObject current = Json.arr(rates, "items").optJSONObject(0);
        if (current != null) store.saveRates(branchId, current);
        return pullCollection("categories", null) && pullCollection("products", null)
                && (branchId == null || pullCollection("stock", branchId)) && pullCollection("customers", null) && pullCollection("dairy", null);
    }

    private boolean pullCollection(String name, String branchId) throws IOException, ErpException {
        String key = "since:" + name + (branchId == null ? "" : ":" + branchId);
        String since = store.since(key);
        int limit = PAGE;
        for (int page = 0; page < MAX_PAGES; page++) {
            if (stop) return false;
            JSONObject r = api.get("/sync/pull/" + name + "?limit=" + limit
                    + (since == null ? "" : "&since=" + ErpApi.q(since))
                    + (branchId == null ? "" : "&branchId=" + branchId));
            String next = Json.str(r, "nextSince");
            store.savePage(name, Json.arr(r, "items"), key, next);
            if (!r.optBoolean("hasMore")) return true;
            // Many rows saved at the same instant (an import): the ERP would send the same page for ever. Ask for bigger pages.
            if (next == null || next.equals(since)) {
                if (limit == BIG_PAGE) throw new ErpException(500, "Too many " + name + " changed at the same moment to download", null);
                limit = BIG_PAGE;
            }
            since = next;
        }
        return false;
    }
}
