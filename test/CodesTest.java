package vn.k39.inzy909;

import java.io.FileOutputStream;
import java.io.OutputStream;

/** Desktop check: writes QR and Code 128 pictures (PGM) for check_codes.py to read back. */
public class CodesTest {
    public static void main(String[] args) throws Exception {
        String[] qr = {"K39", "https://congnghetinhock39.vn", "Công nghệ Tin học K39 - 0912 73 53 03",
                "x".repeat(150), "y".repeat(400)};
        for (int i = 0; i < qr.length; i++) {
            boolean[][] m = Codes.qr(qr[i]);
            int s = 6, q = 4, n = (m.length + 2 * q) * s;
            try (OutputStream o = new FileOutputStream(args[0] + "/qr" + i + ".pgm")) {
                o.write(("P5 " + n + " " + n + " 255\n").getBytes());
                for (int y = 0; y < n; y++) {
                    for (int x = 0; x < n; x++) {
                        int mx = x / s - q, my = y / s - q;
                        boolean d = mx >= 0 && my >= 0 && mx < m.length && my < m.length && m[my][mx];
                        o.write(d ? 0 : 255);
                    }
                }
            }
        }
        String[] bar = {"K39-RQ123", "0912735303"};
        for (int i = 0; i < bar.length; i++) {
            boolean[] m = Codes.code128(bar[i]);
            int s = 3, w = (m.length + 20) * s, h = 150;
            try (OutputStream o = new FileOutputStream(args[0] + "/bar" + i + ".pgm")) {
                o.write(("P5 " + w + " " + h + " 255\n").getBytes());
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        int mx = x / s - 10;
                        o.write(mx >= 0 && mx < m.length && m[mx] ? 0 : 255);
                    }
                }
            }
        }
    }
}
