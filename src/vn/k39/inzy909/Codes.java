package vn.k39.inzy909;

import java.nio.charset.StandardCharsets;

/** Code 128 and QR encoders. Pure Java, so it can be checked on the computer. */
final class Codes {
    private static final String[] C128 = (
            "212222 222122 222221 121223 121322 131222 122213 122312 132212 221213 221312 231212 112232 122132 "
            + "122231 113222 123122 123221 223211 221132 221231 213212 223112 312131 311222 321122 321221 312212 "
            + "322112 322211 212123 212321 232121 111323 131123 131321 112313 132113 132311 211313 231113 231311 "
            + "112133 112331 132131 113123 113321 133121 313121 211331 231131 213113 213311 213131 311123 311321 "
            + "331121 312113 312311 332111 314111 221411 431111 111224 111422 121124 121421 141122 141221 112214 "
            + "112412 122114 122411 142112 142211 241211 221114 413111 241112 134111 111242 121142 121241 114212 "
            + "124112 124211 411212 421112 421211 212141 214121 412121 111143 111341 131141 114113 114311 411113 "
            + "411311 113141 114131 311141 411131 211412 211214 211232 2331112").split(" ");

    /** Modules of a Code 128 symbol (true = bar), without quiet zone. */
    static boolean[] code128(String s) {
        if (s.isEmpty()) throw new IllegalArgumentException("Mã vạch đang trống");
        boolean digits = s.length() % 2 == 0 && s.matches("[0-9]+");
        int n = digits ? s.length() / 2 : s.length();
        int[] v = new int[n + 3];
        v[0] = digits ? 105 : 104;
        for (int i = 0; i < n; i++) {
            if (digits) {
                v[i + 1] = Integer.parseInt(s.substring(i * 2, i * 2 + 2));
            } else {
                char c = s.charAt(i);
                if (c < 32 || c > 126) throw new IllegalArgumentException("Mã vạch chỉ nhận chữ không dấu và số");
                v[i + 1] = c - 32;
            }
        }
        int sum = v[0];
        for (int i = 1; i <= n; i++) sum += v[i] * i;
        v[n + 1] = sum % 103;
        v[n + 2] = 106;
        StringBuilder w = new StringBuilder();
        for (int code : v) w.append(C128[code]);
        int total = 0;
        for (int i = 0; i < w.length(); i++) total += w.charAt(i) - '0';
        boolean[] out = new boolean[total];
        for (int i = 0, x = 0; i < w.length(); i++) {
            for (int k = w.charAt(i) - '0'; k > 0; k--) out[x++] = i % 2 == 0;
        }
        return out;
    }

    // QR, byte mode, error correction M, versions 1..20.
    private static final int[] ECC = {0, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26};
    private static final int[] BLOCKS = {0, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16};

