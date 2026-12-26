package vn.k39.inzy909;

/** How the pages are put on a sheet of paper. Plain arithmetic, so it is tested on the computer. */
final class Layout {
    static final int CENTRE = 0, TOP = 1, BOTTOM = 2;

    int perSheet = 1; // 1, 2 (upper and lower half) or 4 (quarters)
    boolean same; // several per sheet: copies of one page, else the following pages
    int position = CENTRE; // one per sheet: the whole sheet or one half of it
    int rotate; // extra turn chosen by the user: 0, 90, 180, 270
    float insetMm; // white kept around each place, for content that reaches its own edges

    Layout copy() {
        Layout l = new Layout();
        l.perSheet = perSheet;
        l.same = same;
        l.position = position;
        l.rotate = rotate;
        l.insetMm = insetMm;
        return l;
    }

    boolean plain() {
        return perSheet == 1 && position == CENTRE && rotate == 0;
    }

    int sheets(int pages) {
        return perSheet > 1 && !same ? (pages + perSheet - 1) / perSheet : pages;
    }

    /** The places on sheet n (from 0): each is {page, left, top, right, bottom} on a width x height sheet. */
    int[][] places(int n, int pages, int width, int height) {
        int half = height / 2;
        if (perSheet == 1) {
            return new int[][]{{n, 0, position == BOTTOM ? half : 0, width, position == TOP ? half : height}};
        }
        // Two: upper and lower half. Four: the quarters, left to right then top to bottom.
        int columns = perSheet == 4 ? 2 : 1;
        java.util.List<int[]> list = new java.util.ArrayList<>();
        for (int i = 0; i < perSheet; i++) {
            int page = same ? n : perSheet * n + i;
            if (page >= pages) break;
            int left = width / columns * (i % columns), top = half * (i / columns);
            list.add(new int[]{page, left, top, left + width / columns, top + half});
        }
        return list.toArray(new int[0][]);
    }

    /**
     * How a w x h page (in points) sits in a place of cw x ch pixels: {turn in degrees, scale}. The page is turned
     * to suit the place, shrunk if too large, and never made bigger than its real size.
     */
    float[] fit(float w, float h, int cw, int ch, int dpi) {
        int turn = rotate;
        if (w != h && (w > h) != (cw > ch)) turn += 90;
        turn %= 360;
        float rw = turn % 180 == 0 ? w : h, rh = turn % 180 == 0 ? h : w;
        float inset = insetMm / 25.4f * dpi;
        float scale = Math.min(dpi / 72f, Math.min((cw - 2 * inset) / rw, (ch - 2 * inset) / rh));
        return new float[]{turn, scale};
    }
}
