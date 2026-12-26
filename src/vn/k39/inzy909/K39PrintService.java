package vn.k39.inzy909;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.print.PrintAttributes;
import android.print.PrintJobInfo;
import android.print.PrinterCapabilitiesInfo;
import android.print.PrinterId;
import android.print.PrinterInfo;
import android.printservice.PrintJob;
import android.printservice.PrintService;
import android.printservice.PrinterDiscoverySession;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Makes the label printer appear in the Android print dialog of every app. */
public class K39PrintService extends PrintService {
    private final java.util.concurrent.atomic.AtomicBoolean cancel = new java.util.concurrent.atomic.AtomicBoolean();
    private final Handler main = new Handler(Looper.getMainLooper());

    private static int mils(int mm) {
        return Math.round(mm / 25.4f * 1000);
    }

    @Override
    protected PrinterDiscoverySession onCreatePrinterDiscoverySession() {
        return new PrinterDiscoverySession() {
            private void publish() {
                PrinterId id = generatePrinterId("zy909");
                PrinterCapabilitiesInfo.Builder caps = new PrinterCapabilitiesInfo.Builder(id);
                // Only the loaded stock: a wrong size jams the printer.
                int w = Printer.widthMm(K39PrintService.this), h = Printer.heightMm(K39PrintService.this);
                caps.addMediaSize(new PrintAttributes.MediaSize("k39_" + w + "x" + h,
                        "Tem " + w + "x" + h + " mm", mils(w), mils(h)), true);
                caps.addResolution(new PrintAttributes.Resolution("203", "203 dpi", 203, 203), true);
                caps.setColorModes(PrintAttributes.COLOR_MODE_MONOCHROME, PrintAttributes.COLOR_MODE_MONOCHROME);
                caps.setMinMargins(PrintAttributes.Margins.NO_MARGINS);
                addPrinters(Collections.singletonList(
                        new PrinterInfo.Builder(id, "ZY909 (K39)", PrinterInfo.STATUS_IDLE)
                                .setCapabilities(caps.build()).build()));
            }

            @Override public void onStartPrinterDiscovery(List<PrinterId> priority) { publish(); }
            @Override public void onStartPrinterStateTracking(PrinterId printerId) { publish(); }
            @Override public void onStopPrinterDiscovery() { }
            @Override public void onValidatePrinters(List<PrinterId> printerIds) { publish(); }
            @Override public void onStopPrinterStateTracking(PrinterId printerId) { }
            @Override public void onDestroy() { }
        };
    }

    @Override
    protected void onRequestCancelPrintJob(PrintJob job) {
        cancel.set(true);
        job.cancel();
    }

    @Override
    protected void onPrintJobQueued(PrintJob job) {
        PrintJobInfo info = job.getInfo();
        final int copies = info.getCopies();
        final ParcelFileDescriptor data = job.getDocument().getData();
        cancel.set(false);
        job.start();
        new Thread(() -> {
            try {
                File pdf = new File(getCacheDir(), "job.pdf");
                try (InputStream in = new FileInputStream(data.getFileDescriptor());
                     OutputStream out = new FileOutputStream(pdf)) {
                    byte[] buf = new byte[65536];
                    for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                } finally {
                    data.close();
                }
                List<byte[]> jobs = render(pdf, copies);
                Printer.send(this, jobs, new Printer.Waiting() {
                    @Override public void waiting(int seconds) { }

                    @Override public boolean cancelled() {
                        return cancel.get();
                    }
                });
                main.post(job::complete);
            } catch (Exception e) {
                main.post(() -> job.fail("Không in được: " + e.getMessage()));
            }
        }).start();
    }

    private List<byte[]> render(File pdf, int copies) throws java.io.IOException {
        List<byte[]> jobs = new ArrayList<>();
        Doc doc = new Doc.Pdf(pdf); // close() also deletes the file
        try {
            Doc.Options o = new Doc.Options();
            int w = Printer.widthMm(this) * Printer.DOTS_PER_MM, h = Printer.heightMm(this) * Printer.DOTS_PER_MM;
            o.width = w;
            o.height = h;
            for (int i = 0; i < doc.count(o); i++) {
                Bitmap b = doc.render(i, w, h, o);
                Printer.mono(b, 160, false);
                jobs.add(Printer.label(this, b, copies));
                b.recycle();
            }
        } finally {
            doc.close();
        }
        return jobs;
    }
}
