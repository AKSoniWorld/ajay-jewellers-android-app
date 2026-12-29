package com.kriyaniti.Expense.fragment;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.budiyev.android.codescanner.CodeScanner;
import com.budiyev.android.codescanner.CodeScannerView;
import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.adapter.CartAdapter;
import com.kriyaniti.Expense.billing.BillDialog;
import com.kriyaniti.Expense.billing.CartActions;
import com.kriyaniti.Expense.billing.NewItemDialog;
import com.kriyaniti.Expense.database.DatabaseHelper;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.model.Item;
import com.kriyaniti.Expense.utils.Photo;
import com.kriyaniti.Expense.utils.PhotoPicker;

import java.util.ArrayList;
import java.util.List;

/** Sell: scan or search items into the cart, then make the bill. */
public class FragmentSalesDashboard extends Fragment implements Erp.SyncListener {

    private DatabaseHelper db;
    private CodeScanner scanner;
    private View scannerLayout, sellLayout, emptyText, billingButton;
    private RecyclerView list;
    private AutoCompleteTextView search;
    private final PhotoPicker picker = new PhotoPicker(this, this::upload);
    private String photoFor;                                          // the item whose photo is being taken

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_sales_dashboard, container, false);
        db = DatabaseHelper.get(requireContext());
        scannerLayout = root.findViewById(R.id.constraintlayout);
        sellLayout = root.findViewById(R.id.sell_layout);
        emptyText = root.findViewById(R.id.empty_text);
        list = root.findViewById(R.id.recyclerview);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));

        CodeScannerView scannerView = root.findViewById(R.id.scanner_view);
        scanner = new CodeScanner(requireContext(), scannerView);
        scanner.setDecodeCallback(result -> {
            final String code = result.getText();
            if (getActivity() != null) getActivity().runOnUiThread(() -> onScanned(code));
        });
        root.findViewById(R.id.btn_scan).setOnClickListener(v -> openScanner());

        search = root.findViewById(R.id.item_search);
        search.setThreshold(2);
        search.setOnItemClickListener((parent, view, position, id) -> addByCode(skuOf(String.valueOf(parent.getItemAtPosition(position)))));
        search.setOnEditorActionListener((v, action, event) -> {         // also what a handheld QR scanner does: types the code and presses Enter
            boolean enter = action == EditorInfo.IME_ACTION_DONE || action == EditorInfo.IME_NULL && event != null && event.getAction() == android.view.KeyEvent.ACTION_DOWN;
            if (enter && !search.getText().toString().trim().isEmpty()) addByCode(skuOf(search.getText().toString()));
            return enter;
        });

        root.findViewById(R.id.btn_new_item).setOnClickListener(v -> new NewItemDialog(requireContext(), null, this::refresh).show());
        billingButton = root.findViewById(R.id.btn_billing);
        billingButton.setOnClickListener(v -> new BillDialog(requireContext(), this::refresh).show());
        fillSearch();
        refresh();
        return root;
    }

    // ---- "Gold ring · G-000012" in the search list ----

    private void fillSearch() {
        List<String> rows = new ArrayList<>();
        for (Item i : db.searchItems("", true, 20000)) rows.add(i.name + " · " + i.sku);
        search.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_dropdown_item_1line, rows));
    }

    private static String skuOf(String row) {
        int at = row.lastIndexOf(" · ");
        return at < 0 ? row : row.substring(at + 3);
    }

    private void addByCode(String code) {
        search.setText("");
        Item i = db.getItemByCode(code);
        if (i == null) {
            Toast.makeText(requireContext(), "No item with code " + code.trim(), Toast.LENGTH_LONG).show();
            return;
        }
        CartActions.add(requireContext(), i.erp_id);
        refresh();
    }

    // ---- scanner ----

    private void openScanner() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
            return;
        }
        sellLayout.setVisibility(View.GONE);
        scannerLayout.setVisibility(View.VISIBLE);
        scanner.startPreview();
    }

    private void onScanned(String code) {
        if (!isAdded() || getView() == null) return;
        closeScanner();
        addByCode(code == null ? "" : code);
    }

    private void closeScanner() {
        scanner.stopPreview();
        scannerLayout.setVisibility(View.GONE);
        sellLayout.setVisibility(View.VISIBLE);
    }

    // ---- cart ----

    private void refresh() {
        if (!isAdded() || getView() == null && list == null) return;
        ArrayList<Item> cart = db.getCart();
        list.setAdapter(new CartAdapter(requireContext(), cart, new CartAdapter.Listener() {
            @Override
            public void onQty(Item item, int qty) {
                db.setCartQty(item.erp_id, qty);
                refresh();
            }

            @Override
            public void onPhoto(Item item) { askPhoto(item); }

            @Override
            public void onDetails(Item item) { new NewItemDialog(requireContext(), item, FragmentSalesDashboard.this::refresh).show(); }
        }));
        emptyText.setVisibility(cart.isEmpty() ? View.VISIBLE : View.GONE);
        billingButton.setVisibility(cart.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ---- a photo for this bill only ----

    private void askPhoto(final Item item) {
        photoFor = item.erp_id;
        if (item.bill_photo == null) {
            picker.ask();
            return;
        }
        new AlertDialog.Builder(requireContext()).setTitle("Photo of " + item.name)
                .setItems(new String[]{"Take another photo", item.typed != null || item.images.isEmpty() ? "No photo" : "Use the item's own photo"}, (d, at) -> {
                    if (at == 0) {
                        picker.ask();
                        return;
                    }
                    db.setCartPhoto(item.erp_id, null);
                    refresh();
                }).show();
    }

    private void upload(final Uri picture) {
        final String id = photoFor;
        if (id == null) return;
        final Context app = requireContext().getApplicationContext();
        final Erp erp = Erp.get(app);
        Toast.makeText(app, "Sending the photo…", Toast.LENGTH_SHORT).show();
        erp.run(() -> erp.api.uploadPhoto(Photo.prepare(app, picture)), new Erp.Callback<String>() {
            @Override
            public void onDone(String address) {
                erp.db.setCartPhoto(id, address);
                Toast.makeText(app, "The photo is on this bill", Toast.LENGTH_SHORT).show();
                refresh();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(app, "The photo was not added: " + message + " The bill can be made without it.", Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (!picker.onActivityResult(requestCode, resultCode, data)) super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onSyncChanged() {
        if (!isAdded() || Erp.get(requireContext()).isSyncing()) return;
        refresh();
        if (search.getText().length() == 0) fillSearch();
    }

    @Override
    public void onResume() {
        super.onResume();
        Erp.get(requireContext()).addListener(this);
        refresh();
    }

    @Override
    public void onPause() {
        Erp.get(requireContext()).removeListener(this);
        closeScanner();
        scanner.releaseResources();
        super.onPause();
    }
}
