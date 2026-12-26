package vn.k39.inzy909;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** PWG Raster (PWG 5102.4), the picture format network printers accept. No Android here. */
final class PwgRaster {
    /** One row of a page as ARGB pixels. */
    interface Rows {
        void read(int y, int[] argb);
    }

    private final OutputStream out;
    private final boolean colour;
    private final int dpi;

    private String media = "iso_a4_210x297mm";

    PwgRaster(OutputStream out, boolean colour, int dpi, String media) throws IOException {
        this(out, colour, dpi);
        this.media = media;
    }

    PwgRaster(OutputStream out, boolean colour, int dpi) throws IOException {
        this.out = out;
        this.colour = colour;
        this.dpi = dpi;
        new DataOutputStream(out).writeBytes("RaS2");
    }

    /**
     * turned: the back of a sheet for printers that want it upside down. duplex and tumble describe the
     * job's sides, total is the number of pages.
     */
    void page(int width, int height, Rows rows, boolean turned, boolean duplex, boolean tumble, int total)
            throws IOException {
        int bytes = colour ? 3 : 1;
        out.write(header(width, height, turned, duplex, tumble, total));
        int[] argb = new int[width];
        byte[] line = new byte[width * bytes], next = new byte[width * bytes];
        byte[] packed = new byte[width * (bytes + 1) + 2];
        read(rows, turned ? height - 1 : 0, turned, argb, line);
        int repeat = 0;
        for (int y = 1; y <= height; y++) {
            boolean same = false;
            if (y < height) {
                read(rows, turned ? height - 1 - y : y, turned, argb, next);
                same = repeat < 255 && Arrays.equals(line, next);
            }
            if (same) {
                repeat++;
                continue;
            }
            out.write(repeat);
            out.write(packed, 0, pack(line, bytes, packed));
            repeat = 0;
            byte[] t = line;
            line = next;
            next = t;
        }
    }

    private void read(Rows rows, int y, boolean turned, int[] argb, byte[] line) {
        rows.read(y, argb);
        int w = argb.length;
        for (int x = 0; x < w; x++) {
            int p = argb[turned ? w - 1 - x : x];
            int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
            if (colour) {
                line[x * 3] = (byte) r;
                line[x * 3 + 1] = (byte) g;
                line[x * 3 + 2] = (byte) b;
            } else {
                line[x] = (byte) ((r * 299 + g * 587 + b * 114) / 1000);
            }
        }
    }

    /** Run-length packing of one line, counted in whole pixels. Returns the bytes used in out. */
    static int pack(byte[] line, int bytes, byte[] out) {
        int pixels = line.length / bytes, i = 0, n = 0;
        while (i < pixels) {
            int run = 1;
            while (i + run < pixels && run < 128 && same(line, bytes, i, i + run)) run++;
            if (run > 1 || i + 1 == pixels) {
                out[n++] = (byte) (run - 1);
                System.arraycopy(line, i * bytes, out, n, bytes);
                n += bytes;
                i += run;
                continue;
            }
            int count = 1; // pixels that differ from their neighbour
            while (i + count < pixels && count < 128
                    && !(i + count + 1 < pixels && same(line, bytes, i + count, i + count + 1))) count++;
            if (count == 1) {
                out[n++] = 0;
            } else {
                out[n++] = (byte) (257 - count);
            }
            System.arraycopy(line, i * bytes, out, n, count * bytes);
            n += count * bytes;
            i += count;
        }
        return n;
    }

    private static boolean same(byte[] line, int bytes, int a, int b) {
        for (int k = 0; k < bytes; k++) {
            if (line[a * bytes + k] != line[b * bytes + k]) return false;
        }
        return true;
    }

    private byte[] header(int width, int height, boolean turned, boolean duplex, boolean tumble, int total) {
        ByteBuffer h = ByteBuffer.allocate(1796);
        h.put("PwgRaster".getBytes());
        h.putInt(272, duplex ? 1 : 0);
        h.putInt(276, dpi).putInt(280, dpi);
        h.putInt(340, 1); // copies are asked for in the job
        h.putInt(352, Math.round(width * 72f / dpi)).putInt(356, Math.round(height * 72f / dpi));
        h.putInt(368, tumble ? 1 : 0);
        h.putInt(372, width).putInt(376, height);
        h.putInt(384, 8).putInt(388, colour ? 24 : 8);
        h.putInt(392, width * (colour ? 3 : 1));
        h.putInt(400, colour ? 19 : 18); // sRGB or sGray
        h.putInt(420, colour ? 3 : 1);
        h.putInt(452, total);
        h.putInt(456, turned ? -1 : 1).putInt(460, turned ? -1 : 1);
        h.putInt(480, 0xFFFFFF);
        h.position(1732);
        h.put(media.getBytes());
        return h.array();
    }
}
