package com.kriyaniti.Expense.model;

/** A bill or dairy instalment made on this phone that the ERP has not confirmed yet, or could not finish. */
public class WaitingBill {
    public String client_uuid;
    public boolean is_instalment;
    public String provisional_no;
    public String customer_name;
    public String customer_mobile;
    public long amount_paise;
    public int item_count;
    /** SENDING | PENDING | NEEDS_REVIEW | FAILED */
    public String status;
    public String error;
    public long made_at;
}
