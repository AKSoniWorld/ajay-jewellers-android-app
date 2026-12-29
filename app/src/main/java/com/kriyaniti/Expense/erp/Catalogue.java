package com.kriyaniti.Expense.erp;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * How the goods are ordered, as in the ERP (packages/shared/src/catalogue.ts): metal → group → category → sub-category (design) → item.
 * Metal and group belong to the item. A category is offered in places, a metal and a group each, such as SILVER-LADIES; they are ticked in the ERP.
 */
public final class Catalogue {

    public static final String[] METALS = {"GOLD", "SILVER", "DIAMOND"};
    public static final String[] GROUPS = {"LADIES", "GENTS", "BACHHA", "OTHERS"};
    private static final String EVERYWHERE = "ALL";

    private Catalogue() {}

    public static String place(String metal, String group) { return metal + "-" + group; }

    public static String groupName(String group) {
        if (group == null || group.isEmpty()) return "";
        return group.charAt(0) + group.substring(1).toLowerCase(java.util.Locale.US);
    }

    /** The groups of this metal in which a category is offered. places: "GOLD-LADIES,SILVER-LADIES". */
    public static List<String> groupsOf(String places, String metal) {
        List<String> out = new ArrayList<>();
        for (String g : GROUPS) if (has(places, metal, g)) out.add(g);
        return out;
    }

    /** group = null: any group of this metal. */
    public static boolean has(String places, String metal, String group) {
        String all = "," + (places == null ? "" : places) + ",";
        return all.contains(group == null ? "," + metal + "-" : "," + place(metal, group) + ",");
    }

    /** A first name for an item: its design, or for whom and what it is (Gents Ring). */
    public static String nameFor(String group, String category, String design) {
        if (design != null) return design;
        if (category == null) return "";
        return (group == null || "OTHERS".equals(group) ? "" : groupName(group) + " ") + category;
    }

    /**
     * The picture that was chosen in the ERP for this place: its own, the one for everywhere, or another one of the same metal. Null when there is none.
     * pictures: {"SILVER-LADIES": "/api/v1/uploads/….jpg", …}; group = null: any.
     */
    public static String picture(String pictures, String metal, String group) {
        JSONObject p = read(pictures);
        String own = group == null ? null : Json.str(p, place(metal, group));
        if (own == null) own = Json.str(p, EVERYWHERE);
        for (String g : GROUPS) if (own == null) own = Json.str(p, place(metal, g));
        return own;
    }

    /** Any picture of it, for lists that are not about one metal. */
    public static String anyPicture(String pictures) {
        String found = null;
        for (String m : METALS) if (found == null) found = picture(pictures, m, null);
        return found;
    }

    private static JSONObject read(String pictures) {
        try {
            return pictures == null || pictures.isEmpty() ? new JSONObject() : new JSONObject(pictures);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }
}
