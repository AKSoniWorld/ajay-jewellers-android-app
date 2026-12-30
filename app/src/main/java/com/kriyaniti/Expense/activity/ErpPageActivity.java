package com.kriyaniti.Expense.activity;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.ErpPages;
import com.kriyaniti.Expense.erp.ErpScreens;
import com.kriyaniti.Expense.utils.Sharing;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * A page of the ERP inside the app: custom orders and everything under "Advanced" in the menu. The page uses the app's sign-in and branch, and hands PDFs,
 * prints, photos and links to other apps over to the phone. The page's side of this is lib/phone.ts in the ERP: change both together.
 * These pages need internet; the app's own screens do not.
 */
public class ErpPageActivity extends AppCompatActivity {

    private static final String PATH = "path", TITLE = "title";
    private static final int REQ_FILES = 6101, REQ_PHOTO = 6103, REQ_CAMERA_ALLOWED = 6105;

    private Erp erp;
    private FrameLayout frame;
    private TextView title, messageText;
    private View progress, message;
    private WebView web, paper;
    private String startUrl;
    private int level;                                     // how new the ERP has to be for this page

    private volatile boolean inside, ready;                // inside: the page shown is the ERP's, only then it is answered. ready: the page has started
    private boolean failed, clearHistory, askedPage;
    private ValueCallback<Uri[]> photosFor;                // the page waits for the files it asked for
    private Uri cameraPhoto;
    private PermissionRequest cameraFor;

    /** path as in the ERP, for example "/loans". */
    public static void open(Context ctx, String path, String title) {
        ctx.startActivity(new Intent(ctx, ErpPageActivity.class).putExtra(PATH, path).putExtra(TITLE, title));
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        if (getSupportActionBar() != null) getSupportActionBar().hide();
        erp = Erp.get(this);
        String path = getIntent().getStringExtra(PATH);
        if (!erp.session.isSignedIn() || path == null) {
            finish();
            return;
        }
        startUrl = erp.session.baseUrl() + path;
        level = ErpScreens.level(path);
        setContentView(R.layout.activity_erp_page);
        frame = findViewById(R.id.page_frame);
        title = findViewById(R.id.page_title);
        progress = findViewById(R.id.page_progress);
        message = findViewById(R.id.page_message);
        messageText = findViewById(R.id.page_message_text);
        title.setText(getIntent().getStringExtra(TITLE));
        findViewById(R.id.page_back).setOnClickListener(v -> back());
        findViewById(R.id.page_refresh).setOnClickListener(v -> refresh());
        findViewById(R.id.page_again).setOnClickListener(v -> start());
        start();
    }

    // ------------------------------------------------------------------ opening

    private void start() {
        failed = false;
        message.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        if (web == null && !makeWeb()) {
            fail(getString(R.string.page_no_webview));
            return;
        }
        erp.run(() -> erp.api.pagesForTheApp(), new Erp.Callback<Integer>() {
            @Override
            public void onDone(Integer has) {
                if (gone()) return;
                if (has < level) {
                    fail(getString(R.string.page_old_erp));
                    return;
                }
                erp.session.setPagesUsed(true);
                clearHistory = true;
                inside = true;
                web.loadUrl(startUrl);
            }

            @Override
            public void onError(String text) {
                if (!gone()) fail(text + "\n\n" + getString(R.string.page_needs_internet));
            }
        });
    }

