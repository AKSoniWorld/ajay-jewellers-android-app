package com.kriyaniti.Expense.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Makes a photo small enough for the ERP, which takes JPEG, PNG or WebP up to 3 MB. */
public final class Photo {

    private static final int MAX_SIDE = 1600, MAX_BYTES = 2_800_000;

    private Photo() {}

    public static byte[] prepare(Context ctx, Uri uri) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = open(ctx, uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        int side = Math.max(o.outWidth, o.outHeight), sample = 1;
        while (side / (sample * 2) >= MAX_SIDE) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap b;
        try (InputStream in = open(ctx, uri)) {
            b = BitmapFactory.decodeStream(in, null, o);
        }
        if (b == null) throw new IOException("Not a picture");
        side = Math.max(b.getWidth(), b.getHeight());
        if (side > MAX_SIDE) b = Bitmap.createScaledBitmap(b, Math.max(1, b.getWidth() * MAX_SIDE / side), Math.max(1, b.getHeight() * MAX_SIDE / side), true);
        for (int quality = 88; ; quality -= 12) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.JPEG, quality, out);
            if (out.size() <= MAX_BYTES || quality <= 40) return out.toByteArray();
        }
    }

    private static InputStream open(Context ctx, Uri uri) throws IOException {
        InputStream in = ctx.getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("The picture could not be opened");
        return in;
    }
}
