package com.kriyaniti.Expense.activity;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.kriyaniti.Expense.R;
import com.yalantis.ucrop.UCrop;

import java.io.File;

public class ImageEditorActivity extends AppCompatActivity {

    private Uri sourceUri;
    private Uri destinationUri;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sourceUri = Uri.parse(getIntent().getStringExtra("image_uri"));

        destinationUri = Uri.fromFile(
                new File(getCacheDir(), "edited_" + System.currentTimeMillis() + ".jpg")
        );

        startCrop();
    }

    private void startCrop() {
        UCrop.Options options = new UCrop.Options();
        // options.setCompressionQuality(90);

        options.setFreeStyleCropEnabled(true);
        options.setHideBottomControls(false);
        options.setShowCropGrid(true);
        options.setShowCropFrame(true);

        options.setToolbarTitle("Edit Image");
        options.setToolbarColor(ContextCompat.getColor(this, R.color.colorBackground));
        options.setStatusBarColor(ContextCompat.getColor(this, R.color.black));

        UCrop.of(sourceUri, destinationUri)
                .withOptions(options)
                .start(this);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == UCrop.REQUEST_CROP && resultCode == RESULT_OK) {
            Uri resultUri = UCrop.getOutput(data);

            Intent result = new Intent();
            result.putExtra("edited_uri", resultUri.toString());
            setResult(RESULT_OK, result);
            finish();

        } else if (requestCode == UCrop.REQUEST_CROP) {
            Intent result = new Intent();
            result.putExtra("crop_error", true);
            setResult(RESULT_CANCELED, result);
            finish();
        }
    }
}
