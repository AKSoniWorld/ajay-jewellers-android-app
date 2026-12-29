package com.kriyaniti.Expense.utils;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.bumptech.glide.Glide;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.ErpApi;
import com.kriyaniti.Expense.model.Item;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Sends item photos to WhatsApp, and opens or sends the PDFs of bills and dairy receipts. */
public final class Sharing {

    private Sharing() {}

    /** Like the ERP's public catalogue: no price, making charge or stock in the message. */
    public static String message(Item i) {
        return "✨ " + i.name + "\nCategory: " + i.categoryText() + "\nMetal: " + i.metalName() + "\nWeight: " + i.weightText()
                + "\nPurity: " + i.purityName() + "\n📞 Contact us for more details";
    }

    public static void photos(final Context ctx, final List<String> urls, final String message) {
        if (urls.isEmpty()) {
            Toast.makeText(ctx, "This item has no photo to share", Toast.LENGTH_SHORT).show();
            return;
        }
        final Context app = ctx.getApplicationContext();
        Erp.get(app).run(() -> {
            List<File> files = new ArrayList<>();
            for (String url : urls) files.add(Glide.with(app).downloadOnly().load(url).submit().get());
            return files;
        }, new Erp.Callback<List<File>>() {
            @Override
            public void onDone(List<File> files) {
                WhatsAppMultiImageShareHelper.shareMultipleGlideImagesToWhatsApp(ctx, files, message);
            }

            @Override
            public void onError(String error) {
                Toast.makeText(app, "The photos could not be loaded. Check the internet connection.", Toast.LENGTH_LONG).show();
            }
        });
    }

    /** Fetches the bill's PDF from the ERP and opens the phone's share or view screen. */
    public static void billPdf(final Context ctx, final String invoiceId, final String number, final boolean share) {
        pdf(ctx, "/pos/invoices/" + invoiceId + "/pdf", "bill_" + number, "Bill " + number, share);
    }

    /** The ERP's receipt for an instalment of dairy savings. */
    public static void dairyReceipt(Context ctx, String receiptNo, boolean share) {
        pdf(ctx, "/dairy/receipts/" + ErpApi.q(receiptNo) + "/pdf", "receipt_" + receiptNo, "Receipt " + receiptNo, share);
    }

    private static void pdf(final Context ctx, final String path, final String fileName, final String title, final boolean share) {
        final Erp erp = Erp.get(ctx);
        final Context app = ctx.getApplicationContext();
        Toast.makeText(app, "Getting " + title + "…", Toast.LENGTH_SHORT).show();
        erp.run(() -> {
            byte[] pdf = erp.api.getBytes(path);
            File f = new File(app.getCacheDir(), fileName.replaceAll("[^A-Za-z0-9_-]", "_") + ".pdf");
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(pdf);
            }
            return f;
        }, new Erp.Callback<File>() {
            @Override
            public void onDone(File f) {
                file(ctx, f, "application/pdf", title, null, share);
            }

            @Override
            public void onError(String message) {
                Toast.makeText(app, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    /** Opens a file of the app's cache with another app, or offers it to WhatsApp, mail, Drive and so on. text goes with it, or null. */
    public static void file(Context ctx, File f, String type, String title, String text, boolean share) {
        Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", f);
        Intent i;
        if (share) {
            i = new Intent(Intent.ACTION_SEND);
            i.setType(type);
            i.putExtra(Intent.EXTRA_STREAM, uri);
            if (text != null && !text.isEmpty()) i.putExtra(Intent.EXTRA_TEXT, text);
        } else {
            i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, type);
        }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            ctx.startActivity(Intent.createChooser(i, title));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(ctx, "No app on this phone opens this file", Toast.LENGTH_LONG).show();
        }
    }
}
