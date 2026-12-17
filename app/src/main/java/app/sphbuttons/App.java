package app.sphbuttons;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;

/** Records any crash in the app log (and a separate file), so a log sent after a test shows what broke. */
public class App extends Application {
    static final String CRASH_FILE = "last-crash.txt";

    @Override
    public void onCreate() {
        super.onCreate();
        AppLog.init(this);
        installCrashHandler(this);
    }

    static void installCrashHandler(Context c) {
        Context app = c.getApplicationContext();
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        if (previous instanceof CrashRecorder) return;
        Thread.setDefaultUncaughtExceptionHandler(new CrashRecorder(app, previous));
    }

    static final class CrashRecorder implements Thread.UncaughtExceptionHandler {
        private final Context app;
        private final Thread.UncaughtExceptionHandler next;

        CrashRecorder(Context app, Thread.UncaughtExceptionHandler next) {
            this.app = app;
            this.next = next;
        }

        @Override
        public void uncaughtException(Thread t, Throwable e) {
            try {
                record(app, t, e);
            } catch (Throwable ignored) {
                // never let crash recording hide the real crash
            }
            if (next != null) next.uncaughtException(t, e);
        }
    }

    static void record(Context app, Thread t, Throwable e) throws Exception {
        StringWriter sw = new StringWriter();
        e.printStackTrace(new PrintWriter(sw));
        String report = "CRASH in thread '" + t.getName() + "' (app " + version(app) + ", Android "
                + Build.VERSION.RELEASE + " / API " + Build.VERSION.SDK_INT + ", " + Build.MANUFACTURER + " " + Build.MODEL + ")\n" + sw;
        AppLog.add(report);
        try (FileWriter w = new FileWriter(new File(app.getFilesDir(), CRASH_FILE))) {
            w.write(System.currentTimeMillis() + "\n" + report);
        }
    }

    /** The last crash, if it happened since the user last looked; cleared once read. */
    static String takeLastCrash(Context c) {
        File f = new File(c.getFilesDir(), CRASH_FILE);
        if (!f.exists()) return null;
        try {
            byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
            f.delete();
            String s = new String(b, java.nio.charset.StandardCharsets.UTF_8);
            int nl = s.indexOf('\n');
            return nl >= 0 ? s.substring(nl + 1) : s;
        } catch (Exception e) {
            return null;
        }
    }

    static String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }
}
