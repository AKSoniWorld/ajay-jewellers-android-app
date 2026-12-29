package com.kriyaniti.Expense.utils;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

public class WhatsAppMultiImageShareHelper {

    public static void shareMultipleGlideImagesToWhatsApp(
            Context context,
            List<File> glideFiles,
            String share_msg
    ) {

        try {
            ArrayList<Uri> imageUris = new ArrayList<>();

            for (File glideFile : glideFiles) {

                Bitmap bitmap = BitmapFactory.decodeFile(
                        glideFile.getAbsolutePath()
                );

                if (bitmap == null) continue;

                File shareFile = new File(
                        context.getCacheDir(),
                        "jewellery_" + System.currentTimeMillis()
                                + "_" + imageUris.size() + ".jpg"
                );

                FileOutputStream out = new FileOutputStream(shareFile);
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out);
                out.flush();
                out.close();

                Uri uri = FileProvider.getUriForFile(
                        context,
                        context.getPackageName() + ".fileprovider",
                        shareFile
                );

                imageUris.add(uri);
            }

            if (imageUris.isEmpty()) {
                Toast.makeText(context, "No images to share", Toast.LENGTH_SHORT).show();
                return;
            }

            Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
            intent.setType("image/jpeg");
            intent.putParcelableArrayListExtra(
                    Intent.EXTRA_STREAM,
                    imageUris
            );
            intent.putExtra(Intent.EXTRA_TEXT, share_msg);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setPackage("com.whatsapp");
            try {
                context.startActivity(intent);
            } catch (ActivityNotFoundException e) {
                intent.setPackage("com.whatsapp.w4b");                    // WhatsApp Business
                context.startActivity(intent);
            }

        } catch (ActivityNotFoundException e) {
            Toast.makeText(context, "WhatsApp not installed", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(context, "Image sharing failed", Toast.LENGTH_SHORT).show();
            e.printStackTrace();
        }
    }
}