package com.kriyaniti.Expense.utils;

import android.text.InputType;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Json;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Who made or supplied an item, chosen from the ERP's suppliers. Optional; only owners and the admin have the item form.
 * The list is not kept on the phone. While it cannot be loaded, the vendor of the item stays as it is.
 */
public class VendorSpinner {

    private final Fragment screen;
    private final Spinner view;
    private final Erp erp;
    private final List<JSONObject> vendors = new ArrayList<>();
    private String chosen;
    private boolean loaded;

    public VendorSpinner(Fragment screen, Spinner view, @Nullable String chosen) {
        this.screen = screen;
        this.view = view;
        this.chosen = chosen;
        this.erp = Erp.get(screen.requireContext());
        load();
    }

    /** Id of the supplier in the ERP, or null. */
    @Nullable
    public String chosen() { return chosen; }

    /** Chooses one without a tap: the vendor of the last item. */
    public void choose(@Nullable String vendorId) {
        chosen = vendorId;
        if (loaded) show();
    }

    /** "Ramesh Jewels (9822222222)" */
    public static String label(JSONObject vendor) {
        String mobile = Json.str(vendor, "mobile", "");
        return Json.str(vendor, "name", "") + (mobile.isEmpty() ? "" : " (" + mobile + ")");
    }

    private void load() {
        rows(chosen == null ? "Loading vendors…" : "Loading the vendor…");
        view.setEnabled(false);
        erp.run(() -> erp.api.suppliers(), new Erp.Callback<List<JSONObject>>() {
            @Override
            public void onDone(List<JSONObject> found) {
                if (!screen.isAdded()) return;
                vendors.clear();
                for (JSONObject v : found) if (v.optBoolean("active", true) || Json.str(v, "_id", "").equals(chosen)) vendors.add(v);
                loaded = true;
                show();
            }

            @Override
            public void onError(String message) {
                if (screen.isAdded()) rows("Vendors not loaded: " + message);
            }
        });
    }

    private void rows(String... names) {
        ArrayAdapter<String> a = new ArrayAdapter<>(screen.requireContext(), android.R.layout.simple_spinner_item, names);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        view.setAdapter(a);
    }

    private void show() {
        String[] names = new String[vendors.size() + 2];
        names[0] = "None";
        int at = 0;
        for (int i = 0; i < vendors.size(); i++) {
            names[i + 1] = label(vendors.get(i));
            if (Json.str(vendors.get(i), "_id", "").equals(chosen)) at = i + 1;
        }
        names[names.length - 1] = "+ Add new vendor…";
        rows(names);
        view.setSelection(at);
        view.setEnabled(true);
        view.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View row, int position, long id) {
                if (position <= vendors.size()) {
                    chosen = position == 0 ? null : Json.str(vendors.get(position - 1), "_id");
                    return;
                }
                show();                                               // back to what was chosen, until the new one is saved
                askNew();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private void askNew() {
        int pad = (int) (20 * screen.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(screen.requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        final EditText name = new EditText(screen.requireContext()), mobile = new EditText(screen.requireContext());
        name.setHint(R.string.vendor_name);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        mobile.setHint(R.string.vendor_mobile);
        mobile.setInputType(InputType.TYPE_CLASS_PHONE);
        box.addView(name);
        box.addView(mobile);
        final AlertDialog ask = new AlertDialog.Builder(screen.requireContext()).setTitle(R.string.new_vendor).setView(box)
                .setPositiveButton(R.string.save_item, null).setNegativeButton(R.string.cancel, null).create();
        ask.setOnShowListener(d -> ask.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String typed = name.getText().toString().trim(), number = mobile.getText().toString().trim();
            if (typed.length() < 2) {
                name.setError("At least 2 letters");
                return;
            }
            if (!number.isEmpty() && !number.matches("[6-9]\\d{9}")) {
                mobile.setError("Enter a 10-digit mobile number, or leave it empty");
                return;
            }
            v.setEnabled(false);
            erp.run(() -> erp.api.addSupplier(typed, number), new Erp.Callback<JSONObject>() {
                @Override
                public void onDone(JSONObject saved) {
                    if (!screen.isAdded()) return;
                    ask.dismiss();
                    vendors.add(0, saved);
                    chosen = Json.str(saved, "_id");
                    show();
                }

                @Override
                public void onError(String message) {
                    if (!screen.isAdded()) return;
                    v.setEnabled(true);
                    Toast.makeText(screen.requireContext(), message, Toast.LENGTH_LONG).show();
                }
            });
        }));
        ask.show();
    }
}
