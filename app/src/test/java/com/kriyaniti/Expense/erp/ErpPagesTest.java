package com.kriyaniti.Expense.erp;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The ERP's pages inside the app: who sees which one, and what is allowed to open there. */
public class ErpPagesTest {

    private static String paths(int group, String role) {
        StringBuilder b = new StringBuilder();
        for (ErpScreens.Screen s : ErpScreens.of(group, role)) b.append(b.length() > 0 ? " " : "").append(s.path);
        return b.toString();
    }

    @Test
    public void everybodySeesOnlyHisScreens() {
        assertEquals("/pos /invoices /customers /dairy /reminders", paths(0, "STAFF"));
        assertEquals("/inventory /products", paths(1, "STAFF"));
        assertEquals("/ /reports /rates", paths(2, "STAFF"));
        assertEquals("", paths(3, "STAFF"));
        assertEquals("/templates /messages /sync", paths(3, "OWNER"));
        assertEquals("/users /branches /templates /messages /loyalty /system /sync /audit", paths(3, "ADMIN"));
        assertTrue(paths(0, "OWNER").contains("/loans"));
    }

    @Test
    public void customOrdersHaveTheirOwnRowAndNeedANewerErp() {
        for (String role : new String[]{"ADMIN", "OWNER", "STAFF"}) {
            assertTrue(ErpScreens.ORDERS.isFor(role));
            for (int g = 0; g < ErpScreens.GROUPS.length; g++) assertFalse(paths(g, role).contains("/orders"));
        }
        assertEquals(2, ErpScreens.level("/orders"));
        assertEquals(1, ErpScreens.level("/pos"));
    }

    @Test
    public void onlyTheErpItselfOpensInside() {
        String erp = "https://erp.ajayjewellers.in";
        assertTrue(ErpPages.isErp(erp, "https://erp.ajayjewellers.in/loans?x=1"));
        assertTrue(ErpPages.isErp(erp, "https://ERP.ajayjewellers.in:443/"));
        assertFalse(ErpPages.isErp(erp, "http://erp.ajayjewellers.in/loans"));
        assertFalse(ErpPages.isErp(erp, "https://erp.ajayjewellers.in.evil.example/"));
        assertFalse(ErpPages.isErp(erp, "https://evil.example/?https://erp.ajayjewellers.in"));
        assertFalse(ErpPages.isErp(erp, "https://erp.ajayjewellers.in@evil.example/"));
        assertFalse(ErpPages.isErp(erp, "https://erp.ajayjewellers.in:8443/"));
        assertFalse(ErpPages.isErp(erp, "tel:9811111111"));
        assertFalse(ErpPages.isErp(erp, "https://wa.me/919811111111?text=Dear Anita"));
        assertFalse(ErpPages.isErp(erp, "about:blank"));
        assertFalse(ErpPages.isErp("", "https://erp.ajayjewellers.in/"));
        assertTrue(ErpPages.isErp("http://192.168.1.10:3000", "http://192.168.1.10:3000/pos"));
    }

    @Test
    public void namesOfFilesAreSafe() {
        assertEquals("loans-receipt.pdf", ErpPages.fileName("loans-receipt.pdf"));
        assertEquals("RNC1_26-27_00012.pdf", ErpPages.fileName("RNC1/26-27/00012.pdf"));
        assertEquals("etc_passwd", ErpPages.fileName("../../etc/passwd"));
        assertEquals("file", ErpPages.fileName("///"));
        assertEquals("file", ErpPages.fileName(null));
    }

    @Test
    public void paperOfTheTag() {
        assertArrayEquals(new int[]{40, 25}, ErpPages.paperMm("<style>\n    @page{size:40mm 25mm;margin:0} *{}"));
        assertNull(ErpPages.paperMm("@page{size:A5;margin:12mm}body{width:40mm 25mm}"));
        assertNull(ErpPages.paperMm("@page{size:80mm auto;margin:3mm}"));
        assertNull(ErpPages.paperMm(null));
    }
}
