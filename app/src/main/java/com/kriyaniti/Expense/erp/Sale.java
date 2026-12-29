package com.kriyaniti.Expense.erp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/** One bill being made on this phone, and the forms the ERP wants it in. */
public class Sale {

    public static class Item {
        public String productId, name, sku, detail;
        public int qty = 1;
        public final List<String> huids = new ArrayList<>();     // hallmark ids of the pieces sold
        public NewItem newItem;                 // set when the item is not in the ERP
        public String photo;                    // taken for this bill; without it the ERP uses the item's own photo
        public Pricing.Product product;
        public Pricing.Line priced;             // filled in by price()
    }

    /** Dairy savings the customer uses on this bill. */
    public static class DairyUse {
        public final String schemeId, schemeNo;
        public final long amountPaise;
        public final boolean cancelsBonus;      // agreed to, because the scheme is not complete

        public DairyUse(String schemeId, String schemeNo, long amountPaise, boolean cancelsBonus) {
            this.schemeId = schemeId;
            this.schemeNo = schemeNo;
            this.amountPaise = amountPaise;
            this.cancelsBonus = cancelsBonus;
        }
    }

    public String clientUuid, provisionalNo;
    public String branchId;
    public String customerId;                   // null for a customer this phone does not know yet
    public String customerName, customerMobile;
    public String customerPan;                  // optional, only for a new customer
    public final List<Item> items = new ArrayList<>();
    public final List<Pricing.Exchange> exchanges = new ArrayList<>();
    public final List<DairyUse> dairy = new ArrayList<>();
    public long discountPaise;
    public boolean gst;
    public boolean printPhotos = true;          // of the items, on the invoice
    public long cashPaise, upiPaise, cardPaise, bankPaise;
    public String bankRef = "";                 // cheque or transfer number, may be empty
    public boolean allowDue;
    public long madeAt;                         // ERP time in ms
    public Pricing.Totals totals;

    public Pricing.Totals price(Map<String, Long> saleRates, Map<String, Long> exchangeRates) throws Pricing.PricingException {
        List<Pricing.Line> lines = new ArrayList<>();
        for (Item i : items) {
            i.priced = Pricing.priceLine(i.product, i.qty, saleRates);
            lines.add(i.priced);
        }
        for (Pricing.Exchange e : exchanges) Pricing.priceExchange(e, exchangeRates);
        totals = Pricing.calculate(lines, exchanges, discountPaise, gst, dairyPaise());
        return totals;
    }

    public long dairyPaise() {
        long sum = 0;
        for (DairyUse d : dairy) sum += d.amountPaise;
        return sum;
    }

    public long paidPaise() { return cashPaise + upiPaise + cardPaise + bankPaise; }
    public long duePaise() { return totals.finalPayable - paidPaise(); }

    // ---- what the ERP expects; it refuses unknown fields, so nothing extra may be added here ----

    private JSONObject common() {
        JSONObject b = new JSONObject();
        Json.put(b, "branchId", branchId);
        JSONArray lines = new JSONArray();
        for (Item i : items) {
            JSONObject line = Json.obj("productId", i.productId, "qty", i.qty);
            if (!i.huids.isEmpty()) Json.put(line, "huids", new JSONArray(i.huids));
            if (i.photo != null) Json.put(line, "photo", i.photo);
            if (i.newItem != null) {
                Json.put(line, "newItem", i.newItem.forErp());
                Json.put(line, "makingType", i.newItem.makingType);
                Json.put(line, "makingValue", i.newItem.makingValue);
            }
            lines.put(line);
        }
        Json.put(b, "lines", lines);
        if (!exchanges.isEmpty()) {
            JSONArray ex = new JSONArray();
            for (Pricing.Exchange e : exchanges)
                ex.put(Json.obj("metal", e.metal, "grossMg", e.grossMg, "lessMg", e.lessMg, "purityPct", e.purityPct));
            Json.put(b, "exchanges", ex);
        }
        if (!dairy.isEmpty()) {
            JSONArray used = new JSONArray();
            for (DairyUse d : dairy) {
                JSONObject one = Json.obj("schemeId", d.schemeId, "amountPaise", d.amountPaise);
                if (d.cancelsBonus) Json.put(one, "confirmForfeitBonus", true);
                used.put(one);
            }
            Json.put(b, "dairy", used);
        }
        if (discountPaise > 0) Json.put(b, "discountPaise", discountPaise);
        Json.put(b, "taxMode", gst ? "GST" : "NON_GST");
        if (!printPhotos) Json.put(b, "printPhotos", false);
        return b;
    }

    private JSONArray payments() { return payments(cashPaise, upiPaise, cardPaise, bankPaise, bankRef); }

    /** Money received or paid back, as the ERP wants it. BANK is a transfer or a cheque. */
    public static JSONArray payments(long cash, long upi, long card, long bank, String bankRef) {
        JSONArray p = new JSONArray();
        if (cash > 0) p.put(Json.obj("mode", "CASH", "amountPaise", cash));
        if (upi > 0) p.put(Json.obj("mode", "UPI", "amountPaise", upi));
        if (card > 0) p.put(Json.obj("mode", "CARD", "amountPaise", card));
        if (bank > 0) {
            JSONObject b = Json.obj("mode", "BANK", "amountPaise", bank);
            if (!bankRef.isEmpty()) Json.put(b, "ref", bankRef);
            p.put(b);
        }
        return p;
    }

    public JSONObject draftBody(String savedCustomerId) {
        JSONObject b = common();
        Json.put(b, "customerId", savedCustomerId);
        Json.put(b, "clientUuid", clientUuid);
        return b;
    }

    public JSONObject finalizeBody() {
        JSONObject b = Json.obj("payments", payments());
        if (allowDue && duePaise() > 0) Json.put(b, "allowDue", true);
        return b;
    }

    /** The same bill as an operation for /sync/push. Kept on the phone until the ERP confirms it. */
    public JSONObject syncPayload() {
        JSONObject b = common();
        if (customerId != null) Json.put(b, "customerId", customerId);
        else {
            JSONObject c = Json.obj("name", customerName, "mobile", customerMobile);
            if (customerPan != null) Json.put(c, "pan", customerPan);
            Json.put(b, "customer", c);
        }
        Json.put(b, "payments", payments());
        if (allowDue && duePaise() > 0) Json.put(b, "allowDue", true);
        Json.put(b, "clientTotals", Json.obj("finalPayable", totals.finalPayable));
        Json.put(b, "offlineAt", iso(madeAt));
        Json.put(b, "provisionalNo", provisionalNo);
        return b;
    }

    public static String iso(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms));
    }

    /** ISO time from the ERP → ms, or 0 when it is missing or unreadable. */
    public static long fromIso(String s) {
        if (s == null || s.length() < 19) return 0;
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        try {
            return f.parse(s.substring(0, 19)).getTime();
        } catch (java.text.ParseException e) {
            return 0;
        }
    }
}
