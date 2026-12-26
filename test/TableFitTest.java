package vn.k39.inzy909;

import java.util.Arrays;
import java.util.List;

/** Run: javac -d out/test src/vn/k39/inzy909/TableFit.java test/TableFitTest.java && java -cp out/test vn.k39.inzy909.TableFitTest */
public class TableFitTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    static String show(List<int[]> pages) {
        StringBuilder s = new StringBuilder();
        for (int[] p : pages) s.append(p[0]).append('-').append(p[1]).append(' ');
        return s.toString().trim();
    }

    public static void main(String[] args) {
        List<List<String>> rows = Arrays.asList(Arrays.asList("STT", "Ten hang"),
                Arrays.asList("1", "Camera", "extra"));
        float[] w = TableFit.widths(rows, 500);
        check(w.length == 3, "uneven rows use the widest");
        check(Math.abs(w[0] + w[1] + w[2] - 500) < 0.01f, "widths fill the sheet");
        check(w[1] > w[0], "longer text gets more room");

        float[] h = {20, 20, 20, 20, 20, 20};
        check(show(TableFit.pages(h, 60, true)).equals("1-3 3-5 5-6"), show(TableFit.pages(h, 60, true)));
        check(show(TableFit.pages(h, 60, false)).equals("0-3 3-6"), show(TableFit.pages(h, 60, false)));
        check(show(TableFit.pages(new float[]{20, 500, 20}, 60, true)).equals("1-2 2-3"), "tall row");
        check(show(TableFit.pages(new float[]{20}, 60, true)).equals("0-1"), "header only is still printed");
        System.out.println("OK");
    }
}
