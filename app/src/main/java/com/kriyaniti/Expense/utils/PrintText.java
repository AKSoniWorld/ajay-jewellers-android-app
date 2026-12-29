package com.kriyaniti.Expense.utils;

import com.kriyaniti.Expense.erp.Instalment;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.Pricing;
import com.kriyaniti.Expense.erp.Sale;
import com.kriyaniti.Expense.model.Item;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** What the small Bluetooth printer prints: item tags (CPCL, 50 × 25 mm) and 32-letter-wide receipts. */
public final class PrintText {

    private static final int WIDTH = 32;

    private PrintText() {}

    // ------------------------------------------------------------------ tag

    /** The QR holds "AJ:<SKU>", the same as tags printed by the ERP, so either can be scanned in both. */
    public static String tag(Item i) {
        String grade = (i.metalName() + " " + i.purityName()).trim();
        return "! 0 200 200 260 1\r\n"
                + "PAGE-WIDTH 400\r\n"
                + "VTEXT 0 0 10 225 " + fit("AJAY JEWELLERS", 24) + "\r\n"
                + "VTEXT 0 0 40 225 " + fit(i.short_name == null || i.short_name.isEmpty() ? i.name : i.short_name, 24) + "\r\n"
                + "VTEXT 0 0 70 225 " + fit(grade, 24) + "\r\n"
                + "VTEXT 0 0 100 225 " + fit(i.sku, 24) + "\r\n"
                + "B QR 140 43 M 2 U 8\r\n"
                + "MA,AJ:" + ascii(i.sku) + "\r\n"
                + "ENDQR\r\n"
                + "VTEXT 0 0 330 225 " + fit("G " + Money.grams(i.gross_mg), 24) + "\r\n"
                + "VTEXT 0 0 360 225 " + fit("N " + Money.grams(i.net_mg), 24) + "\r\n"
                + "PRINT\r\n";
    }

    // ------------------------------------------------------------------ receipt

    /**
     * invoiceNumber = null → the bill has not reached the ERP yet, so the paper says it is provisional.
     * Old gold and silver show as an amount only, like every customer paper from the ERP.
     */
    public static String receipt(Sale s, String branchName, String branchAddress, String invoiceNumber) {
        Pricing.Totals t = s.totals;
        StringBuilder b = heading(branchName, branchAddress);
        if (invoiceNumber == null) {
            line(b, center("PROVISIONAL RECEIPT"));
            line(b, center("NOT A TAX INVOICE"));
            line(b, "No: " + s.provisionalNo);
        } else {
            line(b, center("PAYMENT RECEIPT"));
            line(b, "Bill: " + invoiceNumber);
        }
        line(b, time(s.madeAt));
        line(b, s.customerName);
        line(b, s.customerMobile);
        rule(b);
        for (Sale.Item i : s.items) {
            line(b, i.name + (i.qty > 1 ? " x" + i.qty : ""));
            line(b, pair("  " + i.detail, Money.plain(i.priced.total())));
            for (String h : i.huids) line(b, "  HUID " + h);
        }
        rule(b);
        line(b, pair("Jewellery", Money.plain(t.jewellery)));
        line(b, pair("Making", Money.plain(t.making)));
        if (t.discountPaise > 0) line(b, pair("Discount", "-" + Money.plain(t.discountPaise)));
        if (s.gst) line(b, pair("GST " + Pricing.GST_PCT + "%", Money.plain(t.gst)));
        if (t.goldExchange > 0) line(b, pair("Old gold", "-" + Money.plain(t.goldExchange)));
        if (t.silverExchange > 0) line(b, pair("Old silver", "-" + Money.plain(t.silverExchange)));
        if (t.dairy > 0) line(b, pair("Dairy savings", "-" + Money.plain(t.dairy)));
        line(b, pair("NET PAYABLE Rs", Money.plain(t.finalPayable)));
        rule(b);
        if (s.cashPaise > 0) line(b, pair("Cash", Money.plain(s.cashPaise)));
        if (s.upiPaise > 0) line(b, pair("UPI", Money.plain(s.upiPaise)));
        if (s.cardPaise > 0) line(b, pair("Card", Money.plain(s.cardPaise)));
        if (s.bankPaise > 0) line(b, pair("Bank / cheque", Money.plain(s.bankPaise)));
        if (s.bankPaise > 0 && !s.bankRef.isEmpty()) line(b, "  No. " + s.bankRef);
        if (s.duePaise() > 0) line(b, pair("Balance due", Money.plain(s.duePaise())));
        rule(b);
        if (invoiceNumber == null) {
            line(b, "Your official bill number comes");
            line(b, "when this is synced. Please keep");
            line(b, "this receipt.");
        } else line(b, center("Thank you"));
        b.append("\r\n\r\n\r\n");
        return b.toString();
    }

