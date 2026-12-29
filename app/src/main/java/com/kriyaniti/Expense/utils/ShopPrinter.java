package com.kriyaniti.Expense.utils;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.ErpException;
import com.kriyaniti.Expense.erp.Session;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Sends tags and receipts to the Bluetooth printer chosen in the menu, or else to the paired "Seznik 2 in 1 printer".
 * The text itself is made in {@link PrintText}.
 */
public final class ShopPrinter {

    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final String PRINTER_NAME = "seznik2in1printer";

    private ShopPrinter() {}

    public static void print(final Context context, final String text) {
        final Context app = context.getApplicationContext();
        Erp.get(app).run(() -> {
            send(app, text);
            return true;
        }, new Erp.Callback<Boolean>() {
            @Override
            public void onDone(Boolean ok) {}

            @Override
            public void onError(String message) {
                Toast.makeText(app, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    /** Lists the devices that are paired with this phone. The choice is kept on this phone. */
    @SuppressLint("MissingPermission")
    public static void choose(final Context ctx) {
        final Session session = Erp.get(ctx).session;
        final List<BluetoothDevice> devices;
        try {
            devices = new ArrayList<>(paired(ctx));
        } catch (ErpException e) {
            DialogUtils.showMessageDialog(ctx, "Choose printer", e.getMessage(), R.string.ok, 0);
            return;
        }
        if (devices.isEmpty()) {
            DialogUtils.showMessageDialog(ctx, "Choose printer", "No device is paired. Switch the printer on, pair it in the phone's Bluetooth settings and come back.", R.string.ok, 0);
            return;
        }
        String[] names = new String[devices.size()];
        BluetoothDevice used = find(devices, session.printer());
        int at = 0;
        for (int i = 0; i < names.length; i++) {
            BluetoothDevice d = devices.get(i);
            names[i] = d.getName() == null ? d.getAddress() : d.getName();
            if (d == used) at = i;
        }
        DialogUtils.showSingleChoiceDialog(ctx, "Choose printer", names, at, R.string.ok, R.string.cancel, (index, name) -> {
            session.setPrinter(devices.get(index).getAddress());
            Session.Branch b = session.branch();
            new AlertDialog.Builder(ctx).setTitle(name).setMessage("Tags and receipts of this phone are now printed here.")
                    .setPositiveButton(R.string.done, null)
                    .setNeutralButton("Test print", (d, w) -> print(ctx, PrintText.test(b == null ? "" : b.name))).show();
        });
    }

    private static Set<BluetoothDevice> paired(Context ctx) throws ErpException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
            throw problem("Allow \"Nearby devices\" for this app in the phone's settings to print");
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) throw problem("Turn on Bluetooth to print");
        return adapter.getBondedDevices();
    }

    /** The chosen printer; without a choice the one with the usual name. null when it is not paired. */
    @SuppressLint("MissingPermission")
    private static BluetoothDevice find(Iterable<BluetoothDevice> devices, String chosen) {
        for (BluetoothDevice d : devices) {
            String name = d.getName();
            if (chosen != null ? chosen.equals(d.getAddress()) : name != null && name.replace(" ", "").equalsIgnoreCase(PRINTER_NAME)) return d;
        }
        return null;
    }

    @SuppressLint("MissingPermission")
    private static void send(Context app, String text) throws ErpException {
        BluetoothDevice printer = find(paired(app), Erp.get(app).session.printer());
        if (printer == null) throw problem("Printer not found. Pair it in the phone's Bluetooth settings, then tap Choose printer in the menu.");
        try (BluetoothSocket socket = printer.createRfcommSocketToServiceRecord(SPP_UUID)) {
            socket.connect();
            OutputStream out = socket.getOutputStream();
            out.write(text.getBytes(Charset.forName("US-ASCII")));
            out.flush();
            Thread.sleep(500);                                  // closing at once cuts off the end on some printers
        } catch (IOException e) {
            throw problem("The printer did not answer. Check that it is on and try again.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static ErpException problem(String message) {
        return new ErpException(0, message, null);
    }
}
