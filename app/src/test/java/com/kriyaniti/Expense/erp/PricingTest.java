package com.kriyaniti.Expense.erp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * pricing-cases.txt holds 400 random bills priced by the ERP's own code (packages/shared/src/pricing.ts).
 * If this fails after the ERP's pricing changed, change Pricing.java too and make new cases.
 */
public class PricingTest {

    @Test
    public void sameTotalsAsTheErp() throws Exception {
        int n = 0;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(getClass().getResourceAsStream("/pricing-cases.txt"), "UTF-8"))) {
            for (String row; (row = r.readLine()) != null; n++) {
                String[] parts = row.split("\\|");
                assertEquals("bill " + (n + 1), parts[1], price(parts[0].split(",")));
            }
        }
        assertTrue(n >= 400);
    }

    private static String price(String[] f) throws Pricing.PricingException {
        int i = 0;
        boolean gst = f[i++].equals("1");
        Map<String, Long> sale = new HashMap<>(), exchange = new HashMap<>();
        for (String grade : new String[]{"GOLD_24K", "GOLD_22K", "GOLD_18K", "SILVER"}) sale.put(grade, Long.parseLong(f[i++]));
        for (String grade : new String[]{"GOLD_22K", "SILVER"}) exchange.put(grade, Long.parseLong(f[i++]));
        List<Pricing.Line> lines = new ArrayList<>();
        for (int n = Integer.parseInt(f[i++]); n > 0; n--) {
            Pricing.Product p = new Pricing.Product();
            p.metal = f[i++];
            p.karat = Integer.parseInt(f[i++]);
            p.netMg = Long.parseLong(f[i++]);
            p.makingType = f[i++];
            p.makingValue = Long.parseLong(f[i++]);
            p.stoneValuePaise = Long.parseLong(f[i++]);
            lines.add(Pricing.priceLine(p, Integer.parseInt(f[i++]), sale));
        }
        List<Pricing.Exchange> old = new ArrayList<>();
        for (int n = Integer.parseInt(f[i++]); n > 0; n--) {
            Pricing.Exchange e = new Pricing.Exchange();
            e.metal = f[i++];
            e.grossMg = Long.parseLong(f[i++]);
            e.lessMg = Long.parseLong(f[i++]);
            e.purityPct = Double.parseDouble(f[i++]);
            Pricing.priceExchange(e, exchange);
            old.add(e);
        }
        try {
            Pricing.Totals t = Pricing.calculate(lines, old, Long.parseLong(f[i]), gst);
            return t.jewellery + "," + t.making + "," + t.taxable + "," + t.cgst + "," + t.sgst + "," + t.gst + ","
                    + t.goldExchange + "," + t.silverExchange + "," + t.roundOff + "," + t.finalPayable;
        } catch (Pricing.PricingException refused) {
            return "ERR";
        }
    }

    @Test
    public void typedAmounts() {
        assertEquals(125050, Money.rupeesToPaise("1,250.50"));
        assertEquals(0, Money.rupeesToPaise(""));
        assertEquals(4123, Money.gramsToMg("4.123"));
        assertEquals("₹1,23,456.78", Money.inr(12345678));
        assertEquals("-₹1,000", Money.inr(-100000));
        assertEquals("1250.5", Money.input(125050));
    }
}
