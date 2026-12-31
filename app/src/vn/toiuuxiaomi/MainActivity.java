package vn.toiuuxiaomi;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.View;
import android.view.WindowInsets;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class MainActivity extends Activity {
    /** Removing these can stop the phone from booting or from calling, so they are never offered. */
    private static final Set<String> PROTECTED = new HashSet<>(java.util.Arrays.asList(
            "android", "com.miui.home", "com.miui.securitycenter", "com.miui.securitycore", "com.xiaomi.finddevice",
            "com.miui.core", "com.miui.system", "com.miui.rom", "com.lbe.security.miui", "com.miui.packageinstaller",
            "com.android.thememanager", "com.miui.powerkeeper", "com.xiaomi.account", "com.miui.cloudservice",
            "com.xiaomi.xmsf", "com.miui.notification", "com.miui.miwallpaper", "com.android.updater",
            "com.google.android.gms", "com.google.android.gsf", "com.google.android.webview", "com.miui.aod",
            "com.xiaomi.simactivate.service", "com.xiaomi.phone", "com.miui.contentcatcher", "com.xiaomi.bluetooth"));
    private static final String[] REMOVABLE_SYSTEM = {"com.miui.", "com.xiaomi.", "com.mi.", "com.mipay.", "com.duokan.",
            "com.mfashiongallery.", "com.android.browser", "com.android.quicksearchbox"};

    /** Shared, because applying a theme makes Android build this screen again while the work goes on. */
    private static final java.util.concurrent.atomic.AtomicInteger tasks = new java.util.concurrent.atomic.AtomicInteger();
    private static volatile CharSequence doing;
    private static MainActivity shown;
    /** In front, or still finishing something. */
    static boolean busy() { return shown != null && (!shown.stopped || shown.tasks.get() > 0); }

    private ScrollView main;
    private TextView title, detail, act, dev, anim, allowed;
    private ImageView sign;
    private View busy;
    private boolean connected;
    /** Rows that can do nothing without the shell. */
    private final List<View> shell = new ArrayList<>();
    private final java.util.Map<String, Switch> switches = new java.util.LinkedHashMap<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        shown = this;
        KeepJob.schedule(this);
        Strip.sync(this);
        build();
        setContentView(main);
        connect();
        if (!Link.prefs(this).contains("lang")) language();
        else if (Setup.granted(this) && !Link.prefs(this).contains("guided")) guide();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (shown == this) shown = null;
    }

    /** Leaving the app closes the shell connection, unless something is still running. */
    @Override protected void onStop() {
        super.onStop();
        stopped = true;
        close();
    }

    private int dp(int v) { return Ui.dp(this, v); }

    private void build() {
        LinearLayout root = Ui.box(this, true);
        main = new ScrollView(this);
        main.setVerticalScrollBarEnabled(false);
        main.addView(root);
        main.setOnApplyWindowInsetsListener((x, i) -> {
            android.graphics.Insets s = i.getInsets(WindowInsets.Type.systemBars());
            x.setPadding(0, s.top, 0, 0);
            root.setPadding(dp(16), dp(20), dp(16), dp(24) + s.bottom);
            return i;
        });
        TextView name = Ui.text(this, getString(R.string.app), 30, R.color.text, true);
        name.setPadding(dp(8), dp(8), 0, dp(16));
        root.addView(name);
        root.addView(status());

        LinearLayout c = section(root, R.string.gestures);
        toggle(c, R.drawable.ic_lens, R.string.nav, R.string.lens, "nav");
        toggle(c, R.drawable.ic_power, R.string.power, R.string.lens, "power");

        c = section(root, R.string.keep);
        toggle(c, R.drawable.ic_bell, R.string.fcm, R.string.fcm_sub, "fcm");
        row(c, R.drawable.ic_checks, R.string.push_apps, R.string.push_sub, v -> new Thread(this::pushApps).start());

        allowed = Ui.text(this, "", 15, R.color.accent, true);
        LinearLayout al = Ui.row(this, R.drawable.ic_check, R.string.allow, R.string.allow_sub, allowed);
        al.setOnClickListener(v -> work(getString(R.string.allow), () -> {
            ask("ping", 3000);
            String r = Link.allow(this);
            int all = Link.notifying(this, false).size(), left = Link.notifying(this, true).size();
            return !"ok".equals(r) ? r : "=" + (left == 0 ? getString(R.string.allow_all, all) : getString(R.string.allow_done, all - left, all));
        }));
        shell.add(al);
        add(c, al);

        c = section(root, R.string.language);
        LinearLayout la = Ui.row(this, R.drawable.ic_globe, R.string.app_lang, R.string.app_lang_now, Ui.chevron(this));
        la.setOnClickListener(v -> language());
        add(c, la);
        toggle(c, R.drawable.ic_globe, R.string.locale, R.string.lang_sub, "locale");
        row(c, R.drawable.ic_palette, R.string.merge, R.string.merge_sub, v -> choose(R.string.merge, "merge", "mtz"));
        row(c, R.drawable.ic_refresh, R.string.apply, R.string.apply_sub, v -> work(getString(R.string.apply), this::again));
        row(c, R.drawable.ic_folder, R.string.pack, R.string.pack_sub, v -> choose(R.string.pack, "pack", "mtz"));

        c = section(root, R.string.look);
        row(c, R.drawable.ic_font, R.string.font, R.string.font_sub, v -> fonts());

        c = section(root, R.string.optimize);
        row(c, R.drawable.ic_broom, R.string.trim, R.string.trim_sub, v -> work(getString(R.string.trim),
                () -> sh("pm trim-caches 999G >/dev/null 2>&1 && echo ok || echo trim-caches")));
        row(c, R.drawable.ic_bolt, R.string.compile, R.string.compile_sub, v -> work(getString(R.string.compile),
                () -> sh("cmd package compile -m speed-profile -a >/dev/null 2>&1 && echo ok || echo compile")));
        anim = Ui.text(this, "", 15, R.color.accent, true);
        LinearLayout a = Ui.row(this, R.drawable.ic_fast, R.string.anim, R.string.anim_sub, anim);
        a.setOnClickListener(v -> {
            float cur = speed(), next = cur > 0.9f ? 0.75f : cur > 0.6f ? 0.5f : 1f;
            for (String k : new String[]{"animator_duration_scale", "transition_animation_scale", "window_animation_scale"})
                android.provider.Settings.Global.putFloat(getContentResolver(), k, next);
            anim.setText(next + "x");
        });
        add(c, a);

        c = section(root, R.string.apps);
        row(c, R.drawable.ic_folder, R.string.home, R.string.home_sub, v -> look(null));
        row(c, R.drawable.ic_trash, R.string.junk, R.string.junk_sub, v -> apps(true));
        row(c, R.drawable.ic_apps, R.string.apps_open, R.string.apps_sub, v -> apps(false));

        c = section(root, R.string.support);
        LinearLayout gu = Ui.row(this, R.drawable.ic_help, R.string.guide, R.string.guide_sub, Ui.chevron(this));
        gu.setOnClickListener(v -> guide());
        add(c, gu);
        LinearLayout z = Ui.row(this, R.drawable.ic_chat, R.string.zalo, R.string.zalo_sub, Ui.chevron(this));
        z.setOnClickListener(v -> startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://zalo.me/0397749770"))));
        add(c, z);
        LinearLayout g = Ui.row(this, R.drawable.ic_heart, R.string.donate, R.string.donate_sub, Ui.chevron(this));
        g.setOnClickListener(v -> donate());
        add(c, g);
        LinearLayout pp = Ui.row(this, R.drawable.ic_heart, R.string.paypal, R.string.mail, Ui.chevron(this));
        pp.setOnClickListener(v -> {
            copy(getString(R.string.mail), R.string.paypal_copied);
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(
                    "https://www.paypal.com/cgi-bin/webscr?cmd=_donations&currency_code=USD&business=" + android.net.Uri.encode(getString(R.string.mail)))));
        });
        add(c, pp);
        LinearLayout bn = Ui.row(this, R.drawable.ic_heart, R.string.binance, R.string.mail, Ui.chevron(this));
        bn.setOnClickListener(v -> {
            copy(getString(R.string.mail), R.string.binance_copied);
            android.content.Intent i = getPackageManager().getLaunchIntentForPackage("com.binance.dev");
            if (i != null) startActivity(i);
        });
        add(c, bn);

        LinearLayout up = Ui.row(this, R.drawable.ic_refresh, R.string.update, R.string.update_sub, Ui.chevron(this));
        up.setOnClickListener(v -> new Thread(() -> {
            String n = Update.newer(this);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (n == null || n.isEmpty()) Toast.makeText(this, n == null ? getString(R.string.update_failed) : getString(R.string.update_none, Update.mine(this)), Toast.LENGTH_LONG).show();
                else new AlertDialog.Builder(this).setTitle(getString(R.string.update_new, n)).setMessage(R.string.update_get)
                        .setPositiveButton(R.string.update_ok, (d, w) -> startActivity(Update.GET)).setNegativeButton(R.string.cancel, null).show();
            });
        }).start());
        add(c, up);

        TextView credits = Ui.text(this, getString(R.string.credits), 12, R.color.sub, false);
        credits.setPadding(dp(8), dp(24), dp(8), 0);
        root.addView(credits);
    }

    private float speed() { return android.provider.Settings.Global.getFloat(getContentResolver(), "animator_duration_scale", 1f); }

    private View status() {
        LinearLayout card = Ui.card(this), line = Ui.box(this, false), words = Ui.box(this, true);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        android.widget.FrameLayout f = new android.widget.FrameLayout(this);
        sign = Ui.icon(this, R.drawable.ic_check, R.color.accent);
        sign.setPadding(dp(10), dp(10), dp(10), dp(10));
        f.addView(sign);
        android.widget.ProgressBar p = new android.widget.ProgressBar(this);
        p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.accent)));
        p.setPadding(dp(6), dp(6), dp(6), dp(6));
        f.addView(busy = p);
        line.addView(f, Ui.size(this, 44, 44));
        words.setPadding(dp(14), 0, 0, 0);
        words.addView(title = Ui.text(this, "", 18, R.color.text, true));
        words.addView(detail = Ui.text(this, "", 14, R.color.sub, false));
        line.addView(words, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        card.addView(line);
        LinearLayout.LayoutParams l = Ui.size(this, Ui.FILL, Ui.WRAP);
        l.topMargin = dp(14);
        card.addView(act = Ui.pill(this, R.string.start), l);
        // Bank apps mind Developer options, and nothing here needs them once the phone is set up.
        card.addView(dev = Ui.pill(this, R.string.dev_off), l);
        dev.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(R.string.dev_off).setMessage(getResources().getStringArray(R.array.guide)[6])
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.dev_off_go, (d, w) -> new Thread(() -> {
                    String r;
                    try { Link.devOff(this); r = getString(R.string.done); } catch (SecurityException e) { r = getString(R.string.setup_title); }
                    // Anything but "ok", or the screen would connect again at once.
                    why = "off";
                    String t = r;
                    runOnUiThread(() -> { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); show(null); });
                }).start()).show());
        return card;
    }

    /** Says what is going on, and offers the one thing that helps when something is wrong. */
    private void state() {
        CharSequence job = doing;
        boolean wait = job != null || why == null, setup = "not set up".equals(why), gone = connected && Link.gone(this), bad = !wait && (!connected || gone);
        busy.setVisibility(wait ? View.VISIBLE : View.GONE);
        sign.setVisibility(wait ? View.GONE : View.VISIBLE);
        sign.setImageResource(bad ? R.drawable.ic_alert : R.drawable.ic_check);
        sign.setImageTintList(android.content.res.ColorStateList.valueOf(getColor(bad ? R.color.warn : R.color.accent)));
        sign.setBackground(Ui.round(this, R.color.tint, 22));
        title.setText(job != null ? getString(R.string.working) : wait ? getString(R.string.connecting) : setup ? getString(R.string.setup_title)
                : !connected ? getString(R.string.off_title) : gone ? getString(R.string.vi_gone) : getString(R.string.status_on));
        detail.setText(job != null ? job : wait ? getString(R.string.connecting_sub) : setup ? getString(Setup.step(this))
                : !connected ? getString(R.string.status_off) : gone ? getString(R.string.vi_gone_sub) : getString(R.string.ready_sub));
        act.setVisibility(bad ? View.VISIBLE : View.GONE);
        dev.setVisibility(!wait && !setup && android.provider.Settings.Global.getInt(getContentResolver(), "development_settings_enabled", 0) == 1 ? View.VISIBLE : View.GONE);
        // Coming back from the settings page connects again by itself.
        String page = "no wifi".equals(why) ? android.provider.Settings.ACTION_WIFI_SETTINGS : !"no wireless debugging".equals(why) ? null
                : android.provider.Settings.Global.getInt(getContentResolver(), "development_settings_enabled", 0) == 1
                ? android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS : android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS;
        act.setText(connected ? R.string.apply : setup ? R.string.setup_go : page != null ? R.string.open_settings : R.string.start);
        act.setOnClickListener(v -> { if (connected) work(getString(R.string.apply), this::again); else if (setup) Setup.next(this); else if (page != null) startActivity(new android.content.Intent(page)); else connect(); });
        for (View v : shell) {
            v.setEnabled(connected || why == null);
            v.setAlpha(v.isEnabled() ? 1f : 0.45f);
        }
    }

    /** Most settings need the shell, so start it without asking for a tap. */
    private void connect() {
        why = null;
        for (java.util.Map.Entry<String, Switch> e : switches.entrySet()) if (!connected) e.getValue().setChecked(Link.on(this, e.getKey()));
        anim.setText(speed() + "x");
        state();
        tasks.incrementAndGet();
        new Thread(() -> {
            String r = "";
            try {
                r = Link.ensure(this);
                if (r.equals("not set up") && Setup.again(this)) r = Link.ensure(this);
                if (r.equals("ok") && Link.prefs(this).getBoolean("fresh", false)) {
                    android.util.Log.i("ToiUuXiaomi", "first repair: " + Link.repair(this));
                    Link.prefs(this).edit().remove("fresh").commit();
                }
                // An update can cost the app its autostart and the strip its place on the screen; the helper gives them back.
                if (r.equals("ok") && Link.ask(this, "guard", 30_000) != null) Strip.sync(this);
            } finally { why = r; tasks.decrementAndGet(); }
            refresh();
            if (stopped) close();
        }).start();
    }

    private static boolean ownTried;
    private volatile boolean stopped;
    /** What connecting ended with; null while it goes on. */
    private volatile String why;

    @Override protected void onStart() {
        super.onStart();
        boolean back = stopped;
        stopped = false;
        if (back) connect();
    }

    /** The questions of the system lie over this screen without stopping it. */
    @Override protected void onResume() {
        super.onResume();
        if ("not set up".equals(why)) state();
    }

    @Override public void onRequestPermissionsResult(int what, String[] names, int[] results) {
        if (what == Setup.EYE && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) Setup.next(this);
    }

    @Override protected void onActivityResult(int what, int result, android.content.Intent data) {
        if (what == Setup.EYE) Setup.answered(this, result, data);
    }

    private void close() {
        // While a theme is applied this screen is built again; the old one must not cut off the new one.
        if (tasks.get() == 0 && !isChangingConfigurations() && (shown == null || shown.stopped)) new Thread(() -> { Link.ask(this, "stop", 2000); Link.release(this); }).start();
    }

    private void refresh() {
        new Thread(() -> {
            String conf = Link.ask(this, "get", 3000);
            if (conf == null && "ok".equals(why) && "ok".equals(Link.ensure(this))) conf = Link.ask(this, "get", 3000);
            String now = conf;
            int all = Link.notifying(this, false).size(), left = Link.notifying(this, true).size();
            runOnUiThread(() -> { allowed.setText(all - left + "/" + all); show(now); });
        }).start();
    }

    private void show(String conf) {
        connected = conf != null;
        // Only the helper knows this one; remember it, so that the switch is right from the first moment next time.
        if (connected) Link.prefs(this).edit().putBoolean("locale", conf.contains("locale=1")).apply();
        for (java.util.Map.Entry<String, Switch> e : switches.entrySet())
            e.getValue().setChecked(conf == null || e.getKey().equals("nav") ? Link.on(this, e.getKey()) : conf.contains(e.getKey() + "=1"));
        state();
        if (connected && doing == null && getIntent().getBooleanExtra("again", false) && Link.gone(this)) {
            getIntent().removeExtra("again");
            work(getString(R.string.apply), this::again);
        }
        // A pack that came with the app goes on by itself, but it is Vietnamese, so only for people who use the app in that language.
        if (connected && doing == null && !stopped && !ownTried && conf.contains("ownNew=1") && getResources().getConfiguration().getLocales().get(0).getLanguage().equals("vi")) {
            ownTried = true;
            work(getString(R.string.apply), this::again);
        }
        if ("no wifi".equals(why) && doing == null && !stopped && getIntent().getBooleanExtra("again", false) && Link.gone(this)) {
            getIntent().removeExtra("again");
            work(getString(R.string.apply), () -> { String r = Link.direct(this); return r.equals("no wifi") ? "=" + getString(R.string.status_off) : r; });
        }
        if ("not set up".equals(why) && !stopped && Link.prefs(this).contains("lang")) Setup.first(this);
        if (getIntent().getBooleanExtra("look", false)) {
            getIntent().removeExtra("look");
            Set<String> fresh = Home.fresh(this);
            if (!fresh.isEmpty()) look(fresh);
        }
        if (connected && doing == null && getIntent().getBooleanExtra("sort", false)) {
            getIntent().removeExtra("sort");
            Set<String> fresh = Home.fresh(this);
            Home.answered(this);
            if (!fresh.isEmpty()) work(getString(R.string.home), () -> home(fresh));
        }
    }

    private void copy(String what, int say) {
        getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("", what));
        Toast.makeText(this, say, Toast.LENGTH_LONG).show();
    }

    /** The account as a picture, because a phone cannot scan its own screen but its bank app can open a saved one. */
    private void donate() {
        LinearLayout b = Ui.box(this, true);
        b.setPadding(dp(24), dp(16), dp(24), 0);
        ImageView q = new ImageView(this);
        q.setImageResource(R.drawable.qr_donate);
        q.setAdjustViewBounds(true);
        q.setMaxHeight(dp(400));
        b.addView(q);
        new AlertDialog.Builder(this).setTitle(R.string.donate).setView(b).setNegativeButton(R.string.close, null)
                .setNeutralButton(R.string.donate_copy, (d, n) -> copy("0397749770", R.string.donate_copied))
                .setPositiveButton(R.string.donate_save, (d, n) -> {
                    android.content.ContentValues v = new android.content.ContentValues();
                    v.put("_display_name", "donate-vietinbank.png");
                    v.put("mime_type", "image/png");
                    int say = R.string.donate_saved;
                    try (java.io.InputStream i = getResources().openRawResource(R.drawable.qr_donate); java.io.OutputStream o = getContentResolver().openOutputStream(getContentResolver()
                            .insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v))) {
                        i.transferTo(o);
                    } catch (Exception e) { say = R.string.donate_failed; }
                    Toast.makeText(this, say, Toast.LENGTH_LONG).show();
                }).show();
    }

    private static final String[] LANGS = {"vi", "en", "zh-CN", "zh-TW", "ja", "ko", "th", "id", "hi", "es", "pt", "fr", "de", "it", "ru", "tr", "ar", "pl"};

    /** Asked once at the first start; afterwards the row in the list opens it. */
    private void language() {
        String[] names = new String[LANGS.length];
        for (int i = 0; i < names.length; i++) {
            Locale l = Locale.forLanguageTag(LANGS[i]);
            String n = l.getDisplayName(l);
            names[i] = n.substring(0, 1).toUpperCase(l) + n.substring(1);
        }
        boolean first = !Link.prefs(this).contains("lang");
        new AlertDialog.Builder(this).setTitle("Chọn ngôn ngữ · Choose language").setCancelable(!first).setItems(names, (d, i) -> {
            Link.prefs(this).edit().putString("lang", LANGS[i]).commit();
            // Android remembers this per app and builds the screen again.
            getSystemService(android.app.LocaleManager.class).setApplicationLocales(android.os.LocaleList.forLanguageTags(LANGS[i]));
        }).show();
    }

    /** How to use each part. Opens by itself once. */
    private void guide() {
        Link.prefs(this).edit().putBoolean("guided", true).apply();
        int[] heads = {R.string.lens, R.string.fcm, R.string.apply, R.string.home, R.string.junk, R.string.font, R.string.dev_off, R.string.off_title};
        String[] texts = getResources().getStringArray(R.array.guide);
        android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder();
        for (int i = 0; i < heads.length; i++)
            s.append(i == 0 ? "" : "\n\n").append(getString(heads[i]), new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0).append("\n").append(texts[i]);
        new AlertDialog.Builder(this).setTitle(R.string.guide).setMessage(s).setPositiveButton(R.string.close, null).show();
    }

    private static final String[] FONTS = {"googlesans", "inter", "nunito", "montserrat"}, FONT_NAMES = {"Google Sans", "Inter", "Nunito", "Montserrat"};

    /** Each sample is drawn in its own font. Files the user has chosen before stay in the list; the last row takes a new one. */
    private void fonts() {
        LinearLayout box = Ui.box(this, true);
        box.setPadding(0, dp(8), 0, 0);
        ScrollView all = new ScrollView(this);
        all.addView(box);
        AlertDialog d = new AlertDialog.Builder(this).setTitle(R.string.font).setView(all).setNegativeButton(R.string.cancel, null).create();
        // The usual typeface would show the font in use, not the one of the system.
        fontRow(box, d, getString(R.string.font_stock), new android.graphics.Typeface.Builder(new java.io.File("/system/fonts/MiSansVF.ttf")).build(), "");
        java.io.File[] own = Theme.OWN_FONTS.listFiles((dir, n) -> n.toLowerCase(Locale.ROOT).endsWith(".ttf"));
        if (own != null) {
            java.util.Arrays.sort(own);
            for (java.io.File f : own) try {
                fontRow(box, d, f.getName().substring(0, f.getName().length() - 4).replaceAll("[-_]+", " "), android.graphics.Typeface.createFromFile(f), f.getPath());
            } catch (RuntimeException ignored) { }
        }
        for (int i = 0; i < FONTS.length; i++)
            fontRow(box, d, FONT_NAMES[i], new android.graphics.Typeface.Builder(getAssets(), FONTS[i] + ".ttf").setFontVariationSettings("'wght' 400").build(), "asset:" + FONTS[i]);
        TextView t = Ui.text(this, getString(R.string.font_file), 16, R.color.accent, true);
        t.setPadding(dp(24), dp(16), dp(24), dp(16));
        t.setBackground(Ui.press(this, null));
        t.setOnClickListener(v -> { d.dismiss(); choose(R.string.font, "font", "ttf"); });
        box.addView(t);
        d.show();
    }

    private void fontRow(LinearLayout box, AlertDialog d, String name, android.graphics.Typeface face, String what) {
        LinearLayout r = Ui.box(this, true);
        r.setPadding(dp(24), dp(10), dp(24), dp(10));
        r.setBackground(Ui.press(this, null));
        r.addView(Ui.text(this, name, 13, R.color.sub, false));
        TextView t = Ui.text(this, getString(R.string.font_sample), 20, R.color.text, false);
        if (face != null) t.setTypeface(face);
        r.addView(t);
        r.setOnClickListener(v -> {
            d.dismiss();
            work(getString(R.string.font), () -> ask("font " + Base64.encodeToString(what.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP), 120_000));
        });
        box.addView(r);
    }

    /** Shows which app goes to which folder and lets the user change that before anything moves. */
    private void look(Set<String> only) {
        AlertDialog wait = new AlertDialog.Builder(this).setTitle(R.string.home).setMessage(R.string.home_wait).show();
        new Thread(() -> {
            Home.learn(this, only);
            runOnUiThread(() -> {
                if (!wait.isShowing()) return;
                wait.dismiss();
                propose(only);
            });
        }).start();
    }

    private void propose(Set<String> only) {
        java.util.Map<String, String[]> m = Home.sorted(this, only);
        List<String> pk = new ArrayList<>(m.keySet());
        java.text.Collator vi = java.text.Collator.getInstance();
        String none = getString(R.string.home_leave);
        pk.sort((a, b) -> {
            String x = m.get(a)[1], y = m.get(b)[1];
            int n = x == null || y == null ? (x == null ? 1 : 0) - (y == null ? 1 : 0) : vi.compare(x, y);
            return n != 0 ? n : vi.compare(m.get(a)[0], m.get(b)[0]);
        });
        Ui.Icons icons = new Ui.Icons();
        LinearLayout box = Ui.box(this, true);
        TextView hint = Ui.text(this, getString(R.string.home_ask), 14, R.color.sub, false);
        hint.setPadding(dp(24), dp(8), dp(24), dp(8));
        box.addView(hint);
        ListView lv = Ui.list(this);
        BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return pk.size(); }
            @Override public Object getItem(int i) { return pk.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int n, View old, android.view.ViewGroup g) {
                LinearLayout r = old != null ? (LinearLayout) old : Ui.appRow(MainActivity.this), t = (LinearLayout) r.getChildAt(1);
                r.getChildAt(2).setVisibility(View.GONE);
                String[] a = m.get(pk.get(n));
                try { icons.into((ImageView) r.getChildAt(0), getPackageManager().getApplicationInfo(pk.get(n), 0)); } catch (PackageManager.NameNotFoundException ignored) { }
                ((TextView) t.getChildAt(0)).setText(a[0]);
                ((TextView) t.getChildAt(1)).setText(a[1] == null ? none : a[1]);
                return r;
            }
        };
        lv.setAdapter(ad);
        lv.setOnItemClickListener((p, v, n, id) -> {
            List<String> to = Home.names(this);
            to.add(0, none);
            to.add(getString(R.string.home_other));
            java.util.function.Consumer<String> set = f -> {
                Home.choose(this, pk.get(n), f);
                m.get(pk.get(n))[1] = f.isEmpty() ? null : f;
                ad.notifyDataSetChanged();
            };
            new AlertDialog.Builder(this).setTitle(m.get(pk.get(n))[0]).setItems(to.toArray(new String[0]), (d, i) -> {
                if (i < to.size() - 1) { set.accept(i == 0 ? "" : to.get(i)); return; }
                EditText q = Ui.field(this, R.string.home_name, R.color.card);
                new AlertDialog.Builder(this).setTitle(R.string.home_other).setView(q).setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(android.R.string.ok, (x, y) -> {
                            String f = q.getText().toString().trim();
                            if (!f.isEmpty()) set.accept(f);
                        }).show();
            }).show();
        });
        box.addView(lv, new LinearLayout.LayoutParams(Ui.FILL, 0, 1));
        new AlertDialog.Builder(this).setTitle(R.string.home).setView(box).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.home_go, (d, n) -> {
                    if (only != null) Home.answered(this);
                    work(getString(R.string.home), () -> home(only));
                }).setOnDismissListener(d -> icons.close()).show();
    }

    private String home(Set<String> only) {
        String r = ask("home " + Base64.encodeToString(Home.plan(this, only).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP), 1_200_000);
        if (r == null || !r.startsWith("moved ")) return r;
        String[] p = r.split(" ", 4);
        String s = p[1].equals("0") && p.length < 4 ? getString(R.string.home_none) : getString(R.string.home_done, Integer.parseInt(p[1]), Integer.parseInt(p[2]));
        return "=" + (p.length < 4 ? s : s + ". " + getString(R.string.home_stop, p[3]));
    }

    private String again() {
        String r = ask("apply", 120_000);
        if (Theme.NO_PACK.equals(r)) { runOnUiThread(() -> choose(R.string.pack, "pack", "mtz")); return "=" + getString(R.string.pack); }
        Link.tell(this);
        return r;
    }

    /** Lists theme files in Download, because the daemon can read them without a storage permission. */
    private void choose(int label, String command, String kind) {
        boolean stock = command.equals("merge");
        new Thread(() -> {
            String r = sh("find /sdcard/Download -iname '*." + kind + "' -size +0 2>/dev/null | sort");
            List<String> paths = new ArrayList<>(), names = new ArrayList<>();
            if (stock) { paths.add(""); names.add(getString(R.string.stock)); }
            for (String p : (r == null ? "" : r).split("\n")) if (!p.trim().isEmpty()) {
                paths.add(p.trim());
                names.add(p.trim().substring(p.trim().lastIndexOf('/') + 1));
            }
            if (paths.isEmpty()) { runOnUiThread(() -> Toast.makeText(this, getString(R.string.no_file, kind), Toast.LENGTH_LONG).show()); return; }
            runOnUiThread(() -> new AlertDialog.Builder(this).setTitle(label)
                    .setItems(names.toArray(new String[0]), (d, n) -> work(getString(label), () -> {
                        String done = ask(command + " " + Base64.encodeToString(paths.get(n).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP), 120_000);
                        // Whoever picks a pack wants to see it.
                        return command.equals("pack") && "ok".equals(done) ? again() : done;
                    }))
                    .setNegativeButton(R.string.cancel, null).show());
        }).start();
    }

    /** Every app that uses push is on by default; this list is only for switching some off. */
    private void pushApps() {
        java.util.TreeMap<String, String> found = Link.pushApps(this);
        String[] names = found.keySet().toArray(new String[0]), pk = found.values().toArray(new String[0]);
        Set<String> off = new HashSet<>(Link.pushOff(this));
        boolean[] was = new boolean[pk.length], now = new boolean[pk.length];
        for (int i = 0; i < pk.length; i++) was[i] = now[i] = !off.contains(pk[i]);
        runOnUiThread(() -> new AlertDialog.Builder(this).setTitle(R.string.push_apps)
                .setMultiChoiceItems(names, now, (d, i, c) -> now[i] = c)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> work(getString(R.string.push_apps), () -> {
                    List<String> gone = new ArrayList<>();
                    for (int i = 0; i < pk.length; i++) {
                        if (now[i]) off.remove(pk[i]); else off.add(pk[i]);
                        if (was[i] && !now[i]) gone.add(pk[i]);
                    }
                    Link.prefs(this).edit().putStringSet("pushOff", off).commit();
                    if (!gone.isEmpty()) ask("unpush " + String.join(",", gone), 30_000);
                    return Link.repair(this);
                })).show());
    }
    // -------------------------------------------------------------------- apps

    /** All preinstalled apps to remove or bring back one by one, or (junk) the needless ones to remove together. */
    private void apps(boolean junk) {
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> all = new ArrayList<>(), view = new ArrayList<>();
        java.util.Map<String, String> label = new java.util.HashMap<>();
        Set<String> ticked = new HashSet<>();
        Ui.Icons icons = new Ui.Icons();
        LinearLayout box = Ui.box(this, true), bar = Ui.box(this, false);
        box.setOnApplyWindowInsetsListener((x, i) -> {
            android.graphics.Insets s = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
            x.setPadding(dp(16), s.top + dp(12), dp(16), s.bottom);
            return i;
        });
        ImageView back = Ui.icon(this, R.drawable.ic_back, R.color.text);
        back.setBackground(Ui.press(this, Ui.round(this, R.color.bg, 22)));
        bar.addView(back, Ui.size(this, 44, 44));
        TextView name = Ui.text(this, getString(junk ? R.string.junk : R.string.apps_open), 22, R.color.text, true);
        name.setPadding(dp(8), 0, 0, 0);
        bar.addView(name);
        EditText q = Ui.field(this, R.string.search, R.color.card);
        TextView go = Ui.pill(this, R.string.junk);
        ListView lv = Ui.list(this);
        lv.setBackground(Ui.round(this, R.color.card, 20));
        lv.setClipToOutline(true);
        BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return view.size(); }
            @Override public Object getItem(int i) { return view.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int n, View old, android.view.ViewGroup g) {
                LinearLayout r = old != null ? (LinearLayout) old : Ui.appRow(MainActivity.this), t = (LinearLayout) r.getChildAt(1);
                ApplicationInfo i = view.get(n);
                boolean here = present(i);
                icons.into((ImageView) r.getChildAt(0), i);
                r.getChildAt(0).setAlpha(here ? 1f : 0.4f);
                ((TextView) t.getChildAt(0)).setText(label.get(i.packageName));
                TextView s = (TextView) t.getChildAt(1);
                s.setText(junk ? getString((int) junk(i.packageName)[1]) : getString(here ? R.string.installed : off(i) ? R.string.off : R.string.removed) + " · " + i.packageName);
                s.setTextColor(getColor(here ? R.color.sub : R.color.warn));
                r.getChildAt(2).setVisibility(junk ? View.VISIBLE : View.GONE);
                ((android.widget.CheckBox) r.getChildAt(2)).setChecked(ticked.contains(i.packageName));
                return r;
            }
        };
        lv.setAdapter(ad);
        Runnable filter = () -> {
            String t = q.getText().toString().toLowerCase(Locale.ROOT);
            view.clear();
            for (ApplicationInfo i : all)
                if (i.packageName.contains(t) || label.get(i.packageName).toLowerCase(Locale.ROOT).contains(t)) view.add(i);
            ad.notifyDataSetChanged();
            go.setText(all.isEmpty() ? getString(R.string.junk_none) : getString(R.string.junk_go, ticked.size()));
            go.setEnabled(!ticked.isEmpty());
        };
        new Thread(() -> {
            List<ApplicationInfo> found = new ArrayList<>();
            java.util.Map<String, String> names = new java.util.HashMap<>();
            String keyboard = String.valueOf(android.provider.Settings.Secure.getString(getContentResolver(), "default_input_method"));
            for (ApplicationInfo i : pm.getInstalledApplications(PackageManager.MATCH_UNINSTALLED_PACKAGES)) {
                if (junk) {
                    Object[] j = junk(i.packageName);
                    if (j == null || !present(i) || keyboard.startsWith(i.packageName + "/")) continue;
                    found.add(i);
                    names.put(i.packageName, pm.getApplicationLabel(i).toString());
                    if ((boolean) j[2]) ticked.add(i.packageName);
                    continue;
                }
                // Some preinstalled apps carry no system flag; their APK stays on the product partition, so they can come back.
                boolean bundled = i.sourceDir != null && i.sourceDir.startsWith("/product/data-app/");
                if (((i.flags & ApplicationInfo.FLAG_SYSTEM) == 0 && !bundled) || PROTECTED.contains(i.packageName)) continue;
                boolean gone = !present(i), vendor = false;
                for (String p : REMOVABLE_SYSTEM) vendor |= i.packageName.startsWith(p);
                boolean preloaded = !i.packageName.startsWith("com.android.") && !i.packageName.startsWith("com.google.")
                        && !i.packageName.startsWith("com.qualcomm.") && !i.packageName.startsWith("vendor.")
                        && !i.packageName.startsWith("com.qti.") && pm.getLaunchIntentForPackage(i.packageName) != null;
                if (gone || bundled || (vendor && pm.getLaunchIntentForPackage(i.packageName) != null) || preloaded) {
                    found.add(i);
                    names.put(i.packageName, pm.getApplicationLabel(i).toString());
                }
            }
            found.sort((x, y) -> ticked.contains(x.packageName) != ticked.contains(y.packageName) ? ticked.contains(x.packageName) ? -1 : 1 : names.get(x.packageName).compareToIgnoreCase(names.get(y.packageName)));
            runOnUiThread(() -> { label.putAll(names); all.addAll(found); filter.run(); });
        }).start();
        q.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { filter.run(); }
        });
        lv.setOnItemClickListener((p, v, n, id) -> {
            ApplicationInfo i = view.get(n);
            if (junk) {
                if (!ticked.remove(i.packageName)) ticked.add(i.packageName);
                filter.run();
            } else if (!present(i)) {
                change(i, ad, off(i) ? "pm default-state --user 0 " + i.packageName : "cmd package install-existing --user 0 " + i.packageName);
            } else {
                new AlertDialog.Builder(this).setMessage(getString(R.string.confirm, label.get(i.packageName)))
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.remove, (d, w) -> change(i, ad, "pm uninstall -k --user 0 " + i.packageName)).show();
            }
        });
        box.addView(bar);
        LinearLayout.LayoutParams l = Ui.size(this, Ui.FILL, Ui.WRAP);
        l.topMargin = l.bottomMargin = dp(12);
        if (junk) {
            TextView hint = Ui.text(this, getString(R.string.junk_hint), 13, R.color.sub, false);
            hint.setPadding(dp(8), 0, dp(8), 0);
            box.addView(hint, l);
            box.addView(lv, new LinearLayout.LayoutParams(Ui.FILL, 0, 1));
            box.addView(go, l);
            go.setOnClickListener(v -> new AlertDialog.Builder(this).setMessage(getString(R.string.junk_ask, ticked.size()))
                    .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.remove, (d, w) -> {
                        List<ApplicationInfo> chosen = new ArrayList<>();
                        for (ApplicationInfo i : all) if (ticked.contains(i.packageName)) chosen.add(i);
                        go.setEnabled(false);
                        work(getString(R.string.junk), () -> {
                            int[] n = new int[3];
                            for (ApplicationInfo i : chosen) {
                                String r = swap(i, "pm uninstall -k --user 0 " + i.packageName);
                                if (r == null) return null;
                                n[r.equals("ok") ? 0 : r.equals("off") ? 1 : 2]++;
                            }
                            runOnUiThread(() -> { ticked.clear(); all.removeIf(i -> !present(i)); filter.run(); });
                            return "=" + getString(R.string.junk_done, n[0], n[1], n[2]);
                        });
                    }).show());
        } else {
            box.addView(q, l);
            box.addView(lv);
        }
        box.setFocusableInTouchMode(true);
        setContentView(box);
        android.window.OnBackInvokedCallback leave = new android.window.OnBackInvokedCallback() {
            @Override public void onBackInvoked() {
                getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(this);
                icons.close();
                getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(box.getWindowToken(), 0);
                setContentView(main);
            }
        };
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, leave);
        back.setOnClickListener(v -> leave.onBackInvoked());
    }

    private boolean off(ApplicationInfo i) {
        return (i.flags & ApplicationInfo.FLAG_INSTALLED) != 0
                && getPackageManager().getApplicationEnabledSetting(i.packageName) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER;
    }

    private boolean present(ApplicationInfo i) { return (i.flags & ApplicationInfo.FLAG_INSTALLED) != 0 && !off(i); }

    private void change(ApplicationInfo i, BaseAdapter list, String command) {
        work(getPackageManager().getApplicationLabel(i), () -> {
            String r = swap(i, command);
            runOnUiThread(list::notifyDataSetChanged);
            return r;
        });
    }

    /** Removes an app or brings it back. "off": it could only be switched off. Null: no connection. */
    private String swap(ApplicationInfo i, String command) throws PackageManager.NameNotFoundException {
        boolean remove = present(i);
        String r = sh(command);
        if (r == null) return null;
        i.flags = getPackageManager().getApplicationInfo(i.packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES).flags;
        // HyperOS lets only its own home screen uninstall about 25 of its apps; those can still be switched off.
        boolean blocked = remove && present(i);
        if (blocked) r = sh("pm disable-user --user 0 " + i.packageName);
        if (remove == present(i)) {
            android.util.Log.w("ToiUuXiaomi", String.valueOf(r));
            return "=" + getString(remove ? R.string.refused : R.string.not_restored);
        }
        return blocked ? "off" : "ok";
    }

    // --------------------------------------------------------------------- ui

    interface Task { String run() throws Exception; }

    private String sh(String c) {
        return ask("sh " + Base64.encodeToString(c.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP), 1_800_000);
    }

    /** A tap while the connection is still being made waits for it instead of failing. */
    private String ask(String command, int timeout) {
        for (int i = 0; i < 200 && why == null; i++) android.os.SystemClock.sleep(100);
        // The helper leaves after three quiet minutes; this brings it back, and costs one short question when it is there.
        if ("ok".equals(why)) Link.ensure(this);
        return Link.ask(this, command, timeout);
    }

    private void work(CharSequence name, Task t) {
        doing = name;
        state();
        tasks.incrementAndGet();
        new Thread(() -> {
            String r;
            try { r = t.run(); } catch (Exception e) { r = e.toString(); } finally { tasks.decrementAndGet(); }
            if (doing == name) doing = null;
            if (stopped) close();
            String m = r == null ? getString(R.string.status_off) : r.trim().equals("ok") ? getString(R.string.done)
                    : r.equals("off") ? getString(R.string.turned_off) : r.equals("timeout") ? getString(R.string.theme_refused)
                    : r.startsWith("=") ? r.substring(1) : r.equals("partial") ? getString(R.string.theme_partial) : r.equals("paid") ? getString(R.string.theme_paid) : getString(R.string.failed, r);
            android.util.Log.i("ToiUuXiaomi", m);
            runOnUiThread(() -> {
                Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                if (shown != null && !shown.stopped && shown.why != null) shown.refresh();
            });
        }).start();
    }

    /**
     * Package, reason, and whether it is ticked from the start. The choice follows the cleanup list of ToolProMax for HyperOS;
     * what costs a feature, or what people in Vietnam also install themselves, stays unticked.
     */
    private static final Object[][] JUNK = {
            {"com.miui.newhome", R.string.j_ads, true},
            {"com.mfashiongallery.emag", R.string.j_ads, true},
            {"com.miui.yellowpage", R.string.j_cn, true},
            {"com.miui.hybrid", R.string.j_ads, true},
            {"com.xiaomi.gamecenter", R.string.j_ads, true},
            {"com.xiaomi.gamecenter.sdk.service", R.string.j_ads, true},
            {"com.xiaomi.minigame", R.string.j_ads, true},
            {"com.xiaomi.tinygame", R.string.j_ads, true},
            {"com.xiaomi.youpin", R.string.j_ads, true},
            {"com.xiaomi.vipaccount", R.string.j_cn, true},
            {"com.xiaomi.jr", R.string.j_cn, true},
            {"com.xiaomi.payment", R.string.j_cn, true},
            {"com.mipay.wallet", R.string.j_cn, true},
            {"com.unionpay.tsmservice.mi", R.string.j_cn, true},
            {"com.duokan.reader", R.string.j_cn, true},
            {"com.miui.miservice", R.string.j_cn, true},
            {"com.miui.bugreport", R.string.j_rare, true},
            {"com.baidu.input_mi", R.string.j_cn, true},
            {"com.iflytek.inputmethod.miui", R.string.j_cn, true},
            {"com.sohu.inputmethod.sogou.xiaomi", R.string.j_cn, true},
            {"com.xiaomi.mibrain.speech", R.string.j_cn, true},
            {"com.xiaomi.wpslauncher", R.string.j_rare, true},
            {"com.xiaomi.cajlauncher", R.string.j_rare, true},
            {"com.miui.fm", R.string.j_rare, true},
            {"com.miui.systemAdSolution", R.string.j_ads, false},
            {"com.miui.analytics", R.string.j_ads, false},
            {"com.miui.video", R.string.j_ads, false},
            {"com.miui.player", R.string.j_ads, false},
            {"com.android.browser", R.string.j_ads, false},
            {"com.xiaomi.aireco", R.string.j_cn, false},
            {"com.miui.virtualsim", R.string.j_cn, false},
            {"com.xiaomi.shop", R.string.j_cn, false},
            {"com.miui.voiceassist", R.string.j_ai, false},
            {"com.miui.voiceassistProxy", R.string.j_ai, false},
            {"com.xiaomi.aiasst.service", R.string.j_ai, false},
            {"com.xiaomi.aiasst.vision", R.string.j_ai, false},
            {"com.android.quicksearchbox", R.string.j_quick, false},
            {"com.milink.service", R.string.j_cast, false},
            {"com.miui.contentcatcher", R.string.j_svc, false},
            {"com.xiaomi.xmsf", R.string.j_xmsf, false},
            {"com.miui.findmy", R.string.j_find, false},
            {"com.miui.password", R.string.j_pass, false},
            {"com.miui.passwords", R.string.j_pass, false},
            {"com.xiaomi.mis", R.string.j_svc, false},
            {"com.xiaomi.type", R.string.j_svc, false},
            {"com.miui.greenguard", R.string.j_kids, false},
            {"com.xiaomi.kidspace", R.string.j_kids, false},
            {"com.xiaomi.smarthome", R.string.j_rare, false},
            {"com.mi.health", R.string.j_rare, false},
            {"com.miui.creation", R.string.j_rare, false},
            {"com.miui.newmidrive", R.string.j_rare, false},
            {"com.miui.huanji", R.string.j_rare, false},
            {"com.duokan.phone.remotecontroller", R.string.j_rare, false},
            {"cn.wps.moffice_eng.xiaomi.lite", R.string.j_rare, false},
            {"com.android.email", R.string.j_rare, false},
            {"com.youku.phone", R.string.j_app, true},
            {"com.Qunar", R.string.j_app, true},
            {"com.wuba", R.string.j_app, true},
            {"com.taobao.litetao", R.string.j_app, true},
            {"com.ximalaya.ting.android", R.string.j_app, true},
            {"com.baidu.BaiduMap", R.string.j_app, false},
            {"com.ss.android.auto", R.string.j_app, true},
            {"com.fenxiang.storyline", R.string.j_app, true},
            {"com.tencent.qqlive", R.string.j_app, true},
            {"com.jingdong.app.mall", R.string.j_app, true},
            {"ctrip.android.view", R.string.j_app, false},
            {"com.autonavi.minimap", R.string.j_app, false},
            {"com.achievo.vipshop", R.string.j_app, true},
            {"com.sdu.didi.psnger", R.string.j_app, false},
            {"com.alibaba.wireless", R.string.j_app, false},
            {"com.zhihu.android", R.string.j_app, true},
            {"com.UCMobile", R.string.j_app, true},
            {"com.dianping.v1", R.string.j_app, true},
            {"com.qiyi.video", R.string.j_app, true},
            {"com.taobao.idlefish", R.string.j_app, true},
            {"com.phoenix.read", R.string.j_app, true},
            {"com.xs.fm", R.string.j_app, true},
            {"com.dragon.read", R.string.j_app, true},
            {"com.taobao.taobao", R.string.j_app, false},
            {"com.taobao.live", R.string.j_app, true},
            {"com.ss.android.ugc.aweme", R.string.j_app, true},
            {"com.xingin.xhs", R.string.j_app, false},
            {"com.quark.browser", R.string.j_app, true},
            {"tv.danmaku.bili", R.string.j_app, false},
            {"com.tongcheng.android", R.string.j_app, true},
            {"com.sina.weibo", R.string.j_app, true},
            {"com.sankuai.meituan", R.string.j_app, true},
            {"com.smile.gifmaker", R.string.j_app, true},
            {"com.xunmeng.pinduoduo", R.string.j_app, false},
            {"com.baidu.searchbox", R.string.j_app, true},
            {"com.ss.android.article.news", R.string.j_app, true},
            {"com.eg.android.AlipayGphone", R.string.j_app, false},
            {"net.huanci.hsjpro", R.string.j_app, true},
            {"com.hongen.app.word", R.string.j_app, true},
            {"com.ihuman.pinyin", R.string.j_app, true},
            {"com.netease.cloudmusic", R.string.j_app, false},
            {"com.tal.abctimelibrary", R.string.j_app, true},
            {"com.qiyi.video.pad", R.string.j_app, true},
            {"com.ihuman.imath", R.string.j_app, true},
            {"com.ihuman.english", R.string.j_app, true},
            {"com.maxframing.mipad", R.string.j_app, true},
            {"com.aliyun.tongyi", R.string.j_app, false},
            {"cn.wps.moffice_eng", R.string.j_app, false},
            {"com.xunlei.downloadprovider", R.string.j_app, true},
            {"com.larus.nova", R.string.j_app, false},
            {"com.hunantv.imgo.activity", R.string.j_app, true}};

    private static Object[] junk(String pkg) {
        for (Object[] j : JUNK) if (j[0].equals(pkg)) return j;
        return null;
    }

    private LinearLayout section(LinearLayout root, int name) {
        TextView t = Ui.text(this, getString(name), 14, R.color.sub, true);
        t.setPadding(dp(8), dp(24), dp(8), dp(8));
        root.addView(t);
        LinearLayout c = Ui.card(this);
        root.addView(c);
        return c;
    }

    private void add(LinearLayout card, View row) {
        if (card.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(getColor(R.color.line));
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(Ui.FILL, Math.max(1, dp(1) / 2));
            l.setMarginStart(dp(70));
            card.addView(line, l);
        }
        card.addView(row);
    }

    private void row(LinearLayout card, int icon, int name, int sub, View.OnClickListener tap) {
        View r = Ui.row(this, icon, name, sub, Ui.chevron(this));
        r.setOnClickListener(tap);
        shell.add(r);
        add(card, r);
    }

    private void toggle(LinearLayout card, int icon, int name, int sub, String key) {
        Switch w = Ui.toggle(this);
        boolean own = key.equals("nav");
        View r = Ui.row(this, icon, name, sub, w);
        r.setOnClickListener(v -> {
            boolean on = !w.isChecked();
            w.setChecked(on);
            work(getString(name), () -> {
                Link.set(this, key, on);
                return own ? "ok" : key.equals("locale") ? ask("set " + key + "=" + (on ? 1 : 0), 90_000) : Link.repair(this);
            });
        });
        switches.put(key, w);
        if (!own) shell.add(r);
        add(card, r);
    }
}
