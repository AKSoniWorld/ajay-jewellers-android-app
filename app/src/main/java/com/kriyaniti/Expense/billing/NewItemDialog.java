package com.kriyaniti.Expense.billing;

import android.app.Dialog;
import android.content.Context;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Huids;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.NewItem;
import com.kriyaniti.Expense.model.Item;
import com.kriyaniti.Expense.utils.DialogUtils;

import java.math.BigDecimal;

/** Basic details of an item that is sold although it is not in the ERP. Anybody who may make bills can use it, with and without internet. */
public class NewItemDialog {

    private static final String[] METALS = {"GOLD", "SILVER", "DIAMOND"}, MAKING = {"PER_GRAM", "FLAT", "PERCENT"};
    private static final int[] KARATS = {22, 18, 24};

    private final Context ctx;
    private final Item now;
    private final Runnable onSaved;
    private Dialog dialog;

    /** now = the line in the cart that is changed, or null for a new one. */
    public NewItemDialog(Context context, Item now, Runnable onSaved) {
        ctx = context;
        this.now = now;
        this.onSaved = onSaved;
    }

    public void show() {
        dialog = DialogUtils.createDialog(ctx, R.layout.new_item_dialog);
        dialog.setCanceledOnTouchOutside(false);
        final Spinner metal = dialog.findViewById(R.id.new_item_metal), karat = dialog.findViewById(R.id.new_item_karat), makingType = dialog.findViewById(R.id.new_item_making_type);
        fill(metal, ctx.getString(R.string.metal_gold), ctx.getString(R.string.metal_silver), ctx.getString(R.string.metal_diamond));
        fill(karat, "22K", "18K", "24K");
        fill(makingType, "₹ per gram", "₹ per piece", "% of metal value");
        box(R.id.new_item_purity).setText("92.5");
        if (now != null) fillIn(now.typed, metal, karat, makingType);
        metal.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                karat.setVisibility(position == 0 ? View.VISIBLE : View.GONE);
                dialog.findViewById(R.id.new_item_purity_layout).setVisibility(position == 0 ? View.GONE : View.VISIBLE);
                dialog.findViewById(R.id.new_item_huid_layout).setVisibility(position == 2 ? View.GONE : View.VISIBLE);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        dialog.findViewById(R.id.new_item_close).setOnClickListener(v -> dialog.dismiss());
        dialog.findViewById(R.id.new_item_save).setOnClickListener(v -> save(METALS[metal.getSelectedItemPosition()], KARATS[karat.getSelectedItemPosition()], MAKING[makingType.getSelectedItemPosition()]));
        dialog.show();
        DialogUtils.applyFullScreen(dialog);
    }

    private void fillIn(NewItem n, Spinner metal, Spinner karat, Spinner makingType) {
        for (int i = 0; i < METALS.length; i++) if (METALS[i].equals(n.metal)) metal.setSelection(i);
        for (int i = 0; i < KARATS.length; i++) if (KARATS[i] == n.karat) karat.setSelection(i);
        for (int i = 0; i < MAKING.length; i++) if (MAKING[i].equals(n.makingType)) makingType.setSelection(i);
        box(R.id.new_item_name).setText(n.name);
        if (!"GOLD".equals(n.metal)) box(R.id.new_item_purity).setText(BigDecimal.valueOf(n.purityPct).stripTrailingZeros().toPlainString());
        box(R.id.new_item_gross).setText(BigDecimal.valueOf(n.grossMg, 3).stripTrailingZeros().toPlainString());
        box(R.id.new_item_net).setText(BigDecimal.valueOf(n.netMg, 3).stripTrailingZeros().toPlainString());
        box(R.id.new_item_making).setText(n.makingValue > 0 ? Money.input(n.makingValue) : "");         // percent is kept as hundredths too, so the same conversion fits
        box(R.id.new_item_stone).setText(n.stonePaise > 0 ? Money.input(n.stonePaise) : "");
        box(R.id.new_item_qty).setText(String.valueOf(now.cart_qty));
        box(R.id.new_item_huids).setText(android.text.TextUtils.join(" ", n.huids));
        box(R.id.new_item_hsn).setText(n.hsn);
    }

    private void fill(Spinner s, String... rows) {
        ArrayAdapter<String> a = new ArrayAdapter<>(ctx, android.R.layout.simple_spinner_item, rows);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
    }

    private EditText box(int id) { return dialog.findViewById(id); }

    private String text(int id) { return box(id).getText().toString().trim(); }

    private void save(String metal, int karat, String makingType) {
        NewItem n = new NewItem();
        n.name = text(R.id.new_item_name);
        n.metal = metal;
        n.karat = karat;
        BigDecimal purity = Money.parse(text(R.id.new_item_purity));
        n.purityPct = "GOLD".equals(metal) || purity == null ? 0 : purity.doubleValue();
        n.grossMg = Money.gramsToMg(text(R.id.new_item_gross));
        n.netMg = text(R.id.new_item_net).isEmpty() ? n.grossMg : Money.gramsToMg(text(R.id.new_item_net));
        n.makingValue = Money.rupeesToPaise(text(R.id.new_item_making));
        n.makingType = n.makingValue == 0 ? "FLAT" : makingType;
        n.stonePaise = Money.rupeesToPaise(text(R.id.new_item_stone));
        n.hsn = text(R.id.new_item_hsn);
        Huids huids = new Huids("DIAMOND".equals(metal) ? "" : text(R.id.new_item_huids));
        n.huids.addAll(huids.list);
        long typed = Money.rupeesToPaise(text(R.id.new_item_qty)) / 100;
        long qty = text(R.id.new_item_qty).isEmpty() ? Math.max(1, huids.list.size()) : typed;
        String problem = n.problem();
        if (problem == null) problem = huids.problem;
        if (problem == null && (qty < 1 || qty > Item.MAX_TYPED)) problem = "Enter 1 to " + Item.MAX_TYPED + " pieces";
        if (problem == null && huids.list.size() > qty) problem = huids.list.size() + " HUID numbers for " + qty + (qty == 1 ? " piece" : " pieces");
        if (problem != null) {
            ((TextView) dialog.findViewById(R.id.new_item_error)).setText(problem);
            return;
        }
        Erp.get(ctx).db.saveTyped(now == null ? NewItem.newId() : now.erp_id, n, (int) qty);
        dialog.dismiss();
        onSaved.run();
    }
}
