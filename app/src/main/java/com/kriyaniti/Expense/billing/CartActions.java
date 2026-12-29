package com.kriyaniti.Expense.billing;

import android.content.Context;
import android.widget.Toast;

import com.kriyaniti.Expense.database.DatabaseHelper;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.Pricing;
import com.kriyaniti.Expense.erp.Session;
import com.kriyaniti.Expense.model.Item;

import java.util.Collections;

/** Adding to the cart and showing prices, the same way on every screen. */
public final class CartActions {

    private CartActions() {}

    /** Returns true when a piece was added. Reads the item again, because the screen may be showing old stock. */
    public static boolean add(Context ctx, String productErpId) {
        DatabaseHelper db = DatabaseHelper.get(ctx);
        Item i = db.getItemByErpId(productErpId);
        String message;
        boolean added = false;
        if (i == null) message = "This item is no longer in the ERP";
        else if (i.stock_qty <= 0) message = i.name + " is out of stock in this branch";
        else if (i.cart_qty >= i.stock_qty) message = i.stock_qty == 1 ? i.name + " is already in the cart" : "Only " + i.stock_qty + " of " + i.name + " in stock";
        else {
            db.setCartQty(i.erp_id, i.cart_qty + 1);
            message = i.name + " added to cart";
            added = true;
        }
        Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show();
        return added;
    }

    /** Price of one piece at today's ERP rate, with GST where the branch charges it. */
    public static String priceText(Context ctx, Item i) {
        Session session = Erp.get(ctx).session;
        Session.Branch b = session.branch();
        try {
            Pricing.Line line = Pricing.priceLine(i.forPricing(), 1, session.rates("SALE"));
            boolean gst = b == null || b.gstRegistered;
            return Money.inr(Pricing.calculate(Collections.singletonList(line), Collections.<Pricing.Exchange>emptyList(), 0, gst).finalPayable);
        } catch (Pricing.PricingException e) {
            return "Rate not set";
        }
    }

    public static String stockText(Item i) {
        return i.stock_qty > 0 ? i.stock_qty + " in stock" : "Out of stock";
    }
}