    @SuppressLint("SetJavaScriptEnabled")
    private boolean makeWeb() {
        try {
            web = new WebView(this);
        } catch (RuntimeException e) {                     // switched off, or being updated by the Play Store at this moment
            android.util.Log.e("ErpPage", "No WebView", e);
            return false;
        }
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setMediaPlaybackRequiresUserGesture(false);      // the camera picture while a QR tag is scanned
        web.setWebViewClient(new Pages());
        web.setWebChromeClient(new Asks());
        web.addJavascriptInterface(new Bridge(), "AjayApp");
        web.setBackgroundColor(ContextCompat.getColor(this, R.color.background));
        frame.addView(web, 0, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return true;
    }

    private void refresh() {
        if (failed || web == null || !ready) start();
        else web.reload();
    }

    private void fail(String text) {
        failed = true;
        progress.setVisibility(View.GONE);
        messageText.setText(text);
        message.setVisibility(View.VISIBLE);
    }

    private boolean gone() { return isFinishing() || isDestroyed(); }

    // ------------------------------------------------------------------ going back

    @Override
    public void onBackPressed() {
        back();
    }

    /** Closes an open window of the page first, then goes one page back, then leaves. */
    private void back() {
        if (failed || web == null || !ready || askedPage) {              // askedPage: the page did not answer the last time
            leave();
            return;
        }
        askedPage = true;
        web.evaluateJavascript("!!(window.ajayBack&&window.ajayBack())", closed -> {
            askedPage = false;
            if (gone() || "true".equals(closed)) return;
            if (web.canGoBack()) web.goBack();
            else leave();
        });
    }

    private void leave() {
        int waiting = erp.session.pagesWaiting();
        if (waiting == 0 || failed) {
            finish();
            return;
        }
        new AlertDialog.Builder(this).setTitle(R.string.page_waiting_title).setMessage(R.string.page_waiting)
                .setPositiveButton(R.string.page_stay, null)
                .setNegativeButton(R.string.page_leave, (d, i) -> finish()).show();
    }

    // ------------------------------------------------------------------ what the page may ask for

    /** Called by the page, never on the screen's thread. The names and the order of the values are those of lib/phone.ts. */
    public final class Bridge {

        @JavascriptInterface
        public String session() {
            return inside ? ErpPages.session(erp.session, System.currentTimeMillis()) : "";
        }

        @JavascriptInterface
        public void renew(String rejected) {
            if (!inside) return;
            erp.renewForPage(rejected, new Erp.Callback<String>() {
                @Override
                public void onDone(String answer) { tell(answer); }

                @Override
                public void onError(String text) { tell("{\"state\":\"offline\"}"); }

                private void tell(String answer) {
                    if (!gone() && web != null) web.evaluateJavascript("window.ajayRenewed&&window.ajayRenewed(" + answer + ")", null);
                }
            });
        }

        /** The menu behind this screen then shows the sign-in. */
        @JavascriptInterface
        public void signedOut() {
            onScreen(ErpPageActivity.this::finish);
        }

        @JavascriptInterface
        public void ready() {
            ready = true;
        }

        @JavascriptInterface
        public void title(String text) {
            onScreen(() -> title.setText(text));
        }

        @JavascriptInterface
        public void waiting(int count) {
            if (inside) erp.session.setPagesWaiting(count);
        }

        @JavascriptInterface
        public void file(String base64, String name, String type, String action, String text) {
            if (!inside) return;
            File f = new File(getCacheDir(), ErpPages.fileName(name));
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(Base64.decode(base64, Base64.DEFAULT));
            } catch (IOException | IllegalArgumentException e) {
                onScreen(() -> Toast.makeText(ErpPageActivity.this, R.string.page_no_file, Toast.LENGTH_LONG).show());
                return;
            }
            onScreen(() -> Sharing.file(ErpPageActivity.this, f, type, name, text, "share".equals(action)));
        }

        @JavascriptInterface
        public void print(String html, String name) {
            if (inside) onScreen(() -> printPage(html, name));
        }

        private void onScreen(Runnable work) {
            runOnUiThread(() -> {
                if (!gone()) work.run();
            });
        }
    }

