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
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, shadows = VideoQualityTest.Player.class,
        instrumentedPackages = "app.rlx.extension.instagram.video")
public class VideoQualityTest {

    /** A quality of a video, or of its sound. */
    private static final class Format {
        final String id;
        final int width;
        final int height;
        final int bitrate;

        Format(String id, int width, int height, int bitrate) {
            this.id = id;
            this.width = width;
            this.height = height;
            this.bitrate = bitrate;
        }
    }

    private static final class Chooser {
        boolean other;
        long speed;
        String pinned;
    }

    /** What the patch fills in. */
    @Implements(VideoQuality.class)
    public static class Player {
        @Implementation
        protected static boolean isOther(Object chooser) { return ((Chooser) chooser).other; }

        @Implementation
        protected static long bandwidth(Object chooser) { return ((Chooser) chooser).speed; }

        @Implementation
        protected static String pinned(Object chooser) { return ((Chooser) chooser).pinned; }

        @Implementation
        protected static void pin(Object chooser, String id) { ((Chooser) chooser).pinned = id; }

        @Implementation
        protected static String id(Object format) { return ((Format) format).id; }

        @Implementation
        protected static int width(Object format) { return ((Format) format).width; }

        @Implementation
        protected static int height(Object format) { return ((Format) format).height; }

        @Implementation
        protected static int bitrate(Object format) { return ((Format) format).bitrate; }
    }

    private static final int MBIT = 1_000_000;
    private static final long SECOND = 1_000_000;

    private static final Format V360 = new Format("360", 360, 640, MBIT / 2);
    private static final Format V480 = new Format("480", 480, 852, MBIT);
    private static final Format V720 = new Format("720", 720, 1280, 2 * MBIT);
    private static final Format V720_BETTER = new Format("720+", 720, 1280, 3 * MBIT);
    private static final Format V1080 = new Format("1080", 1080, 1920, 5 * MBIT);
    private static final Format V1440 = new Format("1440", 1440, 2560, 9 * MBIT);
    private static final Format[] ALL = {V1440, V1080, V720_BETTER, V720, V480, V360};

    private final Chooser chooser = new Chooser();

    @Before
    public void setUp() {
        Activity host = Robolectric.buildActivity(Activity.class).create().get();
        Utils.setContext(host.getApplicationContext());
        resetStore();
        VideoQuality.enable();
        ReflectionHelpers.setStaticField(VideoQuality.class, "last", null);
    }

    @After
    public void tearDown() {
        ReflectionHelpers.setStaticField(VideoQuality.class, "included", false);
        ReflectionHelpers.setStaticField(VideoQuality.class, "last", null);
        resetStore();
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private static void set(String quality) {
        SharedPref.setStringPref(VideoQuality.QUALITY.key, quality);
    }

    private String choose(long loaded, Format... formats) {
        VideoQuality.choose(chooser, formats, loaded);
        return chooser.pinned;
    }

    @Test
    public void plays1080pUntilAnotherOneIsChosen() {
        assertEquals("1080", choose(0, ALL));
        set("720");
        assertEquals("the better one of two", "720+", choose(0, ALL));
        set("highest");
        assertEquals("1440", choose(0, ALL));
        set("360");
        assertEquals("360", choose(0, ALL));
    }

    @Test
    public void takesTheNextLowerOneWhenItIsMissing() {
        assertEquals("720", choose(0, V720, V480, V360));
        set("540");
        assertEquals("480", choose(0, V720, V480, V360));
        set("360");
        assertEquals("the lowest when all are above", "720", choose(0, V1080, V720));
    }

    @Test
    public void followsTheSpeedOfTheConnection() {
        chooser.speed = 20 * MBIT;
        assertEquals("1080", choose(0, ALL));
        chooser.speed = 4 * MBIT;
        assertEquals("enough is loaded", "1080", choose(10 * SECOND, ALL));
        assertEquals("720+", choose(2 * SECOND, ALL));
        chooser.speed = 5 * MBIT + 1;
        assertEquals("not back at once", "720+", choose(10 * SECOND, ALL));
        chooser.speed = 7 * MBIT;
        assertEquals("1080", choose(0, ALL));
        chooser.speed = 1000;
        assertEquals("the smallest", "360", choose(0, ALL));
    }

    @Test
    public void leavesTheRestToInstagram() {
        assertNull("sound", choose(0, new Format("a", 0, 0, 64_000)));
        assertNull(choose(0));
        chooser.other = true;
        assertNull("a preview or a live video", choose(0, ALL));
        chooser.other = false;
        set("auto");
        assertNull(choose(0, ALL));
        assertSame(ALL, VideoQuality.preload(chooser, ALL));
        assertNull(VideoQuality.lastVideo());
    }

    @Test
    public void preloadsOnlyTheSameQuality() {
        Object[] chosen = VideoQuality.preload(chooser, ALL);
        assertEquals("the type of the player", Format[].class, chosen.getClass());
        assertEquals(1, chosen.length);
        assertSame(V1080, chosen[0]);
        assertNull("not fixed yet", chooser.pinned);
    }

    @Test
    public void knowsTheNamesOfUnusualSizes() {
        assertEquals(1080, VideoQuality.quality(1072, 1904));
        assertEquals(1080, VideoQuality.quality(1920, 1080));
        assertEquals(720, VideoQuality.quality(720, 900));
        assertEquals(480, VideoQuality.quality(478, 850));
        assertEquals(606, VideoQuality.quality(606, 1080));
        assertEquals(0, VideoQuality.quality(0, 0));
        set("720");
        assertEquals("x", choose(0, V1080, new Format("x", 728, 1280, MBIT), V480));
    }

    @Test
    public void remembersTheLastVideoForTheSettings() {
        choose(0, ALL);
        assertEquals("1080p", ReflectionHelpers.getStaticField(VideoQuality.class, "last"));
        assertEquals("1440p, 1080p, 720p, 480p, 360p",
                ReflectionHelpers.getStaticField(VideoQuality.class, "available"));
    }
}
