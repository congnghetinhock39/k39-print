package vn.k39.inzy909;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Hands a document to Android's print dialog, for laser and colour printers. Unlike the label path this keeps
 * colour and uses full sheets; the printer, paper and number of copies are chosen in that dialog.
 */
final class OtherPrinter {
    private static final float MARGIN = 34; // 12 mm, in points (1/72 inch)

    private OtherPrinter() {
    }

    static boolean handles(Doc doc) {
        return doc instanceof Doc.Pdf || doc instanceof Doc.Images || doc instanceof Doc.Text
                || doc instanceof Doc.Table;
    }

    /** options: the preview's choices that still matter on paper (extra turn, first row is a title). */
    static void print(Activity activity, Doc doc, Doc.Options options, Paper paper) {
        boolean wide = doc instanceof Doc.Table && TableFit.columns(((Doc.Table) doc).rows()) > 6;
        PrintAttributes.MediaSize size = paper == Paper.A6 ? PrintAttributes.MediaSize.ISO_A6
                : paper == Paper.A5 ? PrintAttributes.MediaSize.ISO_A5 : PrintAttributes.MediaSize.ISO_A4;
        Adapter adapter = new Adapter(doc, options);
        adapter.activity = activity;
        adapter.job = activity.getSystemService(PrintManager.class).print("K39 Print", adapter,
                new PrintAttributes.Builder()
                        .setMediaSize(wide ? size.asLandscape() : size.asPortrait())
                        .build());
    }

    /** The same pages as a PDF file in the app's cache, on that paper, for printing straight to a printer. */
    static java.io.File pdf(android.content.Context c, Doc doc, Doc.Options options, Paper paper)
            throws IOException {
        java.io.File file = java.io.File.createTempFile("net", ".pdf", c.getCacheDir());
        try (OutputStream out = new FileOutputStream(file)) {
            if (doc instanceof Doc.Pdf) {
                Adapter.copy(((Doc.Pdf) doc).file(), out);
            } else {
                Adapter a = new Adapter(doc, options);
                a.width = paper.points(paper.wMm);
                a.height = paper.points(paper.hMm);
                a.rotate = 0; // turning is the layout's job
                float[] mm = doc instanceof Doc.Images ? doc.sizeMm() : null;
                if (mm != null) { // the sheet is made as large as the content; the layout places it
                    a.width = Math.round(mm[0] * 72 / 25.4f);
                    a.height = Math.round(mm[1] * 72 / 25.4f);
                    a.exact = true;
                }
                if (doc instanceof Doc.Table && TableFit.columns(((Doc.Table) doc).rows()) > 6) {
                    int t = a.width;
                    a.width = a.height;
                    a.height = t;
                }
                a.paginate();
                if (a.count == 0) throw new IOException("tệp không có nội dung");
                a.draw(out, new CancellationSignal());
            }
        } catch (IOException | RuntimeException e) {
            file.delete();
            throw e;
        }
        return file;
    }

    private static final class Adapter extends PrintDocumentAdapter {
        private Activity activity;
        private android.print.PrintJob job;
        private final Doc doc;
        private int rotate;
        private boolean exact; // the page is the content itself
        private final boolean header;
        private PrintAttributes attributes;
        private int width = 595, height = 842; // A4 in points
        private int count;
        // text
        private StaticLayout text;
        private List<int[]> ranges; // text: lines per sheet. table: rows per sheet.
        // table
        private float[] columns, heights;

        Adapter(Doc doc, Doc.Options o) {
            this.doc = doc;
            rotate = o.rotate;
            header = o.skipHeader;
        }

