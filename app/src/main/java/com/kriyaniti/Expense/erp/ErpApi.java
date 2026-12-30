package com.kriyaniti.Expense.erp;

import com.kriyaniti.Expense.model.Customer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpRetryException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * Talks to the ERP's API (/api/v1). The app never touches the database itself: every read and write goes through the ERP,
 * which checks the user's role and branch, prices the bill and moves the stock.
 *
 * All calls block, so call them from a background thread (see {@link Erp#run}).
 * Throws {@link OfflineException} when there was no answer and {@link ErpException} when the ERP refused.
 */
public class ErpApi {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final long EXPIRY_MARGIN_MS = 30_000;

    private final TokenStore tokens;
    private final Object refreshLock = new Object();

    public ErpApi(TokenStore tokens) {
        this.tokens = tokens;
    }

    // ------------------------------------------------------------------ sign-in

    public JSONObject login(String mobile, String password) throws IOException, ErpException {
        try {
            keep(asObject(send("POST", "/auth/login", Json.obj("mobile", mobile, "password", password), null)));
        } catch (ErpException e) {
            throw e.status == 401 ? new ErpException(401, "Wrong mobile number or password", null) : e;
        }
        return get("/auth/me");
    }

    /** Best effort: the sign-in is removed from the phone even when the ERP cannot be told. */
    public void logout() {
        String refresh = tokens.refreshToken();
        tokens.clearTokens();
        revoke(refresh);
    }

    /** Tells the ERP that a refresh token is no longer in use. */
    public void revoke(String refresh) {
        if (refresh == null) return;
        try {
            send("POST", "/auth/logout", Json.obj("refreshToken", refresh), null);
        } catch (IOException | ErpException ignored) {
            // the token runs out by itself
        }
    }

    private void keep(JSONObject r) throws ErpException {
        String access = Json.str(r, "accessToken"), refresh = Json.str(r, "refreshToken");
        if (access == null || refresh == null) throw new ErpException(502, "This address did not answer like the ERP", null);
        tokens.saveTokens(access, refresh, System.currentTimeMillis() + lifetimeMs(access));
    }

    /** How long the token lives, from its own dates (exp − iat), so a wrong clock on the phone does not matter. */
    static long lifetimeMs(String jwt) {
        try {
            String[] parts = jwt.split("\\.");
            JSONObject body = new JSONObject(new String(base64Url(parts[1]), UTF8));
            return Math.max(0, body.getLong("exp") - body.getLong("iat")) * 1000;
        } catch (JSONException | RuntimeException e) {
            return 10 * 60_000;
        }
    }

    static byte[] base64Url(String s) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int buffer = 0, bits = 0;
        for (int i = 0; i < s.length(); i++) {
            int v = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".indexOf(s.charAt(i));
            if (v < 0) continue;
            buffer = (buffer << 6) | v;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out.write((buffer >> bits) & 0xff);
            }
        }
        return out.toByteArray();
    }

    /**
     * The ERP gives a new refresh token each time and signs the user out if an old one is used twice,
     * so only one refresh may run at a time and the others must pick up its result.
     */
    private String freshAccessToken(String rejected) throws IOException, ErpException {
        synchronized (refreshLock) {
            String current = tokens.accessToken();
            boolean usable = current != null && !current.equals(rejected)
                    && System.currentTimeMillis() < tokens.accessExpiresAt() - EXPIRY_MARGIN_MS;
            if (usable) return current;
            String refresh = tokens.refreshToken();
            if (refresh == null) throw new ErpException(401, "Please sign in again", null);
            try {
                keep(asObject(send("POST", "/auth/refresh", Json.obj("refreshToken", refresh), null)));
            } catch (ErpException e) {
                if (e.status == 401 || e.status == 400) {
                    tokens.clearTokens();
                    throw new ErpException(401, "Please sign in again", null);
                }
                throw e;
            }
            return tokens.accessToken();
        }
    }

    /** A valid access token, for a page of the ERP that is shown inside the app. rejected = the one the ERP has just refused, or null. */
    public String accessToken(String rejected) throws IOException, ErpException {
        return freshAccessToken(rejected);
    }

    /** Which of its pages the ERP on the server can show inside the app: see ErpScreens.level. 0 = it is older than that; it answers with its start page instead. */
    public int pagesForTheApp() throws IOException {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(tokens.baseUrl() + "/in-app.json").openConnection();
            c.setConnectTimeout(10_000);
            c.setReadTimeout(15_000);
            c.setUseCaches(false);
            int status = c.getResponseCode();
            if (status >= 500) throw new IOException("status " + status);        // being restarted
            return status == 200 ? new JSONObject(new String(readAll(c.getInputStream()), UTF8)).optInt("pagesForTheApp") : 0;
        } catch (JSONException e) {
            return 0;
        } catch (IOException e) {
            throw new OfflineException(e);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    // ------------------------------------------------------------------ generic calls

    public JSONObject get(String path) throws IOException, ErpException {
        return asObject(authed("GET", path, null));
    }

    public JSONArray getArray(String path) throws IOException, ErpException {
        return asArray(authed("GET", path, null));
    }

    public byte[] getBytes(String path) throws IOException, ErpException {
        return authed("GET", path, null);
    }

    public JSONObject post(String path, JSONObject body) throws IOException, ErpException {
        return asObject(authed("POST", path, body));
    }

    public JSONObject patch(String path, JSONObject body) throws IOException, ErpException {
        return asObject(authed("PATCH", path, body));
    }

    public JSONObject put(String path, JSONObject body) throws IOException, ErpException {
        return asObject(authed("PUT", path, body));
    }

    public static String q(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private byte[] authed(String method, String path, Object body) throws IOException, ErpException {
        String token = freshAccessToken(null);
        try {
            return send(method, path, body, token);
        } catch (ErpException e) {
            if (e.status != 401) throw e;
            return send(method, path, body, freshAccessToken(token));      // refused before any work was done: safe to repeat
        }
    }

    // ------------------------------------------------------------------ billing

    public JSONObject createDraft(JSONObject body) throws IOException, ErpException {
        return post("/pos/invoices", body);
    }

    public JSONObject finalizeInvoice(String id, JSONObject body) throws IOException, ErpException {
        return post("/pos/invoices/" + id + "/finalize", body);
    }

    public void cancelDraft(String id, String reason) throws IOException, ErpException {
        post("/pos/invoices/" + id + "/cancel", Json.obj("reason", reason));
    }

    /** Sends bills made earlier. Sending the same bill twice is safe: the ERP recognises its clientUuid. */
    public JSONArray pushSales(String deviceId, JSONArray ops) throws IOException, ErpException {
        return Json.arr(post("/sync/push", Json.obj("deviceId", deviceId, "ops", ops)), "results");
    }

    /** Customers of the ERP whose name or mobile number has this text in it. */
    public List<Customer> findCustomers(String text, int limit) throws IOException, ErpException {
        JSONArray found = Json.arr(get("/customers?limit=" + limit + "&q=" + q(text)), "items");
        List<Customer> out = new ArrayList<>();
        for (int i = 0; i < found.length(); i++) if (found.optJSONObject(i) != null) out.add(customer(found.optJSONObject(i)));
        return out;
    }

    /** null: the ERP has nobody with this number. */
    public Customer customerByMobile(String mobile) throws IOException, ErpException {
        for (Customer c : findCustomers(mobile, 20)) if (mobile.equals(c.mobile)) return c;
        return null;
    }

    /** Status 409: the mobile number belongs to a customer already. address and remarks may be empty. */
    public Customer createCustomer(String name, String mobile, String address, String remarks) throws IOException, ErpException {
        JSONObject body = Json.obj("name", name, "mobile", mobile);
        if (!address.isEmpty()) Json.put(body, "address", address);
        if (!remarks.isEmpty()) Json.put(body, "remarks", remarks);
        return customer(post("/customers", body));
    }

    private static Customer customer(JSONObject o) {
        Customer c = new Customer();
        c.erp_id = Json.str(o, "_id");
        c.name = Json.str(o, "name", "");
        c.mobile = Json.str(o, "mobile", "");
        c.address = Json.str(o, "address", "");
        return c;
    }

    /** The customer with this mobile, created when new. Returns its id. pan is optional; one that the ERP already has is never changed here. */
    public String ensureCustomer(String name, String mobile, String pan) throws IOException, ErpException {
        try {
            JSONObject body = Json.obj("name", name, "mobile", mobile);
            if (pan != null) Json.put(body, "pan", pan);
            return Json.str(post("/customers", body), "_id");
        } catch (ErpException e) {
            if (e.status != 409) throw e;
            JSONArray found = Json.arr(get("/customers?limit=20&q=" + q(mobile)), "items");
            for (int i = 0; i < found.length(); i++) {
                JSONObject c = found.optJSONObject(i);
                if (c == null || !mobile.equals(Json.str(c, "mobile"))) continue;
                String id = Json.str(c, "_id");
                if (pan != null && Json.str(c, "pan") == null) {
                    try {
                        savePan(id, pan);
                    } catch (ErpException ignored) {
                        // the PAN is optional: it must not stop the bill
                    }
                }
                return id;
            }
            throw e;
        }
    }

    private void savePan(String customerId, String pan) throws IOException, ErpException {
        patch("/customers/" + customerId, Json.obj("pan", pan));
    }

    /** An empty one removes it. */
    public void saveTaxIds(String customerId, String pan, String gstin) throws IOException, ErpException {
        patch("/customers/" + customerId, Json.obj("pan", pan.isEmpty() ? JSONObject.NULL : pan, "gstin", gstin.isEmpty() ? JSONObject.NULL : gstin));
    }

    /** Hallmark ids (HUID) of this product's pieces that are in stock at this branch. They move along when pieces are sent to another branch. */
    public List<String> huidsInStock(String productId, String branchId) throws IOException, ErpException {
        final int size = 100;                                               // the ERP's largest page
        List<String> out = new ArrayList<>();
        for (int page = 1; page <= 10; page++) {
            JSONArray a = Json.arr(get("/huid?status=IN_STOCK&productId=" + productId + (branchId == null ? "" : "&branchId=" + branchId) + "&limit=" + size + "&page=" + page), "items");
            for (int i = 0; i < a.length(); i++) out.add(Json.str(a.optJSONObject(i), "huid", ""));
            if (a.length() < size) break;
        }
        return out;
    }

    /** HUIDs of pieces that are in stock already. */
    public void addHuids(String productId, String branchId, List<String> huids) throws IOException, ErpException {
        authed("POST", "/huid", Json.obj("productId", productId, "branchId", branchId, "huids", new JSONArray(huids)));     // the answer is a list
    }

    // ------------------------------------------------------------------ vendors (suppliers in the ERP; owner and admin only)

    public List<JSONObject> suppliers() throws IOException, ErpException {
        final int size = 100;                                               // the ERP's largest page
        List<JSONObject> out = new ArrayList<>();
        for (int page = 1; page <= 20; page++) {
            JSONArray a = Json.arr(get("/suppliers?limit=" + size + "&page=" + page), "items");
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
            if (a.length() < size) break;
        }
        return out;
    }

    /** mobile may be empty. */
    public JSONObject addSupplier(String name, String mobile) throws IOException, ErpException {
        JSONObject body = Json.obj("name", name);
        if (!mobile.isEmpty()) Json.put(body, "mobile", mobile);
        return post("/suppliers", body);
    }

    // ------------------------------------------------------------------ photos

    public JSONObject uploadImage(String productId, byte[] jpeg) throws IOException, ErpException {
        return asObject(authed("POST", "/products/" + productId + "/images", jpeg));
    }

    /** A photo for one bill, not for the item itself. Returns its address in the ERP. */
    public String uploadPhoto(byte[] jpeg) throws IOException, ErpException {
        String url = Json.str(asObject(authed("POST", "/uploads", jpeg)), "url");
        if (url == null) throw new ErpException(502, "The ERP sent an unexpected answer", null);
        return url;
    }

    /** Puts photos first in this order and deletes others. Addresses are the ERP's own, like /api/v1/uploads/x.jpg. */
    public JSONObject arrangeImages(String productId, List<String> order, List<String> remove) throws IOException, ErpException {
        return put("/products/" + productId + "/images", Json.obj("images", new JSONArray(order), "remove", new JSONArray(remove)));
    }

    // ------------------------------------------------------------------ transport

    /** body: JSONObject → JSON, byte[] → one JPEG as multipart "file", null → no body. */
    private byte[] send(String method, String path, Object body, String token) throws IOException, ErpException {
        HttpURLConnection c = null;
        int status;
        byte[] answer;
        try {
            c = (HttpURLConnection) new URL(tokens.baseUrl() + "/api/v1" + path).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(10_000);
            c.setReadTimeout(body instanceof byte[] ? 90_000 : 30_000);
            c.setInstanceFollowRedirects(false);                            // a sign-in must never follow a redirect to another site
            c.setRequestProperty("Accept", "application/json");
            if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                byte[] data;
                if (body instanceof byte[]) {
                    String boundary = "ajay" + Long.toHexString(System.nanoTime());
                    c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
                    data = multipart(boundary, (byte[]) body);
                } else {
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    data = body.toString().getBytes(UTF8);
                }
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(data.length);                 // also stops the system from silently sending a POST twice
                try (OutputStream out = c.getOutputStream()) {
                    out.write(data);
                }
            }
            try {
                status = c.getResponseCode();
                answer = readAll(status >= 400 ? c.getErrorStream() : c.getInputStream());
            } catch (HttpRetryException e) {
                status = e.responseCode();
                answer = new byte[0];
            }
        } catch (IOException e) {
            throw new OfflineException(e);
        } finally {
            if (c != null) c.disconnect();
        }
        if (status >= 200 && status < 300) return answer;
        throw refusal(status, answer);
    }

    private static byte[] multipart(String boundary, byte[] jpeg) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(jpeg.length + 300);
        b.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"photo.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes(UTF8));
        b.write(jpeg);
        b.write(("\r\n--" + boundary + "--\r\n").getBytes(UTF8));
        return b.toByteArray();
    }

    private static byte[] readAll(InputStream in) throws IOException {
        if (in == null) return new byte[0];
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) != -1) b.write(buf, 0, n);
        in.close();
        return b.toByteArray();
    }

    /** NestJS sends {message: "text" | ["text", …], code?}. */
    private static ErpException refusal(int status, byte[] answer) {
        String message = null, code = null;
        try {
            JSONObject o = new JSONObject(new String(answer, UTF8));
            code = Json.str(o, "code");
            JSONArray many = o.optJSONArray("message");
            if (many != null) {
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < many.length(); i++) b.append(i > 0 ? "; " : "").append(many.optString(i));
                message = b.toString();
            } else message = Json.str(o, "message");
        } catch (JSONException ignored) {
            // not JSON: a proxy or hosting error page
        }
        if (message == null || message.isEmpty()) {
            if (status >= 300 && status < 400) message = "The ERP address redirects somewhere else. Use its exact https address.";
            else if (status == 404) message = "Not found in the ERP (404)";
            else if (status == 429) message = "The ERP is busy. Try again in a minute.";
            else message = "The ERP had a problem (" + status + ")";
        }
        return new ErpException(status, message, code);
    }

    private static JSONObject asObject(byte[] b) throws ErpException {
        String s = new String(b, UTF8).trim();
        if (s.isEmpty()) return new JSONObject();
        try {
            return new JSONObject(s);
        } catch (JSONException e) {
            throw new ErpException(502, "This address did not answer like the ERP", null);
        }
    }

    private static JSONArray asArray(byte[] b) throws ErpException {
        try {
            return new JSONArray(new String(b, UTF8));
        } catch (JSONException e) {
            throw new ErpException(502, "This address did not answer like the ERP", null);
        }
    }
}
