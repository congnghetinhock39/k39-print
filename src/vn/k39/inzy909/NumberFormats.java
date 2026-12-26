package vn.k39.inzy909;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The thousands separators and dates of an Excel sheet. Only cells whose format asks for them are changed,
 * so phone numbers and codes stay as typed. Written the Vietnamese way: 1.234.567,5 and 31/12/2026
 */
final class NumberFormats {
    private static final Pattern NUM_FMT = Pattern.compile("<numFmt ([^>]*)>");
    private static final Pattern ID = Pattern.compile("\\bnumFmtId=\"([0-9]+)\"");
    private static final Pattern CODE = Pattern.compile("\\bformatCode=\"([^\"]*)\"");
    private static final Pattern CELL_XFS = Pattern.compile("<cellXfs[^>]*>(.*?)</cellXfs>", Pattern.DOTALL);
    private static final Pattern XF = Pattern.compile("<xf\\b[^>]*>");
    private static final Pattern STYLE = Pattern.compile("\\bs=\"([0-9]{1,6})\"");

    /** For each cell style: {fewest, most} decimals, or null when it has no grouping. */
    private final List<int[]> styles = new ArrayList<>();

    /** For each cell style: the text before and after a grouped number, such as " đ". */
    private final List<String[]> units = new ArrayList<>();

    /** For each cell style: the date or time pattern, or null when it is not one. */
    private final List<String> dates = new ArrayList<>();
    private final boolean from1904; // old Mac files count days from another start

    /** The texts of xl/styles.xml and xl/workbook.xml, either may be null. */
    NumberFormats(String xml, String workbook) {
        from1904 = workbook != null && workbook.matches("(?s).*\\bdate1904=\"(1|true)\".*");
        if (xml == null) return;
        Map<String, String> codes = new HashMap<>();
        Matcher f = NUM_FMT.matcher(xml);
        while (f.find()) {
            Matcher id = ID.matcher(f.group(1)), code = CODE.matcher(f.group(1));
            if (id.find() && code.find()) codes.put(id.group(1), code.group(1).replace("&quot;", "\""));
        }
        Matcher xfs = CELL_XFS.matcher(xml);
        if (!xfs.find()) return;
        Matcher x = XF.matcher(xfs.group(1));
        while (x.find()) {
            Matcher id = ID.matcher(x.group());
            String n = id.find() ? id.group(1) : "0";
            styles.add(codes.containsKey(n) ? decimals(codes.get(n)) : builtIn(n));
            units.add(codes.containsKey(n) ? unit(codes.get(n)) : new String[]{"", ""});
            dates.add(codes.containsKey(n) ? datePattern(codes.get(n)) : builtInDate(n));
        }
    }

    private static int[] builtIn(String id) {
        switch (id) {
            case "3": case "37": case "38": case "41": case "42": return new int[]{0, 0};
            case "4": case "39": case "40": case "43": case "44": return new int[]{2, 2};
            default: return null;
        }
    }

    private static String builtInDate(String id) {
        switch (id) {
            case "14": case "15": return "dd/MM/yyyy";
            case "16": return "dd/MM";
            case "17": return "MM/yyyy";
            case "18": case "20": return "HH:mm";
            case "19": case "21": case "45": case "47": return "HH:mm:ss";
            case "22": return "dd/MM/yyyy HH:mm";
            default: return null;
        }
    }

    private static String datePattern(String code) {
        String s = code.toLowerCase(java.util.Locale.ROOT);
        if (s.contains("[h") || s.contains("[m") || s.contains("[s")) return null; // a length of time
        s = strip(s).replaceAll("s\\.0+", "s");
        if (s.equals("general") || s.matches(".*[#0?].*")) return null;
        boolean year = s.contains("y"), day = s.contains("d"), hour = s.contains("h"), second = s.contains("s");
        String date = day ? (year ? "dd/MM/yyyy" : "dd/MM") : year ? "MM/yyyy" : "";
        String time = second ? "HH:mm:ss" : hour ? "HH:mm" : "";
        String both = (date + " " + time).trim();
        return both.isEmpty() ? null : both;
    }

