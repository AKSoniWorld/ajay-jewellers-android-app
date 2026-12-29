package com.kriyaniti.Expense.erp;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.ArrayList;

/**
 * An item that is sold although it is not in the ERP: its basic details are typed while billing. The rules are those of
 * packages/shared/src/new-item.ts in the ERP; change both together. The ERP records the piece itself when the bill is finished.
 */
public final class NewItem implements Serializable {

    public String name = "", hsn = "";
    /** GOLD | SILVER | DIAMOND */
    public String metal = "GOLD";
    public int karat = 22;                      // gold only
    public double purityPct;                    // silver and diamond only
    public long grossMg, netMg, stonePaise;
    public String makingType = "FLAT";
    public long makingValue;
    public final ArrayList<String> huids = new ArrayList<>();

    /** An id in the form the ERP's database uses: the time in seconds, then 16 random hex characters. */
    public static String newId() {
        StringBuilder b = new StringBuilder(String.format(java.util.Locale.US, "%08x", System.currentTimeMillis() / 1000));
        SecureRandom random = new SecureRandom();
        while (b.length() < 24) b.append(Character.forDigit(random.nextInt(16), 16));
        return b.toString();
    }

    public double purity() {
        return !"GOLD".equals(metal) ? purityPct : karat == 24 ? 100 : karat == 18 ? 75 : 91.6;
    }

    /** What is wrong with the details, or null. */
    public String problem() {
        if (name.length() < 2) return "Enter the item's name";
        if (!"GOLD".equals(metal) && !purityFits(purityPct)) return "Enter the purity from 0.01 to 100, at most 2 decimals";
        if (grossMg <= 0) return "Enter the gross weight";
        if (netMg < 0 || netMg > grossMg) return "Net weight cannot be more than gross weight";
        if (makingValue < 0 || stonePaise < 0) return "Amounts cannot be negative";
        if (!hsn.isEmpty() && !hsn.matches("\\d{4,8}")) return "The HSN code has 4 to 8 digits";
        return null;
    }

    private static boolean purityFits(double p) {
        return p > 0 && p <= 100 && BigDecimal.valueOf(p).stripTrailingZeros().scale() <= 2;
    }

    /** The "newItem" of a bill line. The making charge goes on the line itself. */
    public JSONObject forErp() {
        JSONObject o = Json.obj("name", name, "metal", metal, "grossMg", grossMg, "netMg", netMg);
        if ("GOLD".equals(metal)) Json.put(o, "karat", karat);
        else Json.put(o, "purityPct", purityPct);
        if (stonePaise > 0) Json.put(o, "stoneValuePaise", stonePaise);
        if (!hsn.isEmpty()) Json.put(o, "hsn", hsn);
        return o;
    }

    /** As it is kept in the cart on this phone. */
    public String keep() {
        return Json.obj("item", forErp(), "makingType", makingType, "makingValue", makingValue, "huids", new JSONArray(huids)).toString();
    }

    public static NewItem kept(String text) throws JSONException {
        JSONObject o = new JSONObject(text), i = o.getJSONObject("item");
        NewItem n = new NewItem();
        n.name = i.getString("name");
        n.metal = i.getString("metal");
        n.karat = i.optInt("karat", 22);
        n.purityPct = i.optDouble("purityPct", 0);
        n.grossMg = i.getLong("grossMg");
        n.netMg = i.getLong("netMg");
        n.stonePaise = i.optLong("stoneValuePaise");
        n.hsn = Json.str(i, "hsn", "");
        n.makingType = o.getString("makingType");
        n.makingValue = o.getLong("makingValue");
        JSONArray h = Json.arr(o, "huids");
        for (int k = 0; k < h.length(); k++) n.huids.add(h.optString(k));
        return n;
    }
}
