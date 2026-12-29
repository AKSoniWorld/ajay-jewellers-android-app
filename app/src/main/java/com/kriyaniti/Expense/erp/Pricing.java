package com.kriyaniti.Expense.erp;

import java.util.List;
import java.util.Map;

/**
 * The ERP's pricing rules (packages/shared/src/pricing.ts), line for line, so a bill made on this phone without internet
 * comes out exactly as the ERP will price it. If the rules change in the ERP they must change here too:
 * a different total sends the bill to "Sync review" in the ERP instead of finishing it.
 *
 * Money is paise, weight is mg. Rounding follows JavaScript's Math.round, which Java's Math.round(double) matches.
 */
public final class Pricing {

    public static final int GST_PCT = 3;

    private Pricing() {}

    public static class PricingException extends Exception {
        public PricingException(String m) { super(m); }
    }

    /** What pricing needs to know about a product. */
    public static class Product {
        public String metal;            // GOLD | SILVER | DIAMOND
        public Integer karat;           // gold only
        public long netMg;
        public String makingType;       // PER_GRAM | FLAT | PERCENT
        public long makingValue;        // paise per gram | paise | basis points
        public long stoneValuePaise;
    }

    public static class Line {
        public long metalValue, stoneValue, making;
        public long total() { return metalValue + stoneValue + making; }
    }

    /** Old gold or silver taken from the customer. */
    public static class Exchange {
        public String metal;            // GOLD | SILVER
        public long grossMg, lessMg;
        public double purityPct;
        // worked out by priceExchange:
        public long ratePerGramPaise, netMg, fineMg, valuePaise;
    }

    public static class Totals {
        public long jewellery, making, discountPaise, taxable, cgst, sgst, gst, grossTotal;
        public long goldExchange, silverExchange, subtotal, dairy, roundOff, finalPayable;
    }

    /** GOLD_22K, GOLD_18K, GOLD_24K, SILVER; null for diamond, which has no metal rate. */
    public static String saleRateKey(Product p) throws PricingException {
        if ("GOLD".equals(p.metal)) {
            if (p.karat == null || p.karat == 0) throw new PricingException("Karat is not set for this item");
            return "GOLD_" + p.karat + "K";
        }
        return "SILVER".equals(p.metal) ? "SILVER" : null;
    }

    public static Line priceLine(Product p, int qty, Map<String, Long> saleRates) throws PricingException {
        if (qty < 1) throw new PricingException("Quantity must be 1 or more");
        String key = saleRateKey(p);
        long metalUnit = 0;
        if (key != null) {
            Long rate = saleRates.get(key);
            if (rate == null || rate <= 0) throw new PricingException(key.replace('_', ' ') + " rate is not set in the ERP");
            metalUnit = Math.round((double) (p.netMg * rate) / 1000.0);
        }
        long makingUnit;
        if ("PER_GRAM".equals(p.makingType)) makingUnit = Math.round((p.netMg / 1000.0) * p.makingValue);
        else if ("FLAT".equals(p.makingType)) makingUnit = p.makingValue;
        else makingUnit = Math.round((double) (metalUnit * p.makingValue) / 10000.0);
        Line l = new Line();
        l.metalValue = metalUnit * qty;
        l.stoneValue = p.stoneValuePaise * qty;
        l.making = makingUnit * qty;
        return l;
    }

    /** Fine weight = net weight × purity %. Gold is valued at the 22K exchange rate, silver at the silver one. */
    public static void priceExchange(Exchange e, Map<String, Long> exchangeRates) throws PricingException {
        String key = "GOLD".equals(e.metal) ? "GOLD_22K" : "SILVER";
        Long rate = exchangeRates.get(key);
        if (rate == null || rate <= 0) throw new PricingException(key.replace('_', ' ') + " exchange rate is not set in the ERP");
        if (e.lessMg < 0 || e.lessMg >= e.grossMg) throw new PricingException("Less weight must be smaller than gross weight");
        e.ratePerGramPaise = rate;
        e.netMg = e.grossMg - e.lessMg;
        e.fineMg = Math.round((e.netMg * e.purityPct) / 100.0);
        e.valuePaise = Math.round((double) (e.fineMg * rate) / 1000.0);
    }

    /** The most a branch's sales staff may take off a bill (packages/shared: StaffDiscountLimit). null = no limit of that kind. */
    public static class StaffLimit {
        public Double maxPct;
        public Long maxPaise;
    }

    /** The bill at full price, with GST. Making charges cannot be changed on the phone, so this is simply the bill without its discount. */
    public static long fullPrice(Totals t, boolean gst) { return grossFor(t.jewellery + t.making, gst ? GST_PCT : 0); }

