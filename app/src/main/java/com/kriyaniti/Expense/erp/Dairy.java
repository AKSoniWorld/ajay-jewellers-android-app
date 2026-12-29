package com.kriyaniti.Expense.erp;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;

/**
 * Dairy savings as the ERP counts them (apps/api/src/engines/dairy.engine.ts), so a scheme reads the same on the phone, also without internet.
 * The ERP decides: what is worked out here is only shown, and checked before something is sent.
 */
public final class Dairy {

    /** How long a scheme can run, and how many schemes one bill can use. */
    public static final int[] MONTHS = {6, 11, 12};
    public static final int MAX_ON_BILL = 3;
    public static final long LEAST_MONTHLY = 100_00;

    private Dairy() {}

    public static class Scheme {
        public String id, number, branchId, customerId;
        public String customerName = "", customerMobile = "";
        public long startAt;
        public int months;
        /** Both include what this phone has not sent yet, see waitingPaise. */
        public long paidPaise, balancePaise;
        public long monthlyPaise;
        public boolean bonus;                       // an extra instalment (or more) is added when everything is paid
        public boolean bonusAdded, bonusLost;
        /** Instalments taken on this phone that the ERP does not have yet. */
        public long waitingPaise;

        public int paidMonths() { return monthlyPaise <= 0 ? 0 : (int) (paidPaise / monthlyPaise); }

        public int monthsLeft() { return Math.max(0, months - paidMonths()); }

        public boolean isComplete() { return paidMonths() >= months; }

        public long endsAt() { return addMonths(startAt, months); }

        /** Instalments that should have been paid by now and are not ("Missed" in the ERP). The month of the start counts. */
        public int due(long now) {
            Calendar a = india(startAt), b = india(now);
            int passed = (b.get(Calendar.YEAR) - a.get(Calendar.YEAR)) * 12 + b.get(Calendar.MONTH) - a.get(Calendar.MONTH) + 1;
            return Math.max(0, Math.min(Math.max(passed, 0), months) - paidMonths());
        }

        /** ACTIVE | COMPLETED | MATURED_SHORTFALL (past the end, not fully paid) | REDEEMED (fully used). */
        public String status(long now) {
            String s = isComplete() ? "COMPLETED" : now >= endsAt() ? "MATURED_SHORTFALL" : "ACTIVE";
            return !"ACTIVE".equals(s) && balancePaise == 0 && paidPaise > 0 ? "REDEEMED" : s;
        }

        /** Using the savings before everything is paid cancels the bonus. */
        public boolean losesBonusIfUsed() { return bonus && !bonusAdded && !bonusLost && !isComplete(); }
    }

    /** From the ERP: a row of the download, or the scheme that comes back with an instalment. */
    public static Scheme fromErp(JSONObject o) {
        Scheme s = new Scheme();
        s.id = Json.str(o, "_id");
        s.number = Json.str(o, "schemeNo", "");
        s.branchId = Json.str(o, "branchId");
        s.customerId = Json.str(o, "customerId");
        s.startAt = Sale.fromIso(Json.str(o, "startDate"));
        s.months = o.optInt("durationMonths");
        s.monthlyPaise = o.optLong("monthlyPaise");
        s.paidPaise = o.optLong("paidPaise");
        s.balancePaise = o.optLong("balancePaise");
        s.bonus = "BONUS".equals(Json.str(o, "schemeType"));
        s.bonusAdded = Json.str(o, "bonusCreditedAt") != null;
        s.bonusLost = Json.str(o, "bonusForfeitedAt") != null;
        return s;
    }

    private static Calendar india(long at) {
        Calendar c = new GregorianCalendar(TimeZone.getTimeZone("Asia/Kolkata"));
        c.setTimeInMillis(at);
        return c;
    }

    /** 31 January + 1 month = the last day of February. */
    static long addMonths(long at, int n) {
        Calendar c = india(at);
        c.add(Calendar.MONTH, n);
        return c.getTimeInMillis();
    }
}
