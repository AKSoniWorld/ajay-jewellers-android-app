package com.kriyaniti.Expense.model;

import com.kriyaniti.Expense.erp.Catalogue;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.NewItem;
import com.kriyaniti.Expense.erp.Pricing;

import java.io.Serializable;
import java.util.ArrayList;

/** One ERP product, as this phone last saw it. Weights are mg and money is paise, as in the ERP. */
public class Item implements Serializable {

    /** Row number on this phone only. The ERP knows the item by erp_id and SKU. */
    public Integer item_id;
    public String erp_id;
    public String sku;
    public String name;
    public String short_name;
    public String description;
    public String hsn;

    public String category_erp_id;
    public String sub_category_erp_id;
    public String category;
    public String sub_category;

    /** GOLD | SILVER | DIAMOND */
    public String metal;
    /** LADIES | GENTS | BACHHA | OTHERS, or null when nobody has told the ERP. */
    public String group;
    public Integer karat;
    public double purity_pct;
    public long gross_mg;
    public long net_mg;
    /** The making charge that counts: its own, or the branch's standard one when custom_making is off. */
    public String making_type;
    public long making_value;
    public boolean custom_making = true;
    public long stone_paise;
    /** Hallmarked item that the ERP bills only with the HUID of every piece. */
    public boolean huid_required;
    /** Who made or supplied it: a supplier in the ERP, or null. */
    public String vendor_erp_id;

    /** Full web addresses, first one is the main photo. */
    public ArrayList<String> images = new ArrayList<>();

    /** In this branch, after taking out bills that are still waiting to be sent. */
    public int stock_qty;
    public int cart_qty;

    /** Only in the cart: a photo taken for this bill, as an address in the ERP and as a full web address. */
    public String bill_photo;
    public String bill_photo_url;
    /** Only in the cart: the details of an item that is not in the ERP. */
    public NewItem typed;

    public static Item ofTyped(String erpId, NewItem n) {
        Item i = new Item();
        i.erp_id = erpId;
        i.typed = n;
        i.sku = "";
        i.name = n.name;
        i.hsn = n.hsn;
        i.metal = n.metal;
        if ("GOLD".equals(n.metal)) i.karat = n.karat;
        i.purity_pct = n.purity();
        i.gross_mg = n.grossMg;
        i.net_mg = n.netMg;
        i.making_type = n.makingType;
        i.making_value = n.makingValue;
        i.stone_paise = n.stonePaise;
        i.stock_qty = MAX_TYPED;
        return i;
    }

    /** Of a typed item: the numbers that go on the bill, never more than pieces. */
    public java.util.List<String> typedHuids() { return typed.huids.subList(0, Math.min(cart_qty, typed.huids.size())); }

    /** The ERP takes at most this many pieces on one line. */
    public static final int MAX_TYPED = 100;

    public String mainImage() {
        return bill_photo_url != null ? bill_photo_url : images.isEmpty() ? null : images.get(0);
    }

    public String metalName() {
        if ("GOLD".equals(metal)) return "Gold";
        if ("SILVER".equals(metal)) return "Silver";
        return "Diamond";
    }

    /** "22K" for gold, "92.5%" for the rest. */
    public String purityName() {
        if ("GOLD".equals(metal) && karat != null) return karat + "K";
        if (purity_pct <= 0) return "";
        String p = String.valueOf(purity_pct);
        return (p.endsWith(".0") ? p.substring(0, p.length() - 2) : p) + "%";
    }

    public String weightText() {
        return Money.grams(net_mg);
    }

    public String categoryText() {
        if (category == null) return "";
        return groupText() + categoryAlone();
    }

    private String groupText() { return group == null || group.isEmpty() ? "" : Catalogue.groupName(group) + " / "; }

    private String categoryAlone() {
        return sub_category == null || sub_category.trim().isEmpty() ? category : category + " / " + sub_category;
    }

    public Pricing.Product forPricing() {
        Pricing.Product p = new Pricing.Product();
        p.metal = metal;
        p.karat = karat;
        p.netMg = net_mg;
        p.makingType = making_type;
        p.makingValue = making_value;
        p.stoneValuePaise = stone_paise;
        return p;
    }
}
