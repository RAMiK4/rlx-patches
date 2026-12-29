/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.glass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.SeekBar;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.instagram.settings.preference.ScreenBuilder;
import app.morphe.extension.shared.Utils;
import app.rlx.extension.instagram.glassmenus.GlassMenus;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public class GlassScreenTest {
    public static class Host extends PreferenceActivity {}

    private Host host;
    private PreferenceHelper helper;

    @Before
    public void setUp() {
        host = Robolectric.buildActivity(Host.class).create().get();
        Utils.setContext(host.getApplicationContext());
        resetStore();
        host.getPreferenceManager().setSharedPreferencesName(Constants.PIKO_SETTINGS);
        SettingsStatus.glassNavigationBar = true;
        GlassMenus.enable();
    }

    @After
    public void tearDown() {
        SettingsStatus.glassNavigationBar = false;
        ReflectionHelpers.setStaticField(GlassMenus.class, "included", false);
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
    public void appearanceOpensTheGlassScreen() {
        assertNotNull(open(Constants.PIKO_FRAGMENT_APPEARANCE).findPreference(GlassScreen.FRAGMENT));

        PreferenceScreen screen = open(GlassScreen.FRAGMENT);
        for (String key : new String[]{Settings.GLASS_NAVIGATION_BAR.key, GlassSettings.NAVIGATION_BLUR.key,
                GlassSettings.NAVIGATION_TINT.key, GlassSettings.NAVIGATION_HEIGHT.key,
                GlassSettings.NAVIGATION_GAP.key, GlassMenus.GLASS_MENUS.key, GlassMenus.SHEETS.key,
                GlassMenus.COMMENTS.key, GlassMenus.CONTEXT_MENUS.key, GlassMenus.DIALOGS.key,
                GlassMenus.REELS_COMMENT_BOX.key, GlassSettings.MENU_BLUR.key, GlassSettings.MENU_TINT.key}) {
            assertNotNull(key, screen.findPreference(key));
        }
    }

    @Test
    public void slidersFollowTheirSwitch() {
        PreferenceScreen screen = open(GlassScreen.FRAGMENT);
        Preference blur = screen.findPreference(GlassSettings.MENU_BLUR.key);
        assertTrue(blur.isEnabled());

        SharedPref.setBooleanPref(GlassMenus.GLASS_MENUS.key, false);
        helper.updateDependencies(screen);
        assertFalse(blur.isEnabled());
        assertTrue(screen.findPreference(GlassSettings.NAVIGATION_BLUR.key).isEnabled());
    }

    @Test
    public void sliderSavesItsValue() {
        PreferenceScreen screen = open(GlassScreen.FRAGMENT);
        Preference height = screen.findPreference(GlassSettings.NAVIGATION_HEIGHT.key);
        View row = height.getView(null, new FrameLayout(host));
        SeekBar slider = row.findViewWithTag("rlx_glass_slider");
        assertEquals(50 - 44, slider.getProgress());
        assertEquals(60 - 44, slider.getMax());

        SeekBar.OnSeekBarChangeListener listener = ReflectionHelpers.getField(slider, "mOnSeekBarChangeListener");
        listener.onStartTrackingTouch(slider);
        listener.onProgressChanged(slider, 10, true);
        assertEquals(50, GlassSettings.NAVIGATION_HEIGHT.get());
        listener.onStopTrackingTouch(slider);
        assertEquals(54, GlassSettings.NAVIGATION_HEIGHT.get());
    }

    @Test
    public void valuesOutOfRangeAreCorrected() {
        SharedPref.setStringPref(GlassSettings.MENU_BLUR.key, "900");
        assertEquals(40, GlassSettings.MENU_BLUR.get());
        SharedPref.setStringPref(GlassSettings.MENU_BLUR.key, "x");
        assertEquals(30, GlassSettings.MENU_BLUR.get());
    }

    @Test
    public void commentsHaveTheirOwnSetting() {
        FrameLayout sheet = new FrameLayout(host);
        java.util.function.BooleanSupplier setting = ReflectionHelpers.callConstructor(
                ReflectionHelpers.loadClass(getClass().getClassLoader(), GlassMenus.class.getName() + "$SheetSetting")
                        .asSubclass(java.util.function.BooleanSupplier.class),
                ReflectionHelpers.ClassParameter.from(View.class, sheet));
        ReflectionHelpers.setStaticField(GlassMenus.class, "commentsViewIds", new int[]{7});
        SharedPref.setBooleanPref(GlassMenus.COMMENTS.key, false);
        assertTrue(setting.getAsBoolean());

        View composer = new View(host);
        composer.setId(7);
        sheet.addView(composer);
        assertFalse(setting.getAsBoolean());

        SharedPref.setBooleanPref(GlassMenus.COMMENTS.key, true);
        assertTrue(setting.getAsBoolean());
        SharedPref.setBooleanPref(GlassMenus.SHEETS.key, false);
        assertTrue(setting.getAsBoolean());
        ReflectionHelpers.setStaticField(GlassMenus.class, "commentsViewIds", null);
    }
}
