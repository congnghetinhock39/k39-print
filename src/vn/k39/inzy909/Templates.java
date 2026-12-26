package vn.k39.inzy909;

/** Ready-made K39 labels for a 100x150 mm roll (800x1200 dots). {?...} blanks are asked for before printing. */
final class Templates {
    static final String[] NAMES = {"Tem bảo hành", "Nhận sửa máy", "Gửi hàng", "Tem giá"};
    static final String[] ABOUT = {"Dán lên máy đã sửa hoặc đã bán", "Dán lên thiết bị khách gửi",
            "Người gửi K39, người nhận, điện thoại", "Tên hàng, giá, mã vạch"};

    private static final String COMPANY = "CÔNG TY TNHH CÔNG NGHỆ TIN HỌC K39";
    private static final String CONTACT = "Hotline: 0912 73 53 03\ncongnghetinhock39.vn";

    static Design make(int which) {
        Design d = new Design();
        image(d, 330, 24, 140, 150);
        text(d, COMPANY, 40, 186, 720, 32, true, 1);
        line(d, 280);
        switch (which) {
            case 0:
                text(d, "TEM BẢO HÀNH", 40, 320, 720, 64, true, 1);
                text(d, "Thiết bị: {?Thiết bị}\nSố seri: {?Số seri}\nNgày giao: {ngay}\nBảo hành: {?Bảo hành}",
                        48, 440, 704, 44, false, 0);
                qr(d, "https://congnghetinhock39.vn", 300, 760, 200);
                break;
            case 1:
                text(d, "PHIẾU NHẬN MÁY", 40, 320, 720, 60, true, 1);
                text(d, "Khách: {?Tên khách}\nĐiện thoại: {?Điện thoại}\nThiết bị: {?Thiết bị}\n"
                        + "Tình trạng: {?Tình trạng}\nNgày nhận: {ngay} {gio}", 48, 430, 704, 40, false, 0);
                barcode(d, "{?Mã phiếu}", 60, 820, 680, 180);
                break;
            case 2:
                text(d, "Người gửi: K39 - 0912 73 53 03", 48, 320, 704, 36, false, 0);
                line(d, 390);
                text(d, "NGƯỜI NHẬN", 48, 420, 704, 40, true, 0);
                text(d, "{?Người nhận}\n{?Điện thoại}", 48, 490, 704, 56, true, 0);
                text(d, "{?Địa chỉ}", 48, 660, 704, 44, false, 0);
                text(d, "Ghi chú: {?Ghi chú}", 48, 900, 704, 36, false, 0);
                break;
            default:
                text(d, "{?Tên hàng}", 40, 340, 720, 56, true, 1);
                text(d, "{?Giá} đ", 40, 560, 720, 110, true, 1);
                barcode(d, "{?Mã hàng}", 60, 780, 680, 180);
                break;
        }
        line(d, 1060);
        text(d, CONTACT, 40, 1076, 720, 34, false, 1);
        return d;
    }

    private static Design.Element add(Design d, String type, float x, float y, float w, float h) {
        Design.Element e = new Design.Element(type);
        e.x = x;
        e.y = y;
        e.w = w;
        e.h = h;
        d.elements.add(e);
        return e;
    }

    private static void text(Design d, String value, float x, float y, float w, int size, boolean bold, int align) {
        Design.Element e = add(d, Design.TEXT, x, y, w, size * 1.2f);
        e.value = value;
        e.size = size;
        e.bold = bold;
        e.align = align;
    }

    private static void image(Design d, float x, float y, float w, float h) {
        add(d, Design.IMAGE, x, y, w, h).value = Design.LOGO;
    }

    private static void line(Design d, float y) {
        add(d, Design.LINE, 40, y, 720, 20).size = 4;
    }

    private static void qr(Design d, String value, float x, float y, float side) {
        add(d, Design.QR, x, y, side, side).value = value;
    }

    private static void barcode(Design d, String value, float x, float y, float w, float h) {
        add(d, Design.BARCODE, x, y, w, h).value = value;
    }
}
