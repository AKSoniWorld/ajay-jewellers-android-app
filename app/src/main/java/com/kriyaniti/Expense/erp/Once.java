package com.kriyaniti.Expense.erp;

import org.json.JSONObject;

import java.io.IOException;

/**
 * Sends something that must be recorded exactly once, such as a payment or a return.
 *
 * It carries one requestId, and the ERP records an id once. It stays on this phone until the ERP gives a clear answer, so a lost connection
 * or a closed app leads to the same thing being sent again, never to a second one.
 */
final class Once {

    private Once() {}

    /** kept: what the phone needs to send it again. Returns the ERP's answer, with savedEarlierAt when it already had this one. Blocking. */
    static JSONObject post(ErpApi api, Store store, String key, String path, JSONObject body, JSONObject kept) throws IOException, ErpException {
        boolean triedBefore = store.unsurePayment(key) != null;
        store.saveUnsurePayment(key, kept);
        try {
            JSONObject answer = api.post(path, body);
            store.saveUnsurePayment(key, null);
            return answer;
        } catch (ErpException e) {
            // "Signed out" and "not allowed" come before the ERP looks at the entry, so they say nothing about an earlier try
            boolean looked = e.status != 401 && e.status != 403;
            if (!e.isUncertain() && (looked || !triedBefore)) store.saveUnsurePayment(key, null);   // a clear "no": it is not recorded
            throw e;
        }
    }
}
