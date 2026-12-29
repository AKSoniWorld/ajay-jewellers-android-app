package com.kriyaniti.Expense.erp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** The same answers as packages/shared/src/money-in.ts in the ERP. */
public class MoneyRulesTest {

    @Test
    public void upiLinkHoldsTheExactAmount() {
        assertEquals("upi://pay?pa=ajay.jewellers@okaxis&pn=Ajay%20Jewellers%20%26%20Sons&am=12345.50&cu=INR", Upi.link("ajay.jewellers@okaxis", "Ajay Jewellers & Sons", 1234550));
        assertEquals("upi://pay?pa=shop@upi&cu=INR", Upi.link("shop@upi", null, 0));
    }

    @Test
    public void gstinWithATypingMistakeIsFound() {
        assertNull(TaxId.gstinProblem("27AAPFU0939F1ZV", ""));
        assertNull(TaxId.gstinProblem("27AAPFU0939F1ZV", "AAPFU0939F"));
        assertNull(TaxId.gstinProblem("", ""));
        assertNotNull(TaxId.gstinProblem("27AAPFU0939F1ZW", ""));
        assertNotNull(TaxId.gstinProblem("27AAPFU0939F1ZV", "ABCDE1234F"));
    }

    @Test
    public void aBillThatIsNotPaidIsNotPaidBack() {
        ItemReturn.Quote q = new ItemReturn.Quote();
        q.money = 1000000;
        q.billDue = q.customerDue = 300000;
        assertNull(q.problem(300000, 200000, 500000));
        assertNotNull(q.problem(0, 0, 1000000));
        assertNotNull(q.problem(400000, 0, 600000));
        assertNotNull(q.problem(300000, 0, 600000));
    }
}
