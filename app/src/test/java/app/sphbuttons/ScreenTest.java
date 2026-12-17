package app.sphbuttons;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import app.sphbuttons.crp.Buttons;

@RunWith(RobolectricTestRunner.class)

public class ScreenTest {
    @Before
    public void resetState() {
        TestReset.all();
    }

    private static void collect(View v, List<Button> out) {
        if (v instanceof Button) out.add((Button) v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
        }
    }

    @Test
    public void everyStereoButtonHasARow() {
        Set<String> shown = new HashSet<>();
        shown.addAll(Arrays.asList(MainActivity.STEREO_BUTTONS));
        shown.addAll(Arrays.asList(MainActivity.KNOB));
        shown.addAll(Arrays.asList(MainActivity.MEDIA));
        assertEquals(new HashSet<>(Arrays.asList(Buttons.ALL)), shown);
        for (String b : Buttons.ALL) assertTrue(b, !MainActivity.buttonName(b).equals(b));
    }

    @Test
    public void tappingARowChangesTheAction() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        List<Button> buttons = new ArrayList<>();
        collect(a.getWindow().getDecorView(), buttons);
        Button navi = null;
        for (Button b : buttons) if (b.getText().toString().startsWith("Navi  ")) navi = b;
        assertNotNull("Navi row", navi);
        assertTrue(navi.getText().toString(), navi.getText().toString().endsWith("Open navigation app"));

        navi.performClick();
        AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(d);
        int spotifyIndex = Arrays.asList(Actions.IDS).indexOf("open_music_app");
        shadowOf(d.getListView()).performItemClick(spotifyIndex);

        assertEquals("open_music_app", Actions.actionFor(RuntimeEnvironment.getApplication(), "NAVI"));
        assertTrue(navi.getText().toString(), navi.getText().toString().endsWith("Open music app"));
    }

    @Test
    public void appPickerRowShowsCurrentApp() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        List<Button> buttons = new ArrayList<>();
        collect(a.getWindow().getDecorView(), buttons);
        boolean found = false;
        for (Button b : buttons) if (b.getText().toString().startsWith("Music app:")) found = true;
        assertTrue("Music app row", found);
    }
}
