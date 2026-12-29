package com.kriyaniti.Expense.erp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/** What billing and syncing keep on the phone. Implemented by DatabaseHelper; a plain list stands in for it in tests. */
public interface Store {

    class Waiting {
        public String clientUuid;
        public JSONObject payload;
    }

    // ---- bills on their way to the ERP ----

    /** Saves the bill as SENDING and empties the cart, in one step, so closing the app half-way can neither lose the bill nor bill it twice. */
    void beginSale(Sale sale);
    /** The ERP has the bill: keep its number and take the items out of this phone's stock copy. */
    void saleApplied(String clientUuid, String invoiceId, String invoiceNumber);
    /** No clear answer: send it again later. */
    void saleQueued(String clientUuid);
    /** The ERP refused it before anything was sold: forget the bill and put the items back in the cart. */
    void saleRejected(String clientUuid);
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
    void saveUser(JSONObject me);
    void saveBranches(JSONArray branches);
    /** What this branch uses: its own rate where it has one, else head office's. */
    void saveRates(String branchId, JSONObject rates);
    void saveServerTime(long serverMs);
}
