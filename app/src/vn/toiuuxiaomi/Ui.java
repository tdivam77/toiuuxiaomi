package vn.toiuuxiaomi;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;

/** The few pieces every screen is built from. */
final class Ui {
    private Ui() { }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static GradientDrawable round(Context c, int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c.getColor(color));
        g.setCornerRadius(dp(c, radius));
        return g;
    }

    /** Shows a touch. shape is what lies underneath, or null when the parent already has a background. */
    static Drawable press(Context c, Drawable shape) {
        return new RippleDrawable(ColorStateList.valueOf(0x22808080), shape, shape != null ? null : new android.graphics.drawable.ColorDrawable(-1));
    }

    static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(c.getColor(color));
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    static ImageView icon(Context c, int res, int color) {
        ImageView i = new ImageView(c);
        i.setImageResource(res);
        i.setImageTintList(ColorStateList.valueOf(c.getColor(color)));
        i.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        return i;
    }

    static LinearLayout box(Context c, boolean vertical) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        if (!vertical) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = box(c, true);
        l.setBackground(round(c, R.color.card, 20));
        l.setClipToOutline(true);
        return l;
    }

    static LinearLayout.LayoutParams size(Context c, float w, float h) {
        return new LinearLayout.LayoutParams(w > 0 ? dp(c, w) : (int) w, h > 0 ? dp(c, h) : (int) h);
    }

    static final int FILL = LinearLayout.LayoutParams.MATCH_PARENT, WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;

    /** A tinted icon, a title with one line of explanation, and something at the end such as a switch. */
    static LinearLayout row(Context c, int icon, int title, int sub, View end) {
        LinearLayout r = box(c, false), t = box(c, true);
        r.setMinimumHeight(dp(c, 68));
        r.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        r.setBackground(press(c, null));
        ImageView i = icon(c, icon, R.color.accent);
        i.setBackground(round(c, R.color.tint, 12));
        i.setPadding(dp(c, 9), dp(c, 9), dp(c, 9), dp(c, 9));
        r.addView(i, size(c, 40, 40));
        t.setPadding(dp(c, 14), 0, dp(c, 12), 0);
        t.addView(text(c, c.getString(title), 16, R.color.text, false));
        TextView s = text(c, c.getString(sub), 13, R.color.sub, false);
        s.setPadding(0, dp(c, 2), 0, 0);
        t.addView(s);
        r.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1));
        r.addView(end);
        return r;
    }

    static View chevron(Context c) {
        View v = icon(c, R.drawable.ic_chevron, R.color.sub);
        v.setLayoutParams(size(c, 20, 20));
        return v;
    }

    /** The whole row takes the touch, so the switch itself only shows the state. */
    static Switch toggle(Context c) {
        Switch w = new Switch(c);
        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(-1);
        // The clear edge keeps the knob inside the track; an inset would make Switch shrink the track instead.
        thumb.setSize(dp(c, 28), dp(c, 28));
        thumb.setStroke(dp(c, 8), 0);
        w.setThumbDrawable(thumb);
        w.setThumbTintList(null);
        StateListDrawable track = new StateListDrawable();
        for (int on = 1; on >= 0; on--) {
            GradientDrawable g = round(c, on == 1 ? R.color.accent : R.color.track, 14);
            g.setSize(dp(c, 48), dp(c, 28));
            track.addState(on == 1 ? new int[]{android.R.attr.state_checked} : new int[0], g);
        }
        w.setTrackDrawable(track);
        w.setTrackTintList(null);
        w.setSwitchMinWidth(dp(c, 48));
        w.setShowText(false);
        w.setBackground(null);
        w.setClickable(false);
        w.setFocusable(false);
        return w;
    }

    /** Icon, name, one more line and a tick box; every list of apps uses it. */
    static LinearLayout appRow(Context c) {
        LinearLayout r = box(c, false), t = box(c, true);
        r.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
        r.addView(new ImageView(c), size(c, 42, 42));
        t.setPadding(dp(c, 14), 0, dp(c, 8), 0);
        t.addView(text(c, "", 16, R.color.text, false));
        TextView s = text(c, "", 13, R.color.sub, false);
        s.setSingleLine();
        s.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        t.addView(s);
        r.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1));
        android.widget.CheckBox b = new android.widget.CheckBox(c);
        b.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{c.getColor(R.color.accent), c.getColor(R.color.sub)}));
        b.setClickable(false);
        b.setFocusable(false);
        r.addView(b);
        return r;
    }

    static ListView list(Context c) {
        ListView l = new ListView(c);
        l.setDivider(null);
        l.setVerticalScrollBarEnabled(false);
        l.setSelector(press(c, null));
        return l;
    }

    static EditText field(Context c, int hint, int color) {
        EditText q = new EditText(c);
        q.setHint(hint);
        q.setSingleLine();
        q.setTextSize(16);
        q.setTextColor(c.getColor(R.color.text));
        q.setHintTextColor(c.getColor(R.color.sub));
        q.setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
        q.setBackground(round(c, color, 24));
        return q;
    }

    /** Loads app icons beside the screen, so that scrolling never waits for them. */
    static final class Icons {
        private final java.util.Map<String, Drawable> have = new java.util.HashMap<>();
        private final java.util.concurrent.ExecutorService loader = java.util.concurrent.Executors.newFixedThreadPool(2);

        void into(ImageView v, android.content.pm.ApplicationInfo a) {
            v.setTag(a.packageName);
            v.setImageDrawable(have.get(a.packageName));
            if (have.containsKey(a.packageName) || loader.isShutdown()) return;
            android.content.pm.PackageManager pm = v.getContext().getPackageManager();
            loader.execute(() -> {
                Drawable d = a.loadIcon(pm);
                v.post(() -> {
                    have.put(a.packageName, d);
                    if (a.packageName.equals(v.getTag())) v.setImageDrawable(d);
                });
            });
        }

        void close() { loader.shutdownNow(); }
    }

    static TextView pill(Context c, int label) {
        TextView b = text(c, c.getString(label), 15, R.color.accent, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 20), dp(c, 10), dp(c, 20), dp(c, 10));
        b.setBackground(press(c, round(c, R.color.tint, 22)));
        return b;
    }
}
