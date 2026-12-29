package com.kriyaniti.Expense.fragment;

import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.adapter.CustomerAdapter;
import com.kriyaniti.Expense.billing.MoneyDialog;
import com.kriyaniti.Expense.billing.PayModeChoice;
import com.kriyaniti.Expense.erp.DuePayment;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Json;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.Sale;
import com.kriyaniti.Expense.erp.TaxId;
import com.kriyaniti.Expense.model.Customer;
import com.kriyaniti.Expense.utils.DialogUtils;
import com.kriyaniti.Expense.utils.ListScreen;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Customers from the ERP, with their due and a way to receive it. */
public class FragmentCustomer extends Fragment {

    private static final int LIMIT = 300;

    private Erp erp;
    private RecyclerView list;
    private EditText search;
    private CustomerAdapter adapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        View root = inflater.inflate(R.layout.fragment_customer, container, false);
        erp = Erp.get(requireContext());
        list = root.findViewById(R.id.recyclerview);
        ListScreen.setUp(root, list);
        search = root.findViewById(R.id.search);
        ListScreen.onType(search, text -> refresh(getView()));
        refresh(root);
        return root;
    }

    private void refresh(View root) {
        if (root == null || !isAdded()) return;
        ArrayList<Customer> customers = erp.db.searchCustomers(search.getText().toString(), LIMIT);
        adapter = new CustomerAdapter(requireContext(), customers, new CustomerAdapter.Listener() {
            @Override
            public void onCollectDue(Customer c, long due) { collectDue(c, due); }

            @Override
            public void onDairy(Customer c) {
                requireActivity().getSupportFragmentManager().beginTransaction().replace(R.id.frame_container, FragmentDairy.ofCustomer(c)).addToBackStack(null).commit();
            }

            @Override
            public void onChangeTaxIds(Customer c, String panNow, String gstinNow) { askTaxIds(c, panNow, gstinNow); }
        });
        list.setAdapter(adapter);
        ListScreen.showEmpty(root, customers.isEmpty(), search.getText().length() > 0 ? "No customer matches" : "No customers on this phone yet");
    }

    private void collectDue(final Customer c, final long due) {
        final DuePayment unsure = DuePayment.unsure(erp.db, c.erp_id);
        if (unsure == null) {
            MoneyDialog.ask(requireContext(), "Due from " + c.name, due, due,
                    (amount, mode, ref) -> send(c, new DuePayment(c.erp_id, erp.session.branchId(), amount, mode, ref, System.currentTimeMillis())));
            return;
        }
        // The last payment never got a clear answer. Finish that one first: a new one could be the same money again.
        new AlertDialog.Builder(requireContext()).setTitle("Payment not confirmed")
                .setMessage(Money.inr(unsure.amountPaise) + " (" + PayModeChoice.name(requireContext(), unsure.mode) + ") from " + c.name + " on " + when(unsure.madeAt)
                        + " got no clear answer from the ERP.\n\nSend it again? If the ERP already has it, it will not be recorded twice.")
                .setPositiveButton("Send again", (d, w) -> send(c, unsure))
                .setNeutralButton("Change amount", (d, w) -> MoneyDialog.ask(requireContext(), "Due from " + c.name, Math.min(unsure.amountPaise, due), due,
                        (amount, mode, ref) -> send(c, unsure.changed(amount, mode, ref))))
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void send(final Customer c, final DuePayment p) {
        erp.run(() -> p.send(erp.api, erp.db), new Erp.Callback<JSONObject>() {
            @Override
            public void onDone(JSONObject r) {
                if (!isAdded()) return;
                long earlier = Sale.fromIso(Json.str(r, "savedEarlierAt"));
                DialogUtils.showMessageDialog(requireContext(), "Receipt " + Json.str(r, "receiptNo", ""),
                        (earlier > 0 ? "The ERP already had this payment, saved on " + when(earlier) + ". It was not recorded again.\n\n" : "")
                                + Money.inr(p.amountPaise) + " received from " + c.name + "\nBalance due: " + Money.inr(r.optLong("duePaise")), R.string.ok, 0);
                adapter.load(c.erp_id);
            }

            @Override
            public void onError(String message) {
                if (!isAdded()) return;
                boolean unsure = DuePayment.unsure(erp.db, c.erp_id) != null;
                DialogUtils.showMessageDialog(requireContext(), unsure ? "Payment not confirmed" : "Payment not recorded",
                        message + (unsure ? "\n\nIt may already be in the ERP. Tap Collect due again when the internet is back: it will not be recorded twice." : ""), R.string.ok, 0);
                adapter.load(c.erp_id);
            }
        });
    }

    /** Both are optional. GSTIN is for a customer who buys for a business; it is printed on GST bills only. */
    private void askTaxIds(final Customer c, final String panNow, final String gstinNow) {
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        final EditText panView = capitals(box, "PAN, like ABCDE1234F", panNow), gstinView = capitals(box, "GSTIN, like 20ABCDE1234F1Z5", gstinNow);
        final AlertDialog ask = new AlertDialog.Builder(requireContext()).setTitle("PAN and GSTIN of " + c.name).setView(box)
                .setMessage("Optional. The PAN is printed on this customer's bills, the GSTIN on GST bills. Empty a box to remove it.")
                .setPositiveButton("Save", null).setNegativeButton(R.string.cancel, null).create();
        ask.setOnShowListener(d -> ask.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String pan = TaxId.clean(panView.getText().toString()), gstin = TaxId.clean(gstinView.getText().toString());
            String wrongPan = TaxId.panProblem(pan), wrongGstin = TaxId.gstinProblem(gstin, pan);
            if (wrongPan != null) { panView.setError(wrongPan); return; }
            if (wrongGstin != null) { gstinView.setError(wrongGstin); return; }
            ask.dismiss();
            if (pan.equals(panNow) && gstin.equals(gstinNow)) return;
            erp.run(() -> {
                erp.api.saveTaxIds(c.erp_id, pan, gstin);
                return true;
            }, new Erp.Callback<Boolean>() {
                @Override
                public void onDone(Boolean ok) {
                    if (!isAdded()) return;
                    Toast.makeText(requireContext(), "Saved in the ERP", Toast.LENGTH_SHORT).show();
                    adapter.load(c.erp_id);
                }

                @Override
                public void onError(String message) {
                    if (isAdded()) DialogUtils.showMessageDialog(requireContext(), "Not saved", message, R.string.ok, 0);
                }
            });
        }));
        ask.show();
    }

    private EditText capitals(LinearLayout box, String hint, String now) {
        EditText e = new EditText(requireContext());
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setText(now);
        box.addView(e);
        return e;
    }

    private static String when(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
        return f.format(new Date(ms));
    }
}
