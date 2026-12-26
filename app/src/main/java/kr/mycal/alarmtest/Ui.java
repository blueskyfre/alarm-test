package kr.mycal.alarmtest;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 화면을 그릴 때 함께 쓰는 색과 부품. */
final class Ui {
    final Context c;
    final int ground, card, line, ink, sub, bar, primary, tint, onTint, danger, onDanger, ok, warn;

    Ui(Context c) {
        this.c = c;
        boolean dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        ground = dark ? 0xFF141C2A : 0xFFE6EBF3;
        card = dark ? 0xFF1F2A3C : 0xFFFFFFFF;
        line = dark ? 0xFF3A4A63 : 0xFFCBD5E3;
        ink = dark ? 0xFFE8EDF5 : 0xFF1E293B;
        sub = dark ? 0xFFB4C0D2 : 0xFF475569;
        bar = dark ? 0xFF0E1624 : 0xFF22344F;
        primary = dark ? 0xFF3D6CC6 : 0xFF2A55A3;
        tint = dark ? 0xFF2F4568 : 0xFFD5E0F2;
        onTint = dark ? 0xFFDCE8FD : 0xFF1B3C78;
        danger = dark ? 0xFF6B2E2B : 0xFFF3D3D0;
        onDanger = dark ? 0xFFFFD5D1 : 0xFF8C1D18;
        ok = dark ? 0xFF9DBDF5 : 0xFF2A55A3;
        warn = dark ? 0xFFFF9C94 : 0xFFB3261E;
    }

    int dp(float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    GradientDrawable box(int color, int radius, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.15f);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    Button button(String s, int bg, int fg, View.OnClickListener onClick) {
        Button b = new Button(c);
        b.setText(s);
        b.setTextSize(15);
        b.setTextColor(fg);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(46));
        b.setMinimumHeight(dp(46));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), box(bg, 8, 0), null));
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setOnClickListener(onClick);
        return b;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout card(String title) {
        LinearLayout l = column();
        l.setBackground(box(card, 12, line));
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        l.addView(text(title, 17, ink, true));
        return l;
    }

    static LinearLayout.LayoutParams wrap(int left, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(left, top, 0, 0);
        return p;
    }

    static LinearLayout.LayoutParams full(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, top, 0, 0);
        return p;
    }

    static LinearLayout.LayoutParams grow() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
    }
}
