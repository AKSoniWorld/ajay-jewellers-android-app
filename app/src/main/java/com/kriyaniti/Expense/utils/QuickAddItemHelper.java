package com.kriyaniti.Expense.utils;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.textfield.TextInputLayout;
import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.adapter.ImagesAdapter;
import com.kriyaniti.Expense.erp.Catalogue;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.ErpException;
import com.kriyaniti.Expense.erp.Huids;
import com.kriyaniti.Expense.erp.ItemPhotos;
import com.kriyaniti.Expense.erp.Json;
import com.kriyaniti.Expense.erp.Making;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.fragment.FragmentCategory;
import com.kriyaniti.Expense.model.Category;
import com.kriyaniti.Expense.model.Item;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Adds an item to the ERP (details, pieces, HUIDs, photos), or changes one and adds pieces of it. */
public class QuickAddItemHelper {

    private static final int MAX_PHOTOS = 8;                          // the ERP's limit per item
    private static final String[] METALS = Catalogue.METALS, MAKING = {"PER_GRAM", "FLAT", "PERCENT"};
    private static final int[] KARATS = {22, 18, 24};

    private final Fragment fragment;
    private final Runnable onSaved;
    private final Erp erp;

    private Dialog dialog;
    private Spinner categoryView, subCategoryView, karatView, makingTypeView;
    private ChoiceRow metalView, groupView;
    private EditText nameView, purityView, grossView, netView, makingView, stoneView, qtyView, descriptionView, shortNameView, hsnView, huidNumbersView;
    private CheckBox huidView, makingBox;
    private VendorSpinner vendor;
    private TextView errorView, stockNote, topNote, makingNote;
    private ImageView mainPhoto;
    private ImagesAdapter photosAdapter;
    private Button saveButton, nextButton, closeButton;
    private View progress;

    private Item existing;
    private String categoryId, subCategoryId, suggestedName = "";
    private ItemPhotos photos = new ItemPhotos();
    private final PhotoPicker picker;
    private boolean busy, allCategories, anySaved;                    // allCategories: also those that are not offered for this metal and group

    // How far a save got, so that pressing Save again continues instead of adding the item twice.
    private String requestId = UUID.randomUUID().toString();    // one per item: the ERP adds the item only once for it
    private volatile JSONObject sent, sentDetails;                    // the new item as it went out first (a repeat must be the same), and its details alone
    private volatile JSONObject sentPieces;                           // the same for pieces that are added to an item
    private volatile String savedId;
    private volatile boolean detailsSaved, piecesSaved, piecesUnsure;  // piecesUnsure: sent, but no clear answer yet

    public QuickAddItemHelper(Fragment fragment, Runnable onSaved) {
        this.fragment = fragment;
        this.onSaved = onSaved;
        this.erp = Erp.get(fragment.requireContext());
        this.picker = new PhotoPicker(fragment, picture -> {
            if (dialog == null || !dialog.isShowing()) return;
            photos.add(picture);
            showPhotos();
        });
    }

    /** From a category: its metal, group and design are given (group null: all). With nothing given, all comes from the item that was added last. */
    public void showAdd(@Nullable String categoryId, @Nullable String subCategoryId, @Nullable String metal, @Nullable String group) {
        open("New item");
        ArrayList<Item> recent = erp.db.recentKinds(5);
        showRecent(recent);
        if (categoryId == null) {
            if (recent.isEmpty()) place("GOLD", null, null, null);
            else fillFrom(recent.get(0));
            return;
        }
        Item like = null, sameMetal = null;                           // the latest item of this category, or else of this metal
        for (Item i : recent) {
            if (!i.metal.equals(metal)) continue;
            if (sameMetal == null) sameMetal = i;
            if (like == null && categoryId.equals(i.category_erp_id) && (group == null || group.equals(i.group)) && (subCategoryId == null || subCategoryId.equals(i.sub_category_erp_id))) like = i;
        }
        place(metal, group != null ? group : like != null ? like.group : onlyGroup(categoryId, metal), categoryId, subCategoryId != null || like == null ? subCategoryId : like.sub_category_erp_id);
        if (like != null) fillDetails(like, true);
        else if (sameMetal != null) fillDetails(sameMetal, false);
    }