    static boolean[][] qr(String s) {
        byte[] data = s.getBytes(StandardCharsets.UTF_8);
        if (data.length == 0) throw new IllegalArgumentException("Mã QR đang trống");
        int ver = 1;
        for (; ver <= 20; ver++) {
            int bits = 4 + (ver < 10 ? 8 : 16) + data.length * 8;
            if (bits <= (rawModules(ver) / 8 - ECC[ver] * BLOCKS[ver]) * 8) break;
        }
        if (ver > 20) throw new IllegalArgumentException("Nội dung QR quá dài");
        int dataLen = rawModules(ver) / 8 - ECC[ver] * BLOCKS[ver];

        byte[] cw = new byte[dataLen];
        int[] pos = {0};
        put(cw, pos, 4, 4);
        put(cw, pos, data.length, ver < 10 ? 8 : 16);
        for (byte b : data) put(cw, pos, b & 0xFF, 8);
        put(cw, pos, 0, Math.min(4, dataLen * 8 - pos[0]));
        put(cw, pos, 0, (8 - pos[0] % 8) % 8);
        for (int pad = 0xEC; pos[0] < dataLen * 8; pad ^= 0xEC ^ 0x11) put(cw, pos, pad, 8);

        byte[] all = interleave(cw, ver);
        int size = ver * 4 + 17;
        boolean[][] m = new boolean[size][size], fn = new boolean[size][size];
        functionPatterns(m, fn, ver);

        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean up = ((right + 1) & 2) == 0;
                    int y = up ? size - 1 - vert : vert;
                    if (!fn[y][x] && i < all.length * 8) {
                        m[y][x] = ((all[i >>> 3] >>> (7 - (i & 7))) & 1) != 0;
                        i++;
                    }
                }
            }
        }
        // Mask 0 everywhere: valid for every reader, the mask only affects how easy the scan is.
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) if (!fn[y][x] && (x + y) % 2 == 0) m[y][x] ^= true;
        }
        format(m, fn, size, 0);
        return m;
    }

    private static void put(byte[] out, int[] pos, int value, int len) {
        for (int i = len - 1; i >= 0; i--, pos[0]++) {
            out[pos[0] >>> 3] |= (byte) (((value >>> i) & 1) << (7 - (pos[0] & 7)));
        }
    }

    private static int rawModules(int ver) {
        int result = (16 * ver + 128) * ver + 64;
        if (ver >= 2) {
            int align = ver / 7 + 2;
            result -= (25 * align - 10) * align - 55;
            if (ver >= 7) result -= 36;
        }
        return result;
    }

    private static byte[] interleave(byte[] data, int ver) {
        int blocks = BLOCKS[ver], eccLen = ECC[ver], raw = rawModules(ver) / 8;
        int shortCount = blocks - raw % blocks, shortLen = raw / blocks;
        byte[] div = divisor(eccLen);
        byte[][] out = new byte[blocks][];
        for (int i = 0, k = 0; i < blocks; i++) {
            int len = shortLen - eccLen + (i < shortCount ? 0 : 1);
            byte[] dat = java.util.Arrays.copyOfRange(data, k, k + len);
            k += len;
            byte[] block = java.util.Arrays.copyOf(dat, shortLen + 1);
            byte[] ecc = remainder(dat, div);
            System.arraycopy(ecc, 0, block, shortLen + 1 - eccLen, eccLen);
            out[i] = block;
        }
        byte[] result = new byte[raw];
        for (int i = 0, k = 0; i < shortLen + 1; i++) {
            for (int j = 0; j < blocks; j++) {
                if (i != shortLen - eccLen || j >= shortCount) result[k++] = out[j][i];
            }
        }
        return result;
    }

    private static int mul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z & 0xFF;
    }

    private static byte[] divisor(int degree) {
        byte[] r = new byte[degree];
        r[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < degree; j++) {
                r[j] = (byte) mul(r[j] & 0xFF, root);
                if (j + 1 < degree) r[j] ^= r[j + 1];
            }
            root = mul(root, 2);
        }
        return r;
    }

    private static byte[] remainder(byte[] data, byte[] div) {
        byte[] r = new byte[div.length];
        for (byte b : data) {
            int factor = (b ^ r[0]) & 0xFF;
            System.arraycopy(r, 1, r, 0, r.length - 1);
            r[r.length - 1] = 0;
            for (int i = 0; i < r.length; i++) r[i] ^= (byte) mul(div[i] & 0xFF, factor);
        }
        return r;
    }

    private static void set(boolean[][] m, boolean[][] fn, int x, int y, boolean dark) {
        m[y][x] = dark;
        fn[y][x] = true;
    }

    private static void functionPatterns(boolean[][] m, boolean[][] fn, int ver) {
        int size = m.length;
        for (int i = 0; i < size; i++) {
            set(m, fn, 6, i, i % 2 == 0);
            set(m, fn, i, 6, i % 2 == 0);
        }
        int[][] finders = {{3, 3}, {size - 4, 3}, {3, size - 4}};
        for (int[] f : finders) {
            for (int dy = -4; dy <= 4; dy++) {
                for (int dx = -4; dx <= 4; dx++) {
                    int d = Math.max(Math.abs(dx), Math.abs(dy)), x = f[0] + dx, y = f[1] + dy;
                    if (x >= 0 && x < size && y >= 0 && y < size) set(m, fn, x, y, d != 2 && d != 4);
                }
            }
        }
        if (ver > 1) {
            int n = ver / 7 + 2;
            int step = (ver * 8 + n * 3 + 5) / (n * 4 - 4) * 2;
            int[] p = new int[n];
            p[0] = 6;
            for (int i = n - 1, at = size - 7; i >= 1; i--, at -= step) p[i] = at;
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) {
                    if (i == 0 && j == 0 || i == 0 && j == n - 1 || i == n - 1 && j == 0) continue;
                    for (int dy = -2; dy <= 2; dy++) {
                        for (int dx = -2; dx <= 2; dx++) {
                            set(m, fn, p[i] + dx, p[j] + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
                        }
                    }
                }
            }
        }
        format(m, fn, size, 0);
        if (ver >= 7) {
            int rem = ver;
            for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
            int bits = ver << 12 | rem;
            for (int i = 0; i < 18; i++) {
                boolean bit = ((bits >>> i) & 1) != 0;
                int a = size - 11 + i % 3, b = i / 3;
                set(m, fn, a, b, bit);
                set(m, fn, b, a, bit);
            }
        }
    }

    private static void format(boolean[][] m, boolean[][] fn, int size, int mask) {
        int data = mask; // error correction level M has format bits 00
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = (data << 10 | rem) ^ 0x5412;
        for (int i = 0; i <= 5; i++) set(m, fn, 8, i, bit(bits, i));
        set(m, fn, 8, 7, bit(bits, 6));
        set(m, fn, 8, 8, bit(bits, 7));
        set(m, fn, 7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) set(m, fn, 14 - i, 8, bit(bits, i));
        for (int i = 0; i < 8; i++) set(m, fn, size - 1 - i, 8, bit(bits, i));
        for (int i = 8; i < 15; i++) set(m, fn, 8, size - 15 + i, bit(bits, i));
        set(m, fn, 8, size - 8, true);
    }

    private static boolean bit(int v, int i) {
        return ((v >>> i) & 1) != 0;
    }
}
