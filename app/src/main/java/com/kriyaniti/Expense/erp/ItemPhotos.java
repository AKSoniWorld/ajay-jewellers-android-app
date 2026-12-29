package com.kriyaniti.Expense.erp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The photos of one item while it is added or changed: the order on screen, the ones to delete and the new ones.
 * Nothing reaches the ERP before save(), and save() can be called again after a lost connection: it goes on where it stopped.
 */
public final class ItemPhotos {

    public static final class Photo {
        /** What to show: a web address, or the picture on this phone. */
        public final Object picture;
        private volatile String path;                                 // its address in the ERP; null = not sent yet

        private Photo(Object picture, String path) {
            this.picture = picture;
            this.path = path;
        }
    }

    /** Makes the JPEG of a picture on this phone. */
    public interface Source { byte[] jpeg(Object picture) throws IOException; }

    private static final String UPLOADS = "/api/v1/uploads/";

    /** In the order on screen; the first one is the main photo. */
    public final List<Photo> list = new ArrayList<>();
    private final List<String> removed = new ArrayList<>();
    private List<String> inErp = new ArrayList<>();                   // as the ERP was last heard to have them
    private boolean uploadUnsure;

    /** urls: the full web addresses the item has now. */
    public void start(Collection<String> urls) {
        for (String url : urls) {
            int at = url.indexOf(UPLOADS);
            String path = at < 0 ? url : url.substring(at);
            list.add(new Photo(url, path));
            inErp.add(path);
        }
    }

    public void add(Object picture) { list.add(new Photo(picture, null)); }

    public void remove(int at) {
        Photo p = list.remove(at);
        if (p.path != null) removed.add(p.path);
    }

    public void move(int from, int to) { list.add(to, list.remove(from)); }

    /** Blocking. Returns the item as the ERP has it after the last step, or null when the photos did not change. */
    public JSONObject save(ErpApi api, String productId, Source source) throws IOException, ErpException {
        JSONObject product = null;
        if (!removed.isEmpty()) {                                     // first, so that there is room for the new ones
            product = heard(api.arrangeImages(productId, new ArrayList<String>(), removed));
            removed.clear();
        }
        for (Photo p : new ArrayList<>(list)) {
            if (p.path != null) continue;
            if (uploadUnsure) {                                       // the last upload got no answer: it may have arrived all the same
                List<String> before = inErp;
                product = heard(api.get("/products/" + productId));
                uploadUnsure = false;
                for (String path : inErp) if (!before.contains(path)) p.path = path;
                if (p.path != null) continue;
            }
            byte[] jpeg = source.jpeg(p.picture);
            try {
                product = heard(api.uploadImage(productId, jpeg));
            } catch (OfflineException e) {
                uploadUnsure = true;
                throw e;
            } catch (ErpException e) {
                uploadUnsure = e.isUncertain();
                throw e;
            }
            if (inErp.isEmpty()) throw new ErpException(502, "The ERP sent an unexpected answer", null);
            p.path = inErp.get(inErp.size() - 1);
        }
        List<String> wanted = new ArrayList<>(), now = new ArrayList<>(inErp);
        for (Photo p : list) wanted.add(p.path);
        now.retainAll(wanted);
        if (!now.equals(wanted)) product = heard(api.arrangeImages(productId, wanted, new ArrayList<String>()));
        return product;
    }

    private JSONObject heard(JSONObject product) {
        List<String> images = new ArrayList<>();
        JSONArray a = Json.arr(product, "images");
        for (int i = 0; i < a.length(); i++) images.add(a.optString(i));
        inErp = images;
        return product;
    }
}
