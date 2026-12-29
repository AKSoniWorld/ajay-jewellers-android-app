package com.kriyaniti.Expense.billing;

import android.app.Dialog;
import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Billing;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.OldRates;
import com.kriyaniti.Expense.erp.Pricing;
import com.kriyaniti.Expense.erp.Sale;
import com.kriyaniti.Expense.erp.Session;
import com.kriyaniti.Expense.erp.TaxId;
import com.kriyaniti.Expense.model.Customer;
import com.kriyaniti.Expense.model.Item;
import com.kriyaniti.Expense.utils.DialogUtils;
import com.kriyaniti.Expense.utils.ListScreen;
import com.kriyaniti.Expense.utils.ManageQR;
import com.kriyaniti.Expense.utils.PrintText;
import com.kriyaniti.Expense.utils.RateNotice;
import com.kriyaniti.Expense.utils.Sharing;
import com.kriyaniti.Expense.utils.ShopPrinter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The bill: customer, old gold, discount and payment for what is in the cart.
 * Prices come from the ERP's rates and rules and cannot be typed over; a lower price is given as a discount.
 */
public class BillDialog implements Erp.SyncListener {

    private static final String MOBILE = "[6-9]\\d{9}";
    private static final int MAX_EXCHANGES = 10;

    private final Context ctx;
    private final Erp erp;
    private final Runnable onClosed;
    private final Session.Branch branch;

    private Dialog dialog;
    private AutoCompleteTextView mobileView;
    private EditText nameView, panView, discountView;
    private PayFields pay;
    private TextView customerNote, totalsView, payableView, errorView, rateNote;
    private RadioButton gstButton;
    private LinearLayout exchangeList, huidBox, huidRows;
    private CheckBox allowDueBox, photosBox;
    private Button finishButton, closeButton, showQrButton;
    private View progress;

    private List<Item> cart;
    private final List<Pricing.Exchange> exchanges = new ArrayList<>();
    private Map<String, List<String>> huidsInStock;                      // by product; null until the ERP has answered
    private final Map<String, List<String>> huidsChosen = new HashMap<>();
    private Item askWhenLoaded;
    private Customer known;
    private Pricing.Totals totals;
    private boolean filling, busy;

    public BillDialog(Context context, Runnable onClosed) {
        ctx = context;
        erp = Erp.get(context);
        branch = erp.session.branch();
        this.onClosed = onClosed;
    }

    public void show() {
        cart = erp.db.getCart();
        if (cart.isEmpty()) return;
        if (branch == null) {
            DialogUtils.showMessageDialog(ctx, "Choose a branch first", "Open the menu and tap Change branch.", R.string.ok, 0);
            return;
        }
        dialog = DialogUtils.createDialog(ctx, R.layout.bill_dialog);
        dialog.setCanceledOnTouchOutside(false);
        mobileView = dialog.findViewById(R.id.bill_mobile);
        nameView = dialog.findViewById(R.id.bill_name);
        panView = dialog.findViewById(R.id.bill_pan);
        customerNote = dialog.findViewById(R.id.bill_customer_note);
        gstButton = dialog.findViewById(R.id.bill_gst);
        exchangeList = dialog.findViewById(R.id.bill_exchanges);
        huidBox = dialog.findViewById(R.id.bill_huids);
        huidRows = dialog.findViewById(R.id.bill_huid_rows);
        discountView = dialog.findViewById(R.id.bill_discount);
        totalsView = dialog.findViewById(R.id.bill_totals);
        rateNote = dialog.findViewById(R.id.bill_rate_note);
        showQrButton = dialog.findViewById(R.id.bill_show_qr);
        allowDueBox = dialog.findViewById(R.id.bill_allow_due);
        photosBox = dialog.findViewById(R.id.bill_print_photos);
        photosBox.setChecked(erp.session.printPhotos());
        photosBox.setOnCheckedChangeListener((box, on) -> erp.session.setPrintPhotos(on));
        payableView = dialog.findViewById(R.id.bill_payable);
        errorView = dialog.findViewById(R.id.bill_error);
        finishButton = dialog.findViewById(R.id.bill_finish);
        closeButton = dialog.findViewById(R.id.bill_close);
        progress = dialog.findViewById(R.id.bill_progress);
        ((TextView) dialog.findViewById(R.id.bill_branch)).setText(branch.name);

        setUpCustomer();

        // An unregistered branch can only make bills without GST (the ERP refuses anything else).
        RadioGroup tax = dialog.findViewById(R.id.bill_tax);
        tax.check(branch.gstRegistered ? R.id.bill_gst : R.id.bill_no_gst);
        gstButton.setEnabled(branch.gstRegistered);
        tax.setOnCheckedChangeListener((group, id) -> recalculate());

        dialog.findViewById(R.id.bill_add_exchange).setOnClickListener(v -> askExchange());
        ListScreen.onType(discountView, text -> recalculate());
        pay = new PayFields(dialog, this::recalculate);
        rateNote.setOnClickListener(v -> RateNotice.open(ctx, erp));
        allowDueBox.setOnCheckedChangeListener((box, on) -> errorView.setText(""));
        showQrButton.setOnClickListener(v -> new ManageQR(ctx).showUpiQR(pay.upi()));
        closeButton.setOnClickListener(v -> dialog.dismiss());
        finishButton.setOnClickListener(v -> check());

        dialog.setOnDismissListener(d -> {
            erp.removeListener(this);
            onClosed.run();
        });
        erp.addListener(this);
        recalculate();
        showHuids();
        loadHuids();
        dialog.show();
        DialogUtils.applyFullScreen(dialog);
    }

