package com.kriyaniti.Expense.utils;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;

/** The parts every list screen shares: pull down to sync, "nothing here" text and the search box. */
public final class ListScreen {

    public interface OnText { void changed(String text); }

    private ListScreen() {}

    public static void setUp(View root, final RecyclerView list) {
        list.setLayoutManager(new LinearLayoutManager(root.getContext()));
        final SwipeRefreshLayout swipe = root.findViewById(R.id.swipe_refresh_layout);
        swipe.setOnChildScrollUpCallback((parent, child) -> list.canScrollVertically(-1));
        swipe.setOnRefreshListener(() -> {
            Erp.get(root.getContext()).syncNow();
            swipe.setRefreshing(false);                          // progress shows in the status line at the top
        });
    }

    public static void showEmpty(View root, boolean empty, String text) {
        TextView t = root.findViewById(R.id.empty_text);
        t.setText(text);
        t.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    public static void onType(EditText box, final OnText listener) {
        box.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                listener.changed(s.toString());
            }
        });
    }
}
