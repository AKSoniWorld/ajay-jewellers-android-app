package com.kriyaniti.Expense.erp;

import org.json.JSONObject;

import java.io.IOException;
import java.util.UUID;

/** A customer's payment against their due, recorded in the ERP exactly once (see {@link Once}). */
public final class DuePayment {

    public final String customerId, branchId, requestId, mode;
    public final String ref;                    // cheque or transfer number, may be empty
    public final long amountPaise, madeAt;

    public DuePayment(String customerId, String branchId, long amountPaise, String mode, String ref, long madeAt) {
        this(customerId, branchId, UUID.randomUUID().toString(), amountPaise, mode, ref, madeAt);
    }

    private DuePayment(String customerId, String branchId, String requestId, long amountPaise, String mode, String ref, long madeAt) {
        this.customerId = customerId;
        this.branchId = branchId;
        this.requestId = requestId;
        this.amountPaise = amountPaise;
        this.mode = mode;
        this.ref = ref;
        this.madeAt = madeAt;
    }

    /** The same payment with a corrected amount or way of paying. If the first one did arrive, the ERP refuses this and says so. */
    public DuePayment changed(long newAmount, String newMode, String newRef) {
        return new DuePayment(customerId, branchId, requestId, newAmount, newMode, newRef, madeAt);
    }

    /** The payment of this customer that never got a clear answer, or null. */
    public static DuePayment unsure(Store store, String customerId) {
        JSONObject o = store.unsurePayment(customerId);
        return o == null ? null : new DuePayment(customerId, Json.str(o, "branchId"), Json.str(o, "requestId"), o.optLong("amountPaise"),
                Json.str(o, "mode", "CASH"), Json.str(o, "ref", ""), o.optLong("madeAt"));
    }

    /** Returns the ERP's receipt. It has savedEarlierAt when the ERP already had this payment. Blocking. */
    public JSONObject send(ErpApi api, Store store) throws IOException, ErpException {
        return Once.post(api, store, customerId, "/customers/" + customerId + "/dues/payments", body(), Json.put(body(), "madeAt", madeAt));
    }

    private JSONObject body() {
        JSONObject b = Json.obj("branchId", branchId, "amountPaise", amountPaise, "mode", mode, "requestId", requestId);
        if (!ref.isEmpty()) Json.put(b, "ref", ref);
        return b;
    }
}
