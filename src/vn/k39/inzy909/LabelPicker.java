package vn.k39.inzy909;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The label printers, inside a dialog: the paired ones at once; nearby ones only after "Tìm máy in" is pressed
 * (the app never scans by itself). Touching one that is not paired yet pairs it here, so nobody has to go to
 * the phone's Bluetooth settings.
 */
@SuppressLint("MissingPermission") // every call below comes after allowed()
final class LabelPicker {
    private final Activity activity;
    private final Consumer<BluetoothDevice> picked;
    private final LinearLayout box, printers, others;
    private final TextView words;
    private final Map<String, BluetoothDevice> found = new LinkedHashMap<>();
    private BluetoothAdapter adapter;
    private boolean receiving, wantScan, asked, showOthers, stopped;
    private boolean ownButton; // the settings dialog has no search button of its own
    private String pairing; // address being paired

    /** The settings entry: a dialog holding only the label printers. */
    static void show(Activity activity, Runnable changed) {
        AlertDialog[] dialog = new AlertDialog[1];
        LabelPicker picker = new LabelPicker(activity, d -> {
            dialog[0].dismiss();
            if (changed != null) changed.run();
        });
        ScrollView scroll = new ScrollView(activity);
        LinearLayout pad = Ui.column(activity, 16);
        picker.ownButton = true;
        pad.addView(picker.view());
        scroll.addView(pad);
        dialog[0] = new AlertDialog.Builder(activity)
                .setTitle("Chọn máy in tem")
                .setView(scroll)
                .setNegativeButton("Đóng", null)
                .create();
        dialog[0].setOnDismissListener(d -> picker.stop());
        dialog[0].show();
        picker.start();
    }

    /** The name of the chosen label printer, or null when none is chosen on this phone. */
    static String chosenName(Context c) {
        if (!granted(c, Manifest.permission.BLUETOOTH_CONNECT)) return null;
        for (BluetoothDevice d : Printer.bonded(c)) {
            if (d.getAddress().equals(Printer.address(c))) return name(d);
        }
        return null;
    }

    /** picked: a printer was chosen (already saved and paired). */
    LabelPicker(Activity activity, Consumer<BluetoothDevice> picked) {
        this.activity = activity;
        this.picked = picked;
        box = Ui.column(activity, 0);
        printers = Ui.column(activity, 0);
        others = Ui.column(activity, 0);
        words = Ui.muted(activity, "", 14);
    }

    View view() {
        return box;
    }

    void start() {
        adapter = activity.getSystemService(BluetoothManager.class).getAdapter();
        // Coming back from a permission or pairing window: look again.
        ViewTreeObserver.OnWindowFocusChangeListener back = focus -> {
            if (focus && !stopped && (!receiving || wantScan)) refresh();
        };
        box.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                v.getViewTreeObserver().addOnWindowFocusChangeListener(back);
            }

