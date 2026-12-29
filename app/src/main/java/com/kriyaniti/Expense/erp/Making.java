package com.kriyaniti.Expense.erp;

import org.json.JSONObject;

import java.math.BigDecimal;

/** A making charge. PER_GRAM: paise per gram of net weight, FLAT: paise per piece, PERCENT: hundredths of a percent of the metal value. */
public final class Making {

    public final String type;
    public final long value;

    public Making(String type, long value) {
        this.type = type;
        this.value = value;
    }

    /** null when there is none. */
    public static Making of(JSONObject o) {
        return o == null || Json.str(o, "makingType") == null ? null : new Making(Json.str(o, "makingType"), o.optLong("makingValue"));
    }

    /** "₹600 per gram", "12.5% of the metal value", "₹500 per piece" */
    public String inWords() {
        String n = BigDecimal.valueOf(value, 2).stripTrailingZeros().toPlainString();
        return "PERCENT".equals(type) ? n + "% of the metal value" : "PER_GRAM".equals(type) ? "₹" + n + " per gram" : "₹" + n + " per piece";
    }
}
