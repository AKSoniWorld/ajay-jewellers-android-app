package com.kriyaniti.Expense.erp;

import org.json.JSONObject;

import java.io.IOException;

/**
 * Turns a bill made on the phone into an ERP invoice, exactly once.
 *
 * With a connection: draft → finalize, like the ERP's own till (stock is checked, the official number comes back).
 * Without one, or when the answer is lost half-way: the bill stays on the phone and goes through /sync/push later.
 * Both ways carry the same clientUuid, so the ERP can never record the bill twice.
 */
public final class Billing {

    public enum Outcome { DONE, QUEUED, REJECTED, PRICE_CHANGED }

    public static class Result {
        public Outcome outcome;
        public String invoiceId, invoiceNumber, message;
        public boolean signedOut;
    }

    private Billing() {}

    public static Result submit(ErpApi api, Store store, Sale sale) {
        store.beginSale(sale);
        Result r = new Result();
        String draftId = null;
        try {
            String customerId = sale.customerId != null ? sale.customerId : api.ensureCustomer(sale.customerName, sale.customerMobile, sale.customerPan);
            JSONObject draft = api.createDraft(sale.draftBody(customerId));
            draftId = Json.str(draft, "_id");
            JSONObject totals = draft.optJSONObject("totals");
            if (draftId == null || totals == null) throw new ErpException(502, "The ERP sent an unexpected answer", null);
            long erpTotal = totals.optLong("finalPayable");
            if (erpTotal != sale.totals.finalPayable) {
                cancelQuietly(api, draftId, "Price changed");
                store.saleRejected(sale.clientUuid);
                r.outcome = Outcome.PRICE_CHANGED;
                r.message = "The rate or price has changed in the ERP. The new amount is " + Money.inr(erpTotal) + ".";
                return r;
            }
            JSONObject inv = api.finalizeInvoice(draftId, sale.finalizeBody());
            r.outcome = Outcome.DONE;
            r.invoiceId = Json.str(inv, "_id", draftId);
            r.invoiceNumber = Json.str(inv, "number", "");
            store.saleApplied(sale.clientUuid, r.invoiceId, r.invoiceNumber);
        } catch (IOException e) {
            store.saleQueued(sale.clientUuid);
            r.outcome = Outcome.QUEUED;
            r.message = e.getMessage();
        } catch (ErpException e) {
            if (e.isUncertain()) {
                store.saleQueued(sale.clientUuid);
                r.outcome = Outcome.QUEUED;
                r.message = e.getMessage();
                return r;
            }
            if (draftId != null) cancelQuietly(api, draftId, "Not finished on the phone");
            store.saleRejected(sale.clientUuid);
            r.outcome = "PRICE_CHANGED".equals(e.code) ? Outcome.PRICE_CHANGED : Outcome.REJECTED;
            r.message = e.getMessage();
            r.signedOut = e.isSignedOut();
        }
        return r;
    }

    private static void cancelQuietly(ErpApi api, String draftId, String reason) {
        try {
            api.cancelDraft(draftId, reason);
        } catch (IOException | ErpException ignored) {
            // a left-over draft sells nothing; staff can cancel it in the ERP
        }
    }
}
