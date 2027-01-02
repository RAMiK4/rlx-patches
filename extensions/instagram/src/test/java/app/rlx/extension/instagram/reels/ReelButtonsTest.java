/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.reels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;
import android.view.View;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.instagram.settings.preference.ScreenBuilder;
import app.morphe.extension.shared.Utils;
import app.rlx.extension.instagram.feedsound.FeedSound;
import kotlin.jvm.functions.Function1;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public class ReelButtonsTest {
    public static class Host extends PreferenceActivity {}

    private final Object column = new Object();
    private final Object composer = new Object();
    private Host host;
    private PreferenceHelper helper;

    @Before
    public void setUp() {
        host = Robolectric.buildActivity(Host.class).create().get();
        Utils.setContext(host.getApplicationContext());
        resetStore();
        host.getPreferenceManager().setSharedPreferencesName(Constants.PIKO_SETTINGS);
    }

    @After
    public void tearDown() {
        ReelButtons.end();
        ReflectionHelpers.setStaticField(ReelButtons.class, "included", false);
        ReflectionHelpers.setStaticField(ReelProgressBar.class, "included", false);
        ReflectionHelpers.setStaticField(FeedSound.class, "included", false);
        resetStore();
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private PreferenceScreen open(String key) {
        PreferenceScreen screen = host.getPreferenceManager().createPreferenceScreen(host);
        helper = new PreferenceHelper(host);
        new ScreenBuilder(host, screen, helper).buildFragment(key);
        return screen;
    }

    @Test
    public void saveButtonIsLeftAlone() {
        Drawable icon = new ColorDrawable();
        Function1<Object, Object> handler = event -> null;
        ReelButtons.begin(new Object(), composer);
        assertSame(icon, ReelButtons.icon(icon));
        assertSame(handler, ReelButtons.click(handler));
        assertSame(handler, ReelButtons.longClick(handler));
        assertEquals("Save", ReelButtons.description("Save"));
        assertEquals(7, ReelButtons.viewId(7));
        assertTrue(ReelButtons.selected(true));
    }

    @Test
    public void buttonReplacesTheSaveButton() {
        Object component = new Object();
        assertTrue(ReelButtons.registerClean(component, column));
        Function1<Object, Object> handler = event -> null;
        ReelButtons.begin(component, composer);
        assertTrue(ReelButtons.icon(new ColorDrawable()) instanceof CornersDrawable);
        assertFalse(handler == ReelButtons.click(handler));
        assertNull(ReelButtons.longClick(handler));
        assertEquals("piko_rlx_reel_clean_screen", ReelButtons.description("Save"));
        assertEquals(View.NO_ID, ReelButtons.viewId(7));
        assertFalse(ReelButtons.selected(true));

        // The next one is drawn on the same thread.
        ReelButtons.end();
        assertTrue(ReelButtons.selected(true));
    }

    @Test
    public void iconsHaveTheSizeOfTheOthers() {
        // Instagram draws its icons on 24 by 24 dp in the middle of 44 by 44.
        for (CornersDrawable.Kind kind : CornersDrawable.Kind.values()) {
            android.graphics.RectF bounds = new android.graphics.RectF();
            CornersDrawable icon = new CornersDrawable(kind, 44);
            for (String field : new String[]{"outwards", "inwards"}) {
                android.graphics.Path path = ReflectionHelpers.getField(icon, field);
                path.computeBounds(bounds, true);
                assertEquals(22, bounds.centerX(), 0.01f);
                assertEquals(22, bounds.centerY(), 0.01f);
                // A bit smaller, together with the width of the line.
                assertEquals(17.6f, bounds.width(), 0.01f);
                assertEquals(17.6f, bounds.height(), 0.01f);
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void iconsHaveTheShadowOfTheOthers() {
        // Measured on Instagram's own icons at 132 px: black, 20 %, blurred by 7 px, in the middle.
        CornersDrawable icon = new CornersDrawable(CornersDrawable.Kind.FILL, 132);
        int[] alphas = alphas(icon);
        // Next to the middle of the left line, a quarter of the icon's height from the top.
        int line = (int) (13.2f * 3);
        int y = 48;
        assertEquals(255, alphas[y * 132 + line], 5);
        int near = alphas[y * 132 + line - 6];
        assertTrue("" + near, near >= 8 && near <= 25);
        assertTrue(alphas[y * 132 + line - 15] < near);
        assertEquals(0, alphas[y * 132 + 2]);

        // It fades with the icon.
        icon.setAlpha(0);
        for (int alpha : alphas(icon)) assertEquals(0, alpha);
    }

    private static int[] alphas(CornersDrawable icon) {
        android.graphics.Bitmap bitmap =
                android.graphics.Bitmap.createBitmap(132, 132, android.graphics.Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, 132, 132);
        icon.draw(new android.graphics.Canvas(bitmap));
        int[] pixels = new int[132 * 132];
        bitmap.getPixels(pixels, 0, 132, 0, 0, 132, 132);
        for (int i = 0; i < pixels.length; i++) pixels[i] = android.graphics.Color.alpha(pixels[i]);
        return pixels;
    }

    @Test
    public void hiddenSaveButtonIsStillMadeForTheCopies() {
        ReelButtons.enable();
        assertTrue(ReelButtons.isAnyEnabled());
        SharedPref.setBooleanPref(ReelButtons.CLEAN_SCREEN_BUTTON.key, false);
        SharedPref.setBooleanPref(ReelButtons.FILL_BUTTON.key, false);
        assertFalse(ReelButtons.isAnyEnabled());
        SharedPref.setBooleanPref(ReelButtons.FILL_BUTTON.key, true);
        assertTrue(ReelButtons.isAnyEnabled());
    }

    @Test
    public void reelsPageHasTheSettings() {
        assertFalse(SettingsStatus.reelsSection());
        assertNull(open(Constants.PIKO_FRAGMENT_REELS).findPreference(ReelButtons.FILL_BUTTON.key));

        ReelButtons.enable();
        assertTrue(SettingsStatus.reelsSection());
        PreferenceScreen screen = open(Constants.PIKO_FRAGMENT_REELS);
        assertNotNull(screen.findPreference(ReelButtons.FILL_BUTTON.key));
        assertNotNull(screen.findPreference(ReelButtons.FILL_NEXT_REELS.key));
        assertNotNull(screen.findPreference(ReelButtons.CLEAN_SCREEN_BUTTON.key));
        assertNotNull(screen.findPreference(ReelButtons.CLEAN_NEXT_REELS.key));
        // Both are on by default.
        assertTrue(ReelButtons.isFillEnabled());
        assertTrue(ReelButtons.isCleanEnabled());

        assertNull(screen.findPreference(ReelProgressBar.RAISE.key));
        ReelProgressBar.enable();
        assertNotNull(open(Constants.PIKO_FRAGMENT_REELS).findPreference(ReelProgressBar.RAISE.key));
    }

    @Test
    public void postsPageHasTheSoundSetting() {
        FeedSound.enable();
        assertTrue(SettingsStatus.postsSection());
        assertNotNull(open(Constants.PIKO_FRAGMENT_POSTS).findPreference(FeedSound.START_WITH_SOUND.key));
    }
}
