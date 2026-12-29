package com.kriyaniti.Expense.erp;

import java.io.IOException;

/** No answer from the ERP: no internet, server down, or the connection dropped half-way (so the work may or may not be done). */
public class OfflineException extends IOException {
    public OfflineException(Throwable cause) {
        super("Cannot reach the ERP. Check the internet connection.", cause);
    }
}
