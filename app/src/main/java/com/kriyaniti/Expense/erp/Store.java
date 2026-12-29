package com.kriyaniti.Expense.erp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/** What billing and syncing keep on the phone. Implemented by DatabaseHelper; a plain list stands in for it in tests. */
public interface Store {

    /** A bill (SALE) or an instalment of dairy savings (DAIRY_PAYMENT), as an operation for /sync/push. */
    class Waiting {
        public String clientUuid, type = "SALE";
        public JSONObject payload;
    }

    // ---- bills and dairy instalments on their way to the ERP ----

    /** Saves the bill as SENDING and empties the cart, in one step, so closing the app half-way can neither lose the bill nor bill it twice. */
    void beginSale(Sale sale);
    /** The same for a dairy instalment. From here on it is settled like a bill, with the methods below. */
    void beginInstalment(Instalment instalment);
    /** The ERP has it: take the items out of this phone's stock copy, and count instalments and used savings in its copy of the scheme. */
    void saleApplied(String clientUuid, String invoiceId, String invoiceNumber);
    /** No clear answer: send it again later. */
    void saleQueued(String clientUuid);
    /** The ERP refused it before anything was sold: forget the bill and put the items back in the cart. */
    void saleRejected(String clientUuid);
    /** The owner settled it by hand in the ERP: nothing was sold or paid with it, so only forget it here. */
    void saleSettled(String clientUuid);
    /** Sent later, but the ERP could not finish it. status is NEEDS_REVIEW or FAILED. */
    void saleProblem(String clientUuid, String status, String error, String invoiceId);
    List<Waiting> waitingSales(int limit);
    /** Bills the ERP holds for the owner to decide. */
    List<Waiting> heldSales(int limit);

    /** Something that was sent but not confirmed, see Once. The key is the customer's id for a due payment. null = settled. */
    void saveUnsurePayment(String key, JSONObject entry);
    JSONObject unsurePayment(String key);

    // ---- the phone's copy of the ERP's data ----

    String since(String key);
    void savePage(String collection, JSONArray items, String sinceKey, String nextSince);
    /** A dairy scheme as the ERP has it now. */
    void saveScheme(JSONObject scheme);
    void saveUser(JSONObject me);
    void saveBranches(JSONArray branches);
    /** What this branch uses: its own rate where it has one, else head office's. */
    void saveRates(String branchId, JSONObject rates);
    void saveServerTime(long serverMs);
}
