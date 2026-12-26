/*
 * ESC/P-R print data for the Epson L805, A4 plain paper.
 *
 * Command layout and run-length coding follow Seiko Epson's "Epson Inkjet Printer Driver (ESC/P-R)" 1.8.9
 * (lib/epson-escpr-api.c, epson-escpr-media.h), Copyright (c) 2009 Seiko Epson Corporation. The package is
 * distributed under the GNU General Public License, "either version 2 of the License, or (at your option)
 * any later version" (src/wrapper.c, configure.ac). Rewritten in Java for K39 Print, 2026, and distributed
 * with K39 Print under the GNU General Public License version 3 or later (see LICENSE).
 * Source read: https://github.com/vmartins/epson-inkjet-printer-escpr (a copy of Epson's release).
 */
package vn.k39.inzy909;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;

/** One job: start(), then page() for every sheet, then end(). Plain Java, so it can be tested on a computer. */
final class EscPr {
    /** 360 dots per inch: A4 paper and the area inside its 3 mm margins. */
    static final int PAPER_W = 2976, PAPER_H = 4209, MARGIN = 42, WIDTH = 2892, HEIGHT = 4125;

    private static final int ESC = 0x1B;

    interface Rows {
        /** Fills row with the WIDTH pixels (ARGB) of line y. */
        void get(int y, int[] row);
    }

    private final OutputStream out;
    private final byte[] pixels = new byte[WIDTH * 3];
    private final byte[] packed = new byte[WIDTH * 3 + 256];
    private final int[] row = new int[WIDTH];

    EscPr(OutputStream out) {
        this.out = out;
    }

    void start(Calendar now) throws IOException {
        // leave packet mode, reset
        bytes(0, 0, 0, ESC, 1);
        text("@EJL 1284.4\n@EJL     \n");
        bytes(ESC, '@');
        remoteMode();
        int year = now.get(Calendar.YEAR);
        remote("TI", 0, year >> 8, year, now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH),
                now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), now.get(Calendar.SECOND));
        remote("JS", 0, 0, 0, 0);
        remote("JH", 0, 0, 0, 0, 0, 0, 'E', 'S', 'C', 'P', 'R', 'L', 'i', 'b');
        remote("HD", 0, 3, 4);                  // platform: Linux
        remote("PP", 0, 1, 0xFF);               // paper source: automatic
        remote("US", 0, 5, 0);                  // quiet mode off
        remote("US", 0, 8, 0);
        exitRemoteMode();
        bytes(ESC, '(', 'R', 6, 0, 0, 'E', 'S', 'C', 'P', 'R');

        // quality: plain paper, normal, colour, brightness, contrast, saturation, 24 bit, no palette
        command('q', "setq", 0, 1, 0, 0, 0, 0, 0, 0, 0);
        command('q', "seti", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);   // one-sided
        // job: paper size, margins, printable size, 360 dpi, both directions
        command('j', "setj",
                PAPER_W >>> 24, PAPER_W >>> 16, PAPER_W >>> 8, PAPER_W,
                PAPER_H >>> 24, PAPER_H >>> 16, PAPER_H >>> 8, PAPER_H,
                MARGIN >>> 8, MARGIN, MARGIN >>> 8, MARGIN,
                WIDTH >>> 24, WIDTH >>> 16, WIDTH >>> 8, WIDTH,
                HEIGHT >>> 24, HEIGHT >>> 16, HEIGHT >>> 8, HEIGHT,
                0, 0);
    }

    /** left: how many sheets are still to come, this one included. */
    void page(int left, Rows source) throws IOException {
        command('p', "sttp");
        command('p', "setn", Math.min(left, 255));
        for (int y = 0; y < HEIGHT; y++) {
            source.get(y, row);
            boolean white = true;
            for (int x = 0, i = 0; x < WIDTH; x++) {
                int p = row[x];
                if ((p & 0xFFFFFF) != 0xFFFFFF) white = false;
                pixels[i++] = (byte) (p >> 16);
                pixels[i++] = (byte) (p >> 8);
                pixels[i++] = (byte) p;
            }
            if (white) continue;                // the printer moves over blank lines by itself
            int n = compress(pixels, WIDTH, packed);
            boolean rle = n >= 0;
            if (!rle) n = WIDTH * 3;
            // send data: x, y, compression, length, pixels
            header('d', 7 + n, "dsnd");
            bytes(0, 0, y >> 8, y, rle ? 1 : 0, n >> 8, n);
            out.write(rle ? packed : pixels, 0, n);
        }
        command('p', "endp", 0);
    }

    void end() throws IOException {
        command('j', "endj");
        bytes(ESC, '@');
        remoteMode();
        remote("JE", 0);
        exitRemoteMode();
        out.flush();
    }

    /**
     * Run-length coding of 3-byte pixels. A code from 0 to 127 is followed by code+1 pixels as they are; a code
     * from 128 to 255 by one pixel that is repeated 257-code times. Returns the packed length, or -1 when packing
     * would make the line longer.
     */
    static int compress(byte[] src, int pixels, byte[] dst) {
        int done = 0, length = 0;
        while (done < pixels) {
            int n;
            if (done + 1 < pixels && same(src, done, done + 1)) {
                n = 2;
                while (done + n < pixels && n < 0x81 && same(src, done + n - 1, done + n)) n++;
                if (length + 4 > pixels * 3) return -1;
                dst[length++] = (byte) (0xFF - n + 2);
                System.arraycopy(src, done * 3, dst, length, 3);
                length += 3;
            } else {
                n = 1;
                while (done + n + 1 < pixels && n < 0x80 && !same(src, done + n, done + n + 1)) n++;
                if (length + 1 + n * 3 > pixels * 3) return -1;
                dst[length++] = (byte) (n - 1);
                System.arraycopy(src, done * 3, dst, length, n * 3);
                length += n * 3;
            }
            done += n;
        }
        return length;
    }

    private static boolean same(byte[] s, int a, int b) {
        a *= 3;
        b *= 3;
        return s[a] == s[b] && s[a + 1] == s[b + 1] && s[a + 2] == s[b + 2];
    }

    private void bytes(int... values) throws IOException {
        for (int v : values) out.write(v & 0xFF);
    }

    private void text(String s) throws IOException {
        out.write(s.getBytes(StandardCharsets.US_ASCII));
    }

    private void remoteMode() throws IOException {
        bytes(ESC, '(', 'R', 8, 0, 0);
        text("REMOTE1");
    }

    private void remote(String name, int... values) throws IOException {
        text(name);
        bytes(values.length, values.length >> 8);
        bytes(values);
    }

    private void exitRemoteMode() throws IOException {
        bytes(ESC, 0, 0, 0);
    }

    private void header(char group, int length, String name) throws IOException {
        bytes(ESC, group, length, length >> 8, length >> 16, length >> 24);
        text(name);
    }

    private void command(char group, String name, int... values) throws IOException {
        header(group, values.length, name);
        bytes(values);
    }
}
