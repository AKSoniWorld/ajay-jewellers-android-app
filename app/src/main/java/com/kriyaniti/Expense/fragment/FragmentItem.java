package com.kriyaniti.Expense.fragment;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.adapter.ItemAdapter;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.model.Item;
import com.kriyaniti.Expense.utils.ListScreen;
import com.kriyaniti.Expense.utils.QuickAddItemHelper;

import java.util.ArrayList;

/** All ERP items with search. Owners and admins can add new ones. */
public class FragmentItem extends Fragment implements Erp.SyncListener {

    private static final int LIMIT = 300;

    private Erp erp;
    private RecyclerView list;
    private EditText search;
    private QuickAddItemHelper addHelper;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        View root = inflater.inflate(R.layout.fragment_item, container, false);
        erp = Erp.get(requireContext());
        list = root.findViewById(R.id.recyclerview);
        ListScreen.setUp(root, list);
        search = root.findViewById(R.id.search);
        ListScreen.onType(search, text -> refresh(getView()));
        View add = root.findViewById(R.id.fab_add);
        add.setVisibility(erp.session.isOwnerOrAdmin() ? View.VISIBLE : View.GONE);
        add.setOnClickListener(v -> {
            addHelper = new QuickAddItemHelper(this, () -> refresh(getView()));
            addHelper.showAdd(null, null, null, null);
        });
        refresh(root);
        return root;
    }

    private void refresh(View root) {
        if (root == null || !isAdded()) return;
        ArrayList<Item> items = erp.db.searchItems(search.getText().toString(), false, LIMIT);
        list.setAdapter(new ItemAdapter(requireContext(), items, item -> requireActivity().getSupportFragmentManager().beginTransaction()
                .replace(R.id.frame_container, ProductDetailFragment.newInstance(item.item_id)).addToBackStack(null).commit()));
        ListScreen.showEmpty(root, items.isEmpty(), search.getText().length() > 0 ? "No item matches" : "No items on this phone yet.\nPull down to download them from the ERP.");
    }

    @Override
    public void onSyncChanged() {
        if (isAdded() && !erp.isSyncing() && !list.canScrollVertically(-1)) refresh(getView());
    }

    @Override
    public void onResume() {
        super.onResume();
        erp.addListener(this);
    }

    @Override
    public void onPause() {
        erp.removeListener(this);
        super.onPause();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (addHelper != null && addHelper.onActivityResult(requestCode, resultCode, data)) return;
        super.onActivityResult(requestCode, resultCode, data);
    }
}
