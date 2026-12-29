package com.kriyaniti.Expense.erp;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Hallmark numbers as they are typed: 6 letters or digits each, with a space, a comma or a new line between them. */
public final class Huids {

    public final List<String> list = new ArrayList<>();
    /** What is wrong with them, or null. */
    public final String problem;

    public Huids(String typed) {
        String wrong = null;
        for (String part : typed.toUpperCase(Locale.US).split("[\\s,;]+")) {
            if (part.isEmpty()) continue;
            if (wrong == null && !part.matches("[A-Z0-9]{6}")) wrong = part + " is not a HUID (6 letters or digits)";
            if (wrong == null && list.contains(part)) wrong = part + " is typed twice";
            list.add(part);
        }
        problem = wrong;
    }
}
