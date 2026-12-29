package com.kriyaniti.Expense.erp;

import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.net.URLEncoder;

/** The text inside a UPI QR. Same as upiLink in the ERP's packages/shared/src/money-in.ts. */
public final class Upi {

    public static final String ID = "[A-Za-z0-9._-]{2,100}@[A-Za-z][A-Za-z0-9.-]{1,60}";

    private Upi() {}

    /** amountPaise 0 = the customer types the amount. */
    public static String link(String id, String name, long amountPaise) {
        StringBuilder b = new StringBuilder("upi://pay?pa=").append(encode(id).replace("%40", "@"));
        if (name != null && !name.isEmpty()) b.append("&pn=").append(encode(name));
        if (amountPaise > 0) b.append("&am=").append(BigDecimal.valueOf(amountPaise, 2).toPlainString());
        return b.append("&cu=INR").toString();
    }

    private static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%21", "!").replace("%27", "'").replace("%28", "(").replace("%29", ")").replace("%7E", "~");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
