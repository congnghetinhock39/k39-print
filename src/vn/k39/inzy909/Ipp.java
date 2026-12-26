package vn.k39.inzy909;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The part of the Internet Printing Protocol the app needs. No Android here, so it runs on the computer too. */
final class Ipp {
    static final int PRINT_JOB = 0x02, GET_JOB = 0x09, GET_PRINTER = 0x0B;
    private static final int OPERATION = 0x01, JOB = 0x02, END = 0x03;
    private static final int INTEGER = 0x21, BOOLEAN = 0x22, ENUM = 0x23, RANGE = 0x33, NAME = 0x42, KEYWORD = 0x44,
            URI = 0x45, CHARSET = 0x47, LANGUAGE = 0x48, MIME = 0x49;

    /** Writes the document of a print job. */
    interface Body {
        void write(OutputStream out) throws IOException;
    }

    final String host, path;
    final int port;

    Ipp(String host, int port, String path) {
        this.host = host;
        this.port = port;
        this.path = path.startsWith("/") ? path : "/" + path;
    }

    Map<String, List<Object>> printer() throws IOException {
        return send(GET_PRINTER, new Request(), null);
    }

    /** Returns the answer of the printer, which carries job-id. */
    Map<String, List<Object>> print(String name, int copies, String sides, String media, Body document)
            throws IOException {
        Request r = new Request();
        r.text(NAME, "requesting-user-name", "K39 Print");
        r.text(NAME, "job-name", name);
        r.text(MIME, "document-format", "image/pwg-raster");
        r.group(JOB);
        r.number("copies", copies);
        r.text(KEYWORD, "sides", sides);
        r.text(KEYWORD, "media", media);
        return send(PRINT_JOB, r, document);
    }

    Map<String, List<Object>> job(int id) throws IOException {
        Request r = new Request();
        r.number("job-id", id);
        r.text(NAME, "requesting-user-name", "K39 Print");
        return send(GET_JOB, r, null);
    }

    static int number(Map<String, List<Object>> a, String name, int fallback) {
        List<Object> v = a.get(name);
        return v != null && v.get(0) instanceof Integer ? (Integer) v.get(0) : fallback;
    }

    static boolean has(Map<String, List<Object>> a, String name, String value) {
        List<Object> v = a.get(name);
        return v != null && v.contains(value);
    }

    /** Attributes that follow the three every request starts with. */
    private static final class Request {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final DataOutputStream out = new DataOutputStream(bytes);

        void group(int tag) throws IOException {
            out.writeByte(tag);
        }

        void head(int tag, String name) throws IOException {
            out.writeByte(tag);
            byte[] n = name.getBytes(StandardCharsets.UTF_8);
            out.writeShort(n.length);
            out.write(n);
        }

        void text(int tag, String name, String value) throws IOException {
            head(tag, name);
            byte[] v = value.getBytes(StandardCharsets.UTF_8);
            out.writeShort(v.length);
            out.write(v);
        }

        void number(String name, int value) throws IOException {
            head(INTEGER, name);
            out.writeShort(4);
            out.writeInt(value);
        }
    }

