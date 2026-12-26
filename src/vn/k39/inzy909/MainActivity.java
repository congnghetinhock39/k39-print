package vn.k39.inzy909;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {
    private static final int PICK = 1, EXPORT = 2, ASK_BLUETOOTH = 3;
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private LinearLayout status, recent, saved;
    private File exporting;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Design.useLogo(this);
        if (state != null && state.getString("exporting") != null) exporting = new File(state.getString("exporting"));
        LinearLayout page = Ui.column(this, 0);
        page.addView(header());
        LinearLayout body = Ui.column(this, 14);
        page.addView(body);

        status = Ui.card(this);
        body.addView(status);

        LinearLayout first = tiles(body);
        first.addView(Ui.tile(this, R.drawable.ic_file, "Mở tệp", "PDF, ảnh, Excel, chữ", true, v -> pick()));
        first.addView(Ui.tile(this, R.drawable.ic_link, "Dán link", "Vận đơn Viettel Post", false, v -> paste()));
        LinearLayout second = tiles(body);
        second.addView(Ui.tile(this, R.drawable.ic_tag, "Tạo tem", "Chữ, mã vạch, QR", false,
                v -> startActivity(new Intent(this, EditorActivity.class))));
        second.addView(Ui.tile(this, R.drawable.ic_layers, "Mẫu K39", "Bảo hành, nhận máy...", false,
                v -> builtIn()));

        LinearLayout scan = Ui.item(this, R.drawable.ic_scan, "Quét mã bằng camera",
                "In lại mã trên máy, hộp hàng", v -> scan());
        LinearLayout.LayoutParams wide = Ui.spaced(this, 5, 5);
        body.addView(scan, wide);

        recent = Ui.column(this, 0);
        body.addView(recent);
        saved = Ui.column(this, 0);
        body.addView(saved);

        TextView foot = Ui.muted(this, "Công ty TNHH Công Nghệ Tin Học K39\n0912 73 53 03 · congnghetinhock39.vn\nPhần mềm tự do GPL v3, không bảo hành. Có dùng ZXing (Apache 2.0).", 12);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, Ui.dp(this, 22), 0, Ui.dp(this, 8));
        body.addView(foot);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.GROUND);
        scroll.addView(page);
        setContentView(scroll);
        // Once for everyone, upgrades included: direct A4 printing is new to them too.
        if (!IntroActivity.seen(this)) {
            if (state == null) startActivity(new Intent(this, IntroActivity.class));
        } else if (needsPermission()) {
            askPermission();
        }
    }

    private LinearLayout header() {
        LinearLayout head = Ui.row(this);
        head.setBackground(Ui.slash(this, 76, 30));
        head.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 18));
        ImageView logo = new ImageView(this);
        logo.setImageBitmap(Design.logo); // the original logo file, unchanged, on white
        logo.setContentDescription("Logo K39");
        head.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 56)));
        LinearLayout titles = Ui.column(this, 0);
        titles.setPadding(Ui.dp(this, 14), 0, 0, 0);
        SpannableString name = new SpannableString("K39 PRINT");
        name.setSpan(new ForegroundColorSpan(Ui.RED), 4, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView title = Ui.text(this, "", 27);
        title.setText(name);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD_ITALIC);
        titles.addView(title);
        titles.addView(Ui.muted(this, "In mọi thứ, từ mọi nơi", 13));
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout settings = Ui.column(this, 12);
        settings.setBackground(Ui.touch(this, Color.WHITE, 24, 0));
        settings.addView(Ui.icon(this, R.drawable.ic_settings, Ui.RED, 24));
        settings.setContentDescription("Máy in và cài đặt");
        settings.setClickable(true);
        settings.setOnClickListener(v -> settings());
        head.addView(settings);
        return head;
    }

    /** Scans a code, then offers what can be done with it. */
    private void scan() {
        ScanActivity.start(this, text -> {
            List<String> actions = new ArrayList<>();
            String link = Link.find(text);
            if (link != null) actions.add("Mở link để in");
            if (text.matches("[ -~]{1,40}")) actions.add("In tem mã vạch");
            actions.add("In tem mã QR");
            actions.add("Sao chép nội dung");
            LinearLayout list = Ui.column(this, 16);
            TextView found = Ui.text(this, text.length() > 300 ? text.substring(0, 300) + "..." : text, 16);
            found.setPadding(0, 0, 0, Ui.dp(this, 8));
            list.addView(found);
            ScrollView scroll = new ScrollView(this);
            scroll.addView(list);
            AlertDialog d = new AlertDialog.Builder(this).setTitle("Đã quét được").setView(scroll)
                    .setNegativeButton("Đóng", null).create();
            for (String action : actions) {
                list.addView(Ui.button(this, action, false, v -> {
                    d.dismiss();
                    if (action.startsWith("Mở link")) {
                        openLink(link);
                    } else if (action.startsWith("Sao chép")) {
                        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Mã", text));
                    } else {
                        show(codeLabel(text, action.endsWith("QR")));
                    }
                }));
            }
            d.show();
        });
    }

    /** A ready label holding the scanned code, with its text underneath. */
    private Design codeLabel(String text, boolean qr) {
        Design d = new Design();
        float w = Printer.widthMm(this) * Printer.DOTS_PER_MM, h = Printer.heightMm(this) * Printer.DOTS_PER_MM;
        Design.Element code = new Design.Element(qr ? Design.QR : Design.BARCODE);
        code.value = text;
        code.w = qr ? Math.min(w, h) * 0.6f : w * 0.9f;
        code.h = qr ? code.w : Math.min(220, h * 0.5f);
        code.x = (w - code.w) / 2;
        code.y = h * 0.12f;
        d.elements.add(code);
        if (qr && text.length() <= 120) { // a bar code already writes its text under the bars
            Design.Element t = new Design.Element(Design.TEXT);
            t.value = text;
            t.x = 24;
            t.y = code.y + code.h + 24;
            t.w = w - 48;
            t.h = 80;
            t.size = 30;
            t.align = 1;
            d.elements.add(t);
        }
        return d;
    }

    private void openLink(String url) {
        startActivity(new Intent(this, PreviewActivity.class).setAction(Intent.ACTION_SEND)
                .setType("text/plain").putExtra(Intent.EXTRA_TEXT, url));
    }

    private LinearLayout tiles(LinearLayout body) {
        LinearLayout row = new LinearLayout(this);
        body.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    @Override
    protected void onResume() {
        super.onResume();
        check();
        recent();
        templates();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (exporting != null) out.putString("exporting", exporting.getPath());
    }

    private boolean needsPermission() {
        return Build.VERSION.SDK_INT >= 31
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED;
    }

    private void askPermission() {
        requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, ASK_BLUETOOTH);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        check();
    }

    /** Says whether this phone is ready to print and, if not, the one thing to do next. */
    private void check() {
        status.removeAllViews();
        if (needsPermission()) {
            state(false, "Chưa cho phép Bluetooth", "Bấm để cấp quyền \"Thiết bị ở gần\".",
                    "Cho phép", this::askPermission);
            return;
        }
        BluetoothAdapter a = getSystemService(BluetoothManager.class).getAdapter();
        if (a == null || !a.isEnabled()) {
            state(false, "Bluetooth đang tắt", "Bật Bluetooth để in.", "Bật Bluetooth",
                    () -> startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
            return;
        }
        BluetoothDevice printer = null, other = null;
        for (BluetoothDevice d : Printer.bonded(this)) {
            if (d.getAddress().equals(Printer.address(this))) printer = d;
            else if (String.valueOf(d.getName()).matches("(?i)(Printer001|ZY.*)")) other = d;
        }
        if (printer == null && other != null) { // a different unit of the same printer, already paired
            Printer.setAddress(this, other.getAddress());
            printer = other;
        }
        if (printer == null) {
            state(false, "Chưa chọn máy in tem", "Bật máy in rồi bấm Tìm máy in.",
                    "Tìm máy in", this::choose);
            return;
        }
        state(true, "Sẵn sàng in", printer.getName() + " · tem " + Printer.widthMm(this) + "x"
                + Printer.heightMm(this) + " mm", null, null);
    }

    private void state(boolean ok, String title, String about, String action, Runnable run) {
        LinearLayout r = Ui.row(this);
        r.addView(Ui.icon(this, R.drawable.ic_printer, ok ? Ui.OK : Ui.WARN, 32));
        LinearLayout words = Ui.column(this, 0);
        words.setPadding(Ui.dp(this, 12), 0, 0, 0);
        TextView t = Ui.bold(this, title, 17);
        t.setTextColor(ok ? Ui.OK : Ui.WARN);
        words.addView(t);
        words.addView(Ui.muted(this, about, 14));
        r.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        status.addView(r);
        if (action != null) status.addView(Ui.button(this, action, true, v -> run.run()));
    }

    private void recent() {
        recent.removeAllViews();
        File[] files = History.list(this);
        if (files.length == 0) return;
        recent.addView(Ui.section(this, "Đã in gần đây (chạm để in lại)"));
        LinearLayout strip = new LinearLayout(this);
        for (File f : files) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 4;
            ImageView v = new ImageView(this);
            v.setImageBitmap(BitmapFactory.decodeFile(f.getPath(), o));
            v.setBackground(Ui.shape(this, Color.WHITE, 10, Ui.LINE));
            v.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            v.setContentDescription("Tem đã in");
            v.setOnClickListener(x -> startActivity(
                    new Intent(this, HistoryActivity.class).putExtra("history", f.getName())));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(this, 76), Ui.dp(this, 110));
            p.setMarginEnd(Ui.dp(this, 8));
            strip.addView(v, p);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.addView(strip);
        recent.addView(scroll);
    }

    private void templates() {
        saved.removeAllViews();
        File[] files = EditorActivity.templates(this).listFiles((d, n) -> n.endsWith(".json"));
        if (files == null || files.length == 0) return;
        saved.addView(Ui.section(this, "Mẫu của tôi"));
        Arrays.sort(files, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
        for (File f : files) {
            String name = f.getName().replaceFirst("\\.json$", "");
            LinearLayout row = Ui.item(this, R.drawable.ic_tag, name, "Chạm để in, giữ để sửa hoặc gửi",
                    v -> use(f));
            row.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this)
                        .setTitle(name)
                        .setItems(new String[]{"Sửa mẫu", "Lưu ra tệp để gửi máy khác", "Xóa mẫu"}, (d, i) -> {
                            if (i == 0) edit(f);
                            else if (i == 1) export(f, name);
                            else confirmDelete(f, name);
                        })
                        .show();
                return true;
            });
            saved.addView(row);
        }
    }

    private void edit(File f) {
        startActivity(new Intent(this, EditorActivity.class).putExtra("file", f.getPath()));
    }

    private void confirmDelete(File f, String name) {
        new AlertDialog.Builder(this)
                .setMessage("Xóa mẫu \"" + name + "\"?")
                .setNegativeButton("Không", null)
                .setPositiveButton("Xóa", (d, i) -> {
                    f.delete();
                    templates();
                })
                .show();
    }

    private void use(File f) {
        try {
            print(Design.load(f));
        } catch (Exception e) {
            Ui.tell(this, e.getMessage());
        }
    }

    private void builtIn() {
        LinearLayout list = Ui.column(this, 12);
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Mẫu K39").setView(list)
                .setNegativeButton("Đóng", null).create();
        for (int i = 0; i < Templates.NAMES.length; i++) {
            int which = i;
            list.addView(Ui.item(this, R.drawable.ic_layers, Templates.NAMES[i], Templates.ABOUT[i], v -> {
                d.dismiss();
                if (Printer.widthMm(this) != 100 || Printer.heightMm(this) != 150) {
                    Ui.tell(this, "Mẫu K39 làm cho tem 100x150 mm. Máy này đang đặt khổ khác.");
                    return;
                }
                print(Templates.make(which));
            }));
        }
        d.show();
    }

    /** Asks for the blanks of a template, then shows it ready to print. */
    private void print(Design design) {
        List<String> names = design.fields();
        if (names.isEmpty()) {
            show(design);
            return;
        }
        LinearLayout form = Ui.column(this, 20);
        Map<String, EditText> inputs = new LinkedHashMap<>();
        for (String n : names) inputs.put(n, Ui.scanField(this, form, n));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Điền thông tin")
                .setView(scroll)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Xem trước", (x, i) -> {
                    Map<String, String> values = new LinkedHashMap<>();
                    for (Map.Entry<String, EditText> e : inputs.entrySet()) {
                        values.put(e.getKey(), e.getValue().getText().toString().trim());
                    }
                    design.fillFields(values);
                    show(design);
                })
                .create();
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.show();
    }

    private void show(Design design) {
        try {
            design.save(EditorActivity.draft(this));
            startActivity(new Intent(this, HistoryActivity.class).putExtra("design", true));
        } catch (Exception e) {
            Ui.tell(this, e.getMessage());
        }
    }

    private void pick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "image/*", "text/*", XLSX,
                "application/json", "application/octet-stream"});
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, PICK);
    }

    private void export(File f, String name) {
        exporting = f;
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, name + ".k39tem"), EXPORT);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        if (request == EXPORT && data.getData() != null && exporting != null) {
            try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                out.write(Design.load(exporting).export().getBytes(StandardCharsets.UTF_8));
                Ui.tell(this, "Đã lưu tệp. Gửi tệp này sang máy khác (Zalo...), "
                        + "rồi trên máy đó mở bằng nút \"Mở tệp\".");
            } catch (Exception e) {
                Ui.tell(this, "Không lưu được: " + e.getMessage());
            }
            return;
        }
        if (request != PICK) return;
        Uri one = data.getData() != null ? data.getData()
                : data.getClipData() != null ? data.getClipData().getItemAt(0).getUri() : null;
        if (one == null) return;
        String name = name(one);
        if (name.endsWith(".k39tem")) {
            importTemplate(one, name.substring(0, name.length() - 7));
            return;
        }
        String type = name.endsWith(".xlsx") ? XLSX : name.endsWith(".csv") ? "text/csv"
                : getContentResolver().getType(one);
        Intent preview = new Intent(this, PreviewActivity.class).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (data.getData() != null) {
            preview.setDataAndType(data.getData(), type);
        } else {
            preview.setClipData(data.getClipData());
            preview.setType(type);
        }
        startActivity(preview);
    }

    private String name(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return String.valueOf(c.getString(0));
        } catch (Exception ignored) {
            // the name is only used to recognise special files
        }
        return "";
    }

    private void importTemplate(Uri uri, String name) {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            java.io.ByteArrayOutputStream text = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) {
                if (text.size() + n > 8_000_000) throw new java.io.IOException("tệp quá lớn");
                text.write(buf, 0, n);
            }
            Design d = Design.importFrom(text.toString("UTF-8"), new File(getFilesDir(), "pictures"));
            String clean = name.replaceAll("[\\\\/:*?\"<>|.]", " ").trim();
            if (clean.isEmpty()) clean = "Mẫu nhận";
            File target = new File(EditorActivity.templates(this), clean + ".json");
            for (int i = 2; target.exists(); i++) {
                target = new File(EditorActivity.templates(this), clean + " " + i + ".json");
            }
            d.save(target);
            templates();
            Ui.tell(this, "Đã thêm mẫu \"" + target.getName().replaceFirst("\\.json$", "") + "\".");
        } catch (Exception e) {
            Ui.tell(this, "Không nhập được mẫu: " + e.getMessage());
        }
    }

    /** Takes the link from the clipboard, or lets it be typed. */
    private void paste() {
        ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
        CharSequence text = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).coerceToText(this);
        String link = text == null ? null : Link.find(text);
        LinearLayout box = Ui.column(this, 20);
        EditText input = Ui.field(this, box, "Link bắt đầu bằng https://", link == null ? "" : link);
        new AlertDialog.Builder(this)
                .setTitle("In từ link")
                .setView(box)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Mở link", (d, i) -> {
                    String url = Link.find(input.getText());
                    if (url == null) {
                        Ui.tell(this, "Chưa thấy link https:// trong ô.");
                        return;
                    }
                    openLink(url);
                })
                .show();
    }

    private void settings() {
        LinearLayout list = Ui.column(this, 12);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Máy in và cài đặt").setView(scroll)
                .setNegativeButton("Đóng", null).create();
        add(d, list, R.drawable.ic_printer, "Chọn máy in tem", "Tự dò máy ở gần, ghép ngay trong app", this::choose);
        add(d, list, R.drawable.ic_box, "Khổ tem", Printer.widthMm(this) + "x" + Printer.heightMm(this) + " mm",
                this::size);
        add(d, list, R.drawable.ic_text, "In thử", "Một tem nhỏ", this::test);
        add(d, list, R.drawable.ic_undo, "Gỡ kẹt máy in", "Khi máy đứng, không ra tem", this::unstick);
        add(d, list, R.drawable.ic_file, "Bật nút In cho mọi ứng dụng", "Cài đặt in của Android",
                () -> startActivity(new Intent(Settings.ACTION_PRINT_SETTINGS)));
        add(d, list, R.drawable.ic_delete, "Xóa lịch sử đã in", "Tem đã in lưu trên máy này", () -> {
            History.clear(this);
            recent();
        });
        add(d, list, R.drawable.ic_layers, "Xem hướng dẫn", "Các bước dùng app lần đầu",
                () -> startActivity(new Intent(this, IntroActivity.class)));
        list.addView(Ui.muted(this, "K39 Print " + version(), 13));
        d.show();
    }

    private void add(AlertDialog d, LinearLayout list, int icon, String title, String about, Runnable run) {
        list.addView(Ui.item(this, icon, title, about, v -> {
            d.dismiss();
            run.run();
        }));
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private void choose() {
        LabelPicker.show(this, this::check);
    }

    private void size() {
        LinearLayout box = Ui.column(this, 20);
        box.addView(Ui.muted(this, "Chỉ đổi khi đã lắp đúng cuộn giấy đó. Khai sai khổ sẽ làm kẹt máy in.", 14));
        EditText w = Ui.number(this, box, "Rộng (mm, 20 đến 104)", String.valueOf(Printer.widthMm(this)), false);
        EditText h = Ui.number(this, box, "Cao (mm, 15 đến 300)", String.valueOf(Printer.heightMm(this)), false);
        EditText gap = Ui.number(this, box, "Khe giữa hai tem (mm)", String.valueOf(Printer.gapMm(this)), true);
        new AlertDialog.Builder(this)
                .setTitle("Khổ tem")
                .setView(box)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Lưu", (d, i) -> {
                    float g = Printer.gapMm(this);
                    try {
                        g = Float.parseFloat(gap.getText().toString());
                    } catch (NumberFormatException ignored) {
                        // keep the old gap
                    }
                    Printer.setLabel(this, Math.max(20, Math.min(104, Ui.parse(w, 100))),
                            Math.max(15, Math.min(300, Ui.parse(h, 150))), Math.max(0, Math.min(10, g)));
                    check();
                })
                .show();
    }

    private void test() {
        Jobs jobs = new Jobs(this);
        new Thread(() -> {
            String message = "Đã gửi tem thử, máy in không báo lỗi.";
            try {
                Design d = new Design();
                Design.Element t = new Design.Element(Design.TEXT);
                t.value = "TEST K39 PRINT\n{ngay} {gio}";
                t.x = 24;
                t.y = 60;
                t.w = Printer.widthMm(this) * Printer.DOTS_PER_MM - 48;
                t.align = 1;
                d.elements.add(t);
                Bitmap b = Doc.white(Printer.widthMm(this) * Printer.DOTS_PER_MM,
                        Printer.heightMm(this) * Printer.DOTS_PER_MM);
                d.draw(new android.graphics.Canvas(b), 1);
                Printer.mono(b, 160, false);
                Printer.send(this, Collections.singletonList(Printer.label(this, b, 1)), jobs);
            } catch (Exception e) {
                message = "Không in được. " + e.getMessage();
            }
            finish(jobs, message);
        }).start();
    }

    private void unstick() {
        Jobs jobs = new Jobs(this);
        new Thread(() -> {
            String message = "Đã gửi lệnh khởi động lại máy in.";
            try {
                Printer.reset(this);
            } catch (Exception e) {
                message = "Không gửi được: máy in chưa bật hoặc đang bận.";
            }
            finish(jobs, message);
        }).start();
    }

    private void finish(Jobs jobs, String message) {
        runOnUiThread(() -> {
            if (isDestroyed()) return;
            jobs.close();
            Ui.tell(this, message);
        });
    }
}
