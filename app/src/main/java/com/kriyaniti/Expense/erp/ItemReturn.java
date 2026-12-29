package com.kriyaniti.Expense.erp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Items of a finished bill that come back. The ERP works out what they are worth (from the bill, not from today's rate) and makes the credit
 * note; the phone only asks which pieces came back and how the value is given.
 */
public final class ItemReturn {

    /** One item of the bill, as far as it is still with the customer. */
    public static final class Item {
        public String productId, name, sku;
        public int sold, left;
        public final List<String> huidsLeft = new ArrayList<>();
        public int qty;                                                      // coming back now
        public final List<String> huids = new ArrayList<>();

        /** Nothing is asked when all that is left comes back, or when no piece has a HUID. */
        public boolean needsHuid() { return qty > 0 && qty < left && !huidsLeft.isEmpty(); }

        /** Pieces without a chosen HUID must be among those that were sold without one. */
        public boolean isComplete() { return !needsHuid() || (huids.size() <= qty && qty - huids.size() <= left - huidsLeft.size()); }
    }

    /** How the value is given back. All amounts are in paise. */
    public static final class Quote {
        public long value, money, billDue, customerDue, itemsAmount, gst, pointsValue;
        /** Their share of the bill's discount, without GST: itemsAmount - discount + gst = value, apart from the round-off. */
        public long discount;
        public int points;
        public long suggestedDue, suggestedAdvance, suggestedRefund;

        /** What must come off the due at least: a bill that is not paid yet is not paid back. */
        public long leastDue() { return Math.min(money, billDue); }

        /** Same rules as settlementProblem in the ERP; null when this can be saved. */
        public String problem(long due, long advance, long paidBack) {
            if (due > customerDue) return "The customer owes only " + Money.inr(customerDue);
            if (due < leastDue()) return Money.inr(billDue) + " of this bill is still unpaid, so at least " + Money.inr(leastDue()) + " comes off the due";
            long left = money - due - advance - paidBack;
            if (left > 0) return Money.inr(left) + " is not given back yet";
            if (left < 0) return "That is " + Money.inr(-left) + " too much";
            return null;
        }
    }

    private ItemReturn() {}

    /** The items that can still come back, from the answer of /return-quote. */
    public static List<Item> items(JSONObject answer) {
        List<Item> out = new ArrayList<>();
        JSONArray all = Json.arr(answer, "items");
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            if (o == null || o.optInt("qtyLeft") <= 0) continue;
            Item x = new Item();
            x.productId = Json.str(o, "productId");
            x.name = Json.str(o, "name", "Item");
            x.sku = Json.str(o, "sku", "");
            x.sold = o.optInt("qtySold");
            x.left = o.optInt("qtyLeft");
            JSONArray h = Json.arr(o, "huidsLeft");
            for (int k = 0; k < h.length(); k++) x.huidsLeft.add(h.optString(k));
            out.add(x);
        }
        if (out.size() == 1 && out.get(0).left == 1) out.get(0).qty = 1;      // nothing to choose
        return out;
    }

    /** What the ERP is asked, or null while nothing is chosen or a HUID is missing. */
    public static JSONArray lines(List<Item> items) {
        JSONArray lines = new JSONArray();
        for (Item i : items) {
            if (!i.isComplete()) return null;
            if (i.qty == 0) continue;
            JSONObject line = Json.obj("productId", i.productId, "qty", i.qty);
            if (i.needsHuid() && !i.huids.isEmpty()) Json.put(line, "huids", new JSONArray(i.huids));
            lines.put(line);
        }
        return lines.length() == 0 ? null : lines;
    }

    public static Quote quote(JSONObject answer) {
        JSONObject q = answer.optJSONObject("quote");
        if (q == null) return null;
        Quote r = new Quote();
        r.value = q.optLong("valuePaise");
        r.money = q.optLong("moneyPaise");
        r.billDue = q.optLong("billDuePaise");
        r.customerDue = q.optLong("customerDuePaise");
        r.gst = q.optLong("gstPaise");
        r.points = q.optInt("pointsBack");
        r.pointsValue = q.optLong("pointsValuePaise");
        JSONArray lines = Json.arr(q, "lines");
        for (int i = 0; i < lines.length(); i++) if (lines.optJSONObject(i) != null) r.itemsAmount += Math.round(lines.optJSONObject(i).optDouble("amountPaise", 0));
        r.discount = Math.max(0, r.itemsAmount - q.optLong("taxablePaise"));
        JSONObject s = q.optJSONObject("suggested");
        if (s != null) {
            r.suggestedDue = s.optLong("duePaise");
            r.suggestedAdvance = s.optLong("advancePaise");
            r.suggestedRefund = s.optLong("refundPaise");
        }
        return r;
    }

    public static JSONObject body(String reason, JSONArray lines, JSONArray refunds, long advance, long due) {
        JSONObject b = Json.obj("reason", reason, "lines", lines, "refunds", refunds, "requestId", UUID.randomUUID().toString());
        if (advance > 0) Json.put(b, "advancePaise", advance);
        if (due > 0) Json.put(b, "duePaise", due);
        return b;
    }

    // ---- recorded once ----

    private static String key(String invoiceId) { return "return:" + invoiceId; }

    /** The return of this bill that never got a clear answer: {body, text, madeAt}, or null. */
    public static JSONObject unsure(Store store, String invoiceId) {
        return store.unsurePayment(key(invoiceId));
    }

    /** text says in words what was sent, for the message when the answer is lost. Returns the credit note. Blocking. */
    public static JSONObject send(ErpApi api, Store store, String invoiceId, JSONObject body, String text, long madeAt) throws IOException, ErpException {
        return Once.post(api, store, key(invoiceId), "/pos/invoices/" + invoiceId + "/credit-note", body, Json.obj("body", body, "text", text, "madeAt", madeAt));
    }

    /** What the goods on a credit note were worth, also those made by older versions of the ERP. */
    public static long creditValue(JSONObject creditNote) {
        JSONObject s = creditNote.optJSONObject("settlement"), t = creditNote.optJSONObject("totals");
        if (s != null) return s.optLong("refundPaise") + s.optLong("advancePaise") + s.optLong("duePaise") + s.optLong("pointsValuePaise");
        return t == null ? 0 : Math.abs(t.optLong("finalPayable"));
    }
}
