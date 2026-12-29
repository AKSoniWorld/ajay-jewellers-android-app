package com.kriyaniti.Expense.fragment;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.adapter.CatalogMixedAdapter;
import com.kriyaniti.Expense.billing.CartActions;
import com.kriyaniti.Expense.database.DatabaseHelper;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.model.Category;
import com.kriyaniti.Expense.model.Item;
import com.kriyaniti.Expense.utils.QuickAddItemHelper;
import com.kriyaniti.Expense.utils.Sharing;

import java.util.ArrayList;
import java.util.List;

/** One category: its sub-categories and the items in none of them, or all its items when the switch is on. One sub-category: its items. */
public class FragmentCatalog extends Fragment implements Erp.SyncListener {

    private static final String CATEGORY = "category", SUB_CATEGORY = "sub_category", METAL = "metal", GROUP = "group";

    private DatabaseHelper db;
    private Category category, subCategory;
    private String metal, group;
    private boolean showItems;
    private RecyclerView list;
    private QuickAddItemHelper addHelper;

    /** group: only what is for ladies, gents and so on; null = all. */
    public static FragmentCatalog newInstance(Category category, @Nullable Category subCategory, String metal, @Nullable String group) {
        FragmentCatalog f = new FragmentCatalog();
        Bundle args = new Bundle();
        args.putSerializable(CATEGORY, category);
        args.putSerializable(SUB_CATEGORY, subCategory);
        args.putString(METAL, metal);
        args.putString(GROUP, group);
        f.setArguments(args);
        return f;
    }

    @Override
    public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        Bundle args = requireArguments();
        category = (Category) args.getSerializable(CATEGORY);
        subCategory = (Category) args.getSerializable(SUB_CATEGORY);
        metal = args.getString(METAL, "GOLD");
        group = args.getString(GROUP);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        View root = inflater.inflate(R.layout.fragment_catalog, container, false);
        db = DatabaseHelper.get(requireContext());
        list = root.findViewById(R.id.recyclerCatalog);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));

        SwitchCompat toggle = root.findViewById(R.id.catalog_toggle_switch);
        root.findViewById(R.id.catalog_toggle_group).setVisibility(subCategory == null ? View.VISIBLE : View.GONE);
        toggle.setText("Show all items");
        toggle.setChecked(showItems);
        toggle.setOnCheckedChangeListener((v, on) -> {
            showItems = on;
            refresh(getView());
        });

        SwipeRefreshLayout swipe = root.findViewById(R.id.swipe_refresh_layout);
        swipe.setOnRefreshListener(() -> {
            Erp.get(requireContext()).syncNow();
            swipe.setRefreshing(false);
        });

        View add = root.findViewById(R.id.add_item_fab);
        add.setVisibility(Erp.get(requireContext()).session.isOwnerOrAdmin() ? View.VISIBLE : View.GONE);   // staff may not add items in the ERP
        add.setOnClickListener(v -> {
            addHelper = new QuickAddItemHelper(this, () -> refresh(getView()));
            addHelper.showAdd(category.erp_id, subCategory == null ? null : subCategory.erp_id, metal, group);
        });
        refresh(root);
        return root;
    }

    private void refresh(View root) {
        if (root == null || !isAdded()) return;
        List<CatalogMixedAdapter.CatalogEntry> entries = new ArrayList<>();
        if (subCategory == null && !showItems) {
            for (Category s : db.getSubCategoriesOf(category.erp_id, metal, group)) entries.add(CatalogMixedAdapter.CatalogEntry.subCategory(s));
            for (Item i : db.getItemsWithoutSubCategory(category.erp_id, metal, group)) entries.add(CatalogMixedAdapter.CatalogEntry.item(i));
        } else {
            ArrayList<Item> items = subCategory != null ? db.getItemsInSubCategory(subCategory.erp_id, metal, group) : db.getItemsInCategory(category.erp_id, metal, group);
            for (Item i : items) entries.add(CatalogMixedAdapter.CatalogEntry.item(i));
        }
        root.findViewById(R.id.no_item_layout).setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
        root.findViewById(R.id.swipe_refresh_layout).setVisibility(entries.isEmpty() ? View.GONE : View.VISIBLE);

        CatalogMixedAdapter adapter = new CatalogMixedAdapter(requireContext(), entries);
        adapter.setOnCatalogClickListener(new CatalogMixedAdapter.OnCatalogClickListener() {
            @Override
            public void onSubCategoryClick(Category s) { open(newInstance(category, s, metal, group)); }

            @Override
            public void onAddToCart(Item item) { CartActions.add(requireContext(), item.erp_id); }

            @Override
            public void onShare(Item item) { Sharing.photos(requireContext(), item.images, Sharing.message(item)); }

            @Override
            public void onItemClick(Item item) { open(ProductDetailFragment.newInstance(item.item_id)); }
        });
        list.setAdapter(adapter);
    }

    private void open(Fragment f) {
        requireActivity().getSupportFragmentManager().beginTransaction().replace(R.id.frame_container, f).addToBackStack(null).commit();
    }

    @Override
    public void onSyncChanged() {
        // Refresh only at the top, so the list does not jump while someone is browsing.
        if (isAdded() && !Erp.get(requireContext()).isSyncing() && !list.canScrollVertically(-1)) refresh(getView());
    }

    @Override
    public void onResume() {
        super.onResume();
        Erp.get(requireContext()).addListener(this);
    }

    @Override
    public void onPause() {
        Erp.get(requireContext()).removeListener(this);
        super.onPause();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (addHelper != null && addHelper.onActivityResult(requestCode, resultCode, data)) return;
        super.onActivityResult(requestCode, resultCode, data);
    }
}
