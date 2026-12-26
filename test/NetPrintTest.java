package vn.k39.inzy909;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

/**
 * Run: javac -encoding utf-8 -d out/test src/vn/k39/inzy909/Ipp.java src/vn/k39/inzy909/PwgRaster.java
 * test/NetPrintTest.java && java -cp out/test vn.k39.inzy909.NetPrintTest [printer-address]
 */
public class NetPrintTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    /** Reads one page back the way a printer would. */
    static int[][] decode(DataInputStream in, int bytes) throws IOException {
        byte[] head = new byte[1796];
        in.readFully(head);
        java.nio.ByteBuffer h = java.nio.ByteBuffer.wrap(head);
        int width = h.getInt(372), height = h.getInt(376);
        check(h.getInt(392) == width * bytes, "bytes per line");
        int[][] page = new int[height][width];
        for (int y = 0; y < height; ) {
            int repeat = in.readUnsignedByte() + 1;
            int x = 0;
            while (x < width) {
                int c = in.readUnsignedByte();
                check(c != 128, "reserved count");
                int n = c < 128 ? c + 1 : 257 - c;
                int value = 0;
                for (int i = 0; i < n; i++) {
                    if (c > 127 || i == 0) {
                        value = 0;
                        for (int k = 0; k < bytes; k++) value = value << 8 | in.readUnsignedByte();
                    }
                    page[y][x++] = value;
                }
            }
            check(x == width, "line overrun");
            for (int i = 1; i < repeat; i++) page[y + i] = page[y];
            y += repeat;
        }
        return page;
    }

    public static void main(String[] args) throws IOException {
        Random random = new Random(1);
        for (boolean colour : new boolean[]{false, true}) {
            for (int width : new int[]{1, 2, 3, 127, 128, 129, 300, 700}) {
                int height = 600;
                int[][] picture = new int[height][width];
                for (int y = 0; y < height; y++) {
                    if (y > 0 && y % 7 != 0 && y < 500) {
                        picture[y] = picture[y - 1];
                        continue;
                    }
                    for (int x = 0; x < width; x++) {
                        int g = y < 100 ? 255 : random.nextInt(y % 2 == 0 ? 2 : 256);
                        picture[y][x] = g << 16 | g << 8 | g;
                    }
                }
                for (boolean turned : new boolean[]{false, true}) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    PwgRaster r = new PwgRaster(out, colour, 300);
                    r.page(width, height, (y, row) -> System.arraycopy(picture[y], 0, row, 0, row.length),
                            turned, false, false, 1);
                    DataInputStream in = new DataInputStream(new java.io.ByteArrayInputStream(out.toByteArray()));
                    check(in.readInt() == 0x52615332, "sync word");
                    int[][] back = decode(in, colour ? 3 : 1);
                    check(in.available() == 0, "bytes left over");
                    for (int y = 0; y < height; y++) {
                        for (int x = 0; x < width; x++) {
                            int want = picture[turned ? height - 1 - y : y][turned ? width - 1 - x : x];
                            if (!colour) want &= 0xFF;
                            check(back[y][x] == want, "pixel " + colour + " " + width + " " + x + "," + y);
                        }
                    }
                }
            }
        }
        System.out.println("raster OK");
        java.io.ByteArrayOutputStream answer = new java.io.ByteArrayOutputStream();
        java.io.DataOutputStream a1 = new java.io.DataOutputStream(answer);
        a1.writeShort(0x0200);
        a1.writeShort(0);
        a1.writeInt(1);
        a1.writeByte(4);
        a1.writeByte(0x33);
        a1.writeShort(16);
        a1.writeBytes("copies-supported");
        a1.writeShort(8);
        a1.writeInt(1);
        a1.writeInt(99);
        a1.writeByte(3);
        check(Ipp.number(Ipp.parse(answer.toByteArray()), "copies-supported", 1) == 99, "range");
        System.out.println("answer OK");
        if (args.length > 0) { // asks a real printer about itself; prints nothing on paper
            java.util.Map<String, java.util.List<Object>> a = new Ipp(args[0], 80, "/ipp/print").printer();
            System.out.println(a.get("printer-make-and-model") + " " + a.get("printer-state-reasons")
                    + " " + a.get("copies-supported") + " " + Arrays.toString(a.get("sides-supported").toArray()));
        }
    }
}
