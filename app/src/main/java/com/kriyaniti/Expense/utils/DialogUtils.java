package com.kriyaniti.Expense.utils;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.LayoutRes;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.kriyaniti.Expense.ShopApp;

public final class DialogUtils {

    private DialogUtils() {
        // Utility class
    }

    public interface OnSingleChoiceSelected {
        void onSelected(int index, String value);
    }

    /** The screen was left while the ERP was still answering. Android ends the app when a window is opened on it then. */
    public static boolean isGone(Context context) {
        return context == null || context instanceof Activity && (((Activity) context).isFinishing() || ((Activity) context).isDestroyed());
    }

    public static Dialog createDialog(Context context, @LayoutRes int layoutResId) {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(layoutResId);
        dialog.setCancelable(true);
        return dialog;
    }

    public static void showSingleChoiceDialog(Context context,
                                              String title,
                                              String[] items,
                                              int initialIndex,
                                              @StringRes int positiveResId,
                                              @StringRes int negativeResId,
                                              OnSingleChoiceSelected listener) {
        if (context == null || items == null || items.length == 0) {
            return;
        }
        int safeIndex = Math.max(0, Math.min(initialIndex, items.length - 1));
        final int[] selectedIndex = {safeIndex};

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(title);
        builder.setSingleChoiceItems(items, safeIndex, (dialogInterface, i) -> selectedIndex[0] = i);
        builder.setPositiveButton(positiveResId, (dialogInterface, i) -> {
            int index = selectedIndex[0];
            if (listener != null) {
                listener.onSelected(index, items[index]);
            }
        });
        if (negativeResId != 0) {
            builder.setNegativeButton(negativeResId, null);
        }
        builder.show();
    }

    public static void showMessageDialog(Context context,
                                         String title,
                                         String message,
                                         @StringRes int positiveResId,
                                         @StringRes int negativeResId) {
        if (isGone(context)) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        if (title != null) {
            builder.setTitle(title);
        }
        if (message != null) {
            builder.setMessage(message);
        }
        builder.setPositiveButton(positiveResId, null);
        if (negativeResId != 0) {
            builder.setNegativeButton(negativeResId, null);
        }
        builder.show();
    }

    public static void applyFullWidth(Dialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
        lp.copyFrom(window.getAttributes());
        lp.width = WindowManager.LayoutParams.MATCH_PARENT;
        lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
        window.setAttributes(lp);
    }

    public static void applyWrapContent(Dialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
        lp.copyFrom(window.getAttributes());
        lp.width = WindowManager.LayoutParams.WRAP_CONTENT;
        lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
        window.setAttributes(lp);
    }

    public static void applyFullScreen(Dialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        ShopApp.keepClearOfSystemBars(window);
    }
}
