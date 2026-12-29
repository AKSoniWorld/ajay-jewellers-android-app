package com.kriyaniti.Expense;

import android.app.Activity;
import android.app.Application;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * From Android 15 on, apps draw behind the status bar and the navigation buttons, and Android 16 gives no way out of it.
 * This keeps every screen, also the photo editor that comes from a library, clear of them. Older phones are not touched.
 */
public class ShopApp extends Application implements Application.ActivityLifecycleCallbacks {

    private static final int ANDROID_15 = 35;

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= ANDROID_15) registerActivityLifecycleCallbacks(this);
    }

    /** For a screen this runs before it sets its layout, so this is the outermost box and everything ends up inside it. */
    public static void keepClearOfSystemBars(@Nullable final Window window) {
        if (window == null || Build.VERSION.SDK_INT < ANDROID_15) return;
        View content = window.getDecorView().findViewById(android.R.id.content);
        if (content == null) return;
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            int types = WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout();
            // Screens that make room for the keyboard; the others are moved up by Android itself (adjustPan).
            if ((window.getAttributes().softInputMode & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST) == WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                types |= WindowInsets.Type.ime();
            Insets i = insets.getInsets(types);
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
        content.requestApplyInsets();
        WindowInsetsController bars = window.getInsetsController();
        int dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        if (bars != null) bars.setSystemBarsAppearance(dark, dark);          // dark clock and buttons on the app's light background
    }

    @Override
    public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
        keepClearOfSystemBars(activity.getWindow());
    }

    @Override public void onActivityStarted(@NonNull Activity activity) {}
    @Override public void onActivityResumed(@NonNull Activity activity) {}
    @Override public void onActivityPaused(@NonNull Activity activity) {}
    @Override public void onActivityStopped(@NonNull Activity activity) {}
    @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {}
    @Override public void onActivityDestroyed(@NonNull Activity activity) {}
}
