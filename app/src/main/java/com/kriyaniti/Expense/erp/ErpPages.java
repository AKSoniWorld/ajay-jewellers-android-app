package com.kriyaniti.Expense.erp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.net.URISyntaxException;

/** What a page of the ERP gets from the app when it is shown inside it. The other side is lib/phone.ts in the ERP. */
public final class ErpPages {

    private ErpPages() {}

    /** The signed-in user, the branch of the phone and the access token. Never the refresh token: only the app may use that one. */
    public static String session(Session s, long now) {
        if (!s.isSignedIn()) return "";
        JSONArray branches = new JSONArray();
        for (String id : s.branchIds()) branches.put(id);
        boolean usable = s.accessToken() != null && now < s.accessExpiresAt() - 30_000;
        JSONObject user = Json.obj("id", s.userId(), "name", s.userName(), "role", s.role(), "branchIds", branches);
        return Json.obj("user", user, "accessToken", usable ? s.accessToken() : JSONObject.NULL,
                "branchId", s.branchId() == null ? JSONObject.NULL : s.branchId()).toString();
    }

    /** Answers a page whose token was refused. Blocking. "denied" = the ERP ended the sign-in, "offline" = no clear answer. */
    public static String renew(ErpApi api, String rejected) {
        try {
            return Json.obj("state", "ok", "accessToken", api.accessToken(rejected == null || rejected.isEmpty() ? null : rejected)).toString();
        } catch (ErpException e) {
            return Json.obj("state", e.status == 401 ? "denied" : "offline").toString();
        } catch (java.io.IOException e) {
            return Json.obj("state", "offline").toString();
        }
    }

    /** Only the ERP's own address is shown inside the app; everything else (WhatsApp, a phone number, another website) is left to the phone. */
    public static boolean isErp(String baseUrl, String url) {
        try {
            URI a = new URI(baseUrl), b = new URI(url);
            return a.getHost() != null && a.getScheme().equalsIgnoreCase(b.getScheme()) && a.getHost().equalsIgnoreCase(b.getHost()) && port(a) == port(b);
        } catch (URISyntaxException | RuntimeException e) {
            return false;
        }
    }

    private static int port(URI u) {
        return u.getPort() != -1 ? u.getPort() : "http".equalsIgnoreCase(u.getScheme()) ? 80 : 443;
    }

    /** A name that is safe on every phone; the ending is kept. */
    public static String fileName(String name) {
        String clean = name == null ? "" : name.replaceAll("[^A-Za-z0-9._-]+", "_").replaceAll("^[._]+", "");
        return clean.isEmpty() ? "file" : clean.length() > 80 ? clean.substring(clean.length() - 80) : clean;
    }

    /** {width, height} in millimetres from "@page{size:40mm 25mm}", as the ERP writes it for tags and receipts; null for A4 and other names. */
    public static int[] paperMm(String html) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("@page\\s*\\{[^}]*size:\\s*(\\d+)mm\\s+(\\d+)mm").matcher(html == null ? "" : html);
        return m.find() ? new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))} : null;
    }
}
