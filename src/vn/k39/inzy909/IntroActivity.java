package vn.k39.inzy909;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The few screens shown the first time the app is opened, and again from the settings sheet. */
public class IntroActivity extends Activity {
    private static final int ASK = 1;

    private static final int[] ICONS = {R.drawable.ic_printer, R.drawable.ic_tag, R.drawable.ic_file,
            R.drawable.ic_layers};
    private static final String[] TITLES = {"Một app, in mọi thứ", "In tem", "In giấy A4",
            "In từ ứng dụng khác"};
    private static final String[][] LINES = {
            {"Tem 100x150 trên máy ZY909.", "A4 đen trắng trên máy laser Canon LBP252.",
                    "A4 màu trên máy Epson L805.", "Vài bước ngắn để bắt đầu."},
            {"1. Cho phép \"Thiết bị ở gần\".", "2. Bật máy in tem, bấm Tìm và chọn (nếu hỏi mã: 0000).",
                    "3. Mở tệp, bấm In tem."},
            {"1. Điện thoại dùng Wi-Fi công ty.", "2. Mở tệp, chọn khổ A6, A5 hoặc A4, bấm In.",
                    "3. Chạm vào máy in là in ngay. Chưa thấy máy thì bấm Tìm."},
            {"Đang xem tệp hay ảnh trong Zalo, Drive, trình duyệt: bấm Chia sẻ, chọn K39 Print.",
                    "Xem lại hướng dẫn này trong Cài đặt (góc trên bên phải)."}};

    private int step;

    static boolean seen(Context c) {
        return c.getSharedPreferences("k39", MODE_PRIVATE).getBoolean("intro_seen", false);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Design.useLogo(this);
        if (state != null) step = state.getInt("step");
        show();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("step", step);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        show();
    }

    private void show() {
        LinearLayout screen = Ui.column(this, 0);
        screen.setBackgroundColor(Ui.GROUND);

        LinearLayout head = Ui.row(this);
        head.setBackground(Ui.slash(this, 76, 30));
        head.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 18));
        ImageView logo = new ImageView(this);
        logo.setImageBitmap(Design.logo);
        logo.setContentDescription("Logo K39");
        head.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 56)));
        LinearLayout titles = Ui.column(this, 0);
        titles.setPadding(Ui.dp(this, 14), 0, 0, 0);
        SpannableString name = new SpannableString("K39 PRINT");
        name.setSpan(new ForegroundColorSpan(Ui.RED), 4, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView app = Ui.text(this, "", 27);
        app.setText(name);
        app.setTypeface(Typeface.DEFAULT, Typeface.BOLD_ITALIC);
        titles.addView(app);
        titles.addView(Ui.muted(this, "In mọi thứ, từ mọi nơi", 13));
        head.addView(titles);
        screen.addView(head);

        LinearLayout body = Ui.column(this, 20);
        LinearLayout card = Ui.card(this);
        card.addView(Ui.icon(this, ICONS[step], Ui.RED, 48));
        TextView title = Ui.bold(this, TITLES[step], 23);
        title.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 6));
        card.addView(title);
        for (String line : LINES[step]) {
            TextView t = Ui.text(this, line, 17);
            t.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            card.addView(t);
        }
        if (step == 1) {
            if (Build.VERSION.SDK_INT >= 31) {
                boolean granted = checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                        == PackageManager.PERMISSION_GRANTED;
                Button allow = Ui.button(this, granted ? "Đã cho phép" : "Cho phép Thiết bị ở gần", false,
                        v -> requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, ASK));
                allow.setEnabled(!granted);
                card.addView(allow);
            }
            card.addView(Ui.button(this, "Tìm và chọn máy in tem", false,
                    v -> LabelPicker.show(this, null)));
        }
        body.addView(card);
        TextView count = Ui.muted(this, (step + 1) + " / " + TITLES.length, 14);
        count.setGravity(Gravity.CENTER);
        body.addView(count);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout buttons = Ui.row(this);
        buttons.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 16));
        boolean last = step == TITLES.length - 1;
        Button left = Ui.cell(this, step == 0 ? "Bỏ qua" : "Quay lại", false, v -> {
            if (step == 0) done();
            else go(step - 1);
        });
        buttons.addView(left);
        buttons.addView(Ui.cell(this, last ? "Bắt đầu" : "Tiếp", true, v -> {
            if (last) done();
            else go(step + 1);
        }));
        screen.addView(buttons);
        // Kept in the layout on every screen, so the two buttons above do not move.
        TextView skip = Ui.muted(this, "Bỏ qua hướng dẫn", 14);
        skip.setGravity(Gravity.CENTER);
        skip.setMinHeight(Ui.dp(this, 44));
        skip.setOnClickListener(v -> done());
        skip.setVisibility(step > 0 && !last ? View.VISIBLE : View.INVISIBLE);
        screen.addView(skip);
        setContentView(screen);
    }

    private void go(int to) {
        step = to;
        show();
    }

    private void done() {
        getSharedPreferences("k39", MODE_PRIVATE).edit().putBoolean("intro_seen", true).apply();
        finish();
    }

    @Override
    public void onBackPressed() {
        if (step > 0) go(step - 1);
        else done();
    }
}
