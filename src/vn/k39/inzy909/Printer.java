package vn.k39.inzy909;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Talks TSPL to the printer over classic Bluetooth (SPP). */
final class Printer {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    static final int DOTS_PER_MM = 8;
    /** No label printer chosen yet. */
    private static final String NONE = "00:00:00:00:00:00";

    static String address(Context c) {
        return c.getSharedPreferences("k39", 0).getString("mac", NONE);
    }

    static void setAddress(Context c, String mac) {
        c.getSharedPreferences("k39", 0).edit().putString("mac", mac).apply();
    }

    static List<BluetoothDevice> bonded(Context c) {
        BluetoothAdapter a = c.getSystemService(BluetoothManager.class).getAdapter();
        return a == null ? new ArrayList<>() : new ArrayList<>(a.getBondedDevices());
    }

    static int widthMm(Context c) {
        return c.getSharedPreferences("k39", 0).getInt("w", 100);
    }

    static int heightMm(Context c) {
        return c.getSharedPreferences("k39", 0).getInt("h", 150);
    }

    static float gapMm(Context c) {
        return c.getSharedPreferences("k39", 0).getFloat("gap", 3.5f);
    }

    static void setLabel(Context c, int w, int h, float gap) {
        c.getSharedPreferences("k39", 0).edit().putInt("w", w).putInt("h", h).putFloat("gap", gap).apply();
    }

