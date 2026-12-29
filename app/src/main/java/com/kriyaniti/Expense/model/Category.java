package com.kriyaniti.Expense.model;

import java.io.Serializable;

/** An ERP category (parent_erp_id = null) or sub-category. */
public class Category implements Serializable {
    public String erp_id;
    public String parent_erp_id;
    public String name;
    /** Photo of the newest item in it; the ERP has no category photos. */
    public String img_url;
    public int item_count;

    @Override
    public String toString() {
        return name;
    }
}
