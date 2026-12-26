package vn.k39.inzy909;

import java.io.File;

/** Desktop check: prints the rows read from an .xlsx file. */
public class XlsxTest {
    public static void main(String[] args) throws Exception {
        new java.io.PrintStream(System.out, true, "UTF-8").println(Xlsx.read(new File(args[0])));
    }
}
