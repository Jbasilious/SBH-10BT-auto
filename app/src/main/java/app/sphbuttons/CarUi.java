package app.sphbuttons;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Building blocks for the car screen and car bar: dark, high-contrast, large touch targets.
 * Every color is set explicitly so the look does not depend on the phone maker's theme.
 */
final class CarUi {
    private CarUi() {}

    static final int BG = 0xFF0B0E12;
    static final int SURFACE = 0xFF161B22;
    static final int SURFACE2 = 0xFF232B36;
    static final int TEXT = 0xFFF2F4F7;
    static final int DIM = 0xFF9AA4B2;
    static final int ACCENT = 0xFF2FD4A7;
    static final int ON_ACCENT = 0xFF04241C;
    static final int ACCENT_SOFT = 0xFF123A31;
    static final int BADGE = 0xFFFF6B6B;

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(bold ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.SANS_SERIF);
        t.setIncludeFontPadding(true);
        return t;
    }

    static TextView lines(TextView t, int max) {
        if (max == 1) t.setSingleLine(true);
        else t.setMaxLines(max);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static GradientDrawable oval(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    /** Background with a touch ripple. */
    static Drawable pressable(Drawable content, Drawable mask) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, mask);
    }

    static ImageView icon(Context c, int res, int color, int sizeDp) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(color));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return v;
    }

    /** A round icon button. */
    static FrameLayout circleButton(Context c, int res, int sizeDp, int bg, int fg, String label, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(pressable(oval(bg), oval(0xFFFFFFFF)));
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        ImageView i = new ImageView(c);
        i.setImageResource(res);
        i.setImageTintList(ColorStateList.valueOf(fg));
        int is = Math.round(sizeDp * 0.5f);
        f.addView(i, new FrameLayout.LayoutParams(dp(c, is), dp(c, is), Gravity.CENTER));
        f.setContentDescription(label);
        f.setOnClickListener(l);
        f.setClickable(true);
        f.setFocusable(true);
        return f;
    }

    /** A rounded button with an icon and a label. */
    static LinearLayout pill(Context c, int res, String label, boolean primary, View.OnClickListener l) {
        LinearLayout p = new LinearLayout(c);
        p.setOrientation(LinearLayout.HORIZONTAL);
        p.setGravity(Gravity.CENTER_VERTICAL);
        int r = dp(c, 28);
        p.setBackground(pressable(round(primary ? ACCENT : SURFACE2, r), round(0xFFFFFFFF, r)));
        p.setMinimumHeight(dp(c, 56));
        p.setPadding(dp(c, 18), dp(c, 8), dp(c, 22), dp(c, 8));
        int fg = primary ? ON_ACCENT : TEXT;
        if (res != 0) {
            ImageView i = icon(c, res, fg, 24);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) i.getLayoutParams();
            lp.rightMargin = dp(c, 10);
            p.addView(i);
        }
        TextView t = lines(text(c, label, 17, fg, true), 1);
        p.addView(t);
        p.setContentDescription(label);
        p.setOnClickListener(l);
        p.setClickable(true);
        p.setFocusable(true);
        return p;
    }

    /** A rounded panel. */
    static LinearLayout card(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(SURFACE, dp(c, 20)));
        int p = dp(c, 16);
        card.setPadding(p, p, p, p);
        return card;
    }

    /** A card's small heading with an icon. */
    static LinearLayout cardHeader(Context c, int res, String label) {
        LinearLayout h = new LinearLayout(c);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        ImageView i = icon(c, res, DIM, 18);
        ((LinearLayout.LayoutParams) i.getLayoutParams()).rightMargin = dp(c, 8);
        h.addView(i);
        h.addView(text(c, label, 14, DIM, true));
        h.setPadding(0, 0, 0, dp(c, 10));
        return h;
    }

    /** A circle with a contact's first letter. */
    static TextView avatar(Context c, String name, int sizeDp) {
        String n = name == null ? "" : name.trim();
        String letter = n.isEmpty() ? "?" : n.substring(0, n.offsetByCodePoints(0, 1)).toUpperCase();
        int[] colors = {0xFF5C6BC0, 0xFF26A69A, 0xFFEF6C00, 0xFF8E24AA, 0xFF43A047, 0xFF1E88E5, 0xFFD81B60};
        TextView t = text(c, letter, sizeDp * 0.42f, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(oval(colors[Math.abs(n.hashCode()) % colors.length]));
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return t;
    }

    static Drawable appIcon(Context c, String pkg) {
        try {
            return c.getPackageManager().getApplicationIcon(pkg);
        } catch (Exception e) {
            return null;
        }
    }

    static String appLabel(Context c, String pkg) {
        try {
            return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    static View space(Context c, int wDp, int hDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, wDp), dp(c, hDp)));
        return v;
    }

    /** Share of a row's width (height wraps) or of a column's height (width fills). */
    static LinearLayout.LayoutParams weight(float w, boolean horizontal) {
        return horizontal
                ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, w);
    }

    /** Share of a row's width, full height (for side-by-side columns). */
    static LinearLayout.LayoutParams fill(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, w);
    }

    /** Lays buttons out in rows of equal-width cells, so none end up off screen. */
    static LinearLayout grid(Context c, int perRow, View... items) {
        LinearLayout g = new LinearLayout(c);
        g.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        int m = dp(c, 5);
        int n = 0;
        for (View v : items) {
            if (v == null) continue;
            if (n % perRow == 0) {
                row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL);
                g.addView(row, matchWidth());
            }
            if (v instanceof LinearLayout) {
                ((LinearLayout) v).setGravity(Gravity.CENTER);
                v.setPadding(dp(c, 12), v.getPaddingTop(), dp(c, 12), v.getPaddingBottom());
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.setMargins(m, m, m, m);
            row.addView(v, lp);
            n++;
        }
        return g;
    }

    static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
