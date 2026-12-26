package vn.k39.inzy909;

import java.util.ArrayList;
import java.util.List;

/** How a table is split over sheets of paper. No Android here, so it can be tested on the computer. */
final class TableFit {
    private TableFit() {
    }

    /** Column widths adding up to total, following the longest text of each column. */
    static float[] widths(List<List<String>> rows, float total) {
        int cols = columns(rows);
        float[] w = new float[cols];
        float sum = 0;
        for (int c = 0; c < cols; c++) {
            int longest = 3; // a column of "1, 2, 3" still needs room for its title
            for (List<String> row : rows) {
                if (c < row.size()) longest = Math.max(longest, row.get(c).length());
            }
            w[c] = Math.min(longest, 40) + 1; // one very long note must not squeeze every other column
            sum += w[c];
        }
        for (int c = 0; c < cols; c++) w[c] = total * w[c] / sum;
        return w;
    }

    static int columns(List<List<String>> rows) {
        int cols = 0;
        for (List<String> row : rows) cols = Math.max(cols, row.size());
        return cols;
    }

    /**
     * The rows of each sheet as {first, after last}. With a header, row 0 is left out of the ranges and
     * its height is kept free on every sheet. A row taller than a sheet gets a sheet of its own.
     */
    static List<int[]> pages(float[] heights, float available, boolean header) {
        int start = header && heights.length > 1 ? 1 : 0;
        float room = available - (start == 1 ? heights[0] : 0);
        List<int[]> pages = new ArrayList<>();
        int first = start;
        float used = 0;
        for (int i = start; i < heights.length; i++) {
            if (i > first && used + heights[i] > room) {
                pages.add(new int[]{first, i});
                first = i;
                used = 0;
            }
            used += heights[i];
        }
        pages.add(new int[]{first, heights.length});
        return pages;
    }
}
