package app.sphbuttons;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;

/** Renders a screen to a PNG (needs Robolectric's native graphics). */
final class Shots {
    private Shots() {}

    static final File DIR = new File(System.getProperty("shots.dir", "build/shots"));

    /** Renders the whole content, including what is scrolled off screen, at the given width. */
    static File full(Activity a, String name, int widthPx) throws Exception {
        View root = a.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
        return save(root, name, root.getMeasuredWidth(), root.getMeasuredHeight());
    }

    /** Renders exactly one screen of the given size. */
    static File screen(Activity a, String name, int w, int h) throws Exception {
        View root = a.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        return save(root, name, w, h);
    }

    static File save(View v, String name, int w, int h) throws Exception {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(bmp));
        DIR.mkdirs();
        File f = new File(DIR, name + ".png");
        try (FileOutputStream out = new FileOutputStream(f)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        return f;
    }
}
