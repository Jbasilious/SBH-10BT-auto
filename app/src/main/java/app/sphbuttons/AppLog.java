package app.sphbuttons;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/** Keeps recent log lines in memory for the screen, and all of them in a file for sharing. */
public final class AppLog {
    public interface Watcher {
        void onChanged();
    }

    private static final int KEEP = 400;
    private static final ArrayDeque<String> lines = new ArrayDeque<>();
    private static final CopyOnWriteArrayList<Watcher> watchers = new CopyOnWriteArrayList<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static File file;
    public static volatile String state = "Not running";
    public static volatile String lastButton = "-";
    public static volatile String lastAction = "";
    public static final StringBuffer info = new StringBuffer();

    private AppLog() {}

    public static synchronized void init(Context c) {
        if (file == null) file = new File(c.getFilesDir(), "log.txt");
        if (file.length() > 5_000_000) file.delete();
    }

    public static File file() {
        return file;
    }

    public static void add(String s) {
        String line = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(new Date()) + "  " + s;
        synchronized (AppLog.class) {
            lines.addLast(line);
            while (lines.size() > KEEP) lines.removeFirst();
            if (file != null) {
                try (FileWriter w = new FileWriter(file, true)) {
                    w.write(line);
                    w.write('\n');
                } catch (IOException ignored) {
                }
            }
        }
        notifyWatchers();
    }

    public static synchronized String recent(int n) {
        StringBuilder sb = new StringBuilder();
        int skip = Math.max(0, lines.size() - n);
        int i = 0;
        for (String l : lines) {
            if (i++ < skip) continue;
            sb.append(l).append('\n');
        }
        return sb.toString();
    }

    public static synchronized void clear() {
        lines.clear();
        if (file != null) file.delete();
        notifyWatchers();
    }

    public static void notifyWatchers() {
        main.post(() -> {
            app.sphbuttons.ui.AppState.bump(); // Compose screens refresh from this
            for (Watcher w : watchers) w.onChanged();
        });
    }

    /** For tests: forget screens registered by earlier tests. */
    static void clearWatchers() {
        watchers.clear();
    }

    public static void watch(Watcher w) {
        watchers.add(w);
    }

    public static void unwatch(Watcher w) {
        watchers.remove(w);
    }
}
