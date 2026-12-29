package com.kriyaniti.Expense.erp;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Selling rates that were last set before today. Same rule as ratesNotSetToday in the ERP's packages/shared/src/money-in.ts. It only reminds: bills can still be made. */
public final class OldRates {

    public static final class Rate {
        public String grade;                    // GOLD_22K, SILVER, …
        public long paise, setAt;
        public boolean ownRate;                 // this branch's own rate, not head office's
        public String label() { return "SILVER".equals(grade) ? "Silver" : "Gold " + grade.replace("GOLD_", ""); }
    }

    private static final String[] GRADES = {"GOLD_24K", "GOLD_22K", "GOLD_18K", "SILVER"};

    private OldRates() {}

    /** rates: what /sync/pull/rates gave for the branch. grades: only these, such as the ones in the cart; null = all. */
    public static List<Rate> find(JSONObject rates, long now, Collection<String> grades) {
        List<Rate> out = new ArrayList<>();
        String today = day("yyyy-MM-dd", now);
        for (String grade : GRADES) {
            if (grades != null && !grades.contains(grade)) continue;
            JSONObject kinds = rates == null ? null : rates.optJSONObject(grade), sale = kinds == null ? null : kinds.optJSONObject("SALE");
            long at = Sale.fromIso(Json.str(sale, "at"));
            if (at == 0 || day("yyyy-MM-dd", at).compareTo(today) >= 0) continue;
            Rate r = new Rate();
            r.grade = grade;
            r.paise = sale.optLong("ratePerGramPaise");
            r.setAt = at;
            r.ownRate = "BRANCH".equals(Json.str(sale, "source"));
            out.add(r);
        }
        return out;
    }

    /** "Gold 22K, Silver: from 21 Dec" */
    public static String text(List<Rate> old) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < old.size(); i++) {
            String from = day("d MMM", old.get(i).setAt);
            b.append(old.get(i).label());
            boolean sameAsNext = i + 1 < old.size() && from.equals(day("d MMM", old.get(i + 1).setAt));
            b.append(sameAsNext ? ", " : ": from " + from + (i + 1 < old.size() ? "; " : ""));
        }
        return b.toString();
    }

    /** The rate a product is sold at, or null for diamonds, which have none. */
    public static String gradeOf(String metal, Integer karat) {
        return "GOLD".equals(metal) ? "GOLD_" + karat + "K" : "SILVER".equals(metal) ? "SILVER" : null;
    }

    static String day(String pattern, long ms) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.ENGLISH);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
        return f.format(new Date(ms));
    }
}
