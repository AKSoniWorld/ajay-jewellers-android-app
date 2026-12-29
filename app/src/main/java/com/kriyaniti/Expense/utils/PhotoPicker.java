package com.kriyaniti.Expense.utils;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.activity.ImageEditorActivity;

import java.io.File;

/** Camera or gallery, then the crop screen. The fragment passes its onActivityResult on to this. */
public class PhotoPicker {

    public interface OnPhoto { void picked(Uri picture); }

    private static final int REQ_CAMERA = 5101, REQ_GALLERY = 5103, REQ_EDITED = 5105;

    private final Fragment fragment;
    private final OnPhoto listener;
    private Uri cameraPhoto;

    public PhotoPicker(Fragment fragment, OnPhoto listener) {
        this.fragment = fragment;
        this.listener = listener;
    }

    public void ask() {
        final BottomSheetDialog sheet = new BottomSheetDialog(fragment.requireContext());
        View view = LayoutInflater.from(fragment.requireContext()).inflate(R.layout.bottom_sheet_image_source, null);
        view.findViewById(R.id.option_camera).setOnClickListener(v -> {
            sheet.dismiss();
            openCamera();
        });
        view.findViewById(R.id.option_gallery).setOnClickListener(v -> {
            sheet.dismiss();
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("image/*");
            start(Intent.createChooser(pick, "Choose a photo"), REQ_GALLERY);
        });
        sheet.setContentView(view);
        sheet.show();
    }

    private void openCamera() {
        Context ctx = fragment.requireContext();
        File file = new File(ctx.getCacheDir(), "camera_" + System.currentTimeMillis() + ".jpg");
        cameraPhoto = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", file);
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        i.putExtra(MediaStore.EXTRA_OUTPUT, cameraPhoto);
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        start(i, REQ_CAMERA);
    }

    private void start(Intent i, int request) {
        try {
            fragment.startActivityForResult(i, request);
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            Toast.makeText(fragment.requireContext(), "Allow the camera for this app in the phone's settings", Toast.LENGTH_LONG).show();
        }
    }

    /** Returns true when the result was for a photo. */
    public boolean onActivityResult(int request, int result, @Nullable Intent data) {
        if (request != REQ_CAMERA && request != REQ_GALLERY && request != REQ_EDITED) return false;
        if (result != Activity.RESULT_OK) return true;
        if (request == REQ_EDITED) {
            String edited = data == null ? null : data.getStringExtra("edited_uri");
            if (edited != null) listener.picked(Uri.parse(edited));
            return true;
        }
        Uri taken = request == REQ_CAMERA ? cameraPhoto : data == null ? null : data.getData();
        if (taken != null) {
            Intent edit = new Intent(fragment.requireContext(), ImageEditorActivity.class);
            edit.putExtra("image_uri", taken.toString());
            edit.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            fragment.startActivityForResult(edit, REQ_EDITED);
        }
        return true;
    }
}