    private static String text(EditText e) {
        return e.getText().toString().trim();
    }

    /** New rates, prices or stock arrived while the bill is open. */
    @Override
    public void onSyncChanged() {
        if (busy || erp.isSyncing() || dialog == null || !dialog.isShowing()) return;
        List<Item> now = erp.db.getCart();
        if (now.isEmpty()) return;
        cart = now;
        CharSequence message = totals == null ? "" : errorView.getText();    // keep "the rate has changed" on screen
        recalculate();
        showHuids();
        if (totals != null) errorView.setText(message);
    }

    // ------------------------------------------------------------------ customer

    private void setUpCustomer() {
        final List<String> rows = new ArrayList<>();
        for (Customer c : erp.db.searchCustomers("", 20000)) rows.add(c.mobile + "  " + c.name);
        mobileView.setAdapter(new ArrayAdapter<>(ctx, android.R.layout.simple_dropdown_item_1line, rows));
        mobileView.setThreshold(3);
        mobileView.setOnItemClickListener((parent, view, position, id) -> {
            String row = String.valueOf(parent.getItemAtPosition(position));
            mobileView.setText(row.substring(0, Math.min(10, row.length())), false);
            mobileView.setSelection(mobileView.getText().length());
        });
        ListScreen.onType(mobileView, this::lookUpCustomer);
    }

    private void lookUpCustomer(String typed) {
        String mobile = typed.trim();
        Customer c = mobile.matches(MOBILE) ? erp.db.getCustomerByMobile(mobile) : null;
        if (c != null) {
            nameView.setText(c.name);
            customerNote.setText("Existing customer. A PAN typed here is saved only if the ERP has none yet.");
        } else {
            if (known != null) nameView.setText("");
            customerNote.setText(mobile.matches(MOBILE) ? "New customer: will be saved in the ERP with this bill" : "");
        }
        known = c;
        nameView.setEnabled(c == null);                          // names are corrected in the ERP, not by billing
    }

    // ------------------------------------------------------------------ hallmark numbers

    /** Chosen from the ERP's list, not typed: a wrong number would be found out only after the customer has left. */
    private void loadHuids() {
        final List<String> ids = new ArrayList<>();
        for (Item i : cart) if (i.typed == null && !"DIAMOND".equals(i.metal)) ids.add(i.erp_id);
        erp.run(() -> {
            Map<String, List<String>> found = new HashMap<>();
            for (String id : ids) found.put(id, erp.api.huidsInStock(id, branch.id));
            return found;
        }, new Erp.Callback<Map<String, List<String>>>() {
            @Override
            public void onDone(Map<String, List<String>> found) {
                if (busy || !dialog.isShowing()) return;
                huidsInStock = found;
                for (Map.Entry<String, List<String>> e : huidsChosen.entrySet())
                    if (found.containsKey(e.getKey())) e.getValue().retainAll(found.get(e.getKey()));       // sold meanwhile at another till
                showHuids();
                Item ask = askWhenLoaded;
                askWhenLoaded = null;
                if (ask != null) chooseHuids(ask);
            }

            @Override
            public void onError(String message) {
                askWhenLoaded = null;
                // the row of an item that needs its HUID says what to do; for the others it is optional
            }
        });
    }

