package vn.k39.inzy909;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.InputType;
import android.view.MotionEvent;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/** Label designer: add elements, drag to move, drag the red corner to resize, tap twice to edit. */
public class EditorActivity extends Activity {
    private static final int PICK = 1;
    private Design design = new Design();
    private Design.Element selected;
    private Sheet sheet;
    private File file; // the saved template being edited, if any
    private String savedJson;

    static File templates(Context c) {
        File dir = new File(c.getFilesDir(), "templates");
        dir.mkdirs();
        return dir;
    }

    static File draft(Context c) {
        return new File(c.getFilesDir(), "draft.json");
    }

    private File draft() {
        return draft(this);
    }

    private final java.util.ArrayDeque<String> undo = new java.util.ArrayDeque<>();

    /** Remembers the label as it is, before a change. */
    private void remember() {
        String now = design.toJson();
        if (!now.equals(undo.peek())) undo.push(now);
        if (undo.size() > 30) undo.removeLast();
    }

    private void undo() {
        if (undo.isEmpty()) return;
        try {
            design = Design.fromJson(undo.pop());
            selected = null;
            sheet.invalidate();
        } catch (java.io.IOException e) {
            Ui.tell(this, e.getMessage());
        }
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Design.useLogo(this);
        String path = getIntent().getStringExtra("file");
        if (path != null) file = new File(path);
        try {
            if (saved != null && draft().exists()) design = Design.load(draft());
            else if (file != null) design = Design.load(file);
        } catch (Exception e) {
            Ui.tell(this, e.getMessage());
        }
        savedJson = design.toJson();

        LinearLayout root = Ui.column(this, 0);
        root.setBackgroundColor(Color.WHITE);
        root.addView(Ui.bar(this, "Tạo tem " + Printer.widthMm(this) + "x" + Printer.heightMm(this) + " mm",
                v -> onBackPressed()));
        LinearLayout add = Ui.row(this);
        add.addView(Ui.tool(this, R.drawable.ic_text, "Chữ", v -> add(Design.TEXT)));
        add.addView(Ui.tool(this, R.drawable.ic_barcode, "Mã vạch", v -> add(Design.BARCODE)));
        add.addView(Ui.tool(this, R.drawable.ic_qr, "QR", v -> add(Design.QR)));
        add.addView(Ui.tool(this, R.drawable.ic_image, "Hình", v -> pick()));
        add.addView(Ui.tool(this, R.drawable.ic_logo, "Logo", v -> addLogo()));
        add.addView(Ui.tool(this, R.drawable.ic_line, "Đường", v -> add(Design.LINE)));
        add.addView(Ui.tool(this, R.drawable.ic_box, "Khung", v -> add(Design.BOX)));
        root.addView(add);
        sheet = new Sheet(this);
        root.addView(sheet, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout item = Ui.row(this);
        item.addView(Ui.tool(this, R.drawable.ic_undo, "Hoàn tác", v -> undo()));
        item.addView(Ui.tool(this, R.drawable.ic_edit, "Sửa", v -> edit()));
        item.addView(Ui.tool(this, R.drawable.ic_copy, "Nhân đôi", v -> duplicate()));
        item.addView(Ui.tool(this, R.drawable.ic_center, "Căn giữa", v -> center()));
        item.addView(Ui.tool(this, R.drawable.ic_delete, "Xóa", v -> remove()));
        root.addView(item);
        LinearLayout bottom = Ui.row(this);
        bottom.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 6));
        bottom.addView(Ui.cell(this, "Lưu mẫu", false, v -> saveAs()));
        bottom.addView(Ui.cell(this, "Xem trước & In", true, v -> preview()));
        root.addView(bottom);
        setContentView(root);
    }

    private void addLogo() {
        remember();
        Design.Element e = new Design.Element(Design.IMAGE);
        e.value = Design.LOGO;
        e.w = 160;
        e.h = 170;
        e.x = (sheet.width() - e.w) / 2;
        e.y = 24;
        design.elements.add(e);
        selected = e;
        sheet.invalidate();
    }

    private void add(String type) {
        remember();
        Design.Element e = new Design.Element(type);
        int w = sheet.width(), h = sheet.height();
        e.x = w * 0.08f;
        float bottom = 16;
        for (Design.Element other : design.elements) bottom = Math.max(bottom, other.y + other.h);
        e.w = w * 0.84f;
        e.h = 70;
        switch (type) {
            case Design.TEXT:
                e.value = "Nội dung";
                break;
            case Design.BARCODE:
                e.value = "K39-0001";
                e.h = 180;
                break;
            case Design.QR:
                e.value = "https://congnghetinhock39.vn";
                e.w = e.h = 280;
                break;
            case Design.LINE:
                e.size = 4;
                e.h = 40;
                break;
            case Design.BOX:
                e.size = 4;
                e.h = 250;
                break;
            default:
                break;
        }
        e.y = Math.max(16, Math.min(h - e.h - 16, bottom + 24));
        design.elements.add(e);
        selected = e;
        sheet.invalidate();
        if (e.value.length() > 0) edit();
    }

    private void pick() {
        startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE), PICK);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        try {
            Bitmap b = Doc.decode(ImageDecoder.createSource(getContentResolver(), data.getData()), 1200);
            File dir = new File(getFilesDir(), "pictures");
            dir.mkdirs();
            File out = new File(dir, System.currentTimeMillis() + ".png");
            try (OutputStream o = new FileOutputStream(out)) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
            remember();
            Design.Element e = new Design.Element(Design.IMAGE);
            e.value = out.getPath();
            e.w = 400;
            e.h = 400f * b.getHeight() / b.getWidth();
            e.x = (sheet.width() - e.w) / 2;
            e.y = 60;
            design.elements.add(e);
            selected = e;
            sheet.invalidate();
        } catch (Exception e) {
            Ui.tell(this, "Không đọc được hình: " + e.getMessage());
        }
    }

    private void edit() {
        Design.Element e = selected;
        if (e == null) {
            Ui.tell(this, "Chạm vào một thành phần trên tem trước.");
            return;
        }
        if (e.type.equals(Design.IMAGE)) return;
        boolean shape = e.type.equals(Design.LINE) || e.type.equals(Design.BOX);
        boolean isText = e.type.equals(Design.TEXT);
        LinearLayout box = Ui.column(this, 20);
        EditText value = new EditText(this);
        value.setText(e.value);
        value.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        value.setSelectAllOnFocus(e.value.equals("Nội dung"));
        if (!shape) {
            box.addView(value);
            box.addView(Ui.muted(this, "{ngay}, {gio}, {stt}: tự điền ngày, giờ, số thứ tự. "
                    + "{?Tên khách}: hỏi khi in.", 13));
            value.requestFocus();
        }
        if (e.type.equals(Design.BARCODE) || e.type.equals(Design.QR)) {
            box.addView(Ui.button(this, "Quét mã bằng camera", false,
                    v -> ScanActivity.start(this, value::setText)));
        }
        EditText size = shape || isText ? Ui.number(this, box, isText ? "Cỡ chữ" : "Độ dày nét",
                String.valueOf(e.size), false) : null;
        CheckBox bold = Ui.check(this, "Chữ đậm", e.bold);
        RadioGroup align = new RadioGroup(this);
        align.setOrientation(LinearLayout.HORIZONTAL);
        if (isText) {
            box.addView(bold);
            String[] names = {"Trái", "Giữa", "Phải"};
            for (int i = 0; i < 3; i++) {
                RadioButton r = new RadioButton(this);
                r.setText(names[i]);
                r.setId(100 + i);
                align.addView(r);
            }
            align.check(100 + e.align);
            box.addView(align);
        }
        AlertDialog d = new AlertDialog.Builder(this)
                .setView(box)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Xong", (dialog, which) -> {
                    remember();
                    if (!shape) e.value = value.getText().toString();
                    if (size != null) e.size = Math.max(1, Math.min(300, Ui.parse(size, e.size)));
                    if (isText) {
                        e.bold = bold.isChecked();
                        e.align = align.getCheckedRadioButtonId() - 100;
                    }
                    sheet.invalidate();
                })
                .create();
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
    }

    private void duplicate() {
        if (selected == null) return;
        remember();
        Design.Element e = selected.copy();
        e.x += 24;
        e.y += 24;
        design.elements.add(e);
        selected = e;
        sheet.invalidate();
    }

    private void center() {
        if (selected == null) return;
        remember();
        selected.x = (sheet.width() - selected.w) / 2;
        sheet.invalidate();
    }

    private void remove() {
        if (selected == null) return;
        remember();
        design.elements.remove(selected);
        selected = null;
        sheet.invalidate();
    }

    private void saveAs() {
        EditText name = new EditText(this);
        name.setHint("Tên mẫu");
        if (file != null) name.setText(file.getName().replaceFirst("\\.json$", ""));
        new AlertDialog.Builder(this)
                .setTitle("Lưu mẫu tem")
                .setView(name)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Lưu", (d, i) -> {
                    String n = name.getText().toString().replaceAll("[\\\\/:*?\"<>|]", " ").trim();
                    if (n.isEmpty()) n = "Mẫu " + System.currentTimeMillis() / 1000;
                    File target = new File(templates(this), n + ".json");
                    if (target.exists() && !target.equals(file)) {
                        String taken = n;
                        new AlertDialog.Builder(this)
                                .setMessage("Đã có mẫu \"" + taken + "\". Ghi đè?")
                                .setNegativeButton("Không", null)
                                .setPositiveButton("Ghi đè", (d2, i2) -> write(target))
                                .show();
                    } else {
                        write(target);
                    }
                })
                .show();
    }

    private void write(File target) {
        try {
            design.save(target);
            file = target;
            savedJson = design.toJson();
            android.widget.Toast.makeText(this, "Đã lưu mẫu", android.widget.Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Ui.tell(this, "Không lưu được: " + e.getMessage());
        }
    }

    private void preview() {
        if (design.elements.isEmpty()) {
            Ui.tell(this, "Tem đang trống.");
            return;
        }
        java.util.List<String> blanks = design.fields();
        if (blanks.isEmpty() && !design.hasSerial()) {
            preview(1, 1);
            return;
        }
        LinearLayout box = Ui.column(this, 20);
        java.util.Map<String, EditText> inputs = new java.util.LinkedHashMap<>();
        for (String n : blanks) inputs.put(n, Ui.scanField(this, box, n));
        boolean serial = design.hasSerial();
        EditText start = serial ? Ui.number(this, box, "Số thứ tự bắt đầu", "1", false) : null;
        EditText count = serial ? Ui.number(this, box, "Số tem", "10", false) : null;
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("Điền thông tin")
                .setView(scroll)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Xem trước", (d, i) -> {
                    java.util.Map<String, String> values = new java.util.HashMap<>();
                    for (java.util.Map.Entry<String, EditText> e : inputs.entrySet()) {
                        values.put(e.getKey(), e.getValue().getText().toString().trim());
                    }
                    pendingValues = values;
                    preview(serial ? Ui.parse(start, 1) : 1,
                            serial ? Math.max(1, Math.min(500, Ui.parse(count, 1))) : 1);
                })
                .show();
    }

    private java.util.Map<String, String> pendingValues;

    private void preview(int start, int count) {
        try {
            Design filled = Design.fromJson(design.toJson());
            if (pendingValues != null) filled.fillFields(pendingValues);
            pendingValues = null;
            filled.save(draft());
            startActivity(new Intent(this, HistoryActivity.class)
                    .putExtra("design", true).putExtra("start", start).putExtra("count", count));
        } catch (Exception e) {
            Ui.tell(this, e.getMessage());
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        try {
            design.save(draft());
        } catch (Exception ignored) {
            // the draft is only a convenience
        }
    }

    @Override
    public void onBackPressed() {
        if (design.toJson().equals(savedJson)) {
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setMessage("Bỏ các thay đổi chưa lưu?")
                .setNegativeButton("Ở lại", null)
                .setPositiveButton("Bỏ", (d, i) -> finish())
                .show();
    }

    /** The label on screen, drawn by the same code that draws the print. */
    private final class Sheet extends View {
        private float scale = 1, left, top, lastX, lastY;
        private boolean resizing, wasSelected, moved;
        private String before;

        Sheet(Context c) {
            super(c);
            setBackgroundColor(Color.parseColor("#C9CDD8"));
        }

        int width() {
            return Printer.widthMm(getContext()) * Printer.DOTS_PER_MM;
        }

        int height() {
            return Printer.heightMm(getContext()) * Printer.DOTS_PER_MM;
        }

        @Override
        protected void onDraw(Canvas c) {
            scale = Math.min((getWidth() - 24f) / width(), (getHeight() - 24f) / height());
            left = (getWidth() - width() * scale) / 2;
            top = (getHeight() - height() * scale) / 2;
            c.translate(left, top);
            c.scale(scale, scale);
            Paint p = new Paint();
            p.setColor(Color.WHITE);
            c.drawRect(0, 0, width(), height(), p);
            c.clipRect(0, 0, width(), height());
            design.draw(c, 1);
            if (selected != null) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2 / scale);
                p.setColor(Ui.RED);
                p.setPathEffect(new DashPathEffect(new float[]{8 / scale, 6 / scale}, 0));
                c.drawRect(selected.x, selected.y, selected.x + selected.w, selected.y + selected.h, p);
                p.setPathEffect(null);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(selected.x + selected.w, selected.y + selected.h, Ui.dp(getContext(), 9) / scale, p);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            float x = (ev.getX() - left) / scale, y = (ev.getY() - top) / scale;
            float grab = Ui.dp(getContext(), 22) / scale;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    moved = false;
                    lastX = x;
                    lastY = y;
                    resizing = selected != null && Math.abs(x - selected.x - selected.w) < grab
                            && Math.abs(y - selected.y - selected.h) < grab;
                    if (resizing) {
                        before = design.toJson();
                        break;
                    }
                    Design.Element hit = null;
                    for (int i = design.elements.size() - 1; i >= 0 && hit == null; i--) {
                        Design.Element e = design.elements.get(i);
                        if (x >= e.x && x <= e.x + e.w && y >= e.y && y <= e.y + e.h) hit = e;
                    }
                    wasSelected = hit != null && hit == selected;
                    selected = hit;
                    if (hit != null) before = design.toJson();
                    break;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (selected == null) break;
                    float dx = x - lastX, dy = y - lastY;
                    if (!moved && Math.hypot(dx, dy) * scale < Ui.dp(getContext(), 6)) break;
                    if (!moved) undo.push(before);
                    moved = true;
                    lastX = x;
                    lastY = y;
                    if (resizing) {
                        selected.w = Math.max(40, selected.w + dx);
                        selected.h = Math.max(20, selected.h + dy);
                        if (selected.type.equals(Design.QR)) selected.h = selected.w;
                    } else {
                        selected.x += dx;
                        selected.y += dy;
                    }
                    break;
                }
                case MotionEvent.ACTION_UP:
                    if (!moved && wasSelected && !resizing) edit();
                    break;
                default:
                    break;
            }
            invalidate();
            return true;
        }
    }
}
