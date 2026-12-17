package app.sphbuttons;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.speech.RecognizerIntent;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.sphbuttons.crp.CrpSession;

/**
 * The car screen: a driving-friendly home with navigation, music and messages, a rail of
 * large buttons, and panels for music, phone, messages and apps. Voice replies use the
 * messaging app's own reply action, with the phone's microphone unless set otherwise.
 */
public class CarActivity extends Activity implements AppLog.Watcher {
    static final String EXTRA_PANEL = "panel";
    static final String EXTRA_REPLY = "reply_key";
    static final String HOME = "home", MEDIA = "media", PHONE = "phone", MESSAGES = "messages", APPS = "apps";
    private static final int REQ_REPLY = 10, REQ_DEST = 11, REQ_CONTACTS = 12;

    static volatile boolean visible;
    private static WeakReference<CarActivity> current = new WeakReference<>(null);

    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean landscape;
    private FrameLayout content;
    private FrameLayout overlay;
    private TextView status;
    private final Map<String, View> railItems = new LinkedHashMap<>();
    private TextView messagesBadge;
    private String panel = HOME;
    private String shownSignature = "";
    private String replyKey;
    private ProgressBar progress;

    // ------------------------------------------------------------------ opening

    static void open(Context c, String panel) {
        Intent i = new Intent(c, CarActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        if (panel != null) i.putExtra(EXTRA_PANEL, panel);
        try {
            c.startActivity(i);
        } catch (RuntimeException e) {
            AppLog.add("Car screen could not open: " + e.getMessage());
        }
    }

    static void openReply(Context c, String conversationKey) {
        Intent i = new Intent(c, CarActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        i.putExtra(EXTRA_PANEL, MESSAGES);
        i.putExtra(EXTRA_REPLY, conversationKey);
        c.startActivity(i);
    }

    static void finishIfOpen() {
        CarActivity a = current.get();
        if (a != null && !a.isFinishing()) a.finish();
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        AppLog.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Actions.prefs(this).getBoolean("car_over_lock", true)) {
            if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
            else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        }
        getWindow().setStatusBarColor(CarUi.BG);
        getWindow().setNavigationBarColor(CarUi.BG);
        landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (saved != null) {
            panel = saved.getString(EXTRA_PANEL, HOME);
            replyKey = saved.getString(EXTRA_REPLY);
        }
        build();
        handle(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handle(intent);
    }

    private void handle(Intent i) {
        if (i == null) return;
        String p = i.getStringExtra(EXTRA_PANEL);
        if (p != null) show(p);
        String reply = i.getStringExtra(EXTRA_REPLY);
        if (reply != null) {
            i.removeExtra(EXTRA_REPLY);
            Conversations.Conversation c = Conversations.find(reply);
            if (c != null) main.post(() -> startReply(c));
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(EXTRA_PANEL, panel);
        out.putString(EXTRA_REPLY, replyKey);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        current = new WeakReference<>(this);
        if (!CarMode.active) CarMode.start(this, false, "car screen opened");
        CarBar.update(this);
    }

    @Override
    protected void onStop() {
        visible = false;
        CarBar.update(this);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppLog.watch(this);
        shownSignature = "";
        onChanged();
        main.post(tick);
    }

    @Override
    protected void onPause() {
        AppLog.unwatch(this);
        main.removeCallbacks(tick);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (overlay.getVisibility() == View.VISIBLE) {
            hideOverlay();
        } else if (!HOME.equals(panel)) {
            show(HOME);
        } else {
            super.onBackPressed();
        }
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateProgress();
            main.postDelayed(this, 1000);
        }
    };

    // ------------------------------------------------------------------ frame: top bar, rail, content

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.setBackgroundColor(CarUi.BG);

        LinearLayout mainCol = new LinearLayout(this);
        mainCol.setOrientation(LinearLayout.VERTICAL);
        mainCol.addView(topBar(), CarUi.matchWidth());
        content = new FrameLayout(this);
        mainCol.addView(content, CarUi.weight(1, false));

        LinearLayout rail = rail();
        if (landscape) {
            root.addView(rail, new LinearLayout.LayoutParams(CarUi.dp(this, 96), ViewGroup.LayoutParams.MATCH_PARENT));
            root.addView(mainCol, CarUi.fill(1));
        } else {
            root.addView(mainCol, CarUi.weight(1, false));
            root.addView(rail, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, CarUi.dp(this, 84)));
        }

        FrameLayout frame = new FrameLayout(this);
        frame.addView(root);
        overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xE6000000);
        overlay.setVisibility(View.GONE);
        overlay.setClickable(true);
        frame.addView(overlay);
        frame.setFitsSystemWindows(true);
        setContentView(frame);
    }

    private View topBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(CarUi.dp(this, 20), CarUi.dp(this, 10), CarUi.dp(this, 8), CarUi.dp(this, 4));
        TextClock clock = new TextClock(this);
        clock.setTextColor(CarUi.TEXT);
        clock.setTextSize(22);
        clock.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        bar.addView(clock, CarUi.wrap());
        status = CarUi.lines(CarUi.text(this, "", 15, CarUi.DIM, false), 1);
        status.setPadding(CarUi.dp(this, 16), 0, CarUi.dp(this, 8), 0);
        LinearLayout.LayoutParams slp = CarUi.weight(1, true);
        slp.gravity = Gravity.CENTER_VERTICAL;
        bar.addView(status, slp);
        bar.addView(CarUi.circleButton(this, R.drawable.ic_settings, 48, 0, CarUi.DIM, "Settings",
                v -> startActivity(new Intent(this, MainActivity.class))));
        bar.addView(CarUi.circleButton(this, R.drawable.ic_close, 48, 0, CarUi.DIM, "Leave car screen", v -> askExit()));
        return bar;
    }

    private LinearLayout rail() {
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(landscape ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        rail.setGravity(Gravity.CENTER);
        rail.setBackgroundColor(0xFF10141A);
        int p = CarUi.dp(this, 6);
        rail.setPadding(p, p, p, p);
        railItem(rail, HOME, R.drawable.ic_home, "Home", v -> show(HOME));
        railItem(rail, "nav", R.drawable.ic_navigation, "Navigate", v -> Actions.perform(this, "open_nav_app"));
        railItem(rail, MEDIA, R.drawable.ic_music_note, "Music", v -> show(MEDIA));
        railItem(rail, PHONE, R.drawable.ic_phone, "Phone", v -> show(PHONE));
        View msgs = railItem(rail, MESSAGES, R.drawable.ic_chat, "Messages", v -> show(MESSAGES));
        messagesBadge = CarUi.text(this, "", 11, 0xFFFFFFFF, true);
        messagesBadge.setGravity(Gravity.CENTER);
        messagesBadge.setBackground(CarUi.oval(CarUi.BADGE));
        int bs = CarUi.dp(this, 20);
        ((FrameLayout) msgs).addView(messagesBadge, new FrameLayout.LayoutParams(bs, bs, Gravity.TOP | Gravity.END));
        railItem(rail, APPS, R.drawable.ic_apps, "Apps", v -> show(APPS));
        FrameLayout mic = CarUi.circleButton(this, R.drawable.ic_mic, 60, CarUi.ACCENT, CarUi.ON_ACCENT, "Voice assistant", v -> Voice.assistant(this));
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) mic.getLayoutParams();
        int m = CarUi.dp(this, 6);
        lp.setMargins(m, m, m, m);
        rail.addView(mic);
        return rail;
    }

    /** One rail button (icon, with its name for screen readers); the current panel is highlighted. */
    private View railItem(LinearLayout rail, String id, int icon, String label, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        ImageView iv = CarUi.icon(this, icon, CarUi.TEXT, 30);
        col.addView(iv);
        f.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        f.setContentDescription(label);
        f.setOnClickListener(l);
        f.setClickable(true);
        LinearLayout.LayoutParams lp = landscape
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        int m = CarUi.dp(this, 3);
        lp.setMargins(m, m, m, m);
        rail.addView(f, lp);
        railItems.put(id, f);
        return f;
    }

    private void markRail() {
        for (Map.Entry<String, View> e : railItems.entrySet()) {
            boolean on = e.getKey().equals(panel);
            View v = e.getValue();
            int r = CarUi.dp(this, 18);
            v.setBackground(CarUi.pressable(CarUi.round(on ? CarUi.ACCENT_SOFT : 0x00000000, r), CarUi.round(0xFFFFFFFF, r)));
            LinearLayout col = (LinearLayout) ((FrameLayout) v).getChildAt(0);
            ((ImageView) col.getChildAt(0)).setImageTintList(ColorStateList.valueOf(on ? CarUi.ACCENT : CarUi.TEXT));
        }
    }

    void show(String p) {
        panel = p;
        shownSignature = "";
        onChanged();
    }

    String panel() {
        return panel;
    }

    // ------------------------------------------------------------------ refresh

    /** Rebuilds the visible panel only when what it shows has changed, so lists don't jump. */
    @Override
    public void onChanged() {
        if (content == null) return;
        CrpSession s = Hub.session;
        String st = s != null && s.isStarted()
                ? (s.currentSource() >= 0 ? CrpSession.sourceName(s.currentSource()) : "Stereo connected")
                : "Not connected";
        status.setText(st);
        int unread = Conversations.unreadCount();
        messagesBadge.setText(unread > 9 ? "9+" : String.valueOf(unread));
        messagesBadge.setVisibility(unread > 0 ? View.VISIBLE : View.GONE);

        String sig = signature();
        if (sig.equals(shownSignature)) {
            updateProgress();
            return;
        }
        shownSignature = sig;
        markRail();
        if (rotaryFocus != null && !railItems.containsValue(rotaryFocus)) {
            // the highlighted view is about to be replaced: highlight the same rail item or start over
            View keep = rotaryFocus;
            clearRotary();
            rotaryActive = keep != null;
        }
        content.removeAllViews();
        progress = null;
        View v;
        switch (panel) {
            case MEDIA: v = mediaPanel(); break;
            case PHONE: v = phonePanel(); break;
            case MESSAGES: v = messagesPanel(); break;
            case APPS: v = appsPanel(); break;
            default: v = homePanel();
        }
        content.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        updateProgress();
    }

    private String signature() {
        MediaBridge.Snapshot m = MediaBridge.now();
        StringBuilder sb = new StringBuilder(panel).append('|')
                .append(m.pkg).append(m.title).append(m.artist).append(m.playing).append(m.art != null ? m.art.getGenerationId() : 0).append('|')
                .append(NavWatcher.title).append(NavWatcher.text).append(NavWatcher.subText).append('|');
        for (Conversations.Conversation c : Conversations.recent()) sb.append(c.key).append(c.time).append(c.unread);
        if (APPS.equals(panel)) sb.append(Actions.prefs(this).getString("car_apps", ""));
        return sb.toString();
    }

    private void updateProgress() {
        if (progress == null) return;
        MediaBridge.Snapshot m = MediaBridge.now();
        if (m.durationMs > 0) {
            progress.setMax((int) (m.durationMs / 1000));
            progress.setProgress((int) (m.positionMs / 1000));
        } else {
            progress.setProgress(0);
        }
    }

    private ScrollView scroll(View child) {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        int p = CarUi.dp(this, 12);
        sv.setPadding(p, 0, p, p);
        sv.setClipToPadding(false);
        sv.addView(child);
        return sv;
    }

    private LinearLayout column() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }

    private void addCard(LinearLayout col, View card) {
        LinearLayout.LayoutParams lp = CarUi.matchWidth();
        lp.topMargin = CarUi.dp(this, 6);
        lp.bottomMargin = CarUi.dp(this, 6);
        col.addView(card, lp);
    }

    // ------------------------------------------------------------------ home

    private View homePanel() {
        if (landscape) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout left = column();
            addCard(left, navCard());
            addCard(left, messagesCard(2));
            LinearLayout right = column();
            addCard(right, mediaCard());
            ScrollView l = scroll(left), r = scroll(right);
            row.addView(l, CarUi.fill(1));
            row.addView(r, CarUi.fill(1));
            return row;
        }
        LinearLayout col = column();
        addCard(col, navCard());
        addCard(col, mediaCard());
        addCard(col, messagesCard(3));
        return scroll(col);
    }

    private View navCard() {
        LinearLayout card = CarUi.card(this);
        card.addView(CarUi.cardHeader(this, R.drawable.ic_navigation, "NAVIGATION"));
        String navPkg = Actions.prefs(this).getString("nav_package", Actions.MAPS);
        if (NavWatcher.active()) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            Bitmap turn = NavWatcher.turnIcon;
            if (turn != null) {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(turn);
                row.addView(iv, new LinearLayout.LayoutParams(CarUi.dp(this, 72), CarUi.dp(this, 72)));
            } else {
                row.addView(CarUi.icon(this, R.drawable.ic_navigation, CarUi.ACCENT, 64));
            }
            LinearLayout txt = column();
            txt.setPadding(CarUi.dp(this, 16), 0, 0, 0);
            txt.addView(CarUi.lines(CarUi.text(this, NavWatcher.title, 30, CarUi.TEXT, true), 2));
            if (!NavWatcher.text.isEmpty()) txt.addView(CarUi.lines(CarUi.text(this, NavWatcher.text, 19, CarUi.TEXT, false), 2));
            if (!NavWatcher.subText.isEmpty()) txt.addView(CarUi.lines(CarUi.text(this, NavWatcher.subText, 15, CarUi.DIM, false), 1));
            row.addView(txt, CarUi.weight(1, true));
            card.addView(row);
            card.setOnClickListener(v -> Actions.perform(this, "open_nav_app"));
            return card;
        }
        card.addView(CarUi.text(this, "Where to?", 26, CarUi.TEXT, true));
        View home = Actions.prefs(this).getString("home_address", "").isEmpty() ? null
                : CarUi.pill(this, R.drawable.ic_home, "Home", false, v -> Actions.perform(this, "navigate_home"));
        View sayPlace = CarUi.pill(this, R.drawable.ic_mic, "Say a place", true, v -> startDestinationSearch());
        View openNav = CarUi.pill(this, R.drawable.ic_navigation, CarUi.appLabel(this, navPkg), false, v -> Actions.perform(this, "open_nav_app"));
        LinearLayout g = CarUi.grid(this, 1, sayPlace);
        g.setPadding(0, CarUi.dp(this, 8), 0, 0);
        card.addView(g);
        card.addView(CarUi.grid(this, 2, home, openNav));
        return card;
    }

    private View mediaCard() {
        LinearLayout card = CarUi.card(this);
        MediaBridge.Snapshot m = MediaBridge.now();
        card.addView(CarUi.cardHeader(this, R.drawable.ic_music_note, m.empty() ? "MUSIC" : m.appLabel.toUpperCase()));
        if (m.empty()) {
            String music = Actions.prefs(this).getString("music_package", "com.spotify.music");
            card.addView(CarUi.text(this, "Nothing playing", 22, CarUi.TEXT, true));
            if (!MediaBridge.hasAccess(this)) {
                TextView hint = CarUi.text(this, "Allow notification access in SPH Buttons settings to see music here.", 15, CarUi.DIM, false);
                hint.setPadding(0, CarUi.dp(this, 4), 0, 0);
                card.addView(hint);
            }
            LinearLayout row = new LinearLayout(this);
            row.setPadding(0, CarUi.dp(this, 12), 0, 0);
            row.addView(CarUi.pill(this, R.drawable.ic_play_arrow, "Open " + CarUi.appLabel(this, music), true, v -> Actions.perform(this, "open_music_app")));
            card.addView(row);
            return card;
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(art(m, landscape ? 112 : 96));
        LinearLayout txt = column();
        txt.setPadding(CarUi.dp(this, 16), 0, 0, 0);
        txt.addView(CarUi.lines(CarUi.text(this, m.title.isEmpty() ? m.appLabel : m.title, 21, CarUi.TEXT, true), 2));
        if (!m.artist.isEmpty()) txt.addView(CarUi.lines(CarUi.text(this, m.artist, 16, CarUi.DIM, false), 1));
        row.addView(txt, CarUi.weight(1, true));
        row.setOnClickListener(v -> show(MEDIA));
        card.addView(row);
        progress = progressBar();
        LinearLayout.LayoutParams plp = CarUi.matchWidth();
        plp.topMargin = CarUi.dp(this, 14);
        card.addView(progress, plp);
        card.addView(controls(m, 56, 72));
        return card;
    }

    private View art(MediaBridge.Snapshot m, int sizeDp) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(CarUi.round(CarUi.SURFACE2, CarUi.dp(this, 14)));
        f.setClipToOutline(true);
        if (m.art != null) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(m.art);
            f.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            Drawable d = CarUi.appIcon(this, m.pkg);
            ImageView iv = new ImageView(this);
            if (d != null) iv.setImageDrawable(d);
            else {
                iv.setImageResource(R.drawable.ic_music_note);
                iv.setImageTintList(ColorStateList.valueOf(CarUi.DIM));
            }
            int s = CarUi.dp(this, sizeDp / 2f);
            f.addView(iv, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
        }
        f.setLayoutParams(new LinearLayout.LayoutParams(CarUi.dp(this, sizeDp), CarUi.dp(this, sizeDp)));
        return f;
    }

    private ProgressBar progressBar() {
        ProgressBar p = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        p.setIndeterminate(false);
        p.setProgressTintList(ColorStateList.valueOf(CarUi.ACCENT));
        p.setProgressBackgroundTintList(ColorStateList.valueOf(CarUi.SURFACE2));
        return p;
    }

    private View controls(MediaBridge.Snapshot m, int small, int big) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, CarUi.dp(this, 10), 0, 0);
        row.addView(CarUi.circleButton(this, R.drawable.ic_skip_previous, small, CarUi.SURFACE2, CarUi.TEXT, "Previous", v -> Actions.perform(this, "previous")));
        row.addView(CarUi.space(this, 22, 1));
        row.addView(CarUi.circleButton(this, m.playing ? R.drawable.ic_pause : R.drawable.ic_play_arrow, big, CarUi.ACCENT, CarUi.ON_ACCENT,
                m.playing ? "Pause" : "Play", v -> Actions.perform(this, "play_pause")));
        row.addView(CarUi.space(this, 22, 1));
        row.addView(CarUi.circleButton(this, R.drawable.ic_skip_next, small, CarUi.SURFACE2, CarUi.TEXT, "Next", v -> Actions.perform(this, "next")));
        return row;
    }

    private View messagesCard(int max) {
        LinearLayout card = CarUi.card(this);
        List<Conversations.Conversation> list = Conversations.recent();
        card.addView(CarUi.cardHeader(this, R.drawable.ic_chat, "MESSAGES"));
        if (list.isEmpty()) {
            card.addView(CarUi.text(this, "No new messages", 19, CarUi.DIM, false));
            return card;
        }
        for (int i = 0; i < Math.min(max, list.size()); i++) {
            Conversations.Conversation c = list.get(i);
            card.addView(conversationRow(c, false));
        }
        if (list.size() > max) {
            TextView more = CarUi.text(this, "All messages", 16, CarUi.ACCENT, true);
            more.setPadding(0, CarUi.dp(this, 10), 0, CarUi.dp(this, 4));
            more.setOnClickListener(v -> show(MESSAGES));
            card.addView(more);
        }
        return card;
    }

    /** Sender, preview and the read / reply buttons. */
    private View conversationRow(Conversations.Conversation c, boolean full) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, CarUi.dp(this, 8), 0, CarUi.dp(this, 8));
        row.addView(CarUi.avatar(this, c.from, full ? 52 : 44));
        LinearLayout txt = column();
        txt.setPadding(CarUi.dp(this, 14), 0, CarUi.dp(this, 8), 0);
        txt.addView(CarUi.lines(CarUi.text(this, c.from.isEmpty() ? c.appLabel : c.from, 18, CarUi.TEXT, c.unread), 1));
        txt.addView(CarUi.lines(CarUi.text(this, c.text, 16, c.unread ? CarUi.TEXT : CarUi.DIM, false), full ? 3 : 1));
        txt.addView(CarUi.lines(CarUi.text(this, c.appLabel + " \u00B7 " + ago(c.time), 13, CarUi.DIM, false), 1));
        row.addView(txt, CarUi.weight(1, true));
        row.addView(CarUi.circleButton(this, R.drawable.ic_record_voice_over, 52, CarUi.SURFACE2, CarUi.TEXT, "Read aloud", v -> {
            AppLog.lastAction = Messages.read(this, c);
            shownSignature = "";
            onChanged();
        }));
        if (c.canReply()) {
            row.addView(CarUi.space(this, 8, 1));
            row.addView(CarUi.circleButton(this, R.drawable.ic_reply, 52, CarUi.ACCENT, CarUi.ON_ACCENT, "Reply by voice", v -> startReply(c)));
        }
        if (!full) row.setOnClickListener(v -> show(MESSAGES));
        return row;
    }

    private static String ago(long t) {
        return DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString();
    }

    // ------------------------------------------------------------------ music panel

    private View mediaPanel() {
        MediaBridge.Snapshot m = MediaBridge.now();
        LinearLayout col = column();
        LinearLayout card = CarUi.card(this);
        if (m.empty()) {
            card.addView(CarUi.text(this, "Nothing playing", 24, CarUi.TEXT, true));
            TextView hint = CarUi.text(this, MediaBridge.hasAccess(this) ? "Pick an app below to start music." : "Allow notification access in SPH Buttons settings to see music here.", 16, CarUi.DIM, false);
            hint.setPadding(0, CarUi.dp(this, 6), 0, 0);
            card.addView(hint);
        } else {
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            top.setGravity(landscape ? Gravity.CENTER_VERTICAL : Gravity.CENTER_HORIZONTAL);
            top.addView(art(m, landscape ? 150 : 220));
            LinearLayout txt = column();
            txt.setGravity(landscape ? Gravity.START : Gravity.CENTER_HORIZONTAL);
            txt.setPadding(landscape ? CarUi.dp(this, 20) : 0, landscape ? 0 : CarUi.dp(this, 16), 0, 0);
            TextView title = CarUi.lines(CarUi.text(this, m.title.isEmpty() ? m.appLabel : m.title, 24, CarUi.TEXT, true), 2);
            title.setGravity(landscape ? Gravity.START : Gravity.CENTER_HORIZONTAL);
            txt.addView(title);
            if (!m.artist.isEmpty()) {
                TextView a = CarUi.lines(CarUi.text(this, m.artist, 18, CarUi.DIM, false), 1);
                a.setGravity(landscape ? Gravity.START : Gravity.CENTER_HORIZONTAL);
                txt.addView(a);
            }
            TextView appName = CarUi.text(this, m.appLabel, 14, CarUi.ACCENT, true);
            appName.setPadding(0, CarUi.dp(this, 6), 0, 0);
            appName.setOnClickListener(v -> launch(m.pkg));
            txt.addView(appName);
            top.addView(txt, landscape ? CarUi.weight(1, true) : CarUi.matchWidth());
            card.addView(top);
            progress = progressBar();
            LinearLayout.LayoutParams plp = CarUi.matchWidth();
            plp.topMargin = CarUi.dp(this, 16);
            card.addView(progress, plp);
            card.addView(controls(m, 64, 84));
        }
        addCard(col, card);

        LinearLayout apps = CarUi.card(this);
        apps.addView(CarUi.cardHeader(this, R.drawable.ic_library_music, "MUSIC APPS"));
        LinearLayout row = new LinearLayout(this);
        for (String pkg : MediaBridge.mediaApps(this)) row.addView(appTile(pkg, pkg.equals(m.pkg)));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        apps.addView(hs);
        addCard(col, apps);
        return scroll(col);
    }

    private View appTile(String pkg, boolean selected) {
        LinearLayout t = column();
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = CarUi.dp(this, 8);
        t.setPadding(pad, pad, pad, pad);
        int r = CarUi.dp(this, 16);
        t.setBackground(CarUi.pressable(CarUi.round(selected ? CarUi.ACCENT_SOFT : 0x00000000, r), CarUi.round(0xFFFFFFFF, r)));
        Drawable d = CarUi.appIcon(this, pkg);
        if (d != null && d.getIntrinsicWidth() > 0) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(d);
            t.addView(iv, new LinearLayout.LayoutParams(CarUi.dp(this, 56), CarUi.dp(this, 56)));
        } else {
            t.addView(CarUi.avatar(this, CarUi.appLabel(this, pkg), 56));
        }
        TextView label = CarUi.lines(CarUi.text(this, CarUi.appLabel(this, pkg), 13, CarUi.TEXT, false), 2);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        label.setPadding(0, CarUi.dp(this, 4), 0, 0);
        t.addView(label, new LinearLayout.LayoutParams(CarUi.dp(this, 88), ViewGroup.LayoutParams.WRAP_CONTENT));
        t.setContentDescription(CarUi.appLabel(this, pkg));
        t.setOnClickListener(v -> launch(pkg));
        return t;
    }

    private void launch(String pkg) {
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) {
            Toast.makeText(this, "That app isn't installed", Toast.LENGTH_SHORT).show();
            return;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    // ------------------------------------------------------------------ phone panel

    private View phonePanel() {
        LinearLayout col = column();
        LinearLayout card = CarUi.card(this);
        card.addView(CarUi.cardHeader(this, R.drawable.ic_phone, "PHONE"));
        String fav = Actions.prefs(this).getString("favorite_number", "");
        card.addView(CarUi.grid(this, landscape ? 4 : 2,
                CarUi.pill(this, R.drawable.ic_mic, "Voice call", true, v -> Voice.assistant(this)),
                fav.isEmpty() ? null : CarUi.pill(this, R.drawable.ic_star, "Favorite", false, v -> Actions.perform(this, "call_favorite")),
                CarUi.pill(this, R.drawable.ic_dialpad, "Keypad", false, v -> Actions.perform(this, "open_dialer")),
                CarUi.pill(this, R.drawable.ic_history, "Recents", false, v -> openRecents())));
        addCard(col, card);

        LinearLayout favs = CarUi.card(this);
        favs.addView(CarUi.cardHeader(this, R.drawable.ic_star, "FAVORITE CONTACTS"));
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            favs.addView(CarUi.text(this, "Show the contacts you've starred, for one-tap calls.", 16, CarUi.DIM, false));
            LinearLayout r = new LinearLayout(this);
            r.setPadding(0, CarUi.dp(this, 12), 0, 0);
            r.addView(CarUi.pill(this, R.drawable.ic_star, "Show favorites", true,
                    v -> requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_CONTACTS)));
            favs.addView(r);
        } else {
            List<String[]> starred = starredContacts();
            if (starred.isEmpty()) {
                favs.addView(CarUi.text(this, "Star contacts in your contacts app to see them here.", 16, CarUi.DIM, false));
            }
            int perRow = landscape ? 5 : 3;
            LinearLayout r = null;
            for (int i = 0; i < starred.size(); i++) {
                if (i % perRow == 0) {
                    r = new LinearLayout(this);
                    favs.addView(r, CarUi.matchWidth());
                }
                String[] ct = starred.get(i);
                r.addView(contactTile(ct[0], ct[1]), CarUi.weight(1, true));
            }
            if (r != null) for (int i = starred.size() % perRow; i > 0 && i < perRow; i++) r.addView(new View(this), CarUi.weight(1, true));
        }
        addCard(col, favs);
        return scroll(col);
    }

    private View contactTile(String id, String name) {
        LinearLayout t = column();
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = CarUi.dp(this, 8);
        t.setPadding(pad, pad, pad, pad);
        int r = CarUi.dp(this, 16);
        t.setBackground(CarUi.pressable(CarUi.round(0x00000000, r), CarUi.round(0xFFFFFFFF, r)));
        t.addView(CarUi.avatar(this, name, 64));
        TextView label = CarUi.lines(CarUi.text(this, name, 15, CarUi.TEXT, false), 1);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, CarUi.dp(this, 6), 0, 0);
        t.addView(label, CarUi.matchWidth());
        t.setContentDescription("Call " + name);
        t.setOnClickListener(v -> callContact(id, name));
        return t;
    }

    /** Starred contacts with a phone number: [id, name]. */
    private List<String[]> starredContacts() {
        List<String[]> out = new ArrayList<>();
        try (Cursor cur = getContentResolver().query(ContactsContract.Contacts.CONTENT_URI,
                new String[]{ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY},
                ContactsContract.Contacts.STARRED + "=1 AND " + ContactsContract.Contacts.HAS_PHONE_NUMBER + "=1",
                null, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " ASC")) {
            while (cur != null && cur.moveToNext()) out.add(new String[]{cur.getString(0), cur.getString(1)});
        } catch (RuntimeException e) {
            AppLog.add("Could not read favorite contacts: " + e.getMessage());
        }
        return out;
    }

    private void callContact(String id, String name) {
        List<String> numbers = new ArrayList<>();
        try (Cursor cur = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?", new String[]{id}, null)) {
            while (cur != null && cur.moveToNext()) {
                String n = cur.getString(0);
                if (n != null && !numbers.contains(n)) numbers.add(n);
            }
        } catch (RuntimeException ignored) {
        }
        if (numbers.isEmpty()) return;
        if (numbers.size() == 1) {
            AppLog.lastAction = Actions.call(this, numbers.get(0), name);
            return;
        }
        new AlertDialog.Builder(this).setTitle("Call " + name)
                .setItems(numbers.toArray(new String[0]), (d, w) -> AppLog.lastAction = Actions.call(this, numbers.get(w), name))
                .show();
    }

    private void openRecents() {
        Intent i = new Intent(Intent.ACTION_VIEW, CallLog.Calls.CONTENT_URI);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            Actions.perform(this, "open_dialer");
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        shownSignature = "";
        onChanged();
    }

    // ------------------------------------------------------------------ messages panel

    private View messagesPanel() {
        LinearLayout col = column();
        List<Conversations.Conversation> list = Conversations.recent();
        if (list.isEmpty()) {
            LinearLayout card = CarUi.card(this);
            card.addView(CarUi.text(this, "No new messages", 24, CarUi.TEXT, true));
            TextView hint = CarUi.text(this, MediaBridge.hasAccess(this)
                    ? "Messages from your texting and chat apps will show here while you drive."
                    : "Allow notification access in SPH Buttons settings to see messages here.", 16, CarUi.DIM, false);
            hint.setPadding(0, CarUi.dp(this, 6), 0, 0);
            card.addView(hint);
            addCard(col, card);
            return scroll(col);
        }
        for (Conversations.Conversation c : list) {
            LinearLayout card = CarUi.card(this);
            card.addView(conversationRow(c, true));
            View markRead = !c.unread ? null : CarUi.pill(this, R.drawable.ic_done, "Mark read", false, v -> {
                Conversations.markRead(this, c);
                shownSignature = "";
                onChanged();
            });
            View openIt = CarUi.pill(this, R.drawable.ic_exit_to_app, "Open", false, v -> Conversations.open(this, c));
            card.addView(CarUi.grid(this, 2, markRead, openIt));
            addCard(col, card);
        }
        return scroll(col);
    }

    // ------------------------------------------------------------------ apps panel

    private View appsPanel() {
        LinearLayout col = column();
        LinearLayout card = CarUi.card(this);
        card.addView(CarUi.cardHeader(this, R.drawable.ic_apps, "YOUR CAR APPS"));
        List<String> apps = carApps(this);
        int perRow = landscape ? 6 : 4;
        LinearLayout r = null;
        int n = apps.size() + 1;
        for (int i = 0; i < n; i++) {
            if (i % perRow == 0) {
                r = new LinearLayout(this);
                card.addView(r, CarUi.matchWidth());
            }
            View tile = i < apps.size() ? appTile(apps.get(i), false) : editTile();
            r.addView(tile, CarUi.weight(1, true));
        }
        for (int i = n % perRow; i > 0 && i < perRow; i++) r.addView(new View(this), CarUi.weight(1, true));
        addCard(col, card);
        return scroll(col);
    }

    private View editTile() {
        LinearLayout t = column();
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = CarUi.dp(this, 8);
        t.setPadding(pad, pad, pad, pad);
        FrameLayout circle = CarUi.circleButton(this, R.drawable.ic_settings, 56, CarUi.SURFACE2, CarUi.TEXT, "Choose car apps", v -> chooseCarApps());
        t.addView(circle);
        TextView label = CarUi.text(this, "Choose", 13, CarUi.TEXT, false);
        label.setGravity(Gravity.CENTER);
        t.addView(label, CarUi.matchWidth());
        return t;
    }

    /** The apps on the Apps panel: the user's choice, or sensible defaults. */
    static List<String> carApps(Context c) {
        String saved = Actions.prefs(c).getString("car_apps", "");
        List<String> out = new ArrayList<>();
        PackageManager pm = c.getPackageManager();
        if (!saved.isEmpty()) {
            for (String p : saved.split(",")) if (!p.isEmpty() && pm.getLaunchIntentForPackage(p) != null) out.add(p);
            return out;
        }
        List<String> defaults = new ArrayList<>(Arrays.asList(
                Actions.prefs(c).getString("nav_package", Actions.MAPS), Actions.WAZE,
                Actions.prefs(c).getString("music_package", "com.spotify.music"),
                "com.google.android.apps.youtube.music", "com.spotify.music", "com.google.android.apps.podcasts",
                "com.audible.application", "com.pandora.android", "com.amazon.mp3",
                android.provider.Telephony.Sms.getDefaultSmsPackage(c), "com.whatsapp", "org.telegram.messenger",
                "org.thoughtcrime.securesms"));
        for (String p : defaults) {
            if (p != null && !out.contains(p) && pm.getLaunchIntentForPackage(p) != null) out.add(p);
        }
        return out;
    }

    private void chooseCarApps() {
        Intent q = new Intent(Intent.ACTION_MAIN);
        q.addCategory(Intent.CATEGORY_LAUNCHER);
        List<String[]> items = new ArrayList<>();
        for (android.content.pm.ResolveInfo ri : getPackageManager().queryIntentActivities(q, 0)) {
            String pkg = ri.activityInfo.packageName;
            boolean dup = false;
            for (String[] it : items) if (it[1].equals(pkg)) dup = true;
            if (!dup && !pkg.equals(getPackageName())) items.add(new String[]{ri.loadLabel(getPackageManager()).toString(), pkg});
        }
        items.sort((x, y) -> x[0].compareToIgnoreCase(y[0]));
        List<String> chosen = carApps(this);
        String[] labels = new String[items.size()];
        boolean[] checked = new boolean[items.size()];
        for (int i = 0; i < items.size(); i++) {
            labels[i] = items.get(i)[0];
            checked[i] = chosen.contains(items.get(i)[1]);
        }
        new AlertDialog.Builder(this).setTitle("Car apps")
                .setMultiChoiceItems(labels, checked, (d, w, on) -> checked[w] = on)
                .setPositiveButton("Save", (d, w) -> {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < items.size(); i++) if (checked[i]) sb.append(items.get(i)[1]).append(',');
                    Actions.prefs(this).edit().putString("car_apps", sb.toString()).apply();
                    shownSignature = "";
                    onChanged();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------------ voice: reply and destination

    void startReply(Conversations.Conversation c) {
        if (!c.canReply()) {
            Toast.makeText(this, c.appLabel + " doesn't allow replies from here", Toast.LENGTH_LONG).show();
            return;
        }
        replyKey = c.key;
        listen(REQ_REPLY, "Reply to " + (c.from.isEmpty() ? c.appLabel : c.from));
    }

    private void startDestinationSearch() {
        listen(REQ_DEST, "Where to?");
    }

    private void listen(int request, String prompt) {
        Voice.prepareMic(this);
        Messages.stopSpeaking();
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, prompt);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        try {
            startActivityForResult(i, request);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No speech recognition on this phone", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null) return;
        ArrayList<String> words = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (words == null || words.isEmpty() || words.get(0).trim().isEmpty()) return;
        String said = words.get(0).trim();
        if (request == REQ_REPLY) {
            Conversations.Conversation c = Conversations.find(replyKey);
            if (c != null) confirmReply(c, said);
        } else if (request == REQ_DEST) {
            AppLog.lastAction = Actions.navigateTo(this, said);
        }
    }

    /** Big confirm screen: shows (and optionally reads back) the reply before sending. */
    void confirmReply(Conversations.Conversation c, String said) {
        String to = c.from.isEmpty() ? c.appLabel : c.from;
        overlay.removeAllViews();
        LinearLayout card = CarUi.card(this);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = CarUi.dp(this, 24);
        card.setPadding(p, p, p, p);
        TextView head = CarUi.text(this, "Reply to " + to, 18, CarUi.DIM, true);
        card.addView(head);
        TextView body = CarUi.lines(CarUi.text(this, "\u201C" + said + "\u201D", 26, CarUi.TEXT, true), 5);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setPadding(0, CarUi.dp(this, 12), 0, CarUi.dp(this, 20));
        card.addView(body);
        View send = CarUi.pill(this, R.drawable.ic_send, "Send", true, v -> {
            boolean ok = Conversations.reply(this, c, said);
            if (ok) Conversations.markRead(this, c);
            hideOverlay();
            Toast.makeText(this, ok ? "Sent to " + to : "Couldn't send. Try opening " + c.appLabel, Toast.LENGTH_LONG).show();
            shownSignature = "";
            onChanged();
        });
        card.addView(CarUi.grid(this, 1, send), CarUi.matchWidth());
        card.addView(CarUi.grid(this, 2,
                CarUi.pill(this, R.drawable.ic_mic, "Again", false, v -> {
                    hideOverlay();
                    startReply(c);
                }),
                CarUi.pill(this, R.drawable.ic_close, "Cancel", false, v -> hideOverlay())), CarUi.matchWidth());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                landscape ? CarUi.dp(this, 560) : ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        int m = CarUi.dp(this, 16);
        lp.setMargins(m, m, m, m);
        overlay.addView(card, lp);
        overlay.setVisibility(View.VISIBLE);
        if (Actions.prefs(this).getBoolean("read_back", true)) Messages.say(this, "Reply to " + to + ": " + said);
    }

    private void hideOverlay() {
        overlay.setVisibility(View.GONE);
        overlay.removeAllViews();
        Messages.stopSpeaking();
    }

    boolean confirmShowing() {
        return overlay.getVisibility() == View.VISIBLE;
    }

    // ------------------------------------------------------------------ knob control

    private View rotaryFocus;
    private boolean rotaryActive;

    /** The open car screen, for routing knob turns to it (null if not open). */
    static CarActivity visibleInstance() {
        CarActivity a = current.get();
        return a != null && visible && !a.isFinishing() ? a : null;
    }

    /** Knob turned or pushed: move the highlight through the screen's buttons, or press the highlighted one. */
    String rotary(String knob) {
        List<View> targets = new ArrayList<>();
        View root = overlay.getVisibility() == View.VISIBLE ? overlay : getWindow().getDecorView();
        // the container itself is never a stop (the confirm backdrop is clickable only to block touches)
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int c = 0; c < g.getChildCount(); c++) collectTargets(g.getChildAt(c), targets);
        }
        if (targets.isEmpty()) return "nothing to select";
        int i = rotaryFocus == null ? -1 : targets.indexOf(rotaryFocus);
        switch (knob) {
            case "KNOB_RIGHT":
                i = i < 0 ? 0 : Math.min(targets.size() - 1, i + 1);
                break;
            case "KNOB_LEFT":
                i = i < 0 ? 0 : Math.max(0, i - 1);
                break;
            case "KNOB_PUSH":
                if (i < 0 || !rotaryActive) {
                    i = 0;
                    break;
                }
                View pressed = targets.get(i);
                String what = describe(pressed);
                pressed.performClick();
                return "pressed " + what;
            default:
                return "unknown knob action";
        }
        setRotaryFocus(targets.get(i));
        return "highlighted " + describe(rotaryFocus);
    }

    View rotaryFocus() {
        return rotaryActive ? rotaryFocus : null;
    }

    private static String describe(View v) {
        CharSequence d = v.getContentDescription();
        if (d != null) return d.toString();
        if (v instanceof TextView) return ((TextView) v).getText().toString();
        return v.getClass().getSimpleName();
    }

    /** Every visible, tappable view, in screen order. */
    private static void collectTargets(View v, List<View> out) {
        if (!v.isShown() || !v.isEnabled()) return;
        if (v.isClickable() && v.getWidth() > 0 && v.getHeight() > 0) out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTargets(g.getChildAt(i), out);
        }
    }

    private void setRotaryFocus(View v) {
        if (rotaryFocus != null) rotaryFocus.setForeground(null);
        rotaryFocus = v;
        rotaryActive = true;
        if (v == null) return;
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
        ring.setColor(0x1FFFFFFF);
        ring.setStroke(CarUi.dp(this, 4), 0xFFFFFFFF);
        ring.setCornerRadius(Math.min(v.getWidth(), v.getHeight()) / 2f);
        v.setForeground(ring);
        android.graphics.Rect r = new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight());
        v.requestRectangleOnScreen(r, false);
    }

    private void clearRotary() {
        if (rotaryFocus != null) rotaryFocus.setForeground(null);
        rotaryFocus = null;
        rotaryActive = false;
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (rotaryActive && ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) clearRotary();
        return super.dispatchTouchEvent(ev);
    }

    // ------------------------------------------------------------------ leaving

    private void askExit() {
        new AlertDialog.Builder(this)
                .setTitle("Leave the car screen?")
                .setMessage("The car bar will also be hidden until the stereo connects again or you open the car screen.")
                .setPositiveButton("Leave", (d, w) -> {
                    CarMode.stop(this);
                    finish();
                })
                .setNegativeButton("Stay", null)
                .show();
    }
}
