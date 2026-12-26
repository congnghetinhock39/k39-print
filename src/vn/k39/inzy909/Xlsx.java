package vn.k39.inzy909;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reads the cell values of the first sheet of an .xlsx file. Pure Java, so it can be checked on the computer. */
final class Xlsx {
    private static final Pattern SI = Pattern.compile("<si>(.*?)</si>|<si/>", Pattern.DOTALL);
    private static final Pattern T = Pattern.compile("<t(?: [^>]*)?>([^<]*)</t>");
    private static final Pattern ROW = Pattern.compile("<row[^>]*?(?<!/)>(.*?)</row>", Pattern.DOTALL);
    private static final Pattern CELL = Pattern.compile("<c ([^>]*?)(?:/>|>(.*?)</c>)", Pattern.DOTALL);
    private static final Pattern REF = Pattern.compile("\\br=\"([A-Z]+)");
    private static final Pattern VALUE = Pattern.compile("<v>([^<]*)</v>");

    static List<List<String>> read(File file) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            List<String> shared = new ArrayList<>();
            String strings = entry(zip, "xl/sharedStrings.xml");
            if (strings != null) {
                Matcher m = SI.matcher(strings);
                while (m.find()) shared.add(m.group(1) == null ? "" : texts(m.group(1)));
            }
            String sheet = entry(zip, "xl/worksheets/sheet1.xml");
            if (sheet == null) throw new IOException("Tệp Excel không có trang tính");
            NumberFormats formats = new NumberFormats(entry(zip, "xl/styles.xml"), entry(zip, "xl/workbook.xml"));
            List<List<String>> rows = new ArrayList<>();
            Matcher r = ROW.matcher(sheet);
            while (r.find() && rows.size() < 500) {
                List<String> row = new ArrayList<>();
                Matcher c = CELL.matcher(r.group(1));
                while (c.find()) {
                    String attrs = c.group(1), body = c.group(2) == null ? "" : c.group(2);
                    Matcher v = VALUE.matcher(body);
                    String value = v.find() ? v.group(1) : "";
                    if (attrs.contains("t=\"s\"") && !value.isEmpty()) {
                        value = shared.get(Integer.parseInt(value));
                    } else if (attrs.contains("t=\"inlineStr\"")) {
                        value = texts(body);
                    } else if (attrs.contains("t=\"str\"")) {
                        value = unescape(value);
                    } else if (value.matches("-?[0-9.]+(E-?[0-9]+)?")) {
                        value = formats.apply(attrs, new BigDecimal(value).stripTrailingZeros().toPlainString());
                    }
                    Matcher ref = REF.matcher(attrs);
                    int column = row.size();
                    if (ref.find()) {
                        column = 0;
                        for (char ch : ref.group(1).toCharArray()) column = column * 26 + ch - 'A' + 1;
                        column--;
                    }
                    if (column > 30) continue;
                    while (row.size() < column) row.add("");
                    row.add(value.trim());
                }
                while (!row.isEmpty() && row.get(row.size() - 1).isEmpty()) row.remove(row.size() - 1);
                if (!row.isEmpty()) rows.add(row);
            }
            return rows;
        } catch (RuntimeException e) {
            throw new IOException("Không đọc được tệp Excel này");
        }
    }

    private static String entry(ZipFile zip, String name) throws IOException {
        ZipEntry e = zip.getEntry(name);
        if (e == null) return null;
        try (InputStream in = zip.getInputStream(e)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) {
                if (out.size() + n > 8_000_000) throw new IOException("Tệp Excel quá lớn");
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String texts(String xml) {
        StringBuilder s = new StringBuilder();
        Matcher m = T.matcher(xml);
        while (m.find()) s.append(m.group(1));
        return unescape(s.toString());
    }

    private static final Pattern ENTITY = Pattern.compile("&(#x[0-9a-fA-F]{1,6}|#[0-9]{1,7}|lt|gt|quot|apos|amp);");

    /** Some programs write Vietnamese letters as numbers (&#225;) instead of UTF-8. */
    private static String unescape(String s) {
        Matcher m = ENTITY.matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String e = m.group(1);
            String c;
            if (e.startsWith("#")) {
                int code = e.startsWith("#x") ? Integer.parseInt(e.substring(2), 16) : Integer.parseInt(e.substring(1));
                c = Character.isValidCodePoint(code) ? new String(Character.toChars(code)) : "";
            } else {
                c = e.equals("lt") ? "<" : e.equals("gt") ? ">" : e.equals("quot") ? "\"" : e.equals("apos") ? "'" : "&";
            }
            m.appendReplacement(out, Matcher.quoteReplacement(c));
        }
        m.appendTail(out);
        return out.toString();
    }
}
