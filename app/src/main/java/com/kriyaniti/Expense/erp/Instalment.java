package com.kriyaniti.Expense.erp;

import org.json.JSONObject;

import java.io.IOException;

/**
 * An instalment of dairy savings taken on this phone. It works like a bill (see {@link Billing}): with a connection the ERP's receipt number
 * comes back at once, without one it waits on the phone and goes through /sync/push. Both ways carry the same id, so it is recorded once.
 */
public final class Instalment {

    public String clientUuid, provisionalNo;
    public String schemeId, schemeNo, branchId;             // the branch of the scheme: instalments are taken there
    public String customerName, customerMobile;
    public int count;
    public long amountPaise, madeAt;                        // ERP time in ms
    public String mode;                                     // CASH | UPI | CARD | BANK
    public String ref = "";                                 // cheque or transfer number, may be empty
    // for the slip, counted with this instalment:
    public int paidMonths, months;
    public long depositedPaise;

    public static class Result {
        public Billing.Outcome outcome;                     // DONE | QUEUED | REJECTED
        public String receiptNo, message;
        public boolean complete;                            // the last instalment is paid
        public long bonusPaise;                             // what the ERP added for it
    }

    private JSONObject common() {
        JSONObject b = Json.obj("amountPaise", amountPaise, "mode", mode);
        if (!ref.isEmpty()) Json.put(b, "ref", ref);
        return b;
    }

    // ---- what the ERP expects; it refuses unknown fields, so nothing extra may be added here ----

    JSONObject body() { return Json.put(common(), "requestId", clientUuid); }

    /** The same instalment as an operation for /sync/push. It counts for the time it was taken. */
    public JSONObject syncPayload() {
        JSONObject b = common();
        Json.put(b, "schemeId", schemeId);
        Json.put(b, "branchId", branchId);
        Json.put(b, "offlineAt", Sale.iso(madeAt));
        return Json.put(b, "provisionalNo", provisionalNo);
    }

    /** Blocking. */
    public static Result submit(ErpApi api, Store store, Instalment i) {
        store.beginInstalment(i);
        Result r = new Result();
        try {
            JSONObject a = api.post("/dairy/schemes/" + i.schemeId + "/payments", i.body());
            JSONObject scheme = a.optJSONObject("scheme");
            r.outcome = Billing.Outcome.DONE;
            r.receiptNo = Json.str(a, "receiptNo", "");
            store.saleApplied(i.clientUuid, null, r.receiptNo);
            if (scheme != null) {
                Dairy.Scheme s = Dairy.fromErp(scheme);
                store.saveScheme(scheme);
                r.complete = s.isComplete();
                if (r.complete && s.bonusAdded) r.bonusPaise = Math.max(1, scheme.optInt("bonusInstallments", 1)) * s.monthlyPaise;
            }
        } catch (IOException e) {
            store.saleQueued(i.clientUuid);
            r.outcome = Billing.Outcome.QUEUED;
            r.message = e.getMessage();
        } catch (ErpException e) {
            r.message = e.getMessage();
            if (e.isUncertain()) {
                store.saleQueued(i.clientUuid);
                r.outcome = Billing.Outcome.QUEUED;
            } else {
                store.saleRejected(i.clientUuid);
                r.outcome = Billing.Outcome.REJECTED;
            }
        }
        return r;
    }
}
