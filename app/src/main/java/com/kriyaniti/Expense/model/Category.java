package com.kriyaniti.Expense.model;

import com.kriyaniti.Expense.erp.Catalogue;

import java.io.Serializable;

/** An ERP category (parent_erp_id = null) or sub-category (design). */
public class Category implements Serializable {
    public String erp_id;
    public String parent_erp_id;
    public String name;
    /** The picture chosen in the ERP for this metal and group, otherwise the photo of the newest item in it. */
    public String img_url;
    /** Where it is offered, with commas: SILVER-LADIES,SILVER-GENTS. A sub-category without any is offered wherever its category is. */
    public String places = "";
    public int item_count;

    /** group = null: any. */
    public boolean isOffered(String metal, String group) {
        return Catalogue.has(places, metal, group) || parent_erp_id != null && places.isEmpty();
    }

    @Override
    public String toString() {
        return name;
    }
}
