package vn.k39.inzy909;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Calendar;
import java.util.List;
import java.util.Map;

/** Sends a document straight to a network printer, without Android's print service. */
final class NetPrinter {
    private static final int DPI = 300;

    private NetPrinter() {
    }

    interface Progress {
        void say(String message);
    }

    /** pdf: the pages to print. Returns what to tell the user. */
    static String print(Context c, Ipp printer, File pdf, Paper paper, int copies, boolean twoSides,
            Layout layout, Progress progress) throws IOException, InterruptedException {
        int width = paper.dots(paper.wMm, DPI), height = paper.dots(paper.hMm, DPI);
        progress.say("Đang hỏi máy in...");
        Map<String, List<Object>> about;
        try {
            about = printer.printer();
        } catch (IOException e) {
            if (printer.port != 631) throw unreachable(e);
            // A typed address: some printers answer on the web port only. Nothing has been sent yet.
            printer = new Ipp(printer.host, 80, printer.path);
            try {
                about = printer.printer();
            } catch (IOException again) {
                throw unreachable(again);
            }
        }
        if (!Ipp.has(about, "document-format-supported", "image/pwg-raster")) {
            throw new IOException("máy này chưa nhận in thẳng, hãy chọn «Hộp thoại In của Android».");
        }
        if (paper != Paper.A4 && !Ipp.has(about, "media-supported", paper.media)) {
            throw new IOException("máy này không in được khổ " + paper + ". Chọn khổ A4.");
        }
        boolean colour = about.containsKey("color-supported")
                && Boolean.TRUE.equals(about.get("color-supported").get(0));
        // How the printer wants the back of a sheet. AirPrint-style printers say it as DM3 = rotated.
        boolean rotatedBack = Ipp.has(about, "pwg-raster-document-sheet-back", "rotated")
                || Ipp.has(about, "urf-supported", "DM3");

        String message;
        final Ipp target = printer;
        try (PdfRenderer r = new PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY))) {
            int pages = layout.sheets(r.getPageCount()); // sheet sides to print
            boolean duplex = twoSides && pages > 1
                    && Ipp.has(about, "sides-supported", "two-sided-long-edge");
            // A printer that cannot make the copies itself gets the pages sent that many times.
            boolean repeat = copies > Ipp.number(about, "copies-supported", 1);
            int rounds = repeat ? copies : 1;
            boolean blank = repeat && duplex && pages % 2 == 1; // each copy starts on a fresh sheet
            int total = rounds * (pages + (blank ? 1 : 0));
            progress.say("Đang gửi " + pages + " trang...");
            Map<String, List<Object>> answer;
            try {
                answer = target.print("K39 Print", repeat ? 1 : copies,
                        duplex ? "two-sided-long-edge" : "one-sided", paper.media, out -> {
                            PwgRaster raster = new PwgRaster(out, colour, DPI, paper.media);
                            Bitmap sheet = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                            PwgRaster.Rows rows = (y, row) -> sheet.getPixels(row, 0, width, 0, y, width, 1);
                            try {
                                int sent = 0;
                                for (int round = 0; round < rounds; round++) {
                                    for (int i = 0; i < pages + (blank ? 1 : 0); i++, sent++) {
                                        if (i < pages) draw(r, i, sheet, DPI, layout);
                                        else sheet.eraseColor(0xFFFFFFFF);
                                        raster.page(width, height, rows,
                                                duplex && rotatedBack && sent % 2 == 1, duplex, false, total);
                                        progress.say("Đang gửi trang " + (sent + 1) + "/" + total + "...");
                                    }
                                }
                            } finally {
                                sheet.recycle();
                            }
                        });
            } catch (IOException e) {
                // Part of the job may already be at the printer.
                throw new IOException(e.getMessage() + "\nXem máy in có ra giấy không trước khi in lại.");
            }
            message = follow(target, Ipp.number(answer, "job-id", -1), progress);
        }
        if (paper != Paper.A4 && message.contains("hết giấy")) {
            message += "\nBỏ giấy " + paper + " vào máy in, hoặc hủy trên máy rồi in lại chọn khổ A4.";
        }
        return message;
    }

    /** A4 in colour on the Epson L805, sent straight to its raw port (no print service needed). */
    static String epson(String host, File pdf, int copies, Layout layout, Progress progress) throws IOException {
        progress.say("Đang hỏi máy in...");
        String problem = PrinterStatus.problem(host);
        if (!problem.isEmpty()) throw new IOException(problem);
        try (PdfRenderer r = new PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY));
             Socket socket = new Socket()) {
            int sheets = layout.sheets(r.getPageCount()), total = sheets * copies;
            Bitmap sheet = Bitmap.createBitmap(EscPr.WIDTH, EscPr.HEIGHT, Bitmap.Config.ARGB_8888);
            try {
                try {
                    socket.connect(new InetSocketAddress(host, 9100), 8000);
                } catch (IOException e) {
                    throw unreachable(e);
                }
                try {
                    OutputStream out = new BufferedOutputStream(socket.getOutputStream(), 65536);
                    EscPr job = new EscPr(out);
                    job.start(Calendar.getInstance());
                    for (int sent = 0; sent < total; sent++) {
                        progress.say("Đang gửi trang " + (sent + 1) + "/" + total + "...");
                        draw(r, sent % sheets, sheet, 360, layout);
                        job.page(total - sent, (y, row) ->
                                sheet.getPixels(row, 0, EscPr.WIDTH, 0, y, EscPr.WIDTH, 1));
                    }
                    job.end();
                    socket.shutdownOutput();
                } catch (IOException e) {
                    throw new IOException(e.getMessage() + "\nXem máy in có ra giấy không trước khi in lại.");
                }
            } finally {
                sheet.recycle();
            }
        }
        problem = PrinterStatus.problem(host);
        return "Đã gửi tới máy in màu." + (problem.isEmpty() ? "" : "\nLưu ý: " + problem);
    }

    /** Nothing was sent: say what to check, in everyday words. */
    private static IOException unreachable(IOException e) {
        return new IOException("không nối được máy in.\nKiểm: máy in đã bật, điện thoại đang dùng Wi-Fi công ty."
                + " Rồi mở lại bảng chọn máy in, bấm Tìm và chọn lại máy.", e);
    }

    /** Sheet n of the job, drawn at the given resolution. Also used for the preview. */
    static void draw(PdfRenderer r, int n, Bitmap sheet, int dpi, Layout layout) {
        sheet.eraseColor(0xFFFFFFFF);
        for (int[] place : layout.places(n, r.getPageCount(), sheet.getWidth(), sheet.getHeight())) {
            try (PdfRenderer.Page page = r.openPage(place[0])) {
                Rect area = new Rect(place[1], place[2], place[3], place[4]);
                float[] fit = layout.fit(page.getWidth(), page.getHeight(), area.width(), area.height(), dpi);
                Matrix m = new Matrix();
                m.postTranslate(-page.getWidth() / 2f, -page.getHeight() / 2f);
                m.postRotate(fit[0]);
                m.postScale(fit[1], fit[1]);
                m.postTranslate(area.exactCenterX(), area.exactCenterY());
                page.render(sheet, area, m, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
            }
        }
    }

    /** Waits for the printer to finish. The job is already sent, so nothing here may send it again. */
    private static String follow(Ipp printer, int job, Progress progress) throws InterruptedException {
        String sent = "Đã gửi tới máy in.";
        long end = System.currentTimeMillis() + 90000;
        String trouble = "";
        while (job >= 0 && System.currentTimeMillis() < end) {
            Thread.sleep(2000);
            try {
                int state = Ipp.number(printer.job(job), "job-state", 0);
                trouble = trouble(printer.printer());
                if (state == 9) {
                    return "Máy in báo đã in xong." + (trouble.isEmpty() ? "" : "\nLưu ý: " + trouble + ".");
                }
                if (state == 7 || state == 8) {
                    return "Máy in đã hủy lệnh in." + (trouble.isEmpty() ? "" : " " + trouble + ".");
                }
                if (!trouble.isEmpty()) progress.say("Máy in báo: " + trouble + "...");
            } catch (IOException e) {
                return sent + " Chưa hỏi được kết quả, xem giấy ra chưa trước khi in lại.";
            }
        }
        return sent + " Máy chưa báo in xong" + (trouble.isEmpty() ? "" : " (" + trouble + ")")
                + ", xem máy trước khi in lại.";
    }

    private static String trouble(Map<String, List<Object>> about) {
        List<Object> reasons = about.get("printer-state-reasons");
        if (reasons == null) return "";
        for (Object o : reasons) {
            String s = String.valueOf(o);
            if (s.startsWith("toner-empty") || s.startsWith("marker-supply-empty")) return "hết mực";
            if (s.startsWith("toner-low") || s.startsWith("marker-supply-low")) return "sắp hết mực";
            if (s.startsWith("media-empty") || s.startsWith("media-needed")) return "hết giấy";
            if (s.startsWith("media-jam")) return "kẹt giấy";
            if (s.startsWith("door-open") || s.startsWith("cover-open")) return "nắp đang mở";
        }
        return "";
    }
}