    /**
     * Turns a label-sized picture into pure black and white, in place.
     * threshold: pixels darker than this print black. dither: keeps the shades of a photo as dot patterns.
     */
    static void mono(Bitmap b, int threshold, boolean dither) {
        int w = b.getWidth(), h = b.getHeight();
        int[] row = new int[w];
        float[] err = new float[w + 2], next = new float[w + 2];
        for (int y = 0; y < h; y++) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                int p = row[x];
                float lum = (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000f;
                boolean black;
                if (dither) { // Floyd-Steinberg
                    float v = lum + err[x + 1] - (threshold - 160);
                    black = v < 128;
                    float e = v - (black ? 0 : 255);
                    err[x + 2] += e * 7 / 16;
                    next[x] += e * 3 / 16;
                    next[x + 1] += e * 5 / 16;
                    next[x + 2] += e / 16;
                } else {
                    black = lum < threshold;
                }
                row[x] = black ? Color.BLACK : Color.WHITE;
            }
            b.setPixels(row, 0, w, 0, y, w, 1);
            float[] t = err;
            err = next;
            next = t;
            java.util.Arrays.fill(next, 0);
        }
    }

    /** One TSPL job from a picture already made black and white by mono(), exactly label-sized. */
    static byte[] label(Context c, Bitmap page, int copies) throws IOException {
        int w = page.getWidth(), h = page.getHeight();
        int rowBytes = w / 8;
        byte[] bits = new byte[rowBytes * h];
        java.util.Arrays.fill(bits, (byte) 0xFF); // TSPL BITMAP: 1 = white, 0 = black
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            page.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < rowBytes * 8; x++) {
                if (row[x] == Color.BLACK) bits[y * rowBytes + x / 8] &= (byte) ~(0x80 >> (x % 8));
            }
        }
        ByteArrayOutputStream job = new ByteArrayOutputStream();
        job.write(("\r\nSIZE " + widthMm(c) + " mm," + heightMm(c) + " mm\r\nGAP " + gapMm(c)
                + " mm,0 mm\r\nDENSITY 8\r\nDIRECTION 1\r\nCLS\r\nBITMAP 0,0," + rowBytes + "," + h + ",0,")
                .getBytes("US-ASCII"));
        job.write(bits);
        job.write(("\r\nPRINT 1," + Math.max(1, copies) + "\r\n").getBytes("US-ASCII"));
        return job.toByteArray();
    }

    /**
     * Sends the jobs and waits until the printer says it has finished. Returning normally means it did;
     * anything else is thrown with a message the user can read.
     */
    static synchronized void send(Context c, List<byte[]> jobs, Waiting waiting)
            throws IOException, InterruptedException {
        BluetoothAdapter a = c.getSystemService(BluetoothManager.class).getAdapter();
        if (a == null || !a.isEnabled()) throw new IOException("Bluetooth đang tắt, hãy bật rồi in lại.");
        if (NONE.equals(address(c))) throw new IOException("Chưa chọn máy in tem.");
        BluetoothDevice d = a.getRemoteDevice(address(c));
        try (BluetoothSocket s = connect(d, waiting)) {
            OutputStream os = s.getOutputStream();
            InputStream is = s.getInputStream();
            check(status(os, is));
            int total = 0;
            for (byte[] job : jobs) {
                for (int i = 0; i < job.length; i += 512) {
                    os.write(job, i, Math.min(512, job.length - i));
                }
                os.flush();
                total += job.length;
            }
            // Closing at once can cut the job short, so keep asking until the printer is idle again.
            Thread.sleep(1500 + total / 100);
            long end = System.currentTimeMillis() + 30000 + jobs.size() * 5000L;
            int idle = 0, last = -1;
            while (idle < 2) {
                if (System.currentTimeMillis() > end) {
                    throw new IOException(last < 0 ? "Đã gửi nhưng máy in không trả lời. Kiểm xem tem có ra không."
                            : "Máy in vẫn chưa in xong. Kiểm giấy và nắp máy.");
                }
                Thread.sleep(700);
                last = status(os, is);
                android.util.Log.i("K39Print", "status " + last);
                check(last);
                idle = last == 0 ? idle + 1 : 0;
            }
        }
    }

    /** How a caller watches, and can give up, the wait for a printer that another phone is using. */
    interface Waiting {
        void waiting(int seconds);

        boolean cancelled();
    }

    private static final int WAIT_SECONDS = 90;

    /**
     * The printer takes one phone at a time, so a failed connection is retried for a while. Nothing has been
     * sent yet, so retrying never prints a label twice.
     */
    private static BluetoothSocket connect(BluetoothDevice d, Waiting waiting)
            throws IOException, InterruptedException {
        if (d.getBondState() != BluetoothDevice.BOND_BONDED) {
            throw new IOException("Điện thoại chưa ghép đôi với máy in. Vào Cài đặt Bluetooth, "
                    + "ghép Printer001 (mã 0000).");
        }
        long start = System.currentTimeMillis();
        while (true) {
            BluetoothSocket s = d.createRfcommSocketToServiceRecord(SPP);
            try {
                s.connect();
                return s;
            } catch (IOException e) {
                s.close();
            }
            int seconds = (int) ((System.currentTimeMillis() - start) / 1000);
            if (waiting.cancelled()) throw new IOException("Đã hủy, chưa in tem nào.");
            if (seconds >= WAIT_SECONDS) {
                throw new IOException("Không kết nối được máy in. Kiểm máy đã bật, ở gần, "
                        + "và không có điện thoại khác đang in.");
            }
            waiting.waiting(seconds);
            // Uneven pauses, so two waiting phones do not keep knocking at the same moment.
            Thread.sleep(2000 + (long) (Math.random() * 2000));
            if (waiting.cancelled()) throw new IOException("Đã hủy, chưa in tem nào.");
        }
    }

    /** TSPL status byte: 0 ready, 0x20 printing, other bits are faults. -1 means no answer (not a fault). */
    private static void check(int status) throws IOException {
        if (status <= 0 || (status & ~0x20) == 0) return;
        String why = (status & 0x01) != 0 ? "nắp đang mở" : (status & 0x02) != 0 ? "kẹt giấy"
                : (status & 0x04) != 0 ? "hết giấy" : (status & 0x10) != 0 ? "máy đang tạm dừng"
                : "mã 0x" + Integer.toHexString(status);
        throw new IOException("Máy in báo lỗi: " + why + ".");
    }

    private static int status(OutputStream os, InputStream is) throws IOException, InterruptedException {
        while (is.available() > 0) is.read();
        os.write(new byte[]{0x1B, 0x21, 0x3F});
        os.flush();
        for (int i = 0; i < 20; i++) {
            if (is.available() > 0) return is.read();
            Thread.sleep(100);
        }
        return -1;
    }

    /** ESC ! R: restarts the printer's command parser (clears a half-received job). */
    static synchronized void reset(Context c) throws IOException, InterruptedException {
        BluetoothDevice d = c.getSystemService(BluetoothManager.class).getAdapter().getRemoteDevice(address(c));
        try (BluetoothSocket s = d.createRfcommSocketToServiceRecord(SPP)) {
            s.connect();
            s.getOutputStream().write(new byte[]{0x1B, 0x21, 0x52});
            s.getOutputStream().flush();
            Thread.sleep(2000);
        }
    }
}
