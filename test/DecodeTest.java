package vn.k39.inzy909;

import java.util.Arrays;

/** Desktop check: draws our own bar codes and QR codes into a frame and reads them back with the scanner. */
public class DecodeTest {
    public static void main(String[] args) {
        int bad = 0;
        for (String s : new String[]{"K39-0001", "SN 12345678901", "8934567890123"}) {
            boolean[] bars = Codes.code128(s);
            int unit = 4, w = (bars.length + 20) * unit, h = 200;
            byte[] frame = white(w, h);
            for (int i = 0; i < bars.length; i++) {
                if (bars[i]) fill(frame, w, (i + 10) * unit, 20, unit, h - 40);
            }
            bad += check("128 ngang", s, frame, w, h);
            byte[] turned = new byte[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) turned[x * h + h - 1 - y] = frame[y * w + x];
            }
            bad += check("128 doc", s, turned, h, w);
        }
        for (String s : new String[]{"https://congnghetinhock39.vn", "Máy in Canon 2900 - bảo hành 12 tháng"}) {
            boolean[][] m = Codes.qr(s);
            int unit = 8, w = (m.length + 8) * unit;
            byte[] frame = white(w, w);
            for (int y = 0; y < m.length; y++) {
                for (int x = 0; x < m.length; x++) {
                    if (m[y][x]) fill(frame, w, (x + 4) * unit, (y + 4) * unit, unit, unit);
                }
            }
            bad += check("QR", s, frame, w, w);
        }
        System.out.println(bad == 0 ? "PASS" : "FAIL " + bad);
        if (bad != 0) System.exit(1);
    }

    private static byte[] white(int w, int h) {
        byte[] b = new byte[w * h];
        Arrays.fill(b, (byte) 255);
        return b;
    }

    private static void fill(byte[] frame, int stride, int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++) Arrays.fill(frame, j * stride + x, j * stride + x + w, (byte) 0);
    }

    private static int check(String kind, String want, byte[] frame, int w, int h) {
        Decoder d = new Decoder();
        String got = d.read(frame, w, h);
        if (got == null) got = d.read(frame, w, h); // bar codes need two agreeing frames
        if (want.equals(got)) return 0;
        System.out.println(kind + ": muon \"" + want + "\", doc duoc \"" + got + "\"");
        return 1;
    }
}
