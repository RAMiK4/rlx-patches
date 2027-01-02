/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import android.app.Activity;
import android.app.UiModeManager;
import android.content.res.Configuration;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public class ReelsPipTest {
    private Activity screen;

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        resetStore();
        ReflectionHelpers.setStaticField(ReelsPip.class, "included", true);
        SharedPref.setBooleanPref(ReelsPip.PIP.key, true);
        screen = Robolectric.buildActivity(Activity.class).setup().get();
    }

    @After
    public void tearDown() {
        ReflectionHelpers.setStaticField(ReelsPip.class, "included", false);
        resetStore();
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private static Configuration light() {
        Configuration light = new Configuration();
        light.uiMode = Configuration.UI_MODE_TYPE_NORMAL | Configuration.UI_MODE_NIGHT_NO;
        light.screenWidthDp = 120;
        return light;
    }

    @Test
    public void keepsTheThemeOfInstagram() {
        Configuration light = light();
        Configuration own = ReelsPip.keepTheme(screen, light, UiModeManager.MODE_NIGHT_YES);
        assertEquals(Configuration.UI_MODE_TYPE_NORMAL | Configuration.UI_MODE_NIGHT_YES, own.uiMode);
        assertEquals("the rest is as it was", 120, own.screenWidthDp);
        assertEquals(Configuration.UI_MODE_TYPE_NORMAL | Configuration.UI_MODE_NIGHT_NO, light.uiMode);
    }

    @Test
    public void changesNothingElse() {
        Configuration light = light();
        assertSame("the same theme", light, ReelsPip.keepTheme(screen, light, UiModeManager.MODE_NIGHT_NO));
        assertSame("the theme of the device", light, ReelsPip.keepTheme(screen, light, -1));
        SharedPref.setBooleanPref(ReelsPip.PIP.key, false);
        assertSame("off", light, ReelsPip.keepTheme(screen, light, UiModeManager.MODE_NIGHT_YES));
    }
}
