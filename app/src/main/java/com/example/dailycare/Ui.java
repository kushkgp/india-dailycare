package com.example.dailycare;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The look of the app: cards, buttons, badges and spacing, all in one place. */
final class Ui {
    private final Context c;

    Ui(Context c) {
        this.c = c;
    }

    int dp(int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    int color(int res) {
        return c.getColor(res);
    }

    GradientDrawable shape(int fillRes, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color(fillRes));
        d.setCornerRadius(dp(radius));
        return d;
    }

    GradientDrawable outlined(int fillRes, int strokeRes, int radius) {
        GradientDrawable d = shape(fillRes, radius);
        d.setStroke(dp(1), color(strokeRes));
        return d;
    }

    /** Adds the touch ripple to a background. */
    Drawable touchable(Drawable background) {
        return new RippleDrawable(ColorStateList.valueOf(color(R.color.ripple)), background, null);
    }

    static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    LinearLayout.LayoutParams spaced(int top) {
        LinearLayout.LayoutParams p = wide();
        p.topMargin = dp(top);
        return p;
    }

    TextView text(String s, int sp, int colorRes, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color(colorRes));
        t.setLineSpacing(0, 1.12f);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout card() {
        LinearLayout l = column();
        l.setBackground(shape(R.color.surface, 20));
        l.setPadding(dp(16), dp(16), dp(16), dp(16));
        l.setElevation(dp(1));
        return l;
    }

    ImageView icon(int drawable, int tintRes) {
        ImageView i = new ImageView(c);
        i.setImageResource(drawable);
        i.setColorFilter(color(tintRes));
        return i;
    }

    /** An icon inside a soft coloured circle. */
    ImageView badge(int drawable, int tintRes, int fillRes) {
        ImageView i = icon(drawable, tintRes);
        GradientDrawable circle = shape(fillRes, 0);
        circle.setShape(GradientDrawable.OVAL);
        i.setBackground(circle);
        i.setPadding(dp(10), dp(10), dp(10), dp(10));
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(46), dp(46)));
        return i;
    }

    TextView pill(String label, int textRes, int fillRes) {
        TextView t = text(label, 14, textRes, true);
        t.setBackground(shape(fillRes, 14));
        t.setPadding(dp(12), dp(4), dp(12), dp(4));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private Button baseButton(String label, int textRes, Drawable background, View.OnClickListener action) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setTextColor(color(textRes));
        b.setBackground(touchable(background));
        b.setStateListAnimator(null);
        b.setMinHeight(dp(54));
        b.setMinimumHeight(dp(54));
        b.setPadding(dp(16), dp(8), dp(16), dp(8));
        b.setOnClickListener(action);
        return b;
    }

    Button primary(String label, View.OnClickListener action) {
        return baseButton(label, R.color.on_primary, shape(R.color.primary, 16), action);
    }

    Button secondary(String label, View.OnClickListener action) {
        return baseButton(label, R.color.primary, outlined(R.color.surface, R.color.line, 16), action);
    }

    Button danger(String label, View.OnClickListener action) {
        return baseButton(label, R.color.danger, shape(R.color.danger_bg, 16), action);
    }
}
