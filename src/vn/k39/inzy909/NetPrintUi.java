package vn.k39.inzy909;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.Uri;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Picking a network printer and printing to it. The last one used is offered first. */
final class NetPrintUi {
    private static boolean running; // only touched on the main thread

    private final Activity activity;
    private final Doc doc;
    private final Doc.Options options;
    private final int copies;
    private final TextView status;

    private final List<Ipp> printers = new ArrayList<>();
    private final List<String> names = new ArrayList<>();
    private final ArrayDeque<NsdServiceInfo> waiting = new ArrayDeque<>();
    private boolean resolving, searching;
    private NsdManager nsd;
    private NsdManager.DiscoveryListener listener, rawListener;
    private LinearLayout list, found, colourList;
    private TextView searchText;
    private CheckBox both;
    private int discovered, rounds;
    private AlertDialog dialog;
    private Paper paper = Paper.A4;
    private Layout layout;

    static void choose(Activity activity, Doc doc, Doc.Options options, int copies, TextView status,
            Paper paper, Layout layout) {
        if (running) {
            Ui.tell(activity, "Đang gửi một lệnh in, chờ xong rồi in tiếp.");
            return;
        }
        NetPrintUi ui = new NetPrintUi(activity, doc, options, copies, status);
        ui.paper = paper;
        ui.layout = layout;
        ui.show();
    }

    private NetPrintUi(Activity activity, Doc doc, Doc.Options options, int copies, TextView status) {
        this.activity = activity;
        this.doc = doc;
        this.options = options;
        this.copies = copies;
        this.status = status;
    }

    private SharedPreferences saved() {
        return activity.getSharedPreferences("k39", Context.MODE_PRIVATE);
    }

    private static final String EPSON = "com.epson.mobilephone.android.epsonprintserviceplugin";