            @Override public void onViewDetachedFromWindow(View v) {
                v.getViewTreeObserver().removeOnWindowFocusChangeListener(back);
            }
        });
        if (box.isAttachedToWindow()) box.getViewTreeObserver().addOnWindowFocusChangeListener(back);
        refresh();
    }

    /** Searches for printers nearby: only ever on a press. */
    void scan() {
        wantScan = true;
        asked = false;
        refresh();
    }

    void stop() {
        stopped = true;
        if (!receiving) return;
        receiving = false;
        activity.unregisterReceiver(receiver);
        if (adapter.isDiscovering()) adapter.cancelDiscovery();
    }

    private static boolean granted(Context c, String permission) {
        return Build.VERSION.SDK_INT < 31 || c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    /** What still has to be allowed before nearby printers can be searched for. */
    private String[] scanNeeds() {
        String p = Build.VERSION.SDK_INT >= 31 ? Manifest.permission.BLUETOOTH_SCAN
                : Manifest.permission.ACCESS_FINE_LOCATION;
        return activity.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
                ? new String[0] : new String[]{p};
    }

    private void refresh() {
        box.removeAllViews();
        if (!granted(activity, Manifest.permission.BLUETOOTH_CONNECT)) {
            box.addView(Ui.button(activity, "Cho phép Bluetooth (Thiết bị ở gần)", false,
                    v -> activity.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 9)));
            return;
        }
        if (adapter == null || !adapter.isEnabled()) {
            box.addView(Ui.button(activity, "Bluetooth đang tắt. Chạm để bật", false,
                    v -> activity.startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))));
            return;
        }
        box.addView(printers);
        box.addView(words);
        box.addView(others);
        if (ownButton) box.addView(Ui.button(activity, "Tìm máy in", false, v -> scan()));
        if (!receiving) {
            IntentFilter filter = new IntentFilter(BluetoothDevice.ACTION_FOUND);
            filter.addAction(BluetoothDevice.ACTION_NAME_CHANGED);
            filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
            filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
            activity.registerReceiver(receiver, filter); // only protected system broadcasts
            receiving = true;
        }
        if (wantScan) {
            String[] need = scanNeeds();
            if (need.length == 0) {
                wantScan = false;
                search();
                return;
            }
            words.setText("Cần quyền \"Thiết bị ở gần\" để tìm. Chạm vào đây để cho phép.");
            words.setOnClickListener(v -> activity.requestPermissions(need, 9));
            if (!asked) {
                asked = true;
                activity.requestPermissions(need, 9);
            }
        }
        list();
    }

    private void search() {
        if (adapter.isDiscovering()) adapter.cancelDiscovery();
        boolean started = adapter.startDiscovery();
        if (Build.VERSION.SDK_INT < 31
                && !activity.getSystemService(LocationManager.class).isLocationEnabled()) {
            words.setText("Bật Vị trí của điện thoại để thấy máy in chưa ghép.");
            words.setOnClickListener(v -> activity.startActivity(
                    new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        } else {
            words.setText(started ? "Đang tìm máy in tem ở gần..." : "Không tìm được. Chạm để thử lại.");
            words.setOnClickListener(started ? null : v -> search());
        }
        list();
    }

    private static String name(BluetoothDevice d) {
        String n = d.getName();
        return n == null ? "" : n;
    }

    private static boolean isPrinter(BluetoothDevice d) {
        BluetoothClass c = d.getBluetoothClass();
        return (c != null && c.getMajorDeviceClass() == BluetoothClass.Device.Major.IMAGING)
                || name(d).matches("(?i).*(print|^ZY|^XP-).*");
    }

    private void list() {
        Map<String, BluetoothDevice> all = new LinkedHashMap<>();
        for (BluetoothDevice d : Printer.bonded(activity)) all.put(d.getAddress(), d);
        for (Map.Entry<String, BluetoothDevice> e : found.entrySet()) all.putIfAbsent(e.getKey(), e.getValue());
        printers.removeAllViews();
        others.removeAllViews();
        List<BluetoothDevice> rest = new ArrayList<>();
        for (BluetoothDevice d : all.values()) {
            if (isPrinter(d)) printers.addView(entry(d));
            else if (d.getBondState() != BluetoothDevice.BOND_BONDED && !name(d).isEmpty()) rest.add(d);
        }
        if (rest.isEmpty()) return;
        // A printer that does not say it is one can still be picked.
        if (showOthers) {
            for (BluetoothDevice d : rest) others.addView(entry(d));
        } else {
            TextView more = Ui.muted(activity, "Không thấy máy của mình? Xem " + rest.size() + " thiết bị khác", 14);
            more.setMinHeight(Ui.dp(activity, 44));
            more.setOnClickListener(v -> {
                showOthers = true;
                list();
            });
            others.addView(more);
        }
    }

    private View entry(BluetoothDevice d) {
        boolean paired = d.getBondState() == BluetoothDevice.BOND_BONDED;
        String state = d.getAddress().equals(pairing) ? "Đang ghép... nếu được hỏi mã, nhập 0000"
                : !paired ? "Chưa ghép. Chạm để ghép và dùng"
                : d.getAddress().equals(Printer.address(activity)) ? "✓ Đang dùng" : "Đã ghép";
        String tail = d.getAddress().substring(d.getAddress().length() - 5); // tells two equal names apart
        return Ui.button(activity, (name(d).isEmpty() ? "Không tên" : name(d)) + "  (" + tail + ")\n" + state,
                false, v -> pick(d));
    }

    private void pick(BluetoothDevice d) {
        if (adapter.isDiscovering()) adapter.cancelDiscovery(); // pairing and printing need the radio
        if (d.getBondState() == BluetoothDevice.BOND_BONDED) {
            use(d);
            return;
        }
        pairing = d.getAddress();
        words.setText("Đang ghép đôi với " + name(d) + "...");
        if (!d.createBond() && d.getBondState() != BluetoothDevice.BOND_BONDING) failed();
        list();
    }

    private void use(BluetoothDevice d) {
        Printer.setAddress(activity, d.getAddress());
        picked.accept(d);
    }

    private void failed() {
        pairing = null;
        words.setText("Chưa ghép được. Kiểm máy in đã bật, không nối với điện thoại khác, rồi chạm lại (mã 0000).");
        words.setOnClickListener(null);
        list();
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(intent.getAction())) {
                if (pairing == null) {
                    words.setText("Đã tìm xong. Không thấy máy? Bật máy in rồi chạm vào đây để tìm lại.");
                    words.setOnClickListener(v -> search());
                }
                return;
            }
            BluetoothDevice d = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (d == null) return;
            if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(intent.getAction())) {
                if (!d.getAddress().equals(pairing)) return;
                int state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE);
                if (state == BluetoothDevice.BOND_BONDED) {
                    pairing = null;
                    use(d);
                } else if (state == BluetoothDevice.BOND_NONE) {
                    failed();
                }
                return;
            }
            found.put(d.getAddress(), d);
            list();
        }
    };
}