    private String onlyGroup(String categoryId, String metal) {
        for (Category c : erp.db.getCategories(null)) {
            List<String> groups = c.erp_id.equals(categoryId) ? Catalogue.groupsOf(c.places, metal) : new ArrayList<String>();
            if (groups.size() == 1) return groups.get(0);
        }
        return null;
    }

    // ------------------------------------------------------------------ filling in from the last items

    /** Metal, group, category and design, and the name that goes with them. */
    private void place(String metal, @Nullable String group, @Nullable String categoryId, @Nullable String subCategoryId) {
        this.categoryId = categoryId;
        this.subCategoryId = subCategoryId;
        allCategories = false;
        metalView.set(metal);
        groupView.set(group);
        showMetal();
        fillCategories();
        fillSubCategories();
        suggestName();
    }

    /** Never filled in: photos, weights, HUIDs, stones, pieces and description. */
    private void fillFrom(Item i) {
        place(i.metal, i.group, i.category_erp_id, i.sub_category_erp_id);
        fillDetails(i, true);
    }

    private void fillDetails(Item i, boolean making) {
        for (int k = 0; k < KARATS.length; k++) if (i.karat != null && i.karat == KARATS[k]) karatView.setSelection(k);
        if (!"GOLD".equals(i.metal)) purityView.setText(BigDecimal.valueOf(i.purity_pct).stripTrailingZeros().toPlainString());
        vendor.choose(i.vendor_erp_id);
        if (making) {
            boolean own = i.custom_making && i.making_value > 0;      // an older item without any charge: rather the standard one
            makingBox.setChecked(own);
            makingTypeView.setSelection(own ? indexOf(MAKING, i.making_type) : 0);
            makingView.setText(own ? Money.input(i.making_value) : "");
        }
        showMaking();
        note("Filled in from the item that was added last. Please check it.");
    }

