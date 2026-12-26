package vn.k39.inzy909;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Random;

/**
 * Run: java -cp out/test vn.k39.inzy909.EscPrTest [folder]
 * With a folder it also writes job.prn (two sheets) and lines.bin (random lines and how they were packed),
 * which test/escpr_check.py reads back.
 */
public class EscPrTest {
    static int colour(int x, int y) {
        if (y < 100) return 0xFFFFFFFF;                                     // blank lines are skipped
        if (y < 200) return x < 964 ? 0xFFFF0000 : x < 1928 ? 0xFF00FF00 : 0xFF0000FF;
        if (y < 300) return 0xFF000000 | (x * 7919 + y * 104729) & 0xFFFFFF; // does not pack
        if (y >= 4100) return 0xFF000000;
        return (x / 100 + y / 100) % 2 == 0 ? 0xFF202020 : 0xFFFFFFFF;
    }

    public static void main(String[] args) throws Exception {
        ByteArrayOutputStream job = new ByteArrayOutputStream();
        EscPr p = new EscPr(job);
        p.start(new GregorianCalendar(2026, Calendar.DECEMBER, 23, 23, 59, 1));
        for (int left = 2; left > 0; left--) {
            p.page(left, (y, row) -> {
                for (int x = 0; x < row.length; x++) row[x] = colour(x, y);
            });
        }
        p.end();
        if (args.length == 0) {
            System.out.println("OK");
            return;
        }
        try (FileOutputStream f = new FileOutputStream(args[0] + "/job.prn")) {
            job.writeTo(f);
        }
        Random random = new Random(39);
        try (FileOutputStream f = new FileOutputStream(args[0] + "/lines.bin")) {
            for (int t = 0; t < 20000; t++) {
                int n = 1 + random.nextInt(t % 100 == 0 ? 2892 : 300);
                byte[] src = new byte[n * 3];
                int kinds = 1 + random.nextInt(4), run = 1 + random.nextInt(200);
                for (int i = 0, c = 0; i < n; i++) {
                    if (random.nextInt(run) == 0) c = random.nextInt(kinds);
                    if (t % 7 == 0) c = i;
                    src[i * 3] = (byte) c;
                    src[i * 3 + 1] = (byte) (c >> 8);
                }
                byte[] dst = new byte[n * 3 + 256];
                int len = EscPr.compress(src, n, dst);
                f.write(new byte[]{(byte) (n >> 8), (byte) n, (byte) (len >> 24), (byte) (len >> 16),
                        (byte) (len >> 8), (byte) len});
                f.write(src);
                if (len > 0) f.write(dst, 0, len);
            }
        }
        System.out.println("OK");
    }
}
