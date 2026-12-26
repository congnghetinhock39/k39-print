package vn.k39.inzy909;

/**
 * Run: java -cp out/test vn.k39.inzy909.PrinterStatusTest [printer-address]
 */
public class PrinterStatusTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        check(PrinterStatus.describe(new byte[]{0}).isEmpty(), "idle");
        check(PrinterStatus.describe(new byte[]{0x40}).contains("hết giấy"), "no paper");
        check(PrinterStatus.describe(new byte[]{0x44}).contains("hết giấy"), "paper before jam");
        check(PrinterStatus.describe(new byte[]{0x10}).contains("hết mực"), "no toner");
        // a response carrying one octet string 0x40
        byte[] r = {0x30, 39, 2, 1, 0, 4, 6, 'p', 'u', 'b', 'l', 'i', 'c', (byte) 0xA2, 26, 2, 1, 1, 2, 1, 0, 2, 1, 0,
                0x30, 15, 0x30, 13, 6, 8, 43, 6, 1, 2, 1, 25, 3, 5, 4, 1, 0x40};
        byte[] v = PrinterStatus.value(r);
        check(v != null && v.length == 1 && v[0] == 0x40, "value");
        if (args.length > 0) System.out.println("printer says: [" + PrinterStatus.problem(args[0]) + "]");
        System.out.println("OK");
    }
}
