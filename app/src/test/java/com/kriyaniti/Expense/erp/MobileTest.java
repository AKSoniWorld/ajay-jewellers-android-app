package com.kriyaniti.Expense.erp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.kriyaniti.Expense.utils.Mobile;

import org.junit.Test;

/** The rule for mobile numbers. The same examples are checked in the ERP (apps/api/tests/mobile-numbers.test.ts). */
public class MobileTest {

    @Test
    public void howeverItIsTypedItIsKeptAsTenDigits() {
        for (String t : new String[]{"9876543210", "+91 98765 43210", "91-9876543210", "09876543210", "00919876543210", "(+91) 98765-43210", "\u202A+91\u00A098765 43210\u202C", "\u096F\u096E\u096D\u096C\u096B\u096A\u0969\u0968\u0967\u0966"}) {
            assertEquals(t, "9876543210", Mobile.clean(t));
            assertNull(t, Mobile.problem(t));
        }
        assertEquals("9198765432", Mobile.clean("9198765432"));               // a number that itself starts with 91
        assertEquals("", Mobile.clean(null));
    }

    @Test
    public void saysWhatIsWrong() {
        assertEquals("Enter the mobile number", Mobile.problem(" "));
        assertEquals("A mobile number has 10 digits, this one has 9", Mobile.problem("98765 4321"));
        assertEquals("A mobile number has 10 digits, this one has 11", Mobile.problem("98765432101"));
        assertEquals("A mobile number starts with 6, 7, 8 or 9", Mobile.problem("1234567890"));
        assertEquals("A mobile number has only digits", Mobile.problem("98765abcde"));
    }

    @Test
    public void doesNotComplainTooEarly() {
        assertEquals("", Mobile.early(""));
        assertEquals("", Mobile.early("98765"));
        assertEquals("", Mobile.early("+91 98"));
        assertEquals("", Mobile.early("0"));
        assertEquals("A mobile number starts with 6, 7, 8 or 9", Mobile.early("12"));
        assertEquals("A mobile number has 10 digits, this one has 11", Mobile.early("98765432101"));
        assertEquals("", Mobile.early("9876543210"));
        assertTrue(Mobile.isNumber("+91 987"));
        assertFalse(Mobile.isNumber("Anita 98"));
        assertFalse(Mobile.isNumber(""));
    }
}