    private void show() {
        list = Ui.column(activity, 16);
        list.addView(Ui.muted(activity, "In " + copies + " bản khổ " + paper + ". Chạm vào máy in là in ngay."
                + (paper == Paper.A4 ? "" : " Nhớ bỏ giấy " + paper + " vào máy.")
                + (layout.plain() ? "" : " Ghép, vị trí và xoay chỉ áp dụng khi chạm máy in bên dưới,"
                        + " không áp dụng cho Hộp thoại In."), 14));
        if (!(doc instanceof Doc.Pdf || doc instanceof Doc.Images) || doc.count(options) > 1) {
            both = Ui.check(activity, "In 2 mặt (khi có từ 2 trang)", saved().getBoolean("net_both", false));
            list.addView(both);
        }
        found = Ui.column(activity, 0);
        list.addView(found);
        searchText = Ui.muted(activity, "Máy đã dùng hiện sẵn. Muốn thêm máy thì bấm Tìm.", 14);
        list.addView(searchText);
        list.addView(Ui.button(activity, "Tìm máy in", false, v -> find()));
        String host = saved().getString("net_host", null);
        if (host != null) {
            add(saved().getString("net_name", host),
                    new Ipp(host, saved().getInt("net_port", 631), saved().getString("net_path", "/ipp/print")));
        }
        colourList = Ui.column(activity, 0);
        list.addView(colourList);
        addColour(saved().getString("epson_name", ""), saved().getString("epson_host", null));
        boolean epson = installed(EPSON);
        list.addView(Ui.button(activity, epson
                ? "Hộp thoại In của Android\nDự phòng, hoặc máy khác. Kiểm lại Cỡ giấy"
                : "Máy in khác: cài hỗ trợ Epson\nChạm để cài Epson Print Enabler", false, v -> {
            dialog.dismiss();
            if (epson) colour();
            else install(EPSON);
        }));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list);
        dialog = new AlertDialog.Builder(activity)
                .setTitle("Chọn máy in")
                .setView(scroll)
                .setNeutralButton("Nhập địa chỉ", (d, i) -> typeAddress())
                .setNegativeButton("Hủy", null)
                .create();
        dialog.setOnDismissListener(d -> stop());
        dialog.show();
    }

    /** Looks for printers on the Wi-Fi: only ever on a press. */
    private void find() {
        stop();
        discovered = 0;
        searchText.setText("Đang tìm máy in...");
        search();
        int round = ++rounds;
        list.postDelayed(() -> {
            if (round != rounds || !dialog.isShowing()) return;
            searchText.setText(discovered == 0
                    ? "Chưa thấy máy in Wi-Fi nào. Kiểm: máy in đã bật, điện thoại đang dùng Wi-Fi công ty."
                    : "Đã tìm xong máy in Wi-Fi.");
        }, 7000);
    }

    /** Says what is wrong with the colour printer (no paper...) before the print dialog opens. */
    private void colour() {
        String host = saved().getString("epson_host", null);
        if (host == null) {
            OtherPrinter.print(activity, doc, options, paper);
            return;
        }
        new Thread(() -> {
            String problem = PrinterStatus.problem(host);
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (problem.isEmpty()) {
                    OtherPrinter.print(activity, doc, options, paper);
                    return;
                }
                new AlertDialog.Builder(activity)
                        .setTitle("Máy in màu chưa sẵn sàng")
                        .setMessage(problem)
                        .setNegativeButton("Đóng", null)
                        .setPositiveButton("Vẫn in", (d, i) -> OtherPrinter.print(activity, doc, options, paper))
                        .show();
            });
        }).start();
    }

    /** The one-tap button of the colour printer. Only the L805 has been written for. */
    private void addColour(String name, String host) {
        if (host == null || !name.contains("L805") || colourList.getChildCount() > 0) return;
        colourList.addView(Ui.button(activity, "Máy in màu Epson L805\nIn thẳng trên giấy A4, một mặt"
                + (paper == Paper.A4 ? "" : ", giữ đúng cỡ " + paper), false, v -> {
            dialog.dismiss();
            startColour(saved().getString("epson_host", host), copies);
        }));
    }

    private void startColour(String host, int count) {
        send((pdf, progress) -> NetPrinter.epson(host, pdf, count, layout, progress), () -> { });
    }

    private boolean installed(String name) {
        try {
            activity.getPackageManager().getPackageInfo(name, 0);
            return true;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private void install(String name) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + name)));
        } catch (android.content.ActivityNotFoundException e) {
            Ui.tell(activity, "Mở CH Play, tìm Epson Print Enabler rồi cài.");
        }
    }

    /** One button per printer. A printer found again at a new address takes over its old button. */
    private void add(String name, Ipp printer) {
        for (int i = 0; i < printers.size(); i++) {
            if (printers.get(i).host.equals(printer.host)) return;
            if (names.get(i).equals(name)) {
                printers.set(i, printer);
                return;
            }
        }
        int index = printers.size();
        printers.add(printer);
        names.add(name);
        found.addView(Ui.button(activity, name + "\nIn thẳng, khổ " + paper, false, v -> {
            dialog.dismiss();
            start(name, printers.get(index), copies, both != null && both.isChecked());
        }));
    }

    private void search() {
        nsd = activity.getSystemService(NsdManager.class);
        listener = new NsdManager.DiscoveryListener() {
            @Override public void onStartDiscoveryFailed(String type, int error) { }
            @Override public void onStopDiscoveryFailed(String type, int error) { }
            @Override public void onDiscoveryStarted(String type) { }
            @Override public void onDiscoveryStopped(String type) { }
            @Override public void onServiceLost(NsdServiceInfo info) { }
            @Override public void onServiceFound(NsdServiceInfo info) {
                activity.runOnUiThread(() -> {
                    waiting.add(info);
                    resolve();
                });
            }
        };
        searching = true;
        nsd.discoverServices("_ipp._tcp", NsdManager.PROTOCOL_DNS_SD, listener);
        rawListener = new NsdManager.DiscoveryListener() {
            @Override public void onStartDiscoveryFailed(String type, int error) { }
            @Override public void onStopDiscoveryFailed(String type, int error) { }
            @Override public void onDiscoveryStarted(String type) { }
            @Override public void onDiscoveryStopped(String type) { }
            @Override public void onServiceLost(NsdServiceInfo info) { }
            @Override public void onServiceFound(NsdServiceInfo info) {
                if (!info.getServiceName().toUpperCase(java.util.Locale.ROOT).contains("EPSON")) return;
                activity.runOnUiThread(() -> {
                    waiting.add(info);
                    resolve();
                });
            }
        };
        nsd.discoverServices("_pdl-datastream._tcp", NsdManager.PROTOCOL_DNS_SD, rawListener);
    }

    /** Android resolves only one service at a time. */
    private void resolve() {
        if (resolving || !searching || waiting.isEmpty()) return;
        resolving = true;
        nsd.resolveService(waiting.poll(), new NsdManager.ResolveListener() {
            @Override public void onResolveFailed(NsdServiceInfo info, int error) {
                activity.runOnUiThread(() -> {
                    resolving = false;
                    resolve();
                });
            }

            @Override public void onServiceResolved(NsdServiceInfo info) {
                activity.runOnUiThread(() -> {
                    resolving = false;
                    byte[] rp = info.getAttributes().get("rp");
                    if (info.getServiceType().contains("pdl-datastream")) {
                        if (info.getHost() instanceof java.net.Inet4Address) {
                            String address = info.getHost().getHostAddress();
                            saved().edit().putString("epson_host", address)
                                    .putString("epson_name", info.getServiceName()).apply();
                            discovered++;
                            addColour(info.getServiceName(), address);
                        }
                    } else if (info.getHost() instanceof java.net.Inet4Address) {
                        discovered++;
                        add(info.getServiceName(), new Ipp(info.getHost().getHostAddress(), info.getPort(),
                                rp == null ? "ipp/print" : new String(rp)));
                    }
                    resolve();
                });
            }
        });
    }

    private void stop() {
        if (!searching) return;
        searching = false;
        nsd.stopServiceDiscovery(listener);
        nsd.stopServiceDiscovery(rawListener);
    }

    private void typeAddress() {
        LinearLayout box = Ui.column(activity, 20);
        EditText address = Ui.field(activity, box, "Địa chỉ IP của máy in", "192.168.1.");
        new AlertDialog.Builder(activity)
                .setTitle("Nhập địa chỉ máy in")
                .setView(box)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("In", (d, i) -> {
                    String host = address.getText().toString().trim();
                    if (!host.isEmpty()) start(host, new Ipp(host, 631, "/ipp/print"), copies, false);
                })
                .show();
    }

    private void start(String name, Ipp printer, int count, boolean twoSides) {
        send((pdf, progress) -> NetPrinter.print(activity, printer, pdf, paper, count, twoSides, layout, progress),
                () -> saved().edit().putString("net_name", name).putString("net_host", printer.host)
                        .putInt("net_port", printer.port).putString("net_path", printer.path)
                        .putBoolean("net_both", twoSides).apply());
    }

    private interface Job {
        String run(File pdf, NetPrinter.Progress progress) throws Exception;
    }

    private void send(Job job, Runnable sent) {
        if (running) return;
        running = true;
        activity.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        status.setText("Đang chuẩn bị trang in...");
        new Thread(() -> {
            String message;
            File pdf = null;
            try {
                pdf = OtherPrinter.pdf(activity, doc, options, paper);
                message = job.run(pdf, m -> activity.runOnUiThread(() -> status.setText(m)));
                sent.run();
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("K39Print", "network print", e);
                message = "Không in được: " + e.getMessage();
            } finally {
                if (pdf != null) pdf.delete();
            }
            String m = message;
            activity.runOnUiThread(() -> {
                running = false;
                activity.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                status.setText(m);
                if (!activity.isDestroyed()) Ui.tell(activity, m);
            });
        }).start();
    }
}
