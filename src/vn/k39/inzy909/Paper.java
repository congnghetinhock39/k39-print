package vn.k39.inzy909;

/** A sheet for the laser and colour printers. The label roll is not one of these (null stands for it). */
enum Paper {
    A6(105, 148, "iso_a6_105x148mm"), A5(148, 210, "iso_a5_148x210mm"), A4(210, 297, "iso_a4_210x297mm");

    final int wMm, hMm; // portrait
    final String media; // the printer's name for it

    Paper(int wMm, int hMm, String media) {
        this.wMm = wMm;
        this.hMm = hMm;
        this.media = media;
    }

    /** The sheet a document of this size was made for. Its long side decides. */
    static Paper of(float widthMm, float heightMm) {
        float longest = Math.max(widthMm, heightMm);
        return longest <= 165 ? A6 : longest <= 230 ? A5 : A4;
    }

    int dots(int mm, int dpi) {
        return Math.round(mm / 25.4f * dpi);
    }

    int points(int mm) {
        return Math.round(mm / 25.4f * 72);
    }
}
