package vn.k39.inzy909;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The K39 look: white tops with red diagonals, navy text, white cards on a light ground, one outline icon set, touch targets of 48dp. */
final class Ui {
    static final int NAVY = Color.parseColor("#1B2044"), NAVY_DEEP = Color.parseColor("#0E1124"),
            RED = Color.parseColor("#D7192A"), RED_DEEP = Color.parseColor("#A9101E"),
            GROUND = Color.parseColor("#F3F4F8"), LINE = Color.parseColor("#DFE2EC"),
            MUTED = Color.parseColor("#555C78"), GREY = Color.parseColor("#ECEEF5"),
            OK = Color.parseColor("#1B7F4B"), WARN = Color.parseColor("#9A5B00");

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable shape(Context c, int color, int radius, int border) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radius));
        if (border != 0) g.setStroke(dp(c, 1), border);
        return g;
    }

    /** A background that darkens under the finger. */
    static Drawable touch(Context c, int color, int radius, int border) {
        return new RippleDrawable(ColorStateList.valueOf(0x331B2044), shape(c, color, radius, border),
                shape(c, Color.WHITE, radius, 0));
    }

    static LinearLayout column(Context c, int pad) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(c, pad), dp(c, pad), dp(c, pad), dp(c, pad));
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = column(c, 14);
        l.setBackground(shape(c, Color.WHITE, 16, LINE));
        l.setLayoutParams(spaced(c, 0, 6));
        return l;
    }

    static LinearLayout.LayoutParams spaced(Context c, int side, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(dp(c, side), dp(c, top), dp(c, side), dp(c, top));
        return p;
    }

    static TextView text(Context c, String s, int sp) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(NAVY);
        return t;
    }

    static TextView muted(Context c, String s, int sp) {
        TextView t = text(c, s, sp);
        t.setTextColor(MUTED);
        return t;
    }

    static TextView bold(Context c, String s, int sp) {
        TextView t = text(c, s, sp);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    static TextView section(Context c, String s) {
        TextView t = bold(c, s, 17);
        t.setPadding(dp(c, 2), dp(c, 14), 0, dp(c, 4));
        return t;
    }

    static Button button(Context c, String s, boolean primary, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(primary ? Color.WHITE : NAVY);
        b.setBackground(touch(c, primary ? RED : GREY, 12, 0));
        b.setStateListAnimator(null);
        b.setMinHeight(dp(c, 50));
        b.setMinimumHeight(dp(c, 50));
        b.setOnClickListener(l);
        b.setLayoutParams(spaced(c, 3, 4));
        return b;
    }

    /** A button that shares a row equally with its neighbours. */
    static Button cell(Context c, String s, boolean primary, View.OnClickListener l) {
        Button b = button(c, s, primary, l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.setMargins(dp(c, 3), dp(c, 4), dp(c, 3), dp(c, 4));
        b.setLayoutParams(p);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(c, 4), 0, dp(c, 4), 0);
        return b;
    }

    static ImageView icon(Context c, int res, int color, int size) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(color));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, size), dp(c, size)));
        return v;
    }

    /** A large home-screen action: icon above a title and one line of explanation. */
    static LinearLayout tile(Context c, int res, String title, String about, boolean primary,
            View.OnClickListener l) {
        LinearLayout t = column(c, 14);
        t.setBackground(touch(c, primary ? RED : Color.WHITE, 16, primary ? 0 : LINE));
        int ink = primary ? Color.WHITE : NAVY;
        t.addView(icon(c, res, primary ? Color.WHITE : RED, 30));
        TextView a = bold(c, title, 17);
        a.setTextColor(ink);
        a.setPadding(0, dp(c, 10), 0, 0);
        t.addView(a);
        TextView b = text(c, about, 13);
        b.setTextColor(primary ? Color.WHITE : MUTED);
        t.addView(b);
        t.setClickable(true);
        t.setFocusable(true);
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
        p.setMargins(dp(c, 5), dp(c, 5), dp(c, 5), dp(c, 5));
        t.setLayoutParams(p);
        return t;
    }

    /** A list line: icon, title, explanation. */
    static LinearLayout item(Context c, int res, String title, String about, View.OnClickListener l) {
        LinearLayout r = row(c);
        r.setBackground(touch(c, Color.WHITE, 14, LINE));
        r.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        r.setMinimumHeight(dp(c, 60));
        r.addView(icon(c, res, RED, 26));
        LinearLayout words = column(c, 0);
        words.setPadding(dp(c, 14), 0, 0, 0);
        words.addView(bold(c, title, 16));
        if (about != null) words.addView(muted(c, about, 13));
        r.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(l);
        r.setLayoutParams(spaced(c, 0, 4));
        return r;
    }

    /** An editor tool: icon over a short name. */
    static LinearLayout tool(Context c, int res, String name, View.OnClickListener l) {
        LinearLayout t = column(c, 2);
        t.setGravity(Gravity.CENTER);
        t.setBackground(touch(c, Color.WHITE, 12, 0));
        t.setMinimumHeight(dp(c, 56));
        t.addView(icon(c, res, NAVY, 24));
        TextView n = text(c, name, 12);
        n.setSingleLine(true);
        n.setGravity(Gravity.CENTER);
        t.addView(n);
        t.setContentDescription(name);
        t.setClickable(true);
        t.setFocusable(true);
        t.setOnClickListener(l);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        return t;
    }

    /**
     * The top of a screen: white, closed by two slanted red strokes on the right (the "K" diagonal of the K39
     * look) and a thin red-to-white line underneath. The right-hand block is {@code width} dp wide at the top.
     */
    static Drawable slash(Context c, int width, int slant) {
        final float w = dp(c, width), s = dp(c, slant), gap = dp(c, 7), thin = dp(c, 6), line = dp(c, 3);
        return new Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(Canvas canvas) {
                float right = getBounds().right, bottom = getBounds().bottom;
                canvas.drawColor(Color.WHITE);
                p.setShader(new LinearGradient(right - w, 0, right, bottom, RED, RED_DEEP, Shader.TileMode.CLAMP));
                Path block = new Path();
                block.moveTo(right - w + s, 0);
                block.lineTo(right, 0);
                block.lineTo(right, bottom);
                block.lineTo(right - w, bottom);
                block.close();
                canvas.drawPath(block, p);
                Path stroke = new Path();
                stroke.moveTo(right - w + s - gap - thin, 0);
                stroke.lineTo(right - w + s - gap, 0);
                stroke.lineTo(right - w - gap, bottom);
                stroke.lineTo(right - w - gap - thin, bottom);
                stroke.close();
                canvas.drawPath(stroke, p);
                p.setShader(new LinearGradient(0, 0, right - w, 0, 0x00D7192A, RED, Shader.TileMode.CLAMP));
                canvas.drawRect(0, bottom - line, right - w - gap, bottom, p);
            }

            @Override
            public void setAlpha(int alpha) {
            }

            @Override
            public void setColorFilter(ColorFilter filter) {
            }

            @Override
            public int getOpacity() {
                return PixelFormat.OPAQUE;
            }
        };
    }

    /** The bar at the top of the inner screens. */
    static LinearLayout bar(Activity a, String title, View.OnClickListener back) {
        LinearLayout bar = row(a);
        bar.setBackground(slash(a, 44, 18));
        bar.setMinimumHeight(dp(a, 56));
        ImageButton b = new ImageButton(a);
        b.setImageResource(R.drawable.ic_back);
        b.setImageTintList(ColorStateList.valueOf(RED));
        b.setBackground(touch(a, Color.WHITE, 24, 0));
        b.setContentDescription("Quay lại");
        b.setOnClickListener(back);
        bar.addView(b, new LinearLayout.LayoutParams(dp(a, 52), dp(a, 52)));
        TextView t = bold(a, title, 19);
        t.setPadding(dp(a, 6), 0, dp(a, 66), 0);
        bar.addView(t);
        return bar;
    }

    /** A form line that can be typed or filled by scanning a code. */
    static EditText scanField(Activity a, LinearLayout into, String label) {
        into.addView(muted(a, label, 14));
        LinearLayout r = row(a);
        EditText e = new EditText(a);
        e.setTextColor(NAVY);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        r.addView(e, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton b = new ImageButton(a);
        b.setImageResource(R.drawable.ic_scan);
        b.setImageTintList(ColorStateList.valueOf(RED));
        b.setBackground(touch(a, Color.WHITE, 24, 0));
        b.setContentDescription("Quét mã để điền " + label);
        b.setOnClickListener(v -> ScanActivity.start(a, e::setText));
        r.addView(b, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));
        into.addView(r);
        return e;
    }

    static CheckBox check(Context c, String s, boolean on) {
        CheckBox b = new CheckBox(c);
        b.setText(s);
        b.setTextSize(15);
        b.setTextColor(NAVY);
        b.setChecked(on);
        b.setMinHeight(dp(c, 44));
        b.setButtonTintList(ColorStateList.valueOf(NAVY));
        return b;
    }

    static EditText number(Context c, LinearLayout into, String label, String value, boolean decimal) {
        EditText e = field(c, into, label, value);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | (decimal ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
        return e;
    }

    static EditText field(Context c, LinearLayout into, String label, String value) {
        into.addView(muted(c, label, 14));
        EditText e = new EditText(c);
        e.setText(value);
        e.setTextColor(NAVY);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        into.addView(e);
        return e;
    }

    static int parse(EditText e, int fallback) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (NumberFormatException x) {
            return fallback;
        }
    }

    static void tell(Activity a, String message) {
        if (!a.isFinishing()) new AlertDialog.Builder(a).setMessage(message).setPositiveButton("Đóng", null).show();
    }
}
