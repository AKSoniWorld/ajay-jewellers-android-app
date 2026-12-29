package com.kriyaniti.Expense.fragment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.adapter.CatalogCategoryAdapter;
import com.kriyaniti.Expense.database.DatabaseHelper;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.model.Category;
import com.kriyaniti.Expense.utils.ListScreen;

import java.util.ArrayList;

/** Catalogue start page: the ERP's categories that hold gold, silver or diamond items. */
public class FragmentHomeDashboard extends Fragment implements Erp.SyncListener {

    private static final String METAL = "metal";

    private DatabaseHelper db;
    private RecyclerView list;
    private String metal = "GOLD";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        View root = inflater.inflate(R.layout.fragment_home_dashboard, container, false);
        db = DatabaseHelper.get(requireContext());
        if (state != null) metal = state.getString(METAL, metal);
        list = root.findViewById(R.id.categoryRecyclerView);
        ListScreen.setUp(root, list);
        RadioGroup group = root.findViewById(R.id.metal_group);
        group.check("SILVER".equals(metal) ? R.id.metal_silver : "DIAMOND".equals(metal) ? R.id.metal_diamond : R.id.metal_gold);
        group.setOnCheckedChangeListener((g, id) -> {
            metal = id == R.id.metal_silver ? "SILVER" : id == R.id.metal_diamond ? "DIAMOND" : "GOLD";
            refresh(getView());
        });
        refresh(root);
        return root;
    }

    private void refresh(View root) {
        if (root == null || !isAdded()) return;
        ArrayList<Category> categories = db.getCategoriesWithItems(metal);
        CatalogCategoryAdapter adapter = new CatalogCategoryAdapter(requireContext(), categories);
        adapter.setOnItemClickListener((category, position) -> requireActivity().getSupportFragmentManager().beginTransaction()
                .replace(R.id.frame_container, FragmentCatalog.newInstance(category, null, metal)).addToBackStack(null).commit());
        list.setAdapter(adapter);
        ListScreen.showEmpty(root, categories.isEmpty(), db.countItems() == 0
                ? "No items on this phone yet.\nPull down to download them from the ERP." : "No items here yet");
    }

    @Override
    public void onSyncChanged() {
        if (isAdded() && !Erp.get(requireContext()).isSyncing()) refresh(getView());
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(METAL, metal);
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
}
