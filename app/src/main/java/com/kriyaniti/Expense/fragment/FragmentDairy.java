package com.kriyaniti.Expense.fragment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.adapter.SchemeAdapter;
import com.kriyaniti.Expense.billing.InstalmentDialog;
import com.kriyaniti.Expense.billing.NewSchemeDialog;
import com.kriyaniti.Expense.erp.Dairy;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.model.Customer;
import com.kriyaniti.Expense.utils.ListScreen;

import java.util.List;

/** Dairy savings: the schemes of this branch, or all schemes of one customer. They are on the phone, so this works without internet too. */
public class FragmentDairy extends Fragment implements Erp.SyncListener {

    private static final int LIMIT = 300;

    private Erp erp;
    private RecyclerView list;
    private EditText search;
    private Customer customer;                  // null: the whole branch

    public static FragmentDairy ofCustomer(Customer c) {
        FragmentDairy f = new FragmentDairy();
        Bundle b = new Bundle();
        b.putSerializable("customer", c);
        f.setArguments(b);
        return f;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        View root = inflater.inflate(R.layout.fragment_dairy, container, false);
        erp = Erp.get(requireContext());
        customer = getArguments() == null ? null : (Customer) getArguments().getSerializable("customer");
        list = root.findViewById(R.id.recyclerview);
        ListScreen.setUp(root, list);
        search = root.findViewById(R.id.search);
        TextView whose = root.findViewById(R.id.dairy_customer);
        search.setVisibility(customer == null ? View.VISIBLE : View.GONE);
        whose.setVisibility(customer == null ? View.GONE : View.VISIBLE);
        if (customer != null) whose.setText("Dairy savings of " + customer.name);
        ListScreen.onType(search, text -> refresh(getView()));
        View add = root.findViewById(R.id.fab_add);
        add.setVisibility(erp.session.isOwnerOrAdmin() ? View.VISIBLE : View.GONE);
        add.setOnClickListener(v -> NewSchemeDialog.open(requireContext(), customer, this::open));
        refresh(root);
        return root;
    }

    private void open(String schemeId) {
        if (isAdded()) requireActivity().getSupportFragmentManager().beginTransaction()
                .replace(R.id.frame_container, FragmentScheme.newInstance(schemeId)).addToBackStack(null).commit();
    }

    private void refresh(View root) {
        if (root == null || !isAdded()) return;
        String text = search.getText().toString();
        List<Dairy.Scheme> schemes = customer == null ? erp.db.searchSchemes(text, erp.session.branchId(), LIMIT) : erp.db.getSchemesOf(customer.erp_id);
        list.setAdapter(new SchemeAdapter(requireContext(), schemes, erp.session.erpNow(), new SchemeAdapter.Listener() {
            @Override
            public void onOpen(Dairy.Scheme s) { open(s.id); }

            @Override
            public void onCollect(Dairy.Scheme s) { InstalmentDialog.open(requireContext(), s, () -> refresh(getView())); }
        }));
        ListScreen.showEmpty(root, schemes.isEmpty(), customer != null ? "No dairy scheme yet" : text.isEmpty() ? "No dairy schemes of this branch on this phone yet.\nPull down to download them from the ERP." : "No scheme matches");
    }

    @Override
    public void onSyncChanged() {
        if (isAdded() && !erp.isSyncing() && !list.canScrollVertically(-1)) refresh(getView());
    }

    @Override
    public void onResume() {
        super.onResume();
        erp.addListener(this);
        refresh(getView());
    }

    @Override
    public void onPause() {
        erp.removeListener(this);
        super.onPause();
    }
}
