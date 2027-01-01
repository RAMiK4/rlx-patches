/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.app.Activity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public class VideoQualityTest {

    private static final String AUDIO = "<AdaptationSet id=\"1\" contentType=\"audio\"><Representation id=\"a\" "
            + "bandwidth=\"64000\" mimeType=\"audio/mp4\"><BaseURL>https://x/a</BaseURL></Representation></AdaptationSet>";

    @Before
    public void setUp() {
        Activity host = Robolectric.buildActivity(Activity.class).create().get();
        Utils.setContext(host.getApplicationContext());
        resetStore();
    }

    @After
    public void tearDown() {
        resetStore();
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private static String video(String id, int width, int height, String label) {
        return "<Representation id=\"" + id + "\" bandwidth=\"1000\" width=\"" + width + "\" height=\"" + height + "\""
                + (label == null ? "" : " FBQualityClass=\"hd\" FBQualityLabel=\"" + label + "\"")
                + "><BaseURL>https://x/" + id + "?a=1&amp;b=2</BaseURL><SegmentBase indexRange=\"1-2\"/></Representation>";
    }

    private static String manifest(String... videos) {
        return "<?xml version=\"1.0\"?><MPD><Period><AdaptationSet id=\"0\" contentType=\"video\" frameRate=\"30\">"
                + String.join("", videos) + "</AdaptationSet>" + AUDIO + "</Period></MPD>";
    }

    private static final String[] ALL = {
            video("v360", 360, 640, "360p"), video("v480", 480, 852, "480p"), video("v720", 720, 1280, "720p"),
            video("v1080", 1080, 1920, "1080p"), video("v540", 540, 960, "540p"),
    };

    /** The ids that are left, with the one of the sound at the end. */
    private static List<String> left(String manifest, int wanted) {
        Matcher ids = Pattern.compile("<Representation id=\"(\\w+)\"").matcher(VideoQuality.filter(manifest, wanted));
        List<String> left = new ArrayList<>();
        while (ids.find()) left.add(ids.group(1));
        return left;
    }

    @Test
    public void keepsTheChosenQualityAndTheNextLowerOne() {
        assertEquals(List.of("v720", "v540", "a"), left(manifest(ALL), 720));
        assertEquals(List.of("v720", "v1080", "a"), left(manifest(ALL), 1080));
        assertEquals(List.of("v720", "v1080", "a"), left(manifest(ALL), Integer.MAX_VALUE));
        assertEquals(List.of("v360", "a"), left(manifest(ALL), 360));
    }

    @Test
    public void takesTheNearestWhenAQualityIsMissing() {
        String manifest = manifest(ALL[0], ALL[1], ALL[2]);
        assertEquals(List.of("v480", "v720", "a"), left(manifest, 1080));
        assertEquals(List.of("v360", "v480", "a"), left(manifest, 540));
        assertEquals("the lowest when all are above", List.of("v720", "a"), left(manifest(ALL[2], ALL[3]), 360));
    }

    @Test
    public void readsTheSizeWithoutAName() {
        assertEquals(List.of("h", "l", "a"), left(manifest(
                video("x", 1920, 1080, null), video("h", 1280, 720, null), video("l", 640, 360, null)), 720));
    }

    @Test
    public void keepsEveryVersionOfAQuality() {
        assertEquals(List.of("one", "two", "low", "a"), left(manifest(video("one", 720, 1280, "720p"),
                video("two", 720, 1280, "720p"), video("low", 480, 852, "480p"), ALL[0]), 720));
    }

    @Test
    public void onlyRemovesWholeEntries() {
        assertEquals(manifest(ALL[2], ALL[4]), VideoQuality.filter(manifest(ALL), 720));
    }

    @Test
    public void everySetOfAVideoIsFiltered() {
        String one = manifest(ALL).replace(AUDIO, "");
        String two = one.replace("</Period></MPD>", "") + one.substring(one.indexOf("<AdaptationSet"));
        assertEquals(List.of("v720", "v540", "v720", "v540"), left(two, 720));
    }

    @Test
    public void leavesOtherTextsAlone() {
        for (String text : new String[]{"", "not a list", "<MPD><Period></Period></MPD>",
                "<AdaptationSet><Representation id=\"cut", "<AdaptationSet></AdaptationSet>",
                "<AdaptationSet><Representation width=\"720\" height=\"1280\"></AdaptationSet>",
                manifest("<RepresentationIndex width=\"720\" height=\"1280\"/>")}) {
            assertSame(text, VideoQuality.filter(text, 360));
        }
    }

    @Test
    public void doesNothingUntilAQualityIsChosen() {
        String manifest = manifest(ALL);
        assertSame(manifest, VideoQuality.filter(manifest));
        assertNull(VideoQuality.filter(null));

        SharedPref.setStringPref(VideoQuality.QUALITY.key, "720");
        String filtered = VideoQuality.filter(manifest);
        assertEquals(manifest(ALL[2], ALL[4]), filtered);
        assertSame("read again", filtered, VideoQuality.filter(manifest));
        assertNull(VideoQuality.filter(null));

        SharedPref.setStringPref(VideoQuality.QUALITY.key, "highest");
        assertEquals(manifest(ALL[2], ALL[3]), VideoQuality.filter(manifest));
        SharedPref.setStringPref(VideoQuality.QUALITY.key, "auto");
        assertSame(manifest, VideoQuality.filter(manifest));
    }
}
