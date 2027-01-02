/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.HashMap;
import java.util.Map;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.instagram.settings.preference.ScreenBuilder;
import app.morphe.extension.shared.Utils;

@SuppressWarnings("deprecation")
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public class VideoScreenTest {
    private static final Class<?>[] FEATURES = {VideoQuality.class, BackgroundPlayback.class, ReelSkip.class,
            ReelHold.class, ReelEdgeSwipes.class, ReelsPip.class, StoryVideo.class, FeedSeekBar.class, FeedTap.class};
    private static final String[] KEYS = {VideoQuality.QUALITY.key, BackgroundPlayback.BACKGROUND.key,
            ReelSkip.DOUBLE_TAP_SKIP.key, ReelHold.RIGHT_SIDE.key, ReelEdgeSwipes.BRIGHTNESS.key,
            ReelEdgeSwipes.VOLUME.key, ReelsPip.PIP.key, StoryVideo.SEEK_BAR.key, StoryVideo.SPEED_BUTTON.key,
            FeedSeekBar.SEEK_BAR.key, FeedTap.TAP_TO_PAUSE.key};

    public static class Host extends PreferenceActivity {}

    private Host host;

    @Before
    public void setUp() {
        host = Robolectric.buildActivity(Host.class).create().get();
        Utils.setContext(host.getApplicationContext());
        resetStore();
        host.getPreferenceManager().setSharedPreferencesName(Constants.PIKO_SETTINGS);
        include(true);
    }

    @After
    public void tearDown() {
        include(false);
        resetStore();
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private static void include(boolean included) {
        for (Class<?> feature : FEATURES) ReflectionHelpers.setStaticField(feature, "included", included);
    }

    private PreferenceScreen open(String key) {
        PreferenceScreen screen = host.getPreferenceManager().createPreferenceScreen(host);
        new ScreenBuilder(host, screen, new PreferenceHelper(host)).buildFragment(key);
        return screen;
    }

    @Test
    public void isAPageOfTheSettings() {
        assertNotNull(open(Constants.PIKO_FRAGMENT_SETTINGS).findPreference(VideoScreen.FRAGMENT));
        PreferenceScreen screen = open(VideoScreen.FRAGMENT);
        for (String key : KEYS) assertNotNull(key, screen.findPreference(key));
    }

    @Test
    public void onlyShowsWhatIsIncluded() {
        include(false);
        assertNull(open(Constants.PIKO_FRAGMENT_SETTINGS).findPreference(VideoScreen.FRAGMENT));
        ReelSkip.enable();
        assertNotNull(open(Constants.PIKO_FRAGMENT_SETTINGS).findPreference(VideoScreen.FRAGMENT));
        PreferenceScreen screen = open(VideoScreen.FRAGMENT);
        assertNotNull(screen.findPreference(ReelSkip.DOUBLE_TAP_SKIP.key));
        assertNull(screen.findPreference(ReelsPip.PIP.key));
        assertEquals("one title", 1, screen.getPreferenceCount());
    }

    @Test
    public void whatIsOnAtFirst() {
        for (String key : KEYS) {
            if (key.equals(VideoQuality.QUALITY.key)) continue;
            assertEquals(key, key.equals(ReelHold.RIGHT_SIDE.key) || key.equals(FeedTap.TAP_TO_PAUSE.key)
                            || key.equals(ReelsPip.PIP.key),
                    ((android.preference.SwitchPreference) open(VideoScreen.FRAGMENT).findPreference(key)).isChecked());
        }
        assertEquals("1080", ((ListPreference) open(VideoScreen.FRAGMENT).findPreference(VideoQuality.QUALITY.key)).getValue());
    }

    @Test
    public void qualityIsSavedAndShown() {
        ListPreference quality = (ListPreference) open(VideoScreen.FRAGMENT).findPreference(VideoQuality.QUALITY.key);
        assertEquals(VideoQuality.VALUES.length, quality.getEntries().length);
        assertTrue(quality.getOnPreferenceChangeListener().onPreferenceChange(quality, "720"));
        quality.setValue("720");
        assertTrue(quality.getSummary().toString().startsWith("720p\n"));
        assertEquals("720", SharedPref.getStringPref(VideoQuality.QUALITY));
        assertEquals("720", ((ListPreference) open(VideoScreen.FRAGMENT).findPreference(VideoQuality.QUALITY.key)).getValue());
    }

    @Test
    public void pictureInPictureNeedsAndroid12AndTheSwitch() {
        Map<String, Boolean> flags = new HashMap<>();
        SharedPref.setBooleanPref(ReelsPip.PIP.key, false);
        ReelsPip.addFlags(flags);
        assertTrue(flags.isEmpty());
        assertFalse(ReelsPip.isOn());

        SharedPref.setBooleanPref(ReelsPip.PIP.key, true);
        ReelsPip.addFlags(flags);
        assertEquals(Map.of("87480::0", true, "87480::1", true), flags);
        assertTrue(ReelsPip.isOn());
    }

    @Test
    @Config(sdk = 30)
    public void pictureInPictureIsNotForOlderVersions() {
        SharedPref.setBooleanPref(ReelsPip.PIP.key, true);
        assertFalse(ReelsPip.isOn());
        Preference preference = open(VideoScreen.FRAGMENT).findPreference(ReelsPip.PIP.key);
        assertEquals(false, ReflectionHelpers.getField(preference, "switchInteractionEnabled"));
    }
}
