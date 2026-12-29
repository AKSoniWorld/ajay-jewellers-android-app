package com.kriyaniti.Expense.utils;

import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;

/** Buttons in a row, one of them chosen: gold / silver / diamond, ladies / gents / … The buttons are in the order of the values. */
public final class ChoiceRow {

    public interface OnChoose { void chosen(String value); }

    private final RadioGroup row;
    private final String[] values;
    private String value;

    /** The listener hears only what a person taps. A value can be null (all, or nothing chosen yet). */
    public ChoiceRow(RadioGroup row, String[] values, OnChoose listener) {
        this.row = row;
        this.values = values;
        for (int i = 0; i < values.length; i++) {
            final String v = values[i];
            RadioButton b = button(i);
            b.setButtonDrawable(null);                                // no circle: the whole button is filled when it is chosen
            b.setOnClickListener(x -> {
                if (v == null ? value == null : v.equals(value)) return;
                value = v;
                listener.chosen(v);
            });
        }
    }

    private RadioButton button(int i) { return (RadioButton) row.getChildAt(i); }

    public String value() { return value; }

    public void set(String v) {
        value = v;
        row.clearCheck();
        for (int i = 0; i < values.length; i++) if (v == null ? values[i] == null : v.equals(values[i])) row.check(button(i).getId());
    }

    public void show(int i, boolean on) { button(i).setVisibility(on ? View.VISIBLE : View.GONE); }
}