    /** Tags and small receipts, through Android's own print screen. */
    private void printPage(final String html, final String name) {
        final PrintManager printer = (PrintManager) getSystemService(PRINT_SERVICE);
        if (printer == null) {
            Toast.makeText(this, R.string.page_no_print, Toast.LENGTH_LONG).show();
            return;
        }
        paper = new WebView(this);                                        // kept until the next print: it draws while the print screen is open
        paper.setWebViewClient(new WebViewClient() {
            private boolean sent;

            @Override
            public void onPageFinished(WebView v, String url) {
                if (sent || gone()) return;
                sent = true;
                PrintAttributes.Builder a = new PrintAttributes.Builder();
                int[] mm = ErpPages.paperMm(html);
                if (mm != null) a.setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                        .setMediaSize(new PrintAttributes.MediaSize("ajay_" + mm[0] + "x" + mm[1], mm[0] + " × " + mm[1] + " mm", mm[0] * 10000 / 254, mm[1] * 10000 / 254));
                printer.print(name, v.createPrintDocumentAdapter(name), a.build());
            }

            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) { return true; }       // Pages tells the user
        });
        paper.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
    }

    // ------------------------------------------------------------------ loading

    private final class Pages extends WebViewClient {

        /** Links to WhatsApp, a phone number or another website are opened by the phone, not here. */
        @Override
        public boolean shouldOverrideUrlLoading(WebView v, String url) {
            if (ErpPages.isErp(erp.session.baseUrl(), url)) return false;
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (ActivityNotFoundException | SecurityException e) {
                Toast.makeText(ErpPageActivity.this, R.string.page_no_app, Toast.LENGTH_LONG).show();
            }
            return true;
        }

        @Override
        public void onPageStarted(WebView v, String url, Bitmap icon) {
            inside = ErpPages.isErp(erp.session.baseUrl(), url);
            if (!inside) v.stopLoading();
        }

        @Override
        public void onPageFinished(WebView v, String url) {
            if (failed || gone()) return;
            progress.setVisibility(View.GONE);
            if (clearHistory) v.clearHistory();
            clearHistory = false;
            if (!ready) fail(getString(R.string.page_old_webview));       // the page is there but its program did not start
        }

        @Override
        public void onReceivedError(WebView v, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame() && !gone()) fail(getString(R.string.page_offline) + "\n\n" + getString(R.string.page_needs_internet));
        }

        @Override
        public void onReceivedHttpError(WebView v, WebResourceRequest request, WebResourceResponse answer) {
            if (request.isForMainFrame() && answer.getStatusCode() >= 500 && !gone()) fail(getString(R.string.page_server_down));
        }

        @Override
        public void onReceivedSslError(WebView v, SslErrorHandler handler, SslError error) {
            handler.cancel();
            if (!gone()) fail(getString(R.string.page_not_safe));
        }

        @Override
        public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
            Toast.makeText(ErpPageActivity.this, R.string.page_closed, Toast.LENGTH_LONG).show();
            finish();
            return true;                                                  // otherwise Android ends the whole app
        }
    }

    // ------------------------------------------------------------------ questions, photos and camera

    private final class Asks extends WebChromeClient {

        @Override
        public boolean onJsConfirm(WebView v, String url, String text, final JsResult answer) {
            if (gone()) {
                answer.cancel();
                return true;
            }
            new AlertDialog.Builder(ErpPageActivity.this).setMessage(text)
                    .setPositiveButton(R.string.yes, (d, i) -> answer.confirm())
                    .setNegativeButton(R.string.cancel, (d, i) -> answer.cancel())
                    .setOnCancelListener(d -> answer.cancel()).show();
            return true;
        }

        @Override
        public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> callback, FileChooserParams wanted) {
            giveFiles(null);
            photosFor = callback;
            boolean pictures = false;
            for (String type : wanted.getAcceptTypes()) if (type != null && type.startsWith("image")) pictures = true;
            boolean many = wanted.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE;
            if (pictures) cameraOrGallery(many);
            else pick(Intent.ACTION_GET_CONTENT, false, many);
            return true;
        }

        @Override
        public void onPermissionRequest(PermissionRequest request) {
            boolean camera = false;
            for (String r : request.getResources()) if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)) camera = true;
            if (!camera || !ErpPages.isErp(erp.session.baseUrl(), request.getOrigin().toString())) {
                request.deny();
                return;
            }
            cameraFor = request;
            if (cameraAllowed()) answerCamera(true);
            else ActivityCompat.requestPermissions(ErpPageActivity.this, new String[]{Manifest.permission.CAMERA}, REQ_CAMERA_ALLOWED);
        }
    }

    private boolean cameraAllowed() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void answerCamera(boolean allowed) {
        if (cameraFor == null) return;
        if (allowed) cameraFor.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
        else cameraFor.deny();
        cameraFor = null;
    }

    @Override
    public void onRequestPermissionsResult(int request, @NonNull String[] permissions, @NonNull int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == REQ_CAMERA_ALLOWED) answerCamera(cameraAllowed());
    }

    /** many: the page takes several pictures at once, for example the sample designs of an order. The camera gives one each time. */
    private void cameraOrGallery(final boolean many) {
        final BottomSheetDialog sheet = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_image_source, null);
        view.findViewById(R.id.option_camera).setOnClickListener(v -> {
            sheet.dismiss();
            takePhoto();
        });
        view.findViewById(R.id.option_gallery).setOnClickListener(v -> {
            sheet.dismiss();
            pick(many ? Intent.ACTION_OPEN_DOCUMENT : Intent.ACTION_GET_CONTENT, true, many);     // this way keeps the file names, which can say where a picture belongs
        });
        sheet.setOnCancelListener(d -> giveFiles(null));
        sheet.setContentView(view);
        sheet.show();
    }

    private void takePhoto() {
        File file = new File(getCacheDir(), "camera_" + System.currentTimeMillis() + ".jpg");
        cameraPhoto = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        i.putExtra(MediaStore.EXTRA_OUTPUT, cameraPhoto);
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startFor(i, REQ_PHOTO);
    }

    private void pick(String action, boolean pictures, boolean many) {
        Intent i = new Intent(action);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(pictures ? "image/*" : "*/*");
        if (many) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startFor(i, REQ_FILES);
    }

    private void startFor(Intent i, int request) {
        try {
            startActivityForResult(i, request);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, request == REQ_PHOTO ? R.string.page_no_camera : R.string.page_no_app, Toast.LENGTH_LONG).show();
            giveFiles(null);
        }
    }

    /** The page waits until it is answered, also when nothing was chosen. */
    private void giveFiles(@Nullable Uri[] files) {
        if (photosFor != null) photosFor.onReceiveValue(files);
        photosFor = null;
    }

    @Override
    protected void onActivityResult(int request, int result, @Nullable Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQ_FILES && request != REQ_PHOTO) return;
        Uri[] files = null;
        if (result == RESULT_OK && request == REQ_PHOTO && cameraPhoto != null) files = new Uri[]{cameraPhoto};
        else if (result == RESULT_OK && request == REQ_FILES && data != null) {
            ClipData many = data.getClipData();
            if (many != null) {
                files = new Uri[many.getItemCount()];
                for (int n = 0; n < files.length; n++) files[n] = many.getItemAt(n).getUri();
            } else if (data.getData() != null) files = new Uri[]{data.getData()};
        }
        giveFiles(files);
    }

    // ------------------------------------------------------------------ coming and going

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    protected void onPause() {
        if (web != null) web.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        giveFiles(null);
        if (web != null) {
            frame.removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