    /** What staff may take off a bill of this full price; null = no limit. With both kinds set the lower one counts. */
    public static Long staffDiscountAllowed(StaffLimit limit, long fullPrice) {
        if (limit == null) return null;
        Long cap = limit.maxPct == null ? null : (Long) (long) Math.floor((fullPrice * limit.maxPct) / 100.0);
        if (limit.maxPaise != null && (cap == null || limit.maxPaise < cap)) cap = limit.maxPaise;
        return cap;
    }

    /** Why staff may not make this bill, or null when it is fine. A few paise of rounding are let through, as in the ERP. */
    public static String staffDiscountProblem(StaffLimit limit, Totals t, boolean gst) {
        Long allowed = staffDiscountAllowed(limit, fullPrice(t, gst));
        if (allowed == null || fullPrice(t, gst) - t.grossTotal <= allowed + 5) return null;
        return "You can take off " + (allowed > 0 ? "up to " + Money.inr(allowed) + " on this bill." : "nothing on this bill.") + " Ask the owner for more.";
    }

    private static long gstFor(long base, int gstPct) { return Math.round((double) (base * gstPct) / 100.0); }
    private static long grossFor(long base, int gstPct) { return base + gstFor(base, gstPct); }

    /** The base amount in [min, max] whose price with GST is nearest to target (ties go to the higher price). */
    private static long closestBaseForGross(long min, long max, long target, int gstPct) {
        long lo = min, hi = max, best = min;
        while (lo <= hi) {
            long mid = (lo + hi) / 2;
            long amount = grossFor(mid, gstPct);
            if (closer(amount, grossFor(best, gstPct), target)) best = mid;
            if (amount < target) lo = mid + 1;
            else if (amount > target) hi = mid - 1;
            else return mid;
        }
        for (long candidate : new long[]{lo, hi}) {
            if (candidate < min || candidate > max) continue;
            if (closer(grossFor(candidate, gstPct), grossFor(best, gstPct), target)) best = candidate;
        }
        return best;
    }

    private static boolean closer(long amount, long bestAmount, long target) {
        long a = Math.abs(amount - target), b = Math.abs(bestAmount - target);
        return a < b || (a == b && amount > bestAmount);
    }

    public static Totals calculate(List<Line> lines, List<Exchange> exchanges, long discountPaise, boolean gst) throws PricingException {
        return calculate(lines, exchanges, discountPaise, gst, 0);
    }

    /** Jewellery + making − discount + GST − old gold − old silver − dairy savings, rounded to whole rupees. The discount comes off making first. */
    public static Totals calculate(List<Line> lines, List<Exchange> exchanges, long discountPaise, boolean gst, long dairyPaise) throws PricingException {
        int pct = gst ? GST_PCT : 0;
        long jewellery = 0, making = 0;
        for (Line l : lines) {
            jewellery += l.metalValue + l.stoneValue;
            making += l.making;
        }
        if (discountPaise < 0) throw new PricingException("Discount cannot be negative");
        long originalGross = grossFor(jewellery + making, pct);
        if (discountPaise > originalGross) throw new PricingException("Discount is more than the bill amount");

        long jewelleryAfter = jewellery, makingAfter = making;
        long makingCapacity = originalGross - grossFor(jewellery, pct);
        if (discountPaise <= makingCapacity) {
            makingAfter = closestBaseForGross(0, making, grossFor(making, pct) - discountPaise, pct);
        } else {
            makingAfter = 0;
            jewelleryAfter = closestBaseForGross(0, jewellery, grossFor(jewellery, pct) - (discountPaise - makingCapacity), pct);
        }

        Totals t = new Totals();
        t.jewellery = jewellery;
        t.making = making;
        t.discountPaise = discountPaise;
        t.taxable = jewelleryAfter + makingAfter;
        t.gst = gstFor(t.taxable, pct);
        t.cgst = t.gst / 2;
        t.sgst = t.gst - t.cgst;
        t.grossTotal = t.taxable + t.gst;
        for (Exchange e : exchanges) {
            if ("GOLD".equals(e.metal)) t.goldExchange += e.valuePaise;
            else t.silverExchange += e.valuePaise;
        }
        t.subtotal = t.grossTotal - t.goldExchange - t.silverExchange;
        if (dairyPaise < 0) throw new PricingException("Dairy savings cannot be negative");
        if (dairyPaise > Math.max(t.subtotal, 0)) throw new PricingException("The dairy savings used are more than the bill. At most " + Money.inr(Math.max(t.subtotal, 0)) + " can be used.");
        t.dairy = dairyPaise;
        long exact = t.subtotal - t.dairy;
        t.finalPayable = Math.round(exact / 100.0) * 100;
        t.roundOff = t.finalPayable - exact;
        if (t.finalPayable < 0) throw new PricingException("Old gold/silver is worth more than the bill. Add items or reduce it.");
        return t;
    }
}
