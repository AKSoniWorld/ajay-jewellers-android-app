package com.kriyaniti.Expense.erp;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** The ERP keeps money as whole paise and weight as whole milligrams. Everything typed or shown goes through here. */
public final class Money {

    private Money() {}

    /** "1,250.50" → 125050. Empty or invalid text → 0. */
    public static long rupeesToPaise(String text) {
        BigDecimal v = parse(text);
        return v == null ? 0 : v.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValue();
    }

    /** "4.250" (grams) → 4250 (mg). Empty or invalid text → 0. */
    public static long gramsToMg(String text) {
        BigDecimal v = parse(text);
        return v == null ? 0 : v.movePointRight(3).setScale(0, RoundingMode.HALF_UP).longValue();
    }

    /** "12.5" (%) → 1250 basis points. */
    public static long percentToBasisPoints(String text) {
        return rupeesToPaise(text);
    }

    public static BigDecimal parse(String text) {
        if (text == null) return null;
        String t = text.trim().replace(",", "").replace("₹", "").trim();
        if (t.isEmpty()) return null;
        try {
            return new BigDecimal(t);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 12345678 → "₹1,23,456.78"; whole rupees are shown without decimals. */
    public static String inr(long paise) {
        return (paise < 0 ? "-₹" : "₹") + plain(Math.abs(paise));
    }

    /** Same as {@link #inr} without the symbol (thermal printers cannot print ₹). */
    public static String plain(long paise) {
        long abs = Math.abs(paise);
        long rupees = abs / 100, rest = abs % 100;
        String out = group(rupees);
        if (rest != 0) out += String.format(Locale.US, ".%02d", rest);
        return paise < 0 ? "-" + out : out;
    }

    private static String group(long n) {
        String s = String.valueOf(n);
        if (s.length() <= 3) return s;
        String tail = s.substring(s.length() - 3), head = s.substring(0, s.length() - 3);
        StringBuilder b = new StringBuilder();
        int lead = head.length() % 2;
        if (lead > 0) b.append(head, 0, lead);
        for (int i = lead; i < head.length(); i += 2) {
            if (b.length() > 0) b.append(',');
            b.append(head, i, i + 2);
        }
        return b.append(',').append(tail).toString();
    }

    /** 125050 → "1250.50", 125000 → "1250": for putting an amount back into an input box. */
    public static String input(long paise) {
        return BigDecimal.valueOf(paise, 2).stripTrailingZeros().toPlainString();
    }

    /** 4250 → "4.250 g" */
    public static String grams(long mg) {
        return String.format(Locale.US, "%.3f g", mg / 1000.0);
    }
}