    /** Text, colours and padding are not part of the format; only the positive section counts. */
    private static String strip(String code) {
        return code.replaceAll("\"[^\"]*\"|\\[[^\\]]*\\]|[\\\\_*].", "").split(";", 2)[0];
    }

    private static int[] decimals(String code) {
        String s = strip(code);
        if (s.contains("%") || !s.matches(".*[#0?],[#0?].*")) return null;
        int min = 0, max = 0;
        for (int i = s.indexOf('.') + 1; i > 0 && i < s.length() && "0#?".indexOf(s.charAt(i)) >= 0; i++) {
            max++;
            if (s.charAt(i) == '0') min++;
        }
        return new int[]{min, max};
    }

    private static final Pattern PART = Pattern.compile(
            "\"([^\"]*)\"|\\\\(.)|\\[\\$([^\\]-]*)[^\\]]*\\]|\\[[^\\]]*\\]|[_*].|([#0?.,]+)|(;)|(.)");

    /** {before, after}: the words and currency signs the format writes around the number. */
    private static String[] unit(String code) {
        StringBuilder before = new StringBuilder(), after = new StringBuilder();
        boolean seen = false;
        Matcher m = PART.matcher(code);
        while (m.find() && m.group(5) == null) { // the positive section only
            if (m.group(4) != null) {
                seen = true;
                continue;
            }
            for (int g : new int[]{1, 2, 3, 6}) {
                if (m.group(g) != null) (seen ? after : before).append(m.group(g));
            }
        }
        // A space or bracket left over from lining up columns says nothing on its own.
        String a = before.toString().replaceAll("[()]", ""), b = after.toString().replaceAll("[()]", "");
        return new String[]{a.trim().isEmpty() ? "" : a.replaceAll("^\\s+", ""),
                b.trim().isEmpty() ? "" : b.replaceAll("\\s+$", "")};
    }

    /** Excel keeps a date as days since the end of 1899, the time of day as the fraction. */
    private String date(String value, String pattern) {
        double v = Double.parseDouble(value);
        if (v < 0 || v >= 2958466) return value;
        long seconds = Math.round(v * 86400);
        long days = seconds / 86400 + (from1904 ? 1462 : v < 60 ? 1 : 0); // Excel believes in 29/02/1900
        return java.time.LocalDate.of(1899, 12, 30).plusDays(days).atStartOfDay().plusSeconds(seconds % 86400)
                .format(java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.ROOT));
    }

    /** attrs: the attributes of the cell. value: a plain number such as -1234567.5 */
    String apply(String attrs, String value) {
        Matcher m = STYLE.matcher(attrs);
        int style = m.find() ? Integer.parseInt(m.group(1)) : 0;
        if (style < dates.size() && dates.get(style) != null) return date(value, dates.get(style));
        int[] d = style < styles.size() ? styles.get(style) : null;
        if (d == null) return value;
        String n = new BigDecimal(value).setScale(d[1], RoundingMode.HALF_UP).toPlainString();
        boolean negative = n.startsWith("-");
        if (negative) n = n.substring(1);
        int dot = n.indexOf('.');
        String whole = dot < 0 ? n : n.substring(0, dot);
        String part = dot < 0 ? "" : n.substring(dot + 1);
        while (part.length() > d[0] && part.endsWith("0")) part = part.substring(0, part.length() - 1);
        StringBuilder out = new StringBuilder(negative ? "-" : "").append(whole);
        for (int i = out.length() - 3; i > (negative ? 1 : 0); i -= 3) out.insert(i, '.');
        if (!part.isEmpty()) out.append(',').append(part);
        out.insert(negative ? 1 : 0, units.get(style)[0]);
        return out.append(units.get(style)[1]).toString();
    }
}