    /** The latest kinds of items as buttons: one tap fills in all of it. */
    private void showRecent(List<Item> recent) {
        LinearLayout row = dialog.findViewById(R.id.quick_recent);
        row.removeAllViews();
        for (final Item i : recent) {
            Button b = new Button(fragment.requireContext());
            b.setAllCaps(false);
            b.setText(Catalogue.nameFor(i.group, i.category, i.sub_category) + " · " + i.metalName() + " " + i.purityName());
            b.setOnClickListener(v -> {
                if (!busy) fillFrom(i);
            });
            row.addView(b);
        }
        dialog.findViewById(R.id.quick_recent_row).setVisibility(recent.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void note(@Nullable String text) {
        topNote.setText(text == null ? "" : text);
        topNote.setVisibility(text == null ? View.GONE : View.VISIBLE);
    }

    public void showEdit(Item item) {
        existing = item;
        savedId = item.erp_id;
        photos.start(item.images);
        open("Edit " + item.sku);
        place(item.metal, item.group, item.category_erp_id, item.sub_category_erp_id);
        nameView.setText(item.name);
        for (int i = 0; i < KARATS.length; i++) if (item.karat != null && item.karat == KARATS[i]) karatView.setSelection(i);
        purityView.setText(BigDecimal.valueOf(item.purity_pct).stripTrailingZeros().toPlainString());
        grossView.setText(BigDecimal.valueOf(item.gross_mg, 3).stripTrailingZeros().toPlainString());
        netView.setText(BigDecimal.valueOf(item.net_mg, 3).stripTrailingZeros().toPlainString());
        makingBox.setChecked(item.custom_making);
        if (item.custom_making) {
            makingTypeView.setSelection(indexOf(MAKING, item.making_type));
            makingView.setText(Money.input(item.making_value));       // percent is kept as hundredths too, so the same conversion fits
        }
        showMaking();
        showMore(true);
        stoneView.setText(item.stone_paise > 0 ? Money.input(item.stone_paise) : "");
        descriptionView.setText(item.description);
        shortNameView.setText(item.short_name);
        hsnView.setText(item.hsn);
        huidView.setChecked(item.huid_required);
        ((TextInputLayout) dialog.findViewById(R.id.quick_qty_layout)).setHint(fragment.requireContext().getString(R.string.add_pieces));
        showStock(null);
        final Erp e = erp;
        if (item.huid_required) e.run(() -> e.api.huidsInStock(item.erp_id, e.session.branchId()), new Erp.Callback<List<String>>() {
            @Override
            public void onDone(List<String> found) { showStock(found); }

            @Override
            public void onError(String message) {}                    // the numbers are only shown; the form works without them
        });
    }

    private void showStock(@Nullable List<String> huids) {
        stockNote.setText("In stock now" + (erp.session.branch() == null ? "" : " at " + erp.session.branch().name) + ": " + existing.stock_qty
                + (huids == null || huids.isEmpty() ? "" : "\nHUID: " + android.text.TextUtils.join(", ", huids)) + "\nA wrong count is corrected in the ERP, on the Stock page.");
        stockNote.setVisibility(View.VISIBLE);
    }

    private static int indexOf(String[] list, String value) {
        for (int i = 0; i < list.length; i++) if (list[i].equals(value)) return i;
        return 0;
    }

    // ------------------------------------------------------------------ form

    private void open(String title) {
        Context ctx = fragment.requireContext();
        dialog = DialogUtils.createDialog(ctx, R.layout.quick_add_item_dialog);
        dialog.setCanceledOnTouchOutside(false);
        ((TextView) dialog.findViewById(R.id.quick_title)).setText(title);
        categoryView = dialog.findViewById(R.id.quick_category);
        subCategoryView = dialog.findViewById(R.id.quick_sub_category);
        karatView = dialog.findViewById(R.id.quick_karat);
        makingBox = dialog.findViewById(R.id.quick_custom_making);
        makingNote = dialog.findViewById(R.id.quick_making_note);
        topNote = dialog.findViewById(R.id.quick_note);
        nextButton = dialog.findViewById(R.id.quick_save_next);
        makingTypeView = dialog.findViewById(R.id.quick_making_type);
        nameView = dialog.findViewById(R.id.quick_item_name);
        purityView = dialog.findViewById(R.id.quick_purity);
        grossView = dialog.findViewById(R.id.quick_gross);
        netView = dialog.findViewById(R.id.quick_net);
        makingView = dialog.findViewById(R.id.quick_making);
        stoneView = dialog.findViewById(R.id.quick_stone);
        qtyView = dialog.findViewById(R.id.quick_qty);
        descriptionView = dialog.findViewById(R.id.quick_description);
        shortNameView = dialog.findViewById(R.id.quick_short_name);
        hsnView = dialog.findViewById(R.id.quick_hsn);
        huidView = dialog.findViewById(R.id.quick_huid);
        huidNumbersView = dialog.findViewById(R.id.quick_huid_numbers);
        stockNote = dialog.findViewById(R.id.quick_stock_note);
        errorView = dialog.findViewById(R.id.quick_error);
        mainPhoto = dialog.findViewById(R.id.quick_default_image);
        saveButton = dialog.findViewById(R.id.quick_save_item);
        closeButton = dialog.findViewById(R.id.quick_close);
        progress = dialog.findViewById(R.id.quick_circular_loader);

        fill(karatView, "22K", "18K", "24K");
        fill(makingTypeView, "₹ per gram", "₹ per piece", "% of metal value");
        metalView = new ChoiceRow(dialog.findViewById(R.id.quick_metal), METALS, metal -> placeChanged());
        groupView = new ChoiceRow(dialog.findViewById(R.id.quick_group), Catalogue.GROUPS, group -> placeChanged());
        makingBox.setOnCheckedChangeListener((box, on) -> showMaking());
        dialog.findViewById(R.id.quick_more_button).setOnClickListener(v -> showMore(dialog.findViewById(R.id.quick_more).getVisibility() != View.VISIBLE));
        showMore(false);
        note(null);
        purityView.setText("92.5");
        makingTypeView.setSelection(0);
        nextButton.setVisibility(existing == null ? View.VISIBLE : View.GONE);
        nextButton.setOnClickListener(v -> save(true));
        huidView.setOnCheckedChangeListener((box, on) -> showHuidNumbers());
        vendor = new VendorSpinner(fragment, dialog.findViewById(R.id.quick_vendor), existing == null ? null : existing.vendor_erp_id);

        RecyclerView strip = dialog.findViewById(R.id.quick_rv_images);
        strip.setLayoutManager(new LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false));
        photosAdapter = new ImagesAdapter(photos.list, this::askAboutPhoto);
        strip.setAdapter(photosAdapter);
        showPhotos();
        mainPhoto.setOnClickListener(v -> askPhotoSource());
        dialog.findViewById(R.id.quick_btn_add_image).setOnClickListener(v -> askPhotoSource());

        closeButton.setOnClickListener(v -> dialog.dismiss());
        saveButton.setOnClickListener(v -> save(false));
        dialog.setOnDismissListener(d -> {
            if (anySaved || detailsSaved) onSaved.run();                          // also when it was closed half-way: this much is in the ERP
        });
        dialog.show();
        DialogUtils.applyFullScreen(dialog);
    }

    private boolean hasHuids() { return huidView.isChecked() && !"DIAMOND".equals(metalView.value()); }     // not for diamonds

    /** Another metal or group was tapped: the category stays when it is offered there too, or when nobody has ticked yet where it is offered. */
    private void placeChanged() {
        if (existing == null && categoryId != null) {
            boolean offered = false;
            for (Category c : erp.db.getCategories(null)) offered |= c.erp_id.equals(categoryId) && (c.places.isEmpty() || c.isOffered(metalView.value(), groupView.value()));
            if (!offered) categoryId = subCategoryId = null;
        }
        allCategories = false;
        showMetal();
        fillCategories();
        fillSubCategories();
        suggestName();
    }

    private void showMetal() {
        boolean gold = "GOLD".equals(metalView.value());
        karatView.setVisibility(gold ? View.VISIBLE : View.GONE);
        dialog.findViewById(R.id.quick_karat_label).setVisibility(gold ? View.VISIBLE : View.GONE);
        dialog.findViewById(R.id.quick_purity_layout).setVisibility(gold ? View.GONE : View.VISIBLE);
        showHuidNumbers();
        showMaking();
    }

    /** Ticked: its own making charge. Not ticked: the standard one of the branch, which is said here. */
    private void showMaking() {
        boolean own = makingBox.isChecked();
        dialog.findViewById(R.id.quick_making_fields).setVisibility(own ? View.VISIBLE : View.GONE);
        Making standard = erp.session.branch() == null || metalView.value() == null ? null : erp.session.branch().standardMaking.get(metalView.value());
        makingNote.setText(standard == null ? "Not ticked: the standard making charge counts. None is set for this metal yet, so it would be billed without one. The owner sets it in the ERP under Money → Making charge."
                : "Not ticked: the standard making charge counts, " + standard.inWords() + ".");
        makingNote.setVisibility(own ? View.GONE : View.VISIBLE);
    }

    /** What is seldom needed is folded away. */
    private void showMore(boolean on) {
        dialog.findViewById(R.id.quick_more).setVisibility(on ? View.VISIBLE : View.GONE);
        ((Button) dialog.findViewById(R.id.quick_more_button)).setText(on ? R.string.less_details : R.string.more_details);
    }

    private void showHuidNumbers() {
        dialog.findViewById(R.id.quick_huid_layout).setVisibility(hasHuids() ? View.VISIBLE : View.GONE);
    }

    private interface OnPick { void picked(int position); }

    private static void onPick(Spinner s, final OnPick listener) {
        s.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { listener.picked(position); }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private void fill(Spinner s, String... rows) {
        ArrayAdapter<String> a = new ArrayAdapter<>(fragment.requireContext(), android.R.layout.simple_spinner_item, rows);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
    }

    /** The list, a row for "nothing chosen" on top and the others (more) at the end. */
    private int fillWithCategories(Spinner s, String none, List<Category> list, String selectedId, String... more) {
        List<Category> rows = new ArrayList<>();
        rows.add(row(none));
        rows.addAll(list);
        for (String m : more) rows.add(row(m));
        ArrayAdapter<Category> a = new ArrayAdapter<>(fragment.requireContext(), android.R.layout.simple_spinner_item, rows);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        int at = 0;
        for (int i = 1; i <= list.size(); i++) if (rows.get(i).erp_id.equals(selectedId)) at = i;
        s.setSelection(at);
        return at;
    }

    private static Category row(String name) {
        Category c = new Category();
        c.name = name;
        return c;
    }

    private String place() { return groupView.value() == null ? null : Catalogue.place(metalView.value(), groupView.value()); }

    /** Those that are offered for this metal and group; all of them on request, or when the item's own is not among them. */
    private void fillCategories() {
        final List<Category> all = erp.db.getCategories(null), offered = new ArrayList<>();
        boolean here = categoryId == null;
        for (Category c : all) if (c.isOffered(metalView.value(), groupView.value())) {
            offered.add(c);
            here |= c.erp_id.equals(categoryId);
        }
        final boolean everything = allCategories || !here || offered.isEmpty() || offered.size() == all.size();
        final List<Category> list = everything ? all : offered;
        if (fillWithCategories(categoryView, "Choose…", list, categoryId, everything ? new String[]{"+ Add new…"} : new String[]{"Show all categories…", "+ Add new…"}) == 0) categoryId = null;
        onPick(categoryView, position -> {
            if (!everything && position == list.size() + 1) {
                allCategories = true;
                fillCategories();
                return;
            }
            if (position > list.size()) {
                categoryView.setSelection(0);
                FragmentCategory.askName(fragment, "New category", null, null, place(), c -> {
                    categoryId = c.erp_id;
                    subCategoryId = null;
                    fillCategories();
                    fillSubCategories();
                    suggestName();
                });
                return;
            }
            String picked = position == 0 ? null : list.get(position - 1).erp_id;
            if (picked == null ? categoryId == null : picked.equals(categoryId)) return;
            categoryId = picked;
            subCategoryId = null;
            fillSubCategories();
            suggestName();
        });
    }

    private void fillSubCategories() {
        final List<Category> list = new ArrayList<>();
        if (categoryId != null) for (Category c : erp.db.getCategories(categoryId))
            if (groupView.value() == null || c.isOffered(metalView.value(), groupView.value()) || c.erp_id.equals(subCategoryId)) list.add(c);
        if (fillWithCategories(subCategoryView, "None", list, subCategoryId, "+ Add new…") == 0) subCategoryId = null;
        onPick(subCategoryView, position -> {
            if (position == list.size() + 1) {
                subCategoryView.setSelection(0);
                if (categoryId == null) {
                    errorView.setText("Choose the category first");
                    return;
                }
                FragmentCategory.askName(fragment, "New sub-category", categoryId, null, place(), c -> {
                    subCategoryId = c.erp_id;
                    fillSubCategories();
                    suggestName();
                });
                return;
            }
            String picked = position == 0 ? null : list.get(position - 1).erp_id;
            if (picked == null ? subCategoryId == null : picked.equals(subCategoryId)) return;
            subCategoryId = picked;
            suggestName();
        });
    }

    /** "Gents Ring-13" after 12 rings, unless a name has been typed. */
    private void suggestName() {
        String now = text(nameView);
        if (existing != null || !(now.isEmpty() || now.equals(suggestedName))) return;
        Category c = find(null, categoryId), design = find(categoryId, subCategoryId);
        suggestedName = c == null ? "" : Catalogue.nameFor(groupView.value(), c.name, design == null ? null : design.name) + "-" + ((design == null ? c : design).item_count + 1);
        nameView.setText(suggestedName);
    }

    private Category find(@Nullable String parentId, @Nullable String id) {
        if (id != null) for (Category c : erp.db.getCategories(parentId)) if (c.erp_id.equals(id)) return c;
        return null;
    }

    private static String text(EditText e) {
        return e.getText().toString().trim();
    }

    // ------------------------------------------------------------------ save

    /** next: keeps the form open for another item of the same kind. */
    private void save(final boolean next) {
        errorView.setText("");
        final String metal = metalView.value(), name = text(nameView);
        final boolean ownMaking = makingBox.isChecked();
        final long gross = Money.gramsToMg(text(grossView)), net = text(netView).isEmpty() ? gross : Money.gramsToMg(text(netView));
        final Huids huids = new Huids(hasHuids() ? text(huidNumbersView) : "");
        // left empty: one piece of a new item, or one for each HUID; nothing is added to an item that is changed
        final int qty = !text(qtyView).isEmpty() ? (int) Math.min(100000, Money.rupeesToPaise(text(qtyView)) / 100) : existing != null ? 0 : Math.max(1, huids.list.size());
        BigDecimal purity = Money.parse(text(purityView));
        String problem = null;
        if (erp.session.branchId() == null) problem = "Choose your branch first: open the menu and tap Change branch";
        else if (existing == null && savedId == null && photos.list.isEmpty()) problem = "Add a photo of the item";
        else if (photos.list.size() > MAX_PHOTOS) problem = "An item can have at most " + MAX_PHOTOS + " photos";
        else if (existing == null && groupView.value() == null) problem = "Choose for whom it is: Ladies, Gents, Bachha or Others";
        else if (categoryId == null) problem = "Choose a category";
        else if (name.length() < 2) problem = "Enter the item's name";
        else if (text(shortNameView).length() == 1) problem = "The short name needs at least 2 letters";
        else if (!text(hsnView).isEmpty() && !text(hsnView).matches("\\d{4,8}")) problem = "The HSN code has 4 to 8 digits";
        else if (gross <= 0) problem = "Enter the gross weight";
        else if (net < 0 || net > gross) problem = "Net weight cannot be more than gross weight";
        else if (!"GOLD".equals(metal) && (purity == null || purity.signum() < 0 || purity.compareTo(BigDecimal.valueOf(100)) > 0 || purity.stripTrailingZeros().scale() > 2))
            problem = "Enter the purity from 0 to 100, at most 2 decimals";
        else if (huids.problem != null) problem = huids.problem;
        else if (huids.list.size() > 100) problem = "Enter at most 100 HUID numbers at a time";
        else if (qty > 10000) problem = "At most 10,000 pieces at a time";
        else if (huids.list.size() > qty && (existing == null || qty > 0)) problem = huids.list.size() + " HUID numbers for " + qty + (qty == 1 ? " piece" : " pieces")
                + (existing == null ? "" : ". For pieces that are in stock already, leave \"Add pieces\" empty.");
        else if (ownMaking && text(makingView).isEmpty()) problem = "Enter the making charge (0 for none), or take the tick off \"Custom making charge\"";
        else if (Money.rupeesToPaise(text(makingView)) < 0 || Money.rupeesToPaise(text(stoneView)) < 0) problem = "Amounts cannot be negative";
        if (problem != null) {
            errorView.setText(problem);
            return;
        }

        final JSONObject body = Json.obj("name", name, "categoryId", categoryId, "metal", metal, "grossMg", gross, "netMg", net,
                "customMaking", ownMaking, "stoneValuePaise", Money.rupeesToPaise(text(stoneView)));
        if (ownMaking) {
            Json.put(body, "makingType", MAKING[makingTypeView.getSelectedItemPosition()]);
            Json.put(body, "makingValue", Money.rupeesToPaise(text(makingView)));
        }
        if (groupView.value() != null) Json.put(body, "group", groupView.value());
        if (subCategoryId != null) Json.put(body, "subcategoryId", subCategoryId);
        else if (existing != null) Json.put(body, "subcategoryId", JSONObject.NULL);
        if ("GOLD".equals(metal)) {
            int karat = KARATS[karatView.getSelectedItemPosition()];
            Json.put(body, "karat", karat);
            if (existing != null) Json.put(body, "purityPct", karat == 22 ? 91.6 : karat == 18 ? 75.0 : 100.0);
        } else Json.put(body, "purityPct", purity.doubleValue());
        String description = text(descriptionView), before = existing == null || existing.description == null ? "" : existing.description;
        if (!description.equals(before)) Json.put(body, "description", description);
        if (!text(shortNameView).isEmpty()) Json.put(body, "shortName", text(shortNameView));
        else if (existing != null) Json.put(body, "shortName", JSONObject.NULL);
        if (!text(hsnView).isEmpty()) Json.put(body, "hsn", text(hsnView));
        else if (existing != null) Json.put(body, "hsn", "7113");
        Json.put(body, "huidRequired", huidView.isChecked());
        String was = existing != null ? existing.vendor_erp_id : sentDetails == null ? null : Json.str(sentDetails, "supplierId");
        if (vendor.chosen() != null ? !vendor.chosen().equals(was) || existing == null : was != null)        // an ERP from before vendors knows no such detail, so it goes out only when it is needed
            Json.put(body, "supplierId", vendor.chosen() == null ? JSONObject.NULL : vendor.chosen());

        setBusy(true);
        final Context app = fragment.requireContext().getApplicationContext();
        erp.run(() -> {
            send(app, body, qty, huids.list);
            return true;
        }, new Erp.Callback<Boolean>() {
            @Override
            public void onDone(Boolean ok) {
                erp.syncNow();
                if (existing == null) erp.db.addedHere(savedId);
                if (next && dialog.isShowing() && fragment.isAdded()) {
                    startNext();
                    return;
                }
                Toast.makeText(app, "Saved in the ERP", Toast.LENGTH_SHORT).show();
                if (dialog.isShowing()) dialog.dismiss();
            }

            @Override
            public void onError(String message) {
                setBusy(false);
                qtyView.setEnabled(!piecesUnsure && !piecesSaved);    // they may be in the ERP already, so the same must go out again
                huidNumbersView.setEnabled(!piecesUnsure && !piecesSaved);
                errorView.setText(!detailsSaved ? message : (existing == null ? "The item is saved, but not all photos" : piecesSaved ? "Saved, but not all photos" : "The details are saved, but not the pieces and photos")
                        + ": " + message + "\nPress Save to continue.");
            }
        });
    }

    /** The item is in the ERP: metal, group, category, design, purity, vendor and making charge stay for the next one. */
    private void startNext() {
        Item saved = erp.db.getItemByErpId(savedId);
        anySaved = true;
        requestId = UUID.randomUUID().toString();
        sent = sentDetails = sentPieces = null;
        savedId = null;
        detailsSaved = piecesSaved = piecesUnsure = false;
        photos = new ItemPhotos();
        photosAdapter = new ImagesAdapter(photos.list, this::askAboutPhoto);
        ((RecyclerView) dialog.findViewById(R.id.quick_rv_images)).setAdapter(photosAdapter);
        for (EditText e : new EditText[]{grossView, netView, stoneView, qtyView, huidNumbersView, descriptionView, shortNameView}) e.setText("");
        qtyView.setEnabled(true);
        huidNumbersView.setEnabled(true);
        nameView.setText("");
        suggestName();
        showRecent(erp.db.recentKinds(5));
        showPhotos();
        setBusy(false);
        note("Saved" + (saved == null ? "" : " as " + saved.sku) + ". Now the next one: photo and weight.");
        dialog.findViewById(R.id.quick_scroll_view).scrollTo(0, 0);
    }

    /** Runs in the background. Each finished step is remembered. */
    private void send(Context app, JSONObject body, int qty, List<String> huids) throws IOException, ErpException {
        if (savedId == null) addItem(body, qty, huids);
        else {
            erp.db.saveProductNow(erp.api.patch("/products/" + savedId, body));
            detailsSaved = true;
        }
        if (!piecesSaved) {
            if (qty > 0 || sentPieces != null) addPieces(qty, huids);
            else if (!huids.isEmpty()) addHuids(huids);
            piecesSaved = true;
        }
        JSONObject withPhotos = photos.save(erp.api, savedId, picture -> Photo.prepare(app, (Uri) picture));
        if (withPhotos != null) erp.db.saveProductNow(withPhotos);
    }

    /** The item, its pieces and their HUIDs are one step in the ERP: all of it is saved, or nothing. */
    private void addItem(JSONObject body, int qty, List<String> huids) throws IOException, ErpException {
        if (sent == null) {
            JSONObject first = copy(body);
            Json.put(first, "requestId", requestId);
            Json.put(first, "branchId", erp.session.branchId());
            Json.put(first, "openingQty", qty);
            if (!huids.isEmpty()) Json.put(first, "huids", new JSONArray(huids));
            sentDetails = copy(body);
            sent = first;
        }
        JSONObject product;
        try {
            product = erp.api.post("/products", sent);
        } catch (IOException e) {
            piecesUnsure = true;
            throw e;
        } catch (ErpException e) {
            piecesUnsure = e.isUncertain();
            if (!piecesUnsure) sent = null;                           // refused, so nothing was added: the next try goes out as typed then
            throw e;
        }
        savedId = Json.str(product, "_id");
        if (savedId == null) throw new ErpException(502, "The ERP sent an unexpected answer", null);
        detailsSaved = piecesSaved = true;
        erp.db.saveProductNow(product);
        if (!sameDetails(sentDetails, body)) erp.db.saveProductNow(erp.api.patch("/products/" + savedId, body));      // changed after a lost answer
    }

    private void addPieces(int qty, List<String> huids) throws IOException, ErpException {
        if (sentPieces == null) {
            JSONObject add = Json.obj("productId", savedId, "branchId", erp.session.branchId(), "qty", qty, "type", "ADJUST", "note", "Added on the phone", "requestId", requestId);
            if (!huids.isEmpty()) Json.put(add, "huids", new JSONArray(huids));
            sentPieces = add;
        }
        piecesUnsure = true;
        try {
            erp.api.post("/inventory/adjust", sentPieces);
        } catch (ErpException e) {
            piecesUnsure = e.isUncertain();
            if (!piecesUnsure) sentPieces = null;
            throw e;
        }
    }

    /** HUIDs of pieces that are in stock already. After a lost answer the ERP is asked which of them it has. */
    private void addHuids(List<String> huids) throws IOException, ErpException {
        List<String> missing = new ArrayList<>(huids);
        if (piecesUnsure) missing.removeAll(erp.api.huidsInStock(savedId, erp.session.branchId()));
        if (missing.isEmpty()) return;
        piecesUnsure = true;
        try {
            erp.api.addHuids(savedId, erp.session.branchId(), missing);
        } catch (ErpException e) {
            piecesUnsure = e.isUncertain();
            throw e;
        }
    }

    private static JSONObject copy(JSONObject o) {
        JSONObject c = new JSONObject();
        for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
            String k = it.next();
            Json.put(c, k, o.opt(k));
        }
        return c;
    }

    private static boolean sameDetails(JSONObject sent, JSONObject now) {
        for (java.util.Iterator<String> it = now.keys(); it.hasNext(); ) {
            String k = it.next();
            if (!String.valueOf(now.opt(k)).equals(String.valueOf(sent.opt(k)))) return false;
        }
        return now.length() == sent.length();
    }

    private void setBusy(boolean on) {
        busy = on;
        dialog.setCancelable(!on);
        saveButton.setEnabled(!on);
        nextButton.setEnabled(!on);
        closeButton.setEnabled(!on);
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------------ photos

    private void showPhotos() {
        photosAdapter.notifyDataSetChanged();
        if (photos.list.isEmpty()) mainPhoto.setImageResource(R.drawable.upload_default_image);
        else Glide.with(mainPhoto).load(photos.list.get(0).picture).placeholder(R.drawable.app_icon).into(mainPhoto);
    }

    /** The order and the removed photos are saved together with the item. */
    private void askAboutPhoto(final int at) {
        if (busy) return;
        final List<String> names = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        if (at > 0) {
            names.add("Make main photo");
            actions.add(() -> photos.move(at, 0));
        }
        if (at > 1) {
            names.add("Move left");
            actions.add(() -> photos.move(at, at - 1));
        }
        if (at < photos.list.size() - 1) {
            names.add("Move right");
            actions.add(() -> photos.move(at, at + 1));
        }
        names.add("Remove photo");
        actions.add(() -> photos.remove(at));
        new AlertDialog.Builder(fragment.requireContext()).setTitle("Photo " + (at + 1) + " of " + photos.list.size())
                .setItems(names.toArray(new String[0]), (d, i) -> {
                    actions.get(i).run();
                    showPhotos();
                }).show();
    }

    private void askPhotoSource() {
        if (busy) return;
        if (photos.list.size() >= MAX_PHOTOS) {
            errorView.setText("An item can have at most " + MAX_PHOTOS + " photos. Tap a small photo to remove it.");
            return;
        }
        picker.ask();
    }

    /** Returns true when the result was for this form. */
    public boolean onActivityResult(int request, int result, @Nullable Intent data) {
        return picker.onActivityResult(request, result, data);
    }
}
