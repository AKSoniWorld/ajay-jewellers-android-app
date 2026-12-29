package com.kriyaniti.Expense.erp;

/** The ERP answered, and the answer was "no". The message is the ERP's own and can be shown to staff. */
public class ErpException extends Exception {
    public final int status;
    /** Machine-readable reason sent with some answers, e.g. PRICE_CHANGED. May be null. */
    public final String code;

    public ErpException(int status, String message, String code) {
        super(message);
        this.status = status;
        this.code = code;
    }

    /** Signed out: the password was changed, the user was switched off, or this phone was away for over a week. */
    public boolean isSignedOut() {
        return status == 401;
    }

    /** The server failed or was too busy, so we cannot tell whether it did the work. */
    public boolean isUncertain() {
        return status >= 500 || status == 429 || status == 408;
    }
}
