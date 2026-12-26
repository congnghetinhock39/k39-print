package vn.k39.inzy909;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Something printable: a PDF, pictures, a text, a CSV table or a designed label. One page = one label. */
abstract class Doc {
    /** How a source page is put on the label. */
    static class Options {
        int rotate; // extra turn chosen by the user, in degrees
        boolean autoRotate = true, trim = false, fill = false;
        boolean skipHeader = true, lastColumnBarcode = false;
        int start = 1; // first value of {stt}
        int width = 800, height = 1200; // label size in dots
        int textSize = 44; // text files, in dots
    }

    abstract int count(Options o);

    /** Real width and height of the first page in millimetres, or null when the content has no size of its own. */
    float[] sizeMm() {
        return null;
    }

    /** Draws page i on a white w x h label. */
    abstract Bitmap render(int i, int w, int h, Options o) throws IOException;

    void close() {
    }

    static Bitmap white(int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.WHITE);
        return b;
    }

    /** Crops, turns and scales a source picture onto the label. */
    static Bitmap place(Bitmap src, int w, int h, Options o) {
        Bitmap s = o.trim ? trim(src) : src;
        int turn = o.rotate;
        if (o.autoRotate && (s.getWidth() > s.getHeight()) != (w > h) && s.getWidth() != s.getHeight()) turn += 90;
        Matrix m = new Matrix();
        m.postTranslate(-s.getWidth() / 2f, -s.getHeight() / 2f);
        m.postRotate(turn % 360);
        RectF r = new RectF(0, 0, s.getWidth(), s.getHeight());
        m.mapRect(r);
        float scale = o.fill ? Math.max(w / r.width(), h / r.height()) : Math.min(w / r.width(), h / r.height());
        m.postScale(scale, scale);
        m.postTranslate(w / 2f, h / 2f);
        Bitmap out = white(w, h);
        new Canvas(out).drawBitmap(s, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        if (s != src) s.recycle();
        return out;
    }

    private static Bitmap trim(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), left = w, right = -1, top = h, bottom = -1;
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                int p = row[x];
                if (Color.alpha(p) > 32 && Color.red(p) + Color.green(p) + Color.blue(p) < 705) {
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                    top = Math.min(top, y);
                    bottom = y;
                }
            }
        }
        if (right < 0) return b;
        int pad = w / 100;
        left = Math.max(0, left - pad);
        top = Math.max(0, top - pad);
        return Bitmap.createBitmap(b, left, top, Math.min(w, right + 1 + pad) - left,
                Math.min(h, bottom + 1 + pad) - top);
    }

    static Bitmap decode(ImageDecoder.Source source, int max) throws IOException {
        // ImageDecoder also applies the photo's rotation; large pictures are shrunk to save memory.
        return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
            decoder.setTargetSampleSize(Math.max(1, longest / max));
        });
    }

    /** Copies a shared file into the app's cache, so it stays readable while the user adjusts it. */
    static File copy(Context c, Uri uri) throws IOException {
        File file = File.createTempFile("open", ".bin", c.getCacheDir());
        try (InputStream in = c.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(file)) {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
        return file;
    }

    static Doc open(Context c, List<Uri> uris, String type) throws IOException {
        if (type == null || type.endsWith("/*") && !type.startsWith("image/")) {
            type = c.getContentResolver().getType(uris.get(0));
        }
        if (type == null) type = "application/pdf";
        if (type.startsWith("image/")) {
            List<File> files = new ArrayList<>();
            for (Uri u : uris) files.add(copy(c, u));
            return new Images(files);
        }
        File file = copy(c, uris.get(0));
        if (type.equals("application/pdf")) return new Pdf(file);
        if (type.contains("spreadsheetml")) {
            try {
                return new Table(Xlsx.read(file));
            } finally {
                file.delete();
            }
        }
        if (type.startsWith("text/")) {
            if (file.length() > 500_000) throw new IOException("Tệp chữ quá lớn");
            String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).replace("\uFEFF", "");
            String name = String.valueOf(uri0(uris)).toLowerCase();
            return type.contains("csv") || type.contains("comma") || name.endsWith(".csv")
                    ? new Table(text) : new Text(text);
        }
        throw new IOException("Chưa đọc được loại tệp này. Hãy xuất ra PDF, hoặc in bằng nút In của app đó.");
    }

    private static Uri uri0(List<Uri> uris) {
        return uris.get(0);
    }

    static final class Pdf extends Doc {
        private final File file;
        private final PdfRenderer r;

        Pdf(File file) throws IOException {
            this.file = file;
            r = new PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY));
        }

        File file() {
            return file;
        }

        @Override synchronized float[] sizeMm() {
            try (PdfRenderer.Page page = r.openPage(0)) {
                return new float[]{page.getWidth() * 25.4f / 72, page.getHeight() * 25.4f / 72};
            }
        }

        @Override int count(Options o) {
            return r.getPageCount();
        }

        @Override synchronized Bitmap render(int i, int w, int h, Options o) {
            try (PdfRenderer.Page page = r.openPage(i)) {
                // Render with spare resolution, so trimming the white margins does not blur the rest.
                float scale = 2f * Math.max(w, h) / Math.max(page.getWidth(), page.getHeight());
                Bitmap b = white(Math.max(1, Math.round(page.getWidth() * scale)),
                        Math.max(1, Math.round(page.getHeight() * scale)));
                page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
                Bitmap out = place(b, w, h, o);
                b.recycle();
                return out;
            }
        }

        @Override synchronized void close() {
            r.close();
            file.delete();
        }
    }

    static class Images extends Doc {
        private final List<File> files;
        float[] mm; // set when the pictures are of a page whose size is known (a shared link)

        @Override float[] sizeMm() {
            return mm;
        }

        Images(List<File> files) {
            this.files = files;
        }

        List<File> files() {
            return files;
        }

        @Override int count(Options o) {
            return files.size();
        }

        @Override Bitmap render(int i, int w, int h, Options o) throws IOException {
            Bitmap b = decode(ImageDecoder.createSource(files.get(i)), 2400);
            Bitmap out = place(b, w, h, o);
            b.recycle();
            return out;
        }

        @Override void close() {
            for (File f : files) f.delete();
        }
    }

    static final class Text extends Doc {
        private final String text;
        private StaticLayout layout;
        private final List<int[]> pages = new ArrayList<>(); // first line, line after the last
        private int madeW, madeH, madeSize;
        private static final int MARGIN = 32;

        Text(String text) {
            this.text = text;
        }

        String text() {
            return text;
        }

        private synchronized void paginate(int w, int h, int size) {
            if (w == madeW && h == madeH && size == madeSize) return;
            madeSize = size;
            madeW = w;
            madeH = h;
            TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            p.setTextSize(size);
            layout = StaticLayout.Builder.obtain(text, 0, text.length(), p, w - 2 * MARGIN).build();
            pages.clear();
            int first = 0;
            for (int line = 0; line < layout.getLineCount(); line++) {
                if (line > first && layout.getLineBottom(line) - layout.getLineTop(first) > h - 2 * MARGIN) {
                    pages.add(new int[]{first, line});
                    first = line;
                }
            }
            pages.add(new int[]{first, layout.getLineCount()});
        }

        @Override int count(Options o) {
            paginate(o.width, o.height, o.textSize);
            return pages.size();
        }

        @Override synchronized Bitmap render(int i, int w, int h, Options o) {
            paginate(w, h, o.textSize);
            int[] range = pages.get(Math.min(i, pages.size() - 1));
            Bitmap out = white(w, h);
            Canvas c = new Canvas(out);
            int top = layout.getLineTop(range[0]);
            c.clipRect(0, MARGIN, w, MARGIN + layout.getLineBottom(range[1] - 1) - top);
            c.translate(MARGIN, MARGIN - top);
            layout.draw(c);
            return out;
        }
    }

    /** CSV (or tab / semicolon separated): one label per row. */
    static final class Table extends Doc {
        private final List<List<String>> rows = new ArrayList<>();

        Table(List<List<String>> rows) {
            this.rows.addAll(rows);
        }

        Table(String text) {
            String first = text.split("\n", 2)[0];
            char sep = first.indexOf('\t') >= 0 ? '\t' : first.indexOf(';') >= 0 ? ';' : ',';
            List<String> row = new ArrayList<>();
            StringBuilder cell = new StringBuilder();
            boolean quoted = false;
            for (int i = 0; i <= text.length(); i++) {
                char ch = i < text.length() ? text.charAt(i) : '\n';
                if (quoted) {
                    if (ch != '"') cell.append(ch);
                    else if (i + 1 < text.length() && text.charAt(i + 1) == '"') cell.append(text.charAt(++i));
                    else quoted = false;
                } else if (ch == '"') {
                    quoted = true;
                } else if (ch == sep || ch == '\n') {
                    row.add(cell.toString().trim());
                    cell.setLength(0);
                    if (ch == '\n') {
                        if (!String.join("", row).isEmpty()) rows.add(row);
                        row = new ArrayList<>();
                    }
                } else {
                    cell.append(ch);
                }
            }
        }

        List<List<String>> rows() {
            return rows;
        }

        private int skip(Options o) {
            return o.skipHeader && rows.size() > 1 ? 1 : 0;
        }

        @Override int count(Options o) {
            return rows.size() - skip(o);
        }

        @Override Bitmap render(int i, int w, int h, Options o) {
            List<String> row = new ArrayList<>(rows.get(i + skip(o)));
            String code = o.lastColumnBarcode && row.size() > 0 ? row.remove(row.size() - 1) : null;
            Bitmap out = white(w, h);
            Canvas c = new Canvas(out);
            int margin = 32, codeHeight = code == null || code.isEmpty() ? 0 : h / 4;
            String body = String.join("\n", row);
            TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            StaticLayout l = null;
            for (int size = 80; size >= 16; size -= 4) { // the largest size that fits
                p.setTextSize(size);
                l = StaticLayout.Builder.obtain(body, 0, body.length(), p, w - 2 * margin)
                        .setAlignment(Layout.Alignment.ALIGN_CENTER).build();
                if (l.getHeight() <= h - codeHeight - 2 * margin) break;
            }
            c.save();
            c.translate(margin, Math.max(margin, (h - codeHeight - l.getHeight()) / 2f));
            l.draw(c);
            c.restore();
            if (codeHeight > 0) {
                Design.barcode(c, code, new RectF(margin, h - codeHeight - margin, w - margin, h - margin));
            }
            return out;
        }
    }
}
