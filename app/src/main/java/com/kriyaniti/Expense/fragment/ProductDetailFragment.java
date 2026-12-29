package com.kriyaniti.Expense.fragment;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.adapter.ImageAdapter;
import com.kriyaniti.Expense.billing.CartActions;
import com.kriyaniti.Expense.database.DatabaseHelper;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Json;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.model.Item;
import com.kriyaniti.Expense.utils.PrintText;
import com.kriyaniti.Expense.utils.QuickAddItemHelper;
import com.kriyaniti.Expense.utils.Sharing;
import com.kriyaniti.Expense.utils.ShopPrinter;
import com.kriyaniti.Expense.utils.VendorSpinner;

import org.json.JSONObject;

public class ProductDetailFragment extends Fragment {

    private static final String ITEM_ID = "item_id";

    private int itemId, shownImage;
    private Item item;
    private QuickAddItemHelper editHelper;

    public static ProductDetailFragment newInstance(int itemId) {
        ProductDetailFragment f = new ProductDetailFragment();
        Bundle args = new Bundle();
        args.putInt(ITEM_ID, itemId);
        f.setArguments(args);
        return f;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        View root = inflater.inflate(R.layout.fragment_product_detail, container, false);
        itemId = requireArguments().getInt(ITEM_ID);
        final Erp erp = Erp.get(requireContext());

        root.findViewById(R.id.btnAddToCart).setOnClickListener(v -> {
            if (item != null) CartActions.add(requireContext(), item.erp_id);
        });
        root.findViewById(R.id.btn_share).setOnClickListener(v -> {
            if (item != null) Sharing.photos(requireContext(), item.images, Sharing.message(item));
        });
        root.findViewById(R.id.btn_print_tag).setOnClickListener(v -> {
            if (item != null) ShopPrinter.print(requireContext(), PrintText.tag(item));
        });
        int forOwner = erp.session.isOwnerOrAdmin() ? View.VISIBLE : View.GONE;
        View edit = root.findViewById(R.id.btn_edit_item), remove = root.findViewById(R.id.btn_remove_item);
        edit.setVisibility(forOwner);
        remove.setVisibility(forOwner);
        edit.setOnClickListener(v -> {
            if (item == null) return;
            editHelper = new QuickAddItemHelper(this, () -> show(getView()));
            editHelper.showEdit(item);
        });
        remove.setOnClickListener(v -> askRemove());
        show(root);
        return root;
    }

    private void show(View root) {
        if (root == null || !isAdded()) return;
        item = DatabaseHelper.get(requireContext()).getItem(itemId);
        if (item == null) {
            Toast.makeText(requireContext(), "This item is no longer in the ERP", Toast.LENGTH_SHORT).show();
            root.setVisibility(View.GONE);
            return;
        }
        ((TextView) root.findViewById(R.id.txtName)).setText(item.name);
        ((TextView) root.findViewById(R.id.txtStock)).setText(CartActions.stockText(item));
        ((TextView) root.findViewById(R.id.txtPrice)).setText(CartActions.priceText(requireContext(), item));
        boolean described = item.description != null && !item.description.trim().isEmpty();
        TextView description = root.findViewById(R.id.txtDescription);
        description.setText(item.description);
        description.setVisibility(described ? View.VISIBLE : View.GONE);
        root.findViewById(R.id.txtDescriptionTitle).setVisibility(described ? View.VISIBLE : View.GONE);
        String details = "SKU: " + item.sku + "\nMetal: " + item.metalName() + "\nPurity: " + item.purityName()
                + "\nGross weight: " + Money.grams(item.gross_mg) + "\nNet weight: " + Money.grams(item.net_mg) + "\nCategory: " + item.categoryText();
        final TextView detailsView = root.findViewById(R.id.txtDetails);
        detailsView.setText(details);
        if (item.vendor_erp_id != null && Erp.get(requireContext()).session.isOwnerOrAdmin()) showVendor(detailsView, details);

        final ImageView main = root.findViewById(R.id.imgMain);
        shownImage = 0;
        showImage(main);
        RecyclerView strip = root.findViewById(R.id.recyclerImages);
        strip.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        strip.setAdapter(new ImageAdapter(requireContext(), item.images, position -> {
            shownImage = position;
            showImage(main);
        }));
        strip.setVisibility(item.images.size() > 1 ? View.VISIBLE : View.GONE);
        main.setOnClickListener(v -> {
            if (item.images.isEmpty()) return;
            requireActivity().getSupportFragmentManager().beginTransaction()
                    .add(android.R.id.content, FullScreenImageFragment.newInstance(item.images, shownImage, Sharing.message(item)))
                    .addToBackStack(null).commit();
        });
    }

    /** The vendor's name is only in the ERP, so it is added when the ERP answers. */
    private void showVendor(final TextView view, final String details) {
        final Item shown = item;
        final Erp erp = Erp.get(requireContext());
        erp.run(() -> erp.api.get("/products/" + shown.erp_id), new Erp.Callback<JSONObject>() {
            @Override
            public void onDone(JSONObject product) {
                JSONObject vendor = product.optJSONObject("vendor");
                if (vendor != null && isAdded() && item == shown) view.setText(details + "\nVendor: " + VendorSpinner.label(vendor));
            }

            @Override
            public void onError(String message) {}                    // without internet the page is complete except for this line
        });
    }

    private void showImage(ImageView main) {
        String url = item.images.isEmpty() ? null : item.images.get(shownImage);
        Glide.with(main).load(url).placeholder(R.drawable.app_icon).error(R.drawable.app_icon).diskCacheStrategy(DiskCacheStrategy.ALL).into(main);
    }

    private void askRemove() {
        if (item == null) return;
        final Item target = item;
        new AlertDialog.Builder(requireContext()).setTitle("Remove " + target.name + "?")
                .setMessage("It will be switched off in the ERP, for all branches. Old bills keep it, and it can be switched on again in the ERP.")
                .setPositiveButton(R.string.remove_item, (d, w) -> remove(target)).setNegativeButton(R.string.cancel, null).show();
    }

    private void remove(final Item target) {
        final Erp erp = Erp.get(requireContext());
        erp.run(() -> erp.api.patch("/products/" + target.erp_id, Json.obj("active", false)), new Erp.Callback<JSONObject>() {
            @Override
            public void onDone(JSONObject product) {
                erp.db.saveProductNow(product);
                if (isAdded()) requireActivity().getSupportFragmentManager().popBackStack();
            }

            @Override
            public void onError(String message) {
                if (isAdded()) Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (editHelper != null && editHelper.onActivityResult(requestCode, resultCode, data)) return;
        super.onActivityResult(requestCode, resultCode, data);
    }
}