    private List<String> chosenHuids(Item i) {
        if (i.typed != null) return i.typedHuids();
        List<String> chosen = huidsChosen.get(i.erp_id);
        return chosen == null ? new ArrayList<String>() : chosen;
    }

    private List<String> availableHuids(Item i) {
        List<String> all = huidsInStock == null ? null : huidsInStock.get(i.erp_id);
        return all == null ? new ArrayList<String>() : all;
    }

    private void showHuids() {
        huidRows.removeAllViews();
        for (final Item i : cart) {
            if (i.typed != null || !i.huid_required && availableHuids(i).isEmpty()) continue;
            List<String> chosen = chosenHuids(i);
            TextView row = new TextView(ctx);
            int pad = (int) (12 * ctx.getResources().getDisplayMetrics().density);
            row.setPadding(0, pad, 0, pad);
            row.setTextSize(14);
            row.setText(i.name + ": " + (chosen.isEmpty() ? "tap to choose" : android.text.TextUtils.join(", ", chosen))
                    + "  (" + chosen.size() + " of " + i.cart_qty + (i.huid_required ? ", compulsory)" : ", optional)"));
            row.setOnClickListener(v -> chooseHuids(i));
            huidRows.addView(row);
        }
        huidBox.setVisibility(huidRows.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    private void chooseHuids(final Item item) {
        if (busy) return;
        errorView.setText("");
        final List<String> all = availableHuids(item);
        if (all.isEmpty()) {
            askForHuids(item);
            return;
        }
        final String[] names = all.toArray(new String[0]);
        final boolean[] checked = new boolean[names.length];
        final List<Integer> picked = new ArrayList<>();                 // in the order they were tapped
        for (String h : chosenHuids(item)) {
            checked[all.indexOf(h)] = true;
            picked.add(all.indexOf(h));
        }
        new AlertDialog.Builder(ctx).setTitle(item.name + ": choose " + item.cart_qty)
                .setMultiChoiceItems(names, checked, (d, at, on) -> {
                    picked.remove((Integer) at);
                    if (!on) return;
                    picked.add(at);
                    if (picked.size() > item.cart_qty) {                 // one HUID per piece: the first one makes room
                        int first = picked.remove(0);
                        checked[first] = false;
                        ((AlertDialog) d).getListView().setItemChecked(first, false);
                    }
                })
                .setPositiveButton(R.string.ok, (d, w) -> {
                    List<String> now = new ArrayList<>();
                    for (int at : picked) now.add(names[at]);
                    huidsChosen.put(item.erp_id, now);
                    showHuids();
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void askForHuids(Item i) {
        errorView.setText(huidProblem(i));
        if (huidsInStock != null) return;
        askWhenLoaded = i;
        loadHuids();
    }

    private String huidProblem(Item i) {
        if (huidsInStock == null) return i.name + " can be sold only with its HUID, and the list could not be loaded yet. Connect to the internet and tap the item under HUID.";
        if (availableHuids(i).size() < i.cart_qty) return "The ERP has no HUID at " + branch.name + " for " + (availableHuids(i).isEmpty() ? "" : "every piece of ") + i.name + ". Add it in the ERP first, on the Stock page.";
        return "Choose the HUID of " + i.name;
    }

    // ------------------------------------------------------------------ old gold and silver

    private void askExchange() {
        if (exchanges.size() >= MAX_EXCHANGES) {
            errorView.setText("A bill can have at most " + MAX_EXCHANGES + " old pieces");
            return;
        }
        int pad = (int) (20 * ctx.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        RadioGroup metal = new RadioGroup(ctx);
        metal.setOrientation(LinearLayout.HORIZONTAL);
        final RadioButton gold = new RadioButton(ctx), silver = new RadioButton(ctx);
        gold.setText(R.string.metal_gold);
        silver.setText(R.string.metal_silver);
        gold.setId(View.generateViewId());
        silver.setId(View.generateViewId());
        metal.addView(gold);
        metal.addView(silver);
        metal.check(gold.getId());
        box.addView(metal);
        final EditText gross = decimalBox(box, "Gross weight (g)"), less = decimalBox(box, "Less: stone, dirt (g)"), purity = decimalBox(box, "Purity (%), e.g. 91.6");

        final AlertDialog ask = new AlertDialog.Builder(ctx).setTitle(R.string.old_metal_title).setView(box)
                .setPositiveButton(R.string.add, null).setNegativeButton(R.string.cancel, null).create();
        ask.setOnShowListener(d -> ask.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            Pricing.Exchange e = new Pricing.Exchange();
            e.metal = gold.isChecked() ? "GOLD" : "SILVER";
            e.grossMg = Money.gramsToMg(text(gross));
            e.lessMg = Money.gramsToMg(text(less));
            BigDecimal p = Money.parse(text(purity));
            if (e.grossMg <= 0) { gross.setError("Enter the weight"); return; }
            if (e.lessMg < 0 || e.lessMg >= e.grossMg) { less.setError("Must be smaller than the gross weight"); return; }
            if (p == null || p.compareTo(BigDecimal.ONE) < 0 || p.compareTo(BigDecimal.valueOf(100)) > 0 || p.stripTrailingZeros().scale() > 2) {
                purity.setError("Enter 1 to 100, at most 2 decimals");
                return;
            }
            e.purityPct = p.doubleValue();
            try {
                Pricing.priceExchange(e, erp.session.rates("EXCHANGE"));
            } catch (Pricing.PricingException x) {
                gross.setError(x.getMessage());
                return;
            }
            exchanges.add(e);
            ask.dismiss();
            recalculate();
        }));
        ask.show();
    }

    private EditText decimalBox(LinearLayout box, String hint) {
        EditText e = new EditText(ctx);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        box.addView(e);
        return e;
    }

    private void showExchanges() {
        exchangeList.removeAllViews();
        for (final Pricing.Exchange e : exchanges) {
            TextView row = new TextView(ctx);
            int pad = (int) (8 * ctx.getResources().getDisplayMetrics().density);
            row.setPadding(0, pad, 0, pad);
            row.setTextSize(14);
            row.setText(("GOLD".equals(e.metal) ? "Old gold: " : "Old silver: ") + Money.grams(e.netMg) + " net, fine " + Money.grams(e.fineMg)
                    + " = " + Money.inr(e.valuePaise) + "   ✕ Remove");
            row.setOnClickListener(v -> {
                if (busy) return;
                exchanges.remove(e);
                recalculate();
            });
            exchangeList.addView(row);
        }
    }

    // ------------------------------------------------------------------ totals

    /** "Rate from 21 Dec", for the metals on this bill. It only reminds. */
    private void showRateNote() {
        List<String> grades = new ArrayList<>();
        for (Item i : cart) grades.add(OldRates.gradeOf(i.metal, i.karat));
        String note = RateNotice.text(erp, grades);
        rateNote.setVisibility(note == null ? View.GONE : View.VISIBLE);
        rateNote.setText(note);
    }

    private boolean isGst() { return branch.gstRegistered && gstButton.isChecked(); }

    /** Set by the admin or the branch owner in the ERP; null when it does not bind this user. Read again each time, because a sync may have changed it. */
    private Pricing.StaffLimit staffLimit() {
        if (!erp.session.isStaff()) return null;
        Session.Branch now = erp.session.branch();
        return (now != null && branch.id.equals(now.id) ? now : branch).staffLimit;
    }

    private Sale draft() {
        Sale s = new Sale();
        s.branchId = branch.id;
        s.gst = isGst();
        for (Item i : cart) {
            Sale.Item l = new Sale.Item();
            l.productId = i.erp_id;
            l.name = i.name;
            l.sku = i.sku;
            l.detail = (i.purityName() + " " + i.weightText()).trim();
            l.qty = i.cart_qty;
            l.product = i.forPricing();
            l.huids.addAll(chosenHuids(i));
            l.newItem = i.typed;
            l.photo = i.bill_photo;
            s.items.add(l);
        }
        s.printPhotos = photosBox.isChecked();
        s.exchanges.addAll(exchanges);
        s.discountPaise = Math.max(0, Money.rupeesToPaise(text(discountView)));
        return s;
    }

    private void recalculate() {
        if (filling) return;
        errorView.setText("");
        showRateNote();
        try {
            totals = draft().price(erp.session.rates("SALE"), erp.session.rates("EXCHANGE"));
        } catch (Pricing.PricingException e) {
            totals = null;
            totalsView.setText("");
            payableView.setText("");
            errorView.setText(e.getMessage());
            finishButton.setEnabled(false);
            showExchanges();
            return;
        }
        showExchanges();
        filling = true;
        pay.fill(totals.finalPayable);
        filling = false;
        StringBuilder b = new StringBuilder();
        b.append("Jewellery: ").append(Money.inr(totals.jewellery)).append("\nMaking: ").append(Money.inr(totals.making));
        if (totals.discountPaise > 0) b.append("\nDiscount: -").append(Money.inr(totals.discountPaise));
        if (totals.gst > 0) b.append("\nGST ").append(Pricing.GST_PCT).append("%: ").append(Money.inr(totals.gst));
        if (totals.goldExchange > 0) b.append("\nOld gold: -").append(Money.inr(totals.goldExchange));
        if (totals.silverExchange > 0) b.append("\nOld silver: -").append(Money.inr(totals.silverExchange));
        if (totals.roundOff != 0) b.append("\nRound off: ").append(Money.inr(totals.roundOff));
        Pricing.StaffLimit limit = staffLimit();
        Long canTakeOff = Pricing.staffDiscountAllowed(limit, Pricing.fullPrice(totals, isGst()));
        if (canTakeOff != null) b.append("\nYou can take off up to ").append(Money.inr(canTakeOff));
        totalsView.setText(b.toString());
        String tooMuch = Pricing.staffDiscountProblem(limit, totals, isGst());
        if (tooMuch != null) errorView.setText(tooMuch);

        long left = totals.finalPayable - pay.sum();
        payableView.setText("Payable " + Money.inr(totals.finalPayable)
                + (left > 0 ? "  (short by " + Money.inr(left) + ")" : left < 0 ? "  (" + Money.inr(-left) + " too much)" : ""));
        boolean canLeaveDue = erp.session.isOwnerOrAdmin() && left > 0;
        allowDueBox.setVisibility(canLeaveDue ? View.VISIBLE : View.GONE);
        if (!canLeaveDue) allowDueBox.setChecked(false);
        showQrButton.setVisibility(pay.upi() > 0 ? View.VISIBLE : View.GONE);
        finishButton.setEnabled(!busy);
    }

    // ------------------------------------------------------------------ finish

    private void check() {
        if (busy || totals == null) return;
        String mobile = text(mobileView), name = known != null ? known.name : text(nameView);
        if (!mobile.matches(MOBILE)) { errorView.setText("Enter the customer's 10-digit mobile number"); return; }
        if (name.length() < 2) { errorView.setText("Enter the customer's name"); return; }
        String pan = TaxId.clean(text(panView)), wrongPan = TaxId.panProblem(pan);
        if (wrongPan != null) { errorView.setText(wrongPan); return; }
        for (Item i : cart) if (i.cart_qty > i.stock_qty) {
            errorView.setText(i.stock_qty <= 0 ? i.name + " has just gone out of stock. Remove it from the cart." : "Only " + i.stock_qty + " of " + i.name + " left in stock");
            return;
        }
        for (Item i : cart) if (i.huid_required && chosenHuids(i).size() != i.cart_qty) {
            askForHuids(i);
            return;
        }
        List<String> all = new ArrayList<>();
        for (Item i : cart) for (String h : chosenHuids(i)) {
            if (all.contains(h)) { errorView.setText("HUID " + h + " is on this bill twice"); return; }
            all.add(h);
        }

        final Sale s = draft();
        try {
            s.price(erp.session.rates("SALE"), erp.session.rates("EXCHANGE"));
        } catch (Pricing.PricingException e) {
            errorView.setText(e.getMessage());
            return;
        }
        String tooMuch = Pricing.staffDiscountProblem(staffLimit(), s.totals, s.gst);
        if (tooMuch != null) { errorView.setText(tooMuch); return; }
        // With a PAN the customer goes by mobile number: the ERP then finds him and adds the PAN if he has none.
        s.customerId = known == null || !pan.isEmpty() ? null : known.erp_id;
        s.customerPan = pan.isEmpty() ? null : pan;
        s.customerName = name;
        s.customerMobile = mobile;
        s.cashPaise = pay.cash();
        s.upiPaise = pay.upi();
        s.cardPaise = pay.card();
        s.bankPaise = pay.bank();
        s.bankRef = pay.bankRef();
        s.allowDue = allowDueBox.isChecked();
        long due = s.duePaise();
        if (due < 0) { errorView.setText("The payment is " + Money.inr(-due) + " more than the bill"); return; }
        if (due > 0 && !s.allowDue) {
            errorView.setText("The payment is " + Money.inr(due) + " short." + (erp.session.isOwnerOrAdmin() ? " Tick \"Leave the balance as due\" to sell on credit." : " Only the owner can sell on credit."));
            return;
        }

        StringBuilder m = new StringBuilder(name + ", " + mobile + "\n").append(PayFields.text(s.cashPaise, s.upiPaise, s.cardPaise, s.bankPaise, s.bankRef));
        if (due > 0) m.append("\nDue: ").append(Money.inr(due));
        new AlertDialog.Builder(ctx).setTitle("Finish bill of " + Money.inr(s.totals.finalPayable) + "?").setMessage(m.toString())
                .setPositiveButton(R.string.finish_bill, (d, w) -> submit(s)).setNegativeButton(R.string.back, null).show();
    }

    private void submit(final Sale s) {
        if (busy) return;
        s.clientUuid = UUID.randomUUID().toString();
        s.provisionalNo = erp.session.nextProvisionalNo();
        s.madeAt = erp.session.erpNow();
        setBusy(true);
        erp.submit(s, new Erp.Callback<Billing.Result>() {
            @Override
            public void onDone(Billing.Result r) {
                setBusy(false);
                switch (r.outcome) {
                    case DONE:
                    case QUEUED:
                        if (dialog.isShowing()) dialog.dismiss();
                        showSaved(s, r);
                        break;
                    default:
                        cart = erp.db.getCart();                  // the items are back in the cart
                        errorView.setText(r.message);
                        loadHuids();
                }
            }

            @Override
            public void onError(String message) {
                setBusy(false);
                if (!erp.db.getCart().isEmpty()) {
                    errorView.setText(message);
                    return;
                }
                if (dialog.isShowing()) dialog.dismiss();
                DialogUtils.showMessageDialog(ctx, "Check this bill", message + "\n\nOpen Bills to see whether it was saved before making it again.", R.string.ok, 0);
            }
        });
    }

    private void setBusy(boolean on) {
        busy = on;
        dialog.setCancelable(!on);
        finishButton.setEnabled(!on);
        closeButton.setEnabled(!on);
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
        errorView.setText("");
    }

    private void showSaved(final Sale s, final Billing.Result r) {
        final boolean done = r.outcome == Billing.Outcome.DONE;
        String title = done ? "Bill " + r.invoiceNumber + " saved" : "Bill saved on this phone";
        String message = "Amount: " + Money.inr(s.totals.finalPayable) + (s.duePaise() > 0 ? "\nDue: " + Money.inr(s.duePaise()) : "")
                + (done ? "" : "\n\nThe ERP could not be reached. Provisional number: " + s.provisionalNo
                + "\nIt will be sent, and get its bill number, when the app is open and the internet is back.");
        AlertDialog.Builder b = new AlertDialog.Builder(ctx).setTitle(title).setMessage(message).setCancelable(false)
                .setPositiveButton(R.string.done, null).setNeutralButton("Print", null);
        if (done) b.setNegativeButton("Share PDF", null);
        final AlertDialog saved = b.create();
        saved.setOnShowListener(d -> {                           // printing or sharing keeps this message open
            saved.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                    ShopPrinter.print(ctx, PrintText.receipt(s, branch.name, branch.address, done ? r.invoiceNumber : null)));
            if (done) saved.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> Sharing.billPdf(ctx, r.invoiceId, r.invoiceNumber, true));
        });
        saved.show();
    }
}
