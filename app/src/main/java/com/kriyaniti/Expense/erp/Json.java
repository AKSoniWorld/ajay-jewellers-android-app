package com.kriyaniti.Expense.erp;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Small helpers: Android's optString() returns the word "null" for a JSON null, which must never reach the screen. */
public final class Json {

    private Json() {}

    public static String str(JSONObject o, String key) {
        return str(o, key, null);
    }

    public static String str(JSONObject o, String key, String fallback) {
        if (o == null || !o.has(key) || o.isNull(key)) return fallback;
        return String.valueOf(o.opt(key));
    }

    public static JSONArray arr(JSONObject o, String key) {
        JSONArray a = o == null ? null : o.optJSONArray(key);
        return a == null ? new JSONArray() : a;
    }

    /** put() without the checked exception, which only fires for a null key or NaN. */
    public static JSONObject put(JSONObject o, String key, Object value) {
        try {
            return o.put(key, value);
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
    }

    public static JSONObject obj(Object... pairs) {
        JSONObject o = new JSONObject();
        for (int i = 0; i + 1 < pairs.length; i += 2) put(o, (String) pairs[i], pairs[i + 1]);
        return o;
    }
}