    /** For an instalment of dairy savings. receiptNo = null → it has not reached the ERP yet, so the paper says it is provisional. */
    public static String instalment(Instalment i, String payMode, String branchName, String branchAddress, String receiptNo) {
        StringBuilder b = heading(branchName, branchAddress);
        line(b, center("DAIRY (MONTHLY SAVINGS)"));
        line(b, center(receiptNo == null ? "PROVISIONAL SLIP" : "RECEIPT"));
        line(b, "No: " + (receiptNo == null ? i.provisionalNo : receiptNo));
        line(b, time(i.madeAt));
        line(b, i.customerName);
        line(b, i.customerMobile);
        rule(b);
        line(b, "Scheme " + i.schemeNo);
        line(b, pair("Instalments paid now", String.valueOf(i.count)));
        line(b, pair("Paid so far", i.paidMonths + " of " + i.months));
        line(b, pair("Total deposited", Money.plain(i.depositedPaise)));
        line(b, pair("Paid by", payMode));
        if (!i.ref.isEmpty()) line(b, "  No. " + i.ref);
        rule(b);
        line(b, pair("AMOUNT RECEIVED Rs", Money.plain(i.amountPaise)));
        rule(b);
        if (receiptNo == null) {
            line(b, "Your receipt number comes when");
            line(b, "this is synced. Please keep");
            line(b, "this slip.");
        } else line(b, center("Thank you"));
        b.append("\r\n\r\n\r\n");
        return b.toString();
    }

    private static StringBuilder heading(String branchName, String branchAddress) {
        StringBuilder b = new StringBuilder();
        line(b, center("AJAY JEWELLERS"));
        if (branchName != null && !branchName.isEmpty() && !branchName.equalsIgnoreCase("Ajay Jewellers")) line(b, center(branchName));
        for (String part : wrap(branchAddress)) line(b, center(part));
        rule(b);
        return b;
    }

    private static String time(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("dd-MM-yyyy hh:mm a", Locale.ENGLISH);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
        return f.format(new Date(ms));
    }

    /** To see whether the chosen printer works. */
    public static String test(String branchName) {
        StringBuilder b = new StringBuilder();
        line(b, center("AJAY JEWELLERS"));
        line(b, center(branchName));
        rule(b);
        line(b, center("Test print"));
        b.append("\r\n\r\n\r\n");
        return b.toString();
    }

    private static void line(StringBuilder b, String s) { b.append(cut(ascii(s), WIDTH)).append("\r\n"); }
    private static void rule(StringBuilder b) { b.append("--------------------------------\r\n"); }

    static String pair(String left, String right) {
        String r = ascii(right), l = cut(ascii(left), Math.max(0, WIDTH - r.length() - 1));
        StringBuilder b = new StringBuilder(l);
        while (b.length() < WIDTH - r.length()) b.append(' ');
        return b.append(r).toString();
    }

    private static String center(String s) {
        String t = cut(ascii(s), WIDTH);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < (WIDTH - t.length()) / 2; i++) b.append(' ');
        return b.append(t).toString();
    }

    private static java.util.List<String> wrap(String s) {
        java.util.List<String> out = new java.util.ArrayList<>();
        StringBuilder row = new StringBuilder();
        for (String word : ascii(s).trim().split("\\s+")) {
            if (word.isEmpty()) continue;
            if (row.length() > 0 && row.length() + 1 + word.length() > WIDTH) {
                out.add(row.toString());
                row.setLength(0);
            }
            if (row.length() > 0) row.append(' ');
            row.append(cut(word, WIDTH));
        }
        if (row.length() > 0) out.add(row.toString());
        return out;
    }

    private static String fit(String s, int max) { return cut(ascii(s), max); }
    private static String cut(String s, int max) { return s.length() <= max ? s : s.substring(0, max); }

    /** The printer has plain Latin letters only. */
    private static String ascii(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c >= 32 && c < 127) b.append(c);
            else if (c == '₹') b.append("Rs ");
            else if (c == '\n' || c == '\r' || c == '\t') b.append(' ');
        }
        return b.toString();
    }
}
