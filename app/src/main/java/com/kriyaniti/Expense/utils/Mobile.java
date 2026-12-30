package com.kriyaniti.Expense.utils;

/** The one rule for mobile numbers, everywhere in the app. The ERP has the same one (packages/shared/src/mobile.ts). */
public final class Mobile {

    private Mobile() {}

    /**
     * The number as the ERP keeps it: 10 digits. Spaces, dashes and brackets go, and so does +91, 91 or 0 in front, so a number can be pasted
     * from the contacts or from WhatsApp. Digits of a Hindi keyboard become ordinary ones. Anything else stays, so it is refused.
     */
    public static String clean(String typed) {
        if (typed == null) return "";
        StringBuilder out = new StringBuilder();
        for (char c : typed.toCharArray()) {
            if (c >= '\u0966' && c <= '\u096F') out.append((char) ('0' + c - '\u0966'));
            else if (!Character.isWhitespace(c) && !Character.isSpaceChar(c) && "().+-".indexOf(c) < 0 && !(c >= '\u200B' && c <= '\u206F')) out.append(c);
        }
        return out.toString().replaceFirst("^(?:0091|091|91|0)(?=\\d{10}$)", "");
    }

    public static boolean ok(String typed) { return problem(typed) == null; }

    /** What is wrong with it, in words for the person who types it, or null. */
    public static String problem(String typed) {
        String m = clean(typed);
        if (m.isEmpty()) return "Enter the mobile number";
        if (!m.matches("\\d+")) return "A mobile number has only digits";
        if (!m.matches("[6-9].*")) return "A mobile number starts with 6, 7, 8 or 9";
        if (m.length() != 10) return "A mobile number has 10 digits, this one has " + m.length();
        return null;
    }

    /** The same while somebody is still typing: only what more digits cannot put right. "" when there is nothing to say yet. */
    public static String early(String typed) {
        String m = clean(typed), p = problem(m);
        return p != null && (m.length() >= 10 || m.matches("[1-5].*")) ? p : "";
    }

    /** true when what was typed in a search is (the beginning of) a number and not a name. */
    public static boolean isNumber(String typed) { return clean(typed).matches("\\d+"); }
}
