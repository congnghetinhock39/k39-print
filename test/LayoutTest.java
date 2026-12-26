package vn.k39.inzy909;

/** Run: javac -encoding utf-8 -d out/test src/vn/k39/inzy909/Layout.java test/LayoutTest.java */
public class LayoutTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        int dpi = 300, w = 2480, h = 3508; // A4
        float a5w = 595, a5h = 420; // A5 lying down, in points

        Layout l = new Layout();
        check(l.plain() && l.sheets(3) == 3, "plain");
        float[] f = l.fit(a5w, a5h, w, h, dpi);
        check(f[0] == 90 && Math.abs(f[1] - dpi / 72f) < 1e-3, "A5 centred on A4: turned, real size");

        l.position = Layout.TOP;
        int[] p = l.places(0, 1, w, h)[0];
        check(p[2] == 0 && p[4] == 1754, "upper half");
        f = l.fit(a5w, a5h, p[3] - p[1], p[4] - p[2], dpi);
        check(f[0] == 0 && f[1] <= dpi / 72f && f[1] > 4.0f, "A5 on half an A4: not turned, about real size");
        l.position = Layout.BOTTOM;
        check(l.places(0, 1, w, h)[0][2] == 1754, "lower half");

        l = new Layout();
        l.perSheet = 2;
        check(l.sheets(3) == 2 && l.sheets(4) == 2, "two pages a sheet");
        check(l.places(0, 3, w, h).length == 2 && l.places(1, 3, w, h).length == 1, "odd page alone");
        check(l.places(1, 4, w, h)[1][0] == 3, "page order");
        f = l.fit(595, 842, w, 1754, dpi);
        check(f[0] == 90 && f[1] < 3.0f, "A4 page shrunk into half a sheet");
        l.same = true;
        check(l.sheets(3) == 3 && l.places(2, 3, w, h)[0][0] == 2 && l.places(2, 3, w, h)[1][0] == 2, "two copies");
        l.rotate = 90;
        check(l.fit(a5w, a5h, w, 1754, dpi)[0] == 90 && !l.copy().plain(), "user turn");
        l = new Layout();
        l.perSheet = 4;
        check(l.sheets(1) == 1 && l.sheets(5) == 2, "four a sheet");
        int[][] four = l.places(0, 5, w, h);
        check(four.length == 4 && four[1][0] == 1 && four[1][1] == 1240 && four[1][2] == 0
                && four[2][1] == 0 && four[2][2] == 1754, "quarters in reading order");
        check(l.places(1, 5, w, h).length == 1 && l.places(1, 5, w, h)[0][0] == 4, "fifth page alone");
        l.same = true;
        check(l.sheets(1) == 1 && l.places(0, 1, w, h).length == 4 && l.places(0, 1, w, h)[3][0] == 0, "four copies");
        l.insetMm = 5;
        f = l.fit(272, 420, 1240, 1754, dpi); // a 96 x 148 mm waybill in a quarter of A4
        check(f[0] == 0 && f[1] > 0.9f * dpi / 72f, "A6 waybill in a quarter: upright, nearly real size");
        System.out.println("layout OK");
    }
}
