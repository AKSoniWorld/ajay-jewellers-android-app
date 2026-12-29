package com.kriyaniti.Expense.erp;

import org.json.JSONObject;

import java.io.IOException;
import java.util.UUID;

/** A new dairy scheme, made in the ERP exactly once (see {@link Once}). Its number comes from the ERP, so this needs a connection. */
public final class NewScheme {

    private static final String KEY = "new-scheme";

    public final String customerId, customerName, branchId;
    public final String startDay;                           // 2026-12-29
    public final long monthlyPaise;
    public final int months, bonusInstalments;              // 0 = no bonus
    private final String requestId;

    public NewScheme(String customerId, String customerName, String branchId, String startDay, long monthlyPaise, int months, int bonusInstalments) {
        this(customerId, customerName, branchId, startDay, monthlyPaise, months, bonusInstalments, UUID.randomUUID().toString());
    }

    private NewScheme(String customerId, String customerName, String branchId, String startDay, long monthlyPaise, int months, int bonusInstalments, String requestId) {
        this.customerId = customerId;
        this.customerName = customerName;
        this.branchId = branchId;
        this.startDay = startDay;
        this.monthlyPaise = monthlyPaise;
        this.months = months;
        this.bonusInstalments = bonusInstalments;
        this.requestId = requestId;
    }

    /** The last one that never got a clear answer, or null. It has to be settled first: a new one could be the same scheme again. */
    public static NewScheme unsure(Store store) {
        JSONObject o = store.unsurePayment(KEY);
        return o == null ? null : new NewScheme(Json.str(o, "customerId"), Json.str(o, "customerName", ""), Json.str(o, "branchId"), Json.str(o, "startDay"),
                o.optLong("monthlyPaise"), o.optInt("months"), o.optInt("bonus"), Json.str(o, "requestId"));
    }

    /** Returns the scheme. It has savedEarlierAt when the ERP already had it. Blocking. */
    public JSONObject send(ErpApi api, Store store) throws IOException, ErpException {
        JSONObject body = Json.obj("customerId", customerId, "branchId", branchId, "startDate", startDay + "T00:00:00+05:30", "monthlyPaise", monthlyPaise,
                "durationMonths", months, "type", bonusInstalments > 0 ? "BONUS" : "NORMAL", "requestId", requestId);
        if (bonusInstalments > 0) Json.put(body, "bonusInstallments", bonusInstalments);
        JSONObject scheme = Once.post(api, store, KEY, "/dairy/schemes", body, Json.obj("customerId", customerId, "customerName", customerName, "branchId", branchId,
                "startDay", startDay, "monthlyPaise", monthlyPaise, "months", months, "bonus", bonusInstalments, "requestId", requestId));
        store.saveScheme(scheme);
        return scheme;
    }
}
