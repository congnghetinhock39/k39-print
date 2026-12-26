package vn.k39.inzy909;

/** Desktop check of the thousands separators and dates. */
public class NumberFormatsTest {
    public static void main(String[] args) {
        NumberFormats f = new NumberFormats("<numFmts><numFmt numFmtId=\"164\" formatCode=\"#,##0&quot; đ&quot;\"/>"
                + "<numFmt formatCode=\"#,##0.##\" numFmtId=\"165\"/><numFmt numFmtId=\"166\" formatCode=\"0,0\"/>"
                + "</numFmts><cellStyleXfs><xf numFmtId=\"3\"/></cellStyleXfs><cellXfs count=\"6\"><xf numFmtId=\"0\"/>"
                + "<xf numFmtId=\"3\"/><xf numFmtId=\"4\"><alignment/></xf><xf numFmtId=\"164\"/><xf numFmtId=\"165\"/>"
                + "<xf numFmtId=\"14\"/></cellXfs>", null);
        check(f, "0", "0912345678", "0912345678");
        check(f, "1", "1234567", "1.234.567");
        check(f, "1", "-1234.5", "-1.235");
        check(f, "1", "-123", "-123");
        check(f, "1", "0", "0");
        check(f, "2", "1234.5", "1.234,50");
        check(f, "3", "150000", "150.000 đ");
        check(f, "4", "1000", "1.000");
        check(f, "4", "1000.256", "1.000,26");
        check(f, "5", "46000", "09/12/2025");
        check(f, "5", "1", "01/01/1900");
        check(f, "5", "61", "01/03/1900");
        check(f, "99", "1234", "1234");
        if (!new NumberFormats(null, null).apply("r=\"A1\" s=\"1\"", "1234").equals("1234")) throw new AssertionError("no styles");
        String[][] dates = {{"dd\\-mmm\\-yy", "09/12/2025"}, {"[$-1010000]d/m/yyyy;@", "09/12/2025"}, {"mm/yyyy", "12/2025"},
                {"d/m", "09/12"}, {"h:mm AM/PM", "12:00"}, {"dd/mm/yyyy hh:mm:ss.000", "09/12/2025 12:00:00"},
                {"#,##0 VND", "46.000 VND"}, {"[$₫-42A] #,##0", "₫ 46.000"}, {"#,##0\\ \"₫\";[Red]-#,##0\\ \"₫\"", "46.000 ₫"},
                {"_(* #,##0_);_(* (#,##0)", "46.000"}, {"$#,##0", "$46.000"}, {"[h]:mm", "46000.5"}, {"General", "46000.5"}, {"0 \\d", "46000.5"}};
        for (String[] d : dates) {
            NumberFormats g = new NumberFormats("<numFmt numFmtId=\"170\" formatCode=\"" + d[0].replace("\"", "&quot;") + "\"/><cellXfs>"
                    + "<xf numFmtId=\"170\"/></cellXfs>", "<workbookPr/>");
            check(g, "0", d[1].contains("46.000") ? "46000" : "46000.5", d[1]);
        }
        check(new NumberFormats("<cellXfs><xf numFmtId=\"14\"/></cellXfs>", "<workbookPr date1904=\"1\"/>"),
                "0", "44538", "09/12/2025");
        System.out.println("OK");
    }

    private static void check(NumberFormats f, String style, String in, String want) {
        String got = f.apply("r=\"A1\" s=\"" + style + "\"", in);
        if (!got.equals(want)) throw new AssertionError(in + " style " + style + ": " + got + " != " + want);
    }
}
