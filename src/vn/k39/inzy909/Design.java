package vn.k39.inzy909;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A label made in the app: elements placed freely, measured in printer dots (8 per mm). */
final class Design {
    static final String TEXT = "text", BARCODE = "barcode", QR = "qr", IMAGE = "image", LINE = "line", BOX = "box";

    static final class Element {
        String type, value = "";
        float x, y, w, h;
        int size = 48, align = 0; // text size in dots (also line thickness); 0 left, 1 center, 2 right
        boolean bold;

        Element(String type) {
            this.type = type;
        }

        Element copy() {
            Element e = new Element(type);
            e.value = value;
            e.x = x;
            e.y = y;
            e.w = w;
            e.h = h;
            e.size = size;
            e.align = align;
            e.bold = bold;
            return e;
        }
    }

    final List<Element> elements = new ArrayList<>();
    private final Map<String, Bitmap> pictures = new HashMap<>();

    String toJson() {
        try {
            JSONArray a = new JSONArray();
            for (Element e : elements) {
                a.put(new JSONObject().put("type", e.type).put("value", e.value).put("x", e.x).put("y", e.y)
                        .put("w", e.w).put("h", e.h).put("size", e.size).put("align", e.align).put("bold", e.bold));
            }
            return new JSONObject().put("elements", a).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static Design load(File file) throws IOException {
        return fromJson(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
    }

    static Design fromJson(String text) throws IOException {
        try {
            JSONArray a = new JSONObject(text).getJSONArray("elements");
            Design d = new Design();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Element e = new Element(o.getString("type"));
                e.value = o.optString("value");
                e.x = (float) o.getDouble("x");
                e.y = (float) o.getDouble("y");
                e.w = (float) o.getDouble("w");
                e.h = (float) o.getDouble("h");
                e.size = o.optInt("size", 48);
                e.align = o.optInt("align");
                e.bold = o.optBoolean("bold");
                d.elements.add(e);
            }
            return d;
        } catch (JSONException e) {
            throw new IOException("Mẫu tem bị hỏng");
        }
    }

    void save(File file) throws IOException {
        Files.write(file.toPath(), toJson().getBytes(StandardCharsets.UTF_8));
    }

    static final String LOGO = "@logo"; // image value meaning the K39 logo built into the app
    static Bitmap logo;

    static void useLogo(android.content.Context c) {
        if (logo != null) return;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        logo = BitmapFactory.decodeResource(c.getResources(), R.drawable.logo_k39, o);
    }

    private static final java.util.regex.Pattern FIELD = java.util.regex.Pattern.compile("\\{\\?([^{}]+)\\}");

    /** Names of the blanks written as {?name}, in order: they are asked for before printing. */
    List<String> fields() {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        for (Element e : elements) {
            java.util.regex.Matcher m = FIELD.matcher(e.value);
            while (m.find()) names.add(m.group(1));
        }
        return new ArrayList<>(names);
    }

    void fillFields(Map<String, String> values) {
        for (Element e : elements) {
            for (Map.Entry<String, String> v : values.entrySet()) {
                e.value = e.value.replace("{?" + v.getKey() + "}", v.getValue());
            }
        }
    }

    /** A copy that travels to another phone: pictures go inside the file. */
    String export() throws IOException {
        try {
            JSONObject o = new JSONObject(toJson());
            JSONArray a = o.getJSONArray("elements");
            for (int i = 0; i < elements.size(); i++) {
                Element e = elements.get(i);
                if (e.type.equals(IMAGE) && !e.value.equals(LOGO)) {
                    a.getJSONObject(i).put("value", "").put("data", android.util.Base64.encodeToString(
                            Files.readAllBytes(new File(e.value).toPath()), android.util.Base64.NO_WRAP));
                }
            }
            return o.toString();
        } catch (JSONException e) {
            throw new IOException("Không xuất được mẫu");
        }
    }

    /** Reads an exported file. It comes from outside, so it may never name a file of this phone. */
    static Design importFrom(String text, File pictureDir) throws IOException {
        try {
            JSONArray a = new JSONObject(text).getJSONArray("elements");
            Design d = fromJson(text);
            pictureDir.mkdirs();
            for (int i = 0; i < d.elements.size(); i++) {
                Element e = d.elements.get(i);
                if (!e.type.equals(IMAGE) || e.value.equals(LOGO)) continue;
                String data = a.getJSONObject(i).optString("data");
                File out = File.createTempFile("in", ".png", pictureDir);
                Files.write(out.toPath(), android.util.Base64.decode(data, android.util.Base64.NO_WRAP));
                e.value = out.getPath();
            }
            return d;
        } catch (JSONException | IllegalArgumentException e) {
            throw new IOException("Đây không phải tệp mẫu tem K39");
        }
    }

    boolean hasSerial() {
        for (Element e : elements) if (e.value.contains("{stt}")) return true;
        return false;
    }

    private static String fill(String s, int serial) {
        Date now = new Date();
        return s.replace("{ngay}", new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(now))
                .replace("{gio}", new SimpleDateFormat("HH:mm", Locale.US).format(now))
                .replace("{stt}", String.valueOf(serial));
    }

    void draw(Canvas c, int serial) {
        for (Element e : elements) {
            RectF r = new RectF(e.x, e.y, e.x + e.w, e.y + e.h);
            Paint p = new Paint();
            p.setColor(Color.BLACK);
            String value = fill(e.value, serial);
            switch (e.type) {
                case TEXT: {
                    TextPaint t = new TextPaint(Paint.ANTI_ALIAS_FLAG);
                    t.setTextSize(e.size);
                    t.setTypeface(e.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                    StaticLayout l = StaticLayout.Builder.obtain(value, 0, value.length(), t, Math.max(8, (int) e.w))
                            .setAlignment(e.align == 1 ? Layout.Alignment.ALIGN_CENTER : e.align == 2
                                    ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_NORMAL).build();
                    e.h = l.getHeight(); // a text box is as tall as its text
                    c.save();
                    c.translate(e.x, e.y);
                    l.draw(c);
                    c.restore();
                    break;
                }
                case BARCODE:
                    barcode(c, value, r);
                    break;
                case QR:
                    try {
                        boolean[][] m = Codes.qr(value);
                        // whole dots per module keep the code sharp
                        float dot = Math.max(1, (int) (Math.min(e.w, e.h) / m.length));
                        for (int y = 0; y < m.length; y++) {
                            for (int x = 0; x < m.length; x++) {
                                if (m[y][x]) {
                                    c.drawRect(e.x + x * dot, e.y + y * dot, e.x + (x + 1) * dot,
                                            e.y + (y + 1) * dot, p);
                                }
                            }
                        }
                    } catch (IllegalArgumentException ex) {
                        error(c, ex.getMessage(), r);
                    }
                    break;
                case IMAGE: {
                    Bitmap b = e.value.equals(LOGO) ? logo : pictures.computeIfAbsent(e.value, BitmapFactory::decodeFile);
                    if (b == null) {
                        error(c, "Mất hình", r);
                    } else {
                        float s = Math.min(e.w / b.getWidth(), e.h / b.getHeight());
                        c.drawBitmap(b, null, new RectF(e.x, e.y, e.x + b.getWidth() * s, e.y + b.getHeight() * s),
                                new Paint(Paint.FILTER_BITMAP_FLAG));
                    }
                    break;
                }
                case LINE:
                    c.drawRect(e.x, e.y + (e.h - e.size) / 2, e.x + e.w, e.y + (e.h + e.size) / 2, p);
                    break;
                case BOX:
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(e.size);
                    r.inset(e.size / 2f, e.size / 2f);
                    c.drawRect(r, p);
                    break;
                default:
                    break;
            }
        }
    }

    /** Code 128 with its text underneath, bars on whole dots so scanners read it. */
    static void barcode(Canvas c, String value, RectF r) {
        boolean[] m;
        try {
            m = Codes.code128(value);
        } catch (IllegalArgumentException ex) {
            error(c, ex.getMessage(), r);
            return;
        }
        int dot = (int) (r.width() / (m.length + 20));
        if (dot < 1) {
            error(c, "Mã vạch quá dài so với khung", r);
            return;
        }
        Paint p = new Paint();
        p.setColor(Color.BLACK);
        float left = Math.round(r.centerX() - m.length * dot / 2f);
        float text = Math.min(36, r.height() / 4);
        for (int i = 0; i < m.length; i++) {
            if (m[i]) c.drawRect(left + i * dot, r.top, left + (i + 1) * dot, r.bottom - text - 6, p);
        }
        p.setAntiAlias(true);
        p.setTextSize(text);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(value, r.centerX(), r.bottom - 4, p);
    }

    private static void error(Canvas c, String message, RectF r) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);
        p.setTextSize(24);
        c.drawText(message, r.left, r.centerY(), p);
    }

    static final class Source extends Doc {
        private final Design design;
        private final int copiesOfSerial;

        Source(Design design, int serialCount) {
            this.design = design;
            this.copiesOfSerial = Math.max(1, serialCount);
        }

        @Override int count(Options o) {
            return copiesOfSerial;
        }

        @Override synchronized Bitmap render(int i, int w, int h, Options o) {
            Bitmap out = white(w, h);
            design.draw(new Canvas(out), o.start + i);
            return out;
        }
    }
}
