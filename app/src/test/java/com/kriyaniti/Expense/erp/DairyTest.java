package com.kriyaniti.Expense.erp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;

/** The same answers as apps/api/src/engines/dairy.engine.ts and packages/shared/src/pricing.ts in the ERP. */
public class DairyTest {

    private static final long NOW = Sale.fromIso("2026-12-29T09:30:00");

    /** Started on 5 October, ₹1,000 a month for 11 months, with a bonus: three instalments are due by the end of December. */
    private static Dairy.Scheme scheme(int paid) {
        Dairy.Scheme s = new Dairy.Scheme();
        s.startAt = Sale.fromIso("2026-10-04T18:30:00");
        s.months = 11;
        s.monthlyPaise = 100000;
        s.paidPaise = s.balancePaise = paid * 100000L;
        s.bonus = true;
        return s;
    }

    @Test
    public void theMonthOfTheStartCounts() {
        assertEquals(3, scheme(0).due(NOW));
        assertEquals(1, scheme(2).due(NOW));
        assertEquals(0, scheme(5).due(NOW));
        assertEquals(11, scheme(0).due(Sale.fromIso("2030-01-01T00:00:00")));
    }

    @Test
    public void statusFollowsPaymentsAndTime() {
        assertEquals("ACTIVE", scheme(2).status(NOW));
        assertEquals("COMPLETED", scheme(11).status(NOW));
        assertEquals("MATURED_SHORTFALL", scheme(10).status(Sale.fromIso("2027-09-04T18:30:00")));
        assertEquals("ACTIVE", scheme(10).status(Sale.fromIso("2027-09-04T18:29:59")));
        Dairy.Scheme used = scheme(11);
        used.balancePaise = 0;
        assertEquals("REDEEMED", used.status(NOW));
    }

    @Test
    public void usingItEarlyCancelsTheBonus() {
        assertTrue(scheme(10).losesBonusIfUsed());
        assertFalse(scheme(11).losesBonusIfUsed());
        Dairy.Scheme normal = scheme(3);
        normal.bonus = false;
        assertFalse(normal.losesBonusIfUsed());
    }

    @Test
    public void aMonthAfterTheEndOfJanuaryIsTheEndOfFebruary() {
        assertEquals(Sale.fromIso("2027-02-28T04:30:00"), Dairy.addMonths(Sale.fromIso("2027-01-31T04:30:00"), 1));
    }

    @Test
    public void savingsComeOffAfterGst() throws Pricing.PricingException {
        Pricing.Line line = new Pricing.Line();
        line.metalValue = 1000000;
        line.making = 55555;
        Pricing.Totals t = Pricing.calculate(Collections.singletonList(line), new ArrayList<Pricing.Exchange>(), 0, true, 300000);
        assertEquals(1087222, t.subtotal);
        assertEquals(787200, t.finalPayable);
        assertEquals(-22, t.roundOff);
    }

    @Test(expected = Pricing.PricingException.class)
    public void notMoreThanTheBill() throws Pricing.PricingException {
        Pricing.Line line = new Pricing.Line();
        line.metalValue = 100000;
        Pricing.calculate(Collections.singletonList(line), new ArrayList<Pricing.Exchange>(), 0, false, 100001);
    }
}
