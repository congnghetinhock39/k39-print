package vn.k39.inzy909;

import android.content.Context;
import android.graphics.Bitmap;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.Arrays;

/** The last labels printed, kept inside the app only (waybills carry customer details). */
final class History {
    private static final int KEEP = 20;

    static File[] list(Context c) {
        File[] files = dir(c).listFiles((d, n) -> n.endsWith(".png"));
        if (files == null) return new File[0];
        Arrays.sort(files, (a, b) -> b.getName().compareTo(a.getName())); // newest first
        return files;
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "history");
        d.mkdirs();
        return d;
    }

    static void add(Context c, Bitmap label, int index) {
        File file = new File(dir(c), System.currentTimeMillis() + "-" + (1000 + index) + ".png");
        try (OutputStream out = new FileOutputStream(file)) {
            label.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Exception e) {
            file.delete(); // history is a convenience, never a reason to fail a print
        }
        File[] files = list(c);
        for (int i = KEEP; i < files.length; i++) files[i].delete();
    }

    static void clear(Context c) {
        for (File f : list(c)) f.delete();
    }
}
