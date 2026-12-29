package com.kriyaniti.Expense.fragment;

import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Json;
import com.kriyaniti.Expense.model.Category;
import com.kriyaniti.Expense.utils.ListScreen;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The ERP's categories with their sub-categories underneath. Owners and admins can add and rename; pictures are chosen in the ERP's web panel. */
public class FragmentCategory extends Fragment implements Erp.SyncListener {

    public interface OnSaved { void saved(Category category); }

    private Erp erp;
    private RecyclerView list;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        View root = inflater.inflate(R.layout.fragment_category, container, false);
        erp = Erp.get(requireContext());
        list = root.findViewById(R.id.recyclerview);
        ListScreen.setUp(root, list);
        View add = root.findViewById(R.id.fab_add);
        add.setVisibility(erp.session.isOwnerOrAdmin() ? View.VISIBLE : View.GONE);
        add.setOnClickListener(v -> askName(this, "New category", null, null, c -> {
            refresh(getView());
            Toast.makeText(requireContext(), "Saved. Tick in the ERP, under Categories, where it is offered.", Toast.LENGTH_LONG).show();
        }));
        refresh(root);
        return root;
    }

    private void refresh(View root) {
        if (root == null || !isAdded()) return;
        List<Category> rows = new ArrayList<>();
        for (Category c : erp.db.getCategories(null)) {
            rows.add(c);
            rows.addAll(erp.db.getCategories(c.erp_id));
        }
        list.setAdapter(new Rows(rows));
        ListScreen.showEmpty(root, rows.isEmpty(), "No categories yet");
    }

    /**
     * Asks for a name and saves it in the ERP.
     * existing = null → new category, under parentId when given; otherwise renames existing.
     */
    public static void askName(final Fragment screen, String title, @Nullable final String parentId, @Nullable final Category existing, final OnSaved onSaved) {
        askName(screen, title, parentId, existing, null, onSaved);
    }

    /** place: where a new one is offered, such as SILVER-LADIES. When the ERP has one of this name already, it is offered there too. */
    public static void askName(final Fragment screen, String title, @Nullable final String parentId, @Nullable final Category existing, @Nullable final String place, final OnSaved onSaved) {
        final Erp erp = Erp.get(screen.requireContext());
        int pad = (int) (20 * screen.getResources().getDisplayMetrics().density);
        FrameLayout box = new FrameLayout(screen.requireContext());
        box.setPadding(pad, pad / 2, pad, 0);
        final EditText name = new EditText(screen.requireContext());
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        if (existing != null) name.setText(existing.name);
        box.addView(name);
        final AlertDialog ask = new AlertDialog.Builder(screen.requireContext()).setTitle(title).setView(box)
                .setPositiveButton(R.string.save_item, null).setNegativeButton(R.string.cancel, null).create();
        ask.setOnShowListener(d -> ask.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String typed = name.getText().toString().trim();
            if (typed.length() < 2) {
                name.setError("At least 2 letters");
                return;
            }
            v.setEnabled(false);
            erp.run(() -> {
                if (existing != null) return erp.api.patch("/categories/" + existing.erp_id, Json.obj("name", typed));
                JSONObject body = Json.obj("name", typed);
                if (place != null) Json.put(body, "places", new JSONArray(Collections.singletonList(place)));
                if (parentId == null) return erp.api.post("/categories", body);
                Json.put(body, "categoryId", parentId);
                return erp.api.post("/subcategories", body);
            }, new Erp.Callback<JSONObject>() {
                @Override
                public void onDone(JSONObject saved) {
                    erp.db.saveCategoryNow(saved);
                    if (!screen.isAdded()) return;
                    ask.dismiss();
                    Category c = new Category();
                    c.erp_id = Json.str(saved, "_id");
                    c.parent_erp_id = Json.str(saved, "parentId");
                    c.name = Json.str(saved, "name", typed);
                    onSaved.saved(c);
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

    private class Rows extends RecyclerView.Adapter<RowHolder> {
        private final List<Category> rows;

        Rows(List<Category> rows) { this.rows = rows; }

        @NonNull
        @Override
        public RowHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new RowHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.category_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RowHolder h, int position) {
            final Category c = rows.get(position);
            boolean top = c.parent_erp_id == null, owner = erp.session.isOwnerOrAdmin();
            int pad = (int) (10 * getResources().getDisplayMetrics().density);
            h.layout.setPadding(top ? pad : pad * 3, pad, pad, pad);
            h.name.setText(c.name);
            Glide.with(h.image).load(c.img_url).placeholder(R.drawable.sample_image).error(R.drawable.sample_image).into(h.image);
            h.count.setText(c.item_count == 1 ? "1 item" : c.item_count + " items");
            h.add.setVisibility(top && owner ? View.VISIBLE : View.GONE);
            h.edit.setVisibility(owner ? View.VISIBLE : View.GONE);
            h.add.setOnClickListener(v -> askName(FragmentCategory.this, "New sub-category in " + c.name, c.erp_id, null, x -> refresh(getView())));
            h.edit.setOnClickListener(v -> askName(FragmentCategory.this, "Rename", null, c, x -> refresh(getView())));
        }

        @Override
        public int getItemCount() { return rows.size(); }
    }

    private static class RowHolder extends RecyclerView.ViewHolder {
        final View layout, add, edit;
        final TextView name, count;
        final ImageView image;

        RowHolder(@NonNull View v) {
            super(v);
            layout = v.findViewById(R.id.category_layout);
            add = v.findViewById(R.id.category_add);
            edit = v.findViewById(R.id.category_edit);
            name = v.findViewById(R.id.category_name);
            count = v.findViewById(R.id.category_count);
            image = v.findViewById(R.id.category_image);
        }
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
}