        @Override
        public void onLayout(PrintAttributes old, PrintAttributes now, CancellationSignal cancel,
                             LayoutResultCallback callback, Bundle extras) {
            if (cancel.isCanceled()) {
                callback.onLayoutCancelled();
                return;
            }
            attributes = now;
            PrintAttributes.MediaSize size = now.getMediaSize();
            if (size != null) {
                width = Math.round(size.getWidthMils() * 0.072f);
                height = Math.round(size.getHeightMils() * 0.072f);
            }
            try {
                paginate();
            } catch (Exception | OutOfMemoryError e) {
                callback.onLayoutFailed("Không dàn trang được: " + e.getMessage());
                return;
            }
            if (count == 0) {
                callback.onLayoutFailed("Tệp không có nội dung");
                return;
            }
            callback.onLayoutFinished(new PrintDocumentInfo.Builder("k39.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(count)
                    .build(), !now.equals(old));
        }

        private void paginate() {
            if (doc instanceof Doc.Text) {
                String s = ((Doc.Text) doc).text();
                text = layout(s, paint(11, false), width - 2 * MARGIN);
                float[] lines = new float[text.getLineCount()];
                for (int i = 0; i < lines.length; i++) lines[i] = text.getLineBottom(i) - text.getLineTop(i);
                ranges = TableFit.pages(lines, height - 2 * MARGIN, false);
                count = ranges.size();
            } else if (doc instanceof Doc.Table) {
                List<List<String>> rows = ((Doc.Table) doc).rows();
                columns = TableFit.widths(rows, width - 2 * MARGIN);
                heights = new float[rows.size()];
                for (int i = 0; i < heights.length; i++) heights[i] = rowHeight(rows.get(i), header && i == 0);
                ranges = heights.length == 0 ? null : TableFit.pages(heights, height - 2 * MARGIN, header);
                count = ranges == null ? 0 : ranges.size();
            } else {
                count = doc.count(new Doc.Options());
            }
        }

        /** The dialog has closed. If Android then fails the job, explain: its own message says little. */
        @Override
        public void onFinish() {
            watch(activity, job, 30);
        }

        private static void watch(Activity activity, android.print.PrintJob job, int left) {
            if (job == null || left <= 0 || activity.isDestroyed()) return;
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                if (job.isCompleted() || job.isCancelled() || activity.isFinishing()) return;
                if (!job.isFailed()) {
                    watch(activity, job, left - 1);
                    return;
                }
                new android.app.AlertDialog.Builder(activity)
                        .setTitle("Chưa in được")
                        .setMessage("Điện thoại không gửi được lệnh in.\n\n1. Mở Cài đặt in, bật dịch vụ của máy in.\n"
                                + "2. Khởi động lại điện thoại rồi in lại.\n\n"
                                + "Máy có ứng dụng nhân bản: đừng gỡ biểu tượng Epson thứ hai.")
                        .setNegativeButton("Đóng", null)
                        .setPositiveButton("Mở Cài đặt in", (d, i) -> activity.startActivity(
                                new android.content.Intent(android.provider.Settings.ACTION_PRINT_SETTINGS)))
                        .show();
            }, 2000);
        }

        @Override
        public void onWrite(PageRange[] pages, ParcelFileDescriptor destination, CancellationSignal cancel,
                            WriteResultCallback callback) {
            new Thread(() -> {
                try (ParcelFileDescriptor fd = destination;
                     OutputStream out = new FileOutputStream(fd.getFileDescriptor())) {
                    if (doc instanceof Doc.Pdf) {
                        // The original file as it is: sharp text and colour are kept.
                        copy(((Doc.Pdf) doc).file(), out);
                    } else {
                        draw(out, cancel);
                    }
                    if (cancel.isCanceled()) callback.onWriteCancelled();
                    else callback.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
                } catch (Exception | OutOfMemoryError e) {
                    callback.onWriteFailed("Không tạo được trang in: " + e.getMessage());
                }
            }).start();
        }

        private static void copy(java.io.File file, OutputStream out) throws IOException {
            try (InputStream in = new FileInputStream(file)) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
        }

