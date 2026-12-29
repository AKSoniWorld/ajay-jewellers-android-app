package com.kriyaniti.Expense.erp;

import java.util.Locale;

/** PAN and GSTIN of a customer. Both are optional. The same rules as in the ERP (packages/shared/src/money-in.ts). */
public final class TaxId {

    public static final String PAN = "[A-Z]{5}\\d{4}[A-Z]";
    private static final String GSTIN = "\\d{2}[A-Z]{5}\\d{4}[A-Z][A-Z\\d]Z[A-Z\\d]", CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private TaxId() {}

    /** Capitals without spaces. */
    public static String clean(String typed) {
        return typed.replaceAll("\\s", "").toUpperCase(Locale.US);
    }

    /** What is wrong, or null. An empty one is fine. */
    public static String panProblem(String pan) {
        return pan.isEmpty() || pan.matches(PAN) ? null : "PAN is 5 letters, 4 digits and 1 letter, like ABCDE1234F";
    }

    public static String gstinProblem(String gstin, String pan) {
        if (gstin.isEmpty()) return null;
        if (!gstin.matches(GSTIN)) return "A GSTIN has 15 characters, like 20ABCDE1234F1Z5";
        if (checkChar(gstin) != gstin.charAt(14)) return "This GSTIN has a typing mistake: its last character does not fit the others";
        if (!pan.isEmpty() && !gstin.substring(2, 12).equals(pan)) return "This GSTIN belongs to another PAN than the one entered";
        return null;
    }

    /** The last character of a GSTIN is worked out from the first 14. */
    static char checkChar(String gstin) {
        int sum = 0;
        for (int i = 0; i < 14; i++) {
            int p = CHARS.indexOf(gstin.charAt(i)) * (i % 2 == 1 ? 2 : 1);
            sum += p / 36 + p % 36;
        }
        return CHARS.charAt((36 - sum % 36) % 36);
    }
}
