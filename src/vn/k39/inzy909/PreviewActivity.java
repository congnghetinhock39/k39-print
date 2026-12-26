package vn.k39.inzy909;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Shows exactly the black and white dots that will print, then prints them. Also receives "Share". */
public class PreviewActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Doc.Options options = new Doc.Options();
    private Doc doc;
    private int page, threshold = 160, copies = 1, shown;
    private boolean dither, busy;
    private ImageView view;
    private TextView pageText, status, copyText;
    private LinearLayout tools, pager;
    private android.widget.FrameLayout holder;
    private android.widget.Button printButton, otherButton, moreButton;
    private android.widget.TextView labelLine;
    private ScrollView toolsScroll;
    private LinearLayout dock;
    private Paper paper; // null: the label roll
    private final Layout layout = new Layout(); // of the paper pages
    private LinearLayout sheetTools;
    private LinearLayout paperRow;
    private TextView paperTitle;
    private java.io.File sheets; // the pages made for the chosen paper, for the preview
    private String sheetsFor;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        android.webkit.WebView.enableSlowWholeDocumentDraw(); // before any WebView: links are captured whole
        Design.useLogo(this);

        LinearLayout root = Ui.column(this, 0);
        root.setBackgroundColor(Ui.GROUND);
        root.setClickable(true);
        root.addView(Ui.bar(this, "Xem trước & In", v -> finish()));
        view = new ImageView(this);
        view.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 8));
        view.setContentDescription("Tem sẽ in");
        root.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));

        pager = Ui.row(this);
        pager.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        pager.addView(Ui.cell(this, "◀", false, v -> go(-1)));
        pageText = Ui.bold(this, "", 16);
        pageText.setGravity(android.view.Gravity.CENTER);
        pager.addView(pageText, new LinearLayout.LayoutParams(0, -2, 2));
        pager.addView(Ui.cell(this, "▶", false, v -> go(1)));
        pager.setVisibility(android.view.View.GONE);
        root.addView(pager);

        tools = Ui.column(this, 8);
        ScrollView scroll = new ScrollView(this);
        sheetTools = Ui.column(this, 8);
        LinearLayout both = Ui.column(this, 0);
        both.addView(tools);
        both.addView(sheetTools);
        scroll.addView(both);
        scroll.setVisibility(android.view.View.GONE);
        toolsScroll = scroll;
        moreButton = Ui.button(this, "Chỉnh tem", false, v -> {
            boolean open = toolsScroll.getVisibility() != android.view.View.VISIBLE;
            toolsScroll.setVisibility(open ? android.view.View.VISIBLE : android.view.View.GONE);
            moreButton.setText(moreText(open));
        });
        root.addView(moreButton);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, Ui.dp(this, 200)));

        dock = Ui.column(this, 10);
        dock.setBackgroundColor(Color.WHITE);
        dock.setElevation(Ui.dp(this, 10));
        status = Ui.muted(this, "Đang đọc...", 14);
        status.setPadding(Ui.dp(this, 4), 0, 0, Ui.dp(this, 2));
        dock.addView(status);
        paperTitle = Ui.muted(this, "Khổ giấy", 14);
        paperTitle.setVisibility(android.view.View.GONE);
        dock.addView(paperTitle);
        paperRow = Ui.row(this);
        paperRow.addView(Ui.cell(this, "Tem", false, v -> choosePaper(null)));
        for (Paper p : Paper.values()) paperRow.addView(Ui.cell(this, p.name(), false, v -> choosePaper(p)));
        paperRow.setVisibility(android.view.View.GONE);
        dock.addView(paperRow);
        LinearLayout amount = Ui.row(this);
        amount.addView(Ui.cell(this, "−", false, v -> setCopies(copies - 1)));
        copyText = Ui.bold(this, "", 16);
        copyText.setGravity(android.view.Gravity.CENTER);
        amount.addView(copyText, new LinearLayout.LayoutParams(0, -2, 1.4f));
        amount.addView(Ui.cell(this, "+", false, v -> setCopies(copies + 1)));
        dock.addView(amount);
        labelLine = Ui.text(this, "", 15);
        labelLine.setGravity(android.view.Gravity.CENTER);
        labelLine.setMinHeight(Ui.dp(this, 40));
        labelLine.setOnClickListener(v -> {
            if (!busy) LabelPicker.show(this, this::showPrinter);
        });
        dock.addView(labelLine);
        printButton = Ui.button(this, "In tem", true, v -> ask());
        printButton.setTextSize(19);
        dock.addView(printButton);
        otherButton = Ui.button(this, "Chọn máy in", false, v -> {
                    if (doc == null) return;
                    Layout l = layout.copy();
                    l.insetMm = doc instanceof Doc.Images && doc.sizeMm() != null ? 5 : 0;
                    NetPrintUi.choose(this, doc, options, copies, status, paper, l);
                });
        otherButton.setTextSize(19);
        otherButton.setVisibility(android.view.View.GONE);
        dock.addView(otherButton);
        root.addView(dock);
        holder = new android.widget.FrameLayout(this);
        holder.addView(root); // a page being captured is added underneath
        setContentView(holder);
        setCopies(1);
        options.width = Printer.widthMm(this) * Printer.DOTS_PER_MM;
        options.height = Printer.heightMm(this) * Printer.DOTS_PER_MM;
        open(getIntent());
    }

    private void open(Intent intent) {
        worker.execute(() -> {
            try {
                CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
                String link = text == null || intent.hasExtra(Intent.EXTRA_STREAM) || intent.hasExtra("design")
                        ? null : Link.find(text);
                if (link != null) {
                    runOnUiThread(() -> openLink(link));
                    return;
                }
                Doc d = load(intent);
                runOnUiThread(() -> ready(d));
            } catch (Exception e) {
                runOnUiThread(() -> status.setText("Không mở được: " + e.getMessage()));
            }
        });
    }

    private void openLink(String link) {
        status.setText("Đang mở link...");
        Link.open(this, holder, link, (d, error) -> {
            if (d == null) {
                status.setText("Không mở được: " + error);
            } else {
                ready(d);
            }
        });
    }

    private void ready(Doc d) {
        if (isDestroyed()) {
            d.close();
            return;
        }
        doc = d;
        if (!(this instanceof HistoryActivity) && OtherPrinter.handles(d)) {
            addTools();
            float[] mm = d.sizeMm();
            paperRow(mm == null ? null : Paper.of(mm[0], mm[1]));
            return;
        }
        addTools();
        refresh();
    }

    /** The size buttons: the label roll, or a sheet for the laser and colour printers. */
    private void paperRow(Paper found) {
        String size = found == null ? "" : " (tệp này: " + (found == Paper.A6 ? "A6, vừa tem" : found) + ")";
        paperTitle.setText("Khổ giấy" + size);
        paperTitle.setVisibility(android.view.View.VISIBLE);
        paperRow.setVisibility(android.view.View.VISIBLE);
        choosePaper(found == Paper.A6 ? null : found);
    }

    private void choosePaper(Paper chosen) {
        paper = chosen;
        Paper[] all = {null, Paper.A6, Paper.A5, Paper.A4};
        for (int i = 0; i < all.length; i++) {
            android.widget.Button b = (android.widget.Button) paperRow.getChildAt(i);
            b.setBackground(Ui.touch(this, all[i] == paper ? Ui.RED : Ui.GREY, 12, 0));
            b.setTextColor(all[i] == paper ? Color.WHITE : Ui.NAVY);
        }
        boolean label = paper == null;
        printButton.setVisibility(label ? android.view.View.VISIBLE : android.view.View.GONE);
        labelLine.setVisibility(label ? android.view.View.VISIBLE : android.view.View.GONE);
        // Label and paper are kept apart: each shows only its own controls.
        tools.setVisibility(label ? android.view.View.VISIBLE : android.view.View.GONE);
        sheetTools.setVisibility(label ? android.view.View.GONE : android.view.View.VISIBLE);
        toolsScroll.setVisibility(android.view.View.GONE);
        moreButton.setText(moreText(false));
        otherButton.setVisibility(label ? android.view.View.GONE : android.view.View.VISIBLE);
        otherButton.setText("In " + paper + " · chọn máy in");
        otherButton.setBackground(Ui.touch(this, Ui.RED, 12, 0));
        otherButton.setTextColor(Color.WHITE);
        if (!label) buildSheetTools();
        view.setContentDescription(label ? "Tem sẽ in" : "Trang " + paper + " sẽ in");
        refresh();
    }

    private String moreText(boolean open) {
        String what = paper == null ? "tem" : "trang in";
        return (open ? "Đóng chỉnh " : "Chỉnh ") + what;
    }

    private void buildSheetTools() {
        sheetTools.removeAllViews();
        sheetTools.addView(Ui.muted(this, "Trên 1 tờ " + paper, 14));
        choices(new String[]{"1", "Ghép 2", "Ghép 4"}, layout.perSheet / 2,
                i -> layout.perSheet = i == 0 ? 1 : 2 * i);
        if (layout.perSheet > 1) {
            choices(new String[]{"Trang khác nhau", "Bản giống nhau"}, layout.same ? 1 : 0, i -> layout.same = i == 1);
        }
        if (layout.perSheet == 1) {
            sheetTools.addView(Ui.muted(this, "Vị trí trên tờ", 14));
            choices(new String[]{"Giữa tờ", "Nửa trên", "Nửa dưới"}, layout.position, i -> layout.position = i);
        }
        sheetTools.addView(Ui.button(this, "Xoay 90°" + (layout.rotate == 0 ? "" : " (đang " + layout.rotate + "°)"),
                false, v -> {
                    layout.rotate = (layout.rotate + 90) % 360;
                    buildSheetTools();
                    refresh();
                }));
    }

    /** A row of choices, the current one in red. */
    private void choices(String[] names, int current, java.util.function.IntConsumer chosen) {
        LinearLayout row = Ui.row(this);
        for (int i = 0; i < names.length; i++) {
            int at = i;
            row.addView(Ui.cell(this, names[i], i == current, v -> {
                chosen.accept(at);
                page = 0;
                buildSheetTools();
                refresh();
            }));
        }
        sheetTools.addView(row);
    }

    private Doc load(Intent intent) throws Exception {
        // Only our own draft: this screen is open to other apps, so it never takes a file path from them.
        String past = this instanceof HistoryActivity ? intent.getStringExtra("history") : null;
        if (past != null) {
            options.autoRotate = false;
            File file = new File(new File(getFilesDir(), "history"), new File(past).getName());
            if (!file.exists()) throw new Exception("tem này không còn trong lịch sử");
            return new Doc.Images(java.util.Collections.singletonList(file)) {
                @Override void close() { } // keep it: it is the history itself
            };
        }
        if (this instanceof HistoryActivity && intent.hasExtra("design")) {
            options.start = intent.getIntExtra("start", 1);
            return new Design.Source(Design.load(new File(getFilesDir(), "draft.json")), intent.getIntExtra("count", 1));
        }
        List<Uri> uris = new ArrayList<>();
        ClipData clip = intent.getClipData();
        if (Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) {
            List<Uri> list = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (list != null) uris.addAll(list);
        } else if (Intent.ACTION_SEND.equals(intent.getAction())) {
            Uri u = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) uris.add(u);
        } else if (intent.getData() != null) {
            uris.add(intent.getData());
        } else if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
        }
        if (uris.isEmpty()) {
            CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (text == null) throw new Exception("không có nội dung để in");
            return new Doc.Text(text.toString());
        }
        // Only content handed over by another app: never a path into our own private files.
        for (Uri u : uris) {
            if (u == null || !"content".equals(u.getScheme())) throw new Exception("nguồn tệp không hợp lệ");
        }
        return Doc.open(this, uris, intent.getType());
    }

    private void addTools() {
        if (doc instanceof Doc.Pdf || doc instanceof Doc.Images) {
            LinearLayout row = Ui.row(this);
            row.addView(Ui.cell(this, "Xoay 90°", false, v -> {
                options.rotate = (options.rotate + 90) % 360;
                refresh();
            }));
            tools.addView(row);
            toggle("Tự xoay theo chiều tem", options.autoRotate, on -> options.autoRotate = on);
            toggle("Cắt lề trắng (phóng to nội dung)", options.trim, on -> options.trim = on);
            toggle("Lấp đầy tem (có thể mất mép)", options.fill, on -> options.fill = on);
        }
        if (doc instanceof Doc.Text) {
            LinearLayout row = Ui.row(this);
            row.addView(Ui.cell(this, "Chữ nhỏ hơn", false, v -> textSize(-8)));
            row.addView(Ui.cell(this, "Chữ lớn hơn", false, v -> textSize(8)));
            tools.addView(row);
        }
        if (doc instanceof Doc.Table) {
            toggle("Dòng đầu là tiêu đề, không in", options.skipHeader, on -> {
                options.skipHeader = on;
                page = 0;
            });
            toggle("Cột cuối in thành mã vạch", options.lastColumnBarcode, on -> options.lastColumnBarcode = on);
        }
        toggle("Ảnh chụp / hình nhiều sắc độ", dither, on -> dither = on);
        tools.addView(Ui.text(this, "Độ đậm (kéo sang phải để đậm hơn)", 14));
        SeekBar bar = new SeekBar(this);
        bar.setMax(130);
        bar.setProgress(threshold - 90);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) { }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) {
                threshold = 90 + s.getProgress();
                refresh();
            }
        });
        tools.addView(bar);
    }

    private interface Toggle {
        void set(boolean on);
    }

    private void toggle(String label, boolean on, Toggle t) {
        CheckBox box = Ui.check(this, label, on);
        box.setOnCheckedChangeListener((b, value) -> {
            t.set(value);
            refresh();
        });
        tools.addView(box);
    }

    private void textSize(int step) {
        options.textSize = Math.max(20, Math.min(120, options.textSize + step));
        refresh();
    }

    private void go(int step) {
        page += step;
        refresh();
    }

    private void setCopies(int n) {
        copies = Math.max(1, Math.min(200, n));
        copyText.setText(copies + " bản");
    }

    private Bitmap picture(int i) throws java.io.IOException {
        int w = Printer.widthMm(this) * Printer.DOTS_PER_MM, h = Printer.heightMm(this) * Printer.DOTS_PER_MM;
        Bitmap b = doc.render(i, w, h, options);
        Printer.mono(b, threshold, dither);
        return b;
    }

    private void refresh() {
        if (doc == null) return;
        final int version = ++shown;
        final Paper sheet = paper;
        final Layout placed = layout.copy();
        worker.execute(() -> {
            if (version != shown) return;
            try {
                if (sheet != null) {
                    showSheet(sheet, placed, version);
                    return;
                }
                int count = doc.count(options);
                if (count == 0) throw new java.io.IOException("tệp không có nội dung");
                page = Math.max(0, Math.min(page, count - 1));
                Bitmap b = picture(page);
                int at = page;
                int total = doc.count(options);
                runOnUiThread(() -> {
                    view.setImageBitmap(b);
                    pageText.setText("Tem " + (at + 1) + " / " + total);
                    pager.setVisibility(total > 1 ? android.view.View.VISIBLE : android.view.View.GONE);
                    status.setText("Hình trên là tem " + Printer.widthMm(this) + "x" + Printer.heightMm(this) + " mm");
                });
            } catch (Exception | OutOfMemoryError e) {
                runOnUiThread(() -> status.setText("Không hiện được: " + e.getMessage()));
            }
        });
    }

    /** The preview on paper: the very pages that will be sent, placed the way the printer path places them. */
    private void showSheet(Paper sheet, Layout placed, int version) throws java.io.IOException {
        placed.insetMm = doc instanceof Doc.Images && doc.sizeMm() != null ? 5 : 0;
        String key = sheet + " " + options.skipHeader;
        if (!key.equals(sheetsFor)) {
            if (sheets != null) sheets.delete();
            sheets = OtherPrinter.pdf(this, doc, options, sheet);
            sheetsFor = key;
        }
        Bitmap b = Bitmap.createBitmap(sheet.dots(sheet.wMm, 110), sheet.dots(sheet.hMm, 110),
                Bitmap.Config.ARGB_8888);
        int at, total;
        boolean turned;
        try (android.graphics.pdf.PdfRenderer r = new android.graphics.pdf.PdfRenderer(
                android.os.ParcelFileDescriptor.open(sheets, android.os.ParcelFileDescriptor.MODE_READ_ONLY))) {
            total = placed.sheets(r.getPageCount());
            page = Math.max(0, Math.min(page, total - 1));
            at = page;
            try (android.graphics.pdf.PdfRenderer.Page first = r.openPage(placed.plain() ? at : 0)) {
                turned = placed.plain() && first.getWidth() > first.getHeight();
            }
            NetPrinter.draw(r, at, b, 110, placed);
        }
        Bitmap shownPage = b;
        if (turned) { // show a wide page the way it is read
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.postRotate(-90);
            shownPage = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        }
        Bitmap result = shownPage;
        runOnUiThread(() -> {
            if (version != shown) return;
            view.setImageBitmap(result);
            pageText.setText("Trang " + (at + 1) + " / " + total);
            pager.setVisibility(total > 1 ? android.view.View.VISIBLE : android.view.View.GONE);
            status.setText("Hình trên là tờ " + sheet + ", in đúng như vậy.");
        });
    }

    private void ask() {
        if (busy) return;
        if (doc == null) { // still reading, or it could not be opened: say which
            Ui.tell(this, "Chưa in được. " + status.getText());
            return;
        }
        int count = doc.count(options);
        if (count <= 1) {
            print(0, count - 1);
            return;
        }
        LinearLayout box = Ui.column(this, 20);
        EditText from = Ui.number(this, box, "Từ tem số", "1", false);
        EditText to = Ui.number(this, box, "Đến tem số", String.valueOf(count), false);
        new AlertDialog.Builder(this)
                .setTitle("In tem nào?")
                .setView(box)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("In", (d, i) -> print(Math.max(1, Ui.parse(from, 1)) - 1,
                        Math.min(count, Ui.parse(to, count)) - 1))
                .show();
    }

    private void print(int first, int last) {
        if (last < first) return;
        working(true);
        Jobs box = new Jobs(this);
        worker.execute(() -> {
            String message;
            int sent = 0;
            try {
                int total = last - first + 1;
                // One connection per few labels keeps memory low and lets other phones take a turn.
                for (int i = first; i <= last; i += 5) {
                    List<byte[]> jobs = new ArrayList<>();
                    List<Bitmap> pictures = new ArrayList<>();
                    for (int k = i; k <= Math.min(last, i + 4); k++) {
                        Bitmap b = picture(k);
                        jobs.add(Printer.label(this, b, copies));
                        pictures.add(b);
                    }
                    box.say("Đang in tem " + Math.min(total, i - first + 5) + "/" + total + "...");
                    Printer.send(this, jobs, box);
                    for (Bitmap b : pictures) {
                        if (!(doc instanceof Doc.Images && this instanceof HistoryActivity
                                && getIntent().hasExtra("history"))) {
                            History.add(this, b, sent);
                        }
                        sent++;
                        b.recycle();
                    }
                }
                message = "Đã gửi " + total + " tem x " + copies + " bản, máy in không báo lỗi.\n"
                        + "Nếu tem chưa ra, kiểm giấy và nắp máy.";
            } catch (SecurityException e) {
                message = "Không in được. Chưa cho phép quyền Bluetooth (mở app từ biểu tượng để cấp).";
            } catch (Exception | OutOfMemoryError e) {
                message = "Không in được. " + e.getMessage()
                        + (sent > 0 ? "\nĐã gửi trước đó " + sent + " tem." : "");
            }
            String m = message;
            runOnUiThread(() -> {
                working(false);
                status.setText(m);
                if (isDestroyed()) {
                    android.widget.Toast.makeText(getApplicationContext(), m, android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                box.close();
                Ui.tell(this, m);
            });
        });
    }

    private void working(boolean on) {
        busy = on;
        printButton.setEnabled(!on);
        printButton.setText(on ? "Đang in..." : "In tem");
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (android.os.Build.VERSION.SDK_INT >= 31 && checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        showPrinter();
    }

    private void showPrinter() {
        String name = LabelPicker.chosenName(this);
        labelLine.setText("Máy in tem: " + (name == null ? "chưa chọn" : name) + "  ›");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // A print in progress finishes first; the document is closed after it.
        worker.execute(() -> {
            if (doc != null) doc.close();
            if (sheets != null) sheets.delete();
        });
        worker.shutdown();
    }
}