        private void draw(OutputStream out, CancellationSignal cancel) throws IOException {
            PdfDocument pdf = new PdfDocument();
            try {
                for (int i = 0; i < count && !cancel.isCanceled(); i++) {
                    PdfDocument.Page page = pdf.startPage(
                            new PdfDocument.PageInfo.Builder(width, height, i + 1).create());
                    Canvas c = page.getCanvas();
                    if (doc instanceof Doc.Images) picture(c, ((Doc.Images) doc).files().get(i));
                    else if (doc instanceof Doc.Text) textPage(c, ranges.get(i));
                    else tablePage(c, ((Doc.Table) doc).rows(), ranges.get(i));
                    pdf.finishPage(page);
                }
                if (!cancel.isCanceled()) pdf.writeTo(out);
            } finally {
                pdf.close();
            }
        }

        /** One colour picture per sheet, as large as fits, turned to match the sheet. */
        private void picture(Canvas c, java.io.File file) throws IOException {
            Bitmap b = Doc.decode(ImageDecoder.createSource(file), 2400);
            int turn = rotate;
            if (b.getWidth() != b.getHeight() && (b.getWidth() > b.getHeight()) != (width > height)) turn += 90;
            Matrix m = new Matrix();
            m.postTranslate(-b.getWidth() / 2f, -b.getHeight() / 2f);
            m.postRotate(turn % 360);
            RectF r = new RectF(0, 0, b.getWidth(), b.getHeight());
            m.mapRect(r);
            float[] mm = doc.sizeMm();
            float margin = mm == null ? MARGIN : exact ? 0 : 14; // a page of known size may use almost the whole sheet
            float scale = Math.min((width - 2 * margin) / r.width(), (height - 2 * margin) / r.height());
            if (mm != null) scale = Math.min(scale, mm[0] * 72 / 25.4f / b.getWidth()); // never above real size
            m.postScale(scale, scale);
            m.postTranslate(width / 2f, height / 2f);
            c.drawBitmap(b, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        }

        private void textPage(Canvas c, int[] range) {
            int top = text.getLineTop(range[0]);
            c.clipRect(0, MARGIN, width, MARGIN + text.getLineBottom(range[1] - 1) - top);
            c.translate(MARGIN, MARGIN - top);
            text.draw(c);
        }

        private void tablePage(Canvas c, List<List<String>> rows, int[] range) {
            float y = MARGIN;
            List<Integer> shown = new ArrayList<>();
            if (header && rows.size() > 1) shown.add(0);
            for (int i = range[0]; i < range[1]; i++) shown.add(i);
            Paint line = new Paint();
            line.setStrokeWidth(0.5f);
            line.setStyle(Paint.Style.STROKE);
            for (int i : shown) {
                float x = MARGIN, h = Math.min(heights[i], height - MARGIN - y);
                for (int k = 0; k < columns.length; k++) {
                    String cell = k < rows.get(i).size() ? rows.get(i).get(k) : "";
                    c.save();
                    c.clipRect(x, y, x + columns[k], y + h);
                    c.translate(x + 3, y + 2);
                    layout(cell, paint(9, header && i == 0), columns[k] - 6).draw(c);
                    c.restore();
                    c.drawRect(x, y, x + columns[k], y + h, line);
                    x += columns[k];
                }
                y += h;
            }
        }

        private float rowHeight(List<String> row, boolean bold) {
            int tallest = 12;
            for (int k = 0; k < row.size(); k++) {
                tallest = Math.max(tallest, layout(row.get(k), paint(9, bold), columns[k] - 6).getHeight());
            }
            return tallest + 4;
        }

        private static TextPaint paint(float size, boolean bold) {
            TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            p.setTextSize(size);
            if (bold) p.setTypeface(Typeface.DEFAULT_BOLD);
            return p;
        }

        private static StaticLayout layout(String s, TextPaint p, float width) {
            return StaticLayout.Builder.obtain(s, 0, s.length(), p, Math.max(1, (int) width)).build();
        }
    }
}