    private Map<String, List<Object>> send(int operation, Request extra, Body document) throws IOException {
        Request head = new Request();
        head.out.writeShort(0x0200);
        head.out.writeShort(operation);
        head.out.writeInt(1);
        head.group(OPERATION);
        head.text(CHARSET, "attributes-charset", "utf-8");
        head.text(LANGUAGE, "attributes-natural-language", "en");
        head.text(URI, "printer-uri", "ipp://" + host + ":" + port + path);

        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), 5000);
            s.setSoTimeout(60000);
            OutputStream raw = new java.io.BufferedOutputStream(s.getOutputStream(), 65536);
            raw.write(("POST " + path + " HTTP/1.1\r\nHost: " + host + ":" + port
                    + "\r\nContent-Type: application/ipp\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            Chunked chunks = new Chunked(raw);
            OutputStream out = new java.io.BufferedOutputStream(chunks, 32768);
            head.bytes.writeTo(out);
            extra.bytes.writeTo(out);
            out.write(END);
            if (document != null) document.write(out);
            out.flush();
            raw.write("0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            raw.flush();
            try {
                return parse(body(s.getInputStream()));
            } catch (RuntimeException e) { // a cut or odd answer must count as a lost connection
                throw new IOException("máy in trả lời không đúng kiểu");
            }
        }
    }

    private static final class Chunked extends FilterOutputStream {
        Chunked(OutputStream out) {
            super(out);
        }

        @Override public void write(int b) throws IOException {
            write(new byte[]{(byte) b}, 0, 1);
        }

        @Override public void write(byte[] b, int off, int len) throws IOException {
            if (len == 0) return;
            out.write((Integer.toHexString(len) + "\r\n").getBytes(StandardCharsets.US_ASCII));
            out.write(b, off, len);
            out.write('\r');
            out.write('\n');
        }
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder s = new StringBuilder();
        for (int c; (c = in.read()) != '\n'; ) {
            if (c < 0) throw new IOException("máy in ngắt kết nối");
            if (c != '\r') s.append((char) c);
        }
        return s.toString();
    }

    private static byte[] body(InputStream raw) throws IOException {
        InputStream in = new java.io.BufferedInputStream(raw);
        String status;
        boolean chunked;
        int length;
        do { // a "100 Continue" may come before the real answer
            status = line(in);
            chunked = false;
            length = -1;
            for (String h; !(h = line(in)).isEmpty(); ) {
                String low = h.toLowerCase(java.util.Locale.ROOT);
                if (low.startsWith("transfer-encoding:") && low.contains("chunked")) chunked = true;
                if (low.startsWith("content-length:")) length = Integer.parseInt(low.substring(15).trim());
            }
        } while (status.contains(" 100"));
        if (!status.contains(" 200")) throw new IOException("máy in trả lời " + status);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (chunked) {
            for (int n; (n = Integer.parseInt(line(in).split(";")[0].trim(), 16)) > 0; line(in)) {
                copy(in, out, n);
            }
        } else {
            copy(in, out, length < 0 ? Integer.MAX_VALUE : length);
        }
        return out.toByteArray();
    }

    private static void copy(InputStream in, OutputStream out, int n) throws IOException {
        byte[] buf = new byte[8192];
        while (n > 0) {
            int got = in.read(buf, 0, Math.min(n, buf.length));
            if (got < 0) return;
            out.write(buf, 0, got);
            n -= got;
        }
    }

    /** Answer to a map of attribute name to values; "status" holds the IPP status code. */
    static Map<String, List<Object>> parse(byte[] d) throws IOException {
        if (d.length < 9) throw new IOException("máy in trả lời không đúng kiểu");
        Map<String, List<Object>> map = new LinkedHashMap<>();
        int status = u16(d, 2);
        map.put("status", java.util.Collections.singletonList((Object) status));
        if (status == 0x0507) throw new IOException("máy in đang bận, chờ một lúc rồi in lại.");
        if (status >= 0x0100) throw new IOException("máy in từ chối, mã 0x" + Integer.toHexString(status));
        int i = 8;
        String name = "";
        while (i < d.length) {
            int tag = d[i++] & 0xFF;
            if (tag == END) break;
            if (tag < 0x10) continue;
            int nl = u16(d, i);
            i += 2;
            if (nl > 0) name = new String(d, i, nl, StandardCharsets.UTF_8);
            i += nl;
            int vl = u16(d, i);
            i += 2;
            if (i + vl > d.length) break;
            Object value;
            if ((tag == INTEGER || tag == ENUM) && vl == 4) value = (u16(d, i) << 16) | u16(d, i + 2);
            else if (tag == BOOLEAN && vl == 1) value = d[i] != 0;
            else if (tag == RANGE && vl == 8) value = (u16(d, i + 4) << 16) | u16(d, i + 6); // the upper end
            else value = new String(d, i, vl, StandardCharsets.UTF_8);
            i += vl;
            List<Object> list = map.get(name);
            if (list == null) map.put(name, list = new ArrayList<>());
            list.add(value);
        }
        return map;
    }

    private static int u16(byte[] d, int i) {
        return ((d[i] & 0xFF) << 8) | (d[i + 1] & 0xFF);
    }
}
