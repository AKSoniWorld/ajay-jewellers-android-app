package com.kriyaniti.Expense.fragment;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.billing.ReturnDialog;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.ErpApi;
import com.kriyaniti.Expense.erp.ItemReturn;
import com.kriyaniti.Expense.erp.Json;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.Sale;
import com.kriyaniti.Expense.model.WaitingBill;
import com.kriyaniti.Expense.utils.ListScreen;
import com.kriyaniti.Expense.utils.Sharing;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Bills of this branch: first those still on this phone, with dairy instalments, then the ERP's own list (also bills made at the counter). */
public class FragmentBills extends Fragment implements Erp.SyncListener {

    private static final int PAGE = 30;

    private Erp erp;
    private RecyclerView list;
    private EditText search;
    private final Rows rows = new Rows();
    private final Handler later = new Handler(Looper.getMainLooper());
    private int page, request;
    private boolean more, loading;
    private int lastWaiting = -1;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        View root = inflater.inflate(R.layout.fragment_bills, container, false);
        erp = Erp.get(requireContext());
        list = root.findViewById(R.id.recyclerview);
        ListScreen.setUp(root, list);
        list.setAdapter(rows);
        androidx.swiperefreshlayout.widget.SwipeRefreshLayout swipe = root.findViewById(R.id.swipe_refresh_layout);
        swipe.setOnRefreshListener(() -> {
            swipe.setRefreshing(false);
            erp.syncNow();
            load(true);
        });
        search = root.findViewById(R.id.search);
        ListScreen.onType(search, text -> {
            later.removeCallbacksAndMessages(null);
            later.postDelayed(() -> load(true), 400);
        });
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView v, int dx, int dy) {
                if (dy > 0 && more && !loading && !v.canScrollVertically(1)) load(false);
            }
        });
        return root;
    }

    private void load(boolean fromStart) {
        if (!isAdded()) return;
        if (fromStart) page = 0;
        final int mine = ++request, wanted = page + 1;
        loading = true;
        if (fromStart) {
            rows.waiting = search.getText().length() == 0 ? erp.db.getWaitingBills() : new ArrayList<WaitingBill>();
            rows.notifyDataSetChanged();
        }
        String branch = erp.session.branchId(), q = search.getText().toString().trim();
        final String path = "/pos/invoices?status=FINAL&limit=" + PAGE + "&page=" + wanted + (branch == null ? "" : "&branchId=" + branch)
                + (q.isEmpty() ? "" : "&q=" + ErpApi.q(q));
        erp.run(() -> erp.api.get(path), new Erp.Callback<JSONObject>() {
            @Override
            public void onDone(JSONObject r) {
                if (mine != request || !isAdded()) return;
                loading = false;
                if (wanted == 1) rows.invoices.clear();
                JSONArray items = Json.arr(r, "items");
                for (int i = 0; i < items.length(); i++) if (items.optJSONObject(i) != null) rows.invoices.add(items.optJSONObject(i));
                page = wanted;
                more = (long) wanted * PAGE < r.optLong("total");
                rows.notifyDataSetChanged();
                showEmpty("No bills found");
            }

            @Override
            public void onError(String message) {
                if (mine != request || !isAdded()) return;
                loading = false;
                showEmpty(message);
                if (rows.getItemCount() > 0) Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showEmpty(String text) {
        View root = getView();
        if (root != null) ListScreen.showEmpty(root, rows.getItemCount() == 0, text);
    }

    // ------------------------------------------------------------------ what can be done with a bill

    private void open(final JSONObject inv) {
        final String id = Json.str(inv, "_id"), number = Json.str(inv, "number", "");
        final long amount = payable(inv);
        final List<String> names = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        names.add("Share PDF");
        actions.add(() -> Sharing.billPdf(requireContext(), id, number, true));
        names.add("Open or print PDF");
        actions.add(() -> Sharing.billPdf(requireContext(), id, number, false));
        if (erp.session.isOwnerOrAdmin() && "SALE".equals(Json.str(inv, "type")) && amount > 0) {
            names.add("Return items");
            actions.add(() -> new ReturnDialog(requireContext(), id, number, () -> load(true)).open());
        }
        new AlertDialog.Builder(requireContext()).setTitle(number + "  " + Money.inr(amount))
                .setItems(names.toArray(new String[0]), (d, i) -> actions.get(i).run()).show();
    }

    private void open(final WaitingBill w) {
        String text = w.customer_name + ", " + w.customer_mobile + "\n" + Money.inr(w.amount_paise) + ", " + what(w)
                + "\n\n" + explain(w);
        AlertDialog.Builder b = new AlertDialog.Builder(requireContext()).setTitle(w.provisional_no).setMessage(text).setPositiveButton(R.string.ok, null);
        if (!"PENDING".equals(w.status) && !"SENDING".equals(w.status)) {
            b.setNeutralButton("NEEDS_REVIEW".equals(w.status) ? "Check again" : "Try again", (d, i) -> {
                erp.db.retryBill(w.client_uuid);
                erp.syncNow();
                load(true);
            });
            b.setNegativeButton("Remove", (d, i) -> askDiscard(w));
        }
        b.show();
    }

    private static String what(WaitingBill w) {
        String n = w.item_count == 1 ? "1 " : w.item_count + " ", s = w.item_count == 1 ? "" : "s";
        return w.is_instalment ? n + "dairy instalment" + s : n + "item" + s;
    }

    private static String explain(WaitingBill w) {
        if ("NEEDS_REVIEW".equals(w.status)) return "The ERP has this bill but could not finish it. The owner finishes it in the ERP under Sync review. This phone asks by itself and then shows the bill with its number.\n\n" + w.error;
        if ("FAILED".equals(w.status)) return "The ERP refused this " + (w.is_instalment ? "instalment" : "bill") + ":\n" + w.error;
        return "Waiting to be sent. This happens by itself while the app is open and the internet works.";
    }

    private void askDiscard(final WaitingBill w) {
        boolean review = "NEEDS_REVIEW".equals(w.status);
        new AlertDialog.Builder(requireContext()).setTitle("Remove " + w.provisional_no + " from this phone?")
                .setMessage(review ? "It stays in the ERP's Sync review list." : w.is_instalment
                        ? "The ERP does NOT have this instalment. Remove it only after entering it in the ERP yourself, or after giving the money back."
                        : "The ERP does NOT have this bill. Remove it only after entering the sale in the ERP yourself.")
                .setPositiveButton("Remove", (d, i) -> {
                    erp.db.discardBill(w.client_uuid);
                    load(true);
                }).setNegativeButton(R.string.cancel, null).show();
    }

    // ------------------------------------------------------------------ list

    private static long payable(JSONObject inv) {
        if ("CREDIT_NOTE".equals(Json.str(inv, "type"))) return ItemReturn.creditValue(inv);
        JSONObject t = inv.optJSONObject("totals");
        return t == null ? 0 : t.optLong("finalPayable");
    }

    private static String date(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("d MMM yyyy, h:mm a", Locale.ENGLISH);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
        return ms <= 0 ? "" : f.format(new Date(ms));
    }

    private class Rows extends RecyclerView.Adapter<RowHolder> {
        List<WaitingBill> waiting = new ArrayList<>();
        final List<JSONObject> invoices = new ArrayList<>();

        @NonNull
        @Override
        public RowHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new RowHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.bill_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RowHolder h, int position) {
            if (position < waiting.size()) {
                final WaitingBill w = waiting.get(position);
                boolean problem = "FAILED".equals(w.status) || "NEEDS_REVIEW".equals(w.status);
                h.number.setText(w.provisional_no);
                h.customer.setText(w.is_instalment ? w.customer_name + ", " + what(w) : w.customer_name);
                h.date.setText(date(w.made_at));
                h.amount.setText(Money.inr(w.amount_paise));
                h.note(problem ? ("FAILED".equals(w.status) ? "Refused by the ERP. Tap to see why." : "Needs review in the ERP") : "Waiting to be sent", problem);
                h.itemView.setOnClickListener(v -> open(w));
                return;
            }
            final JSONObject inv = invoices.get(position - waiting.size());
            JSONObject customer = inv.optJSONObject("customer");
            boolean credit = "CREDIT_NOTE".equals(Json.str(inv, "type"));
            long due = inv.optLong("duePaise");
            h.number.setText(Json.str(inv, "number", ""));
            h.customer.setText(customer == null ? "" : Json.str(customer, "name", ""));
            h.date.setText(date(Sale.fromIso(Json.str(inv, "finalizedAt", Json.str(inv, "createdAt")))));
            h.amount.setText(Money.inr(payable(inv)));
            h.note(credit ? "Return" : due > 0 ? Money.inr(due) + " left as due on this bill" : "", !credit);
            h.itemView.setOnClickListener(v -> open(inv));
        }

        @Override
        public int getItemCount() { return waiting.size() + invoices.size(); }
    }

    private static class RowHolder extends RecyclerView.ViewHolder {
        final TextView number, customer, date, amount, note;

        RowHolder(@NonNull View v) {
            super(v);
            number = v.findViewById(R.id.bill_number);
            customer = v.findViewById(R.id.bill_customer);
            date = v.findViewById(R.id.bill_date);
            amount = v.findViewById(R.id.bill_amount);
            note = v.findViewById(R.id.bill_note);
        }

        void note(String text, boolean red) {
            note.setText(text);
            note.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
            note.setTextColor(ContextCompat.getColor(note.getContext(), red ? R.color.validationerror : R.color.grey_60));
        }
    }

    // ------------------------------------------------------------------

    @Override
    public void onSyncChanged() {
        if (!isAdded() || erp.isSyncing()) return;
        int waiting = erp.db.countWaiting() + erp.db.countProblems() * 1000;
        if (waiting != lastWaiting) {                                // a waiting bill was sent: show it with its number
            lastWaiting = waiting;
            load(true);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        lastWaiting = erp.db.countWaiting() + erp.db.countProblems() * 1000;
        erp.addListener(this);
        load(true);
    }

    @Override
    public void onPause() {
        erp.removeListener(this);
        later.removeCallbacksAndMessages(null);
        super.onPause();
    }
}
