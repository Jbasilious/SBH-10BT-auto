package app.sphbuttons;

import android.content.Context;
import android.graphics.PixelFormat;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A slim bar that stays on the edge of the screen over other apps (Maps, Spotify...) while car mode
 * is on, so the car screen, music, phone, messages and the assistant are always one tap away.
 * Uses the "display over other apps" permission.
 */
final class CarBar {
    private CarBar() {}

    private static LinearLayout bar;
    private static FrameLayout play;
    private static TextView badge;
    private static boolean shownPlaying;
    private static final AppLog.Watcher watcher = CarBar::refresh;
    private static Context app;

    static boolean wanted(Context c) {
        return CarMode.active && !CarActivity.visible
                && Actions.prefs(c).getBoolean("car_bar", true)
                && Settings.canDrawOverlays(c);
    }

    static boolean showing() {
        return bar != null;
    }

    /** The bar's view while shown (for tests and screenshots). */
    static View view() {
        return bar;
    }

    /** For tests: drop the bar without touching the window manager. */
    static void reset() {
        AppLog.unwatch(watcher);
        bar = null;
        play = null;
        badge = null;
    }

    /** Shows or hides the bar to match car mode; call on the main thread. */
    static void update(Context c) {
        if (c == null) return;
        app = c.getApplicationContext();
        boolean want = wanted(app);
        if (want && bar == null) show();
        else if (!want && bar != null) hide();
        else if (bar != null) refresh();
    }

    private static void show() {
        Context c = app;
        WindowManager wm = c.getSystemService(WindowManager.class);
        bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = CarUi.dp(c, 6);
        bar.setPadding(pad, pad, pad, pad);
        bar.setBackground(CarUi.round(0xEE161B22, CarUi.dp(c, 30)));

        add(CarUi.circleButton(c, R.drawable.ic_home, 52, 0x00000000, CarUi.TEXT, "Car screen", v -> CarActivity.open(c, "home")));
        add(CarUi.circleButton(c, R.drawable.ic_navigation, 52, 0x00000000, CarUi.TEXT, "Navigation", v -> Actions.perform(c, "open_nav_app")));
        play = CarUi.circleButton(c, R.drawable.ic_play_arrow, 52, 0x00000000, CarUi.TEXT, "Play or pause", v -> Actions.perform(c, "play_pause"));
        play.setOnLongClickListener(v -> {
            Actions.perform(c, "open_music_app");
            return true;
        });
        add(play);
        add(CarUi.circleButton(c, R.drawable.ic_phone, 52, 0x00000000, CarUi.TEXT, "Phone", v -> CarActivity.open(c, "phone")));
        FrameLayout messages = CarUi.circleButton(c, R.drawable.ic_chat, 52, 0x00000000, CarUi.TEXT, "Messages", v -> CarActivity.open(c, "messages"));
        badge = CarUi.text(c, "", 10, 0xFFFFFFFF, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(CarUi.oval(CarUi.BADGE));
        int bs = CarUi.dp(c, 18);
        messages.addView(badge, new FrameLayout.LayoutParams(bs, bs, Gravity.TOP | Gravity.END));
        add(messages);
        add(CarUi.circleButton(c, R.drawable.ic_mic, 52, CarUi.ACCENT, CarUi.ON_ACCENT, "Voice assistant", v -> Voice.assistant(c)));

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        boolean left = "left".equals(Actions.prefs(c).getString("car_bar_side", "right"));
        lp.gravity = (left ? Gravity.START : Gravity.END) | Gravity.CENTER_VERTICAL;
        lp.x = CarUi.dp(c, 6);
        try {
            wm.addView(bar, lp);
            AppLog.watch(watcher);
            refresh();
        } catch (RuntimeException e) {
            AppLog.add("Car bar could not be shown: " + e.getMessage());
            bar = null;
        }
    }

    private static void add(View v) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        lp.topMargin = CarUi.dp(v.getContext(), 2);
        lp.bottomMargin = CarUi.dp(v.getContext(), 2);
        bar.addView(v);
    }

    private static void hide() {
        AppLog.unwatch(watcher);
        try {
            app.getSystemService(WindowManager.class).removeView(bar);
        } catch (RuntimeException ignored) {
        }
        bar = null;
        play = null;
        badge = null;
    }

    static void refresh() {
        if (bar == null) return;
        if (!wanted(app)) {
            hide();
            return;
        }
        boolean playing = MediaBridge.now().playing;
        if (playing != shownPlaying || play.getTag() == null) {
            shownPlaying = playing;
            play.setTag(Boolean.TRUE);
            ((android.widget.ImageView) play.getChildAt(0)).setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play_arrow);
        }
        int unread = Conversations.unreadCount();
        badge.setText(unread > 9 ? "9+" : String.valueOf(unread));
        badge.setVisibility(unread > 0 ? View.VISIBLE : View.GONE);
    }
}
