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

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;
import android.os.Looper;
import android.os.PowerManager;
import android.widget.FrameLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE,
        shadows = {TestVideo.Players.class, BackgroundPlaybackTest.Icons.class},
        instrumentedPackages = {"app.rlx.extension.instagram.video", "app.morphe.extension.shared"})
public class SmallWindowTest {
    private ActivityController<Activity> screen;
    /** The reel on the page, and the same in the small window. */
    private TestVideo reel;
    private TestVideo small;

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        resetStore();
        BackgroundPlayback.enable();
        SharedPref.setBooleanPref(BackgroundPlayback.BACKGROUND.key, true);
        screen = Robolectric.buildActivity(Activity.class).setup();
        reel = video("clips_viewer_clips_tab");
        reel.play();
    }

    @After
    public void tearDown() {
        SmallWindow.reset();
        BackgroundPlayback.stop();
        ReflectionHelpers.setStaticField(BackgroundPlayback.class, "included", false);
        TestVideo.clear();
        resetStore();
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private TestVideo video(String module) {
        TestVideo video = new TestVideo(screen.get(), module, 30_000);
        TestVideo.videos.add(video);
        return video;
    }

    private static void idle(int milliseconds) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds));
    }

    /** As Instagram does it when the app is left. */
    private void open() {
        screen.pause();
        reel.pause("fragment_paused");
        screen.get().enterPictureInPictureMode();
        // Instagram gives it the screen of the video it plays.
        small = video("clips_pip");
        small.tag = "CLIPS_PIP";
        small.play();
        idle(2500);
    }

    private static Notification buttons() {
        NotificationManager notifications =
                RuntimeEnvironment.getApplication().getSystemService(NotificationManager.class);
        return notifications.getActiveNotifications().length == 0
                ? null : notifications.getActiveNotifications()[0].getNotification();
    }

    private static void tap(int button) {
        Intent intent = Shadows.shadowOf(buttons().actions[button].actionIntent).getSavedIntent();
        PlaybackControls.onAction(intent.getAction());
    }

    @Test
    public void takesOverFromThePage() {
        open();
        assertFalse(BackgroundPlayback.isActive());
        assertFalse("only one sound", reel.isHeard());
        assertTrue(small.isHeard());
    }

    /** Android resumes the small window for a moment after that. */
    @Test
    public void goesOnWhenThePhoneIsUnlocked() {
        open();
        screen.stop();
        idle(60_000);
        assertNotNull(buttons());

        screen.restart().resume();
        assertTrue("the sound is not taken", SmallWindow.keepsSound());
        reel.play();
        assertFalse(reel.isHeard());
        assertEquals(TestVideo.State.PAUSED, reel.state);
        screen.pause();
        idle(5000);
        assertTrue(small.isHeard());
        assertNotNull(buttons());
    }

    @Test
    public void hasButtons() {
        open();
        tap(0);
        assertEquals(TestVideo.State.PAUSED, small.state);
        assertFalse(small.isHeard());
        idle(60_000);
        tap(0);
        assertTrue(small.isHeard());
        tap(1);
        assertFalse(small.isHeard());
        assertNull(buttons());
        idle(5000);
        assertNull(buttons());
        small.play(); // With the button of the window.
        idle(2000);
        assertNotNull(buttons());
    }

    @Test
    public void hasNoButtonsWithoutTheSettingOrWithoutSound() {
        SharedPref.setBooleanPref(BackgroundPlayback.BACKGROUND.key, false);
        open();
        assertNull(buttons());
        assertTrue("the page waits all the same", SmallWindow.keepsSound());
        SharedPref.setBooleanPref(BackgroundPlayback.BACKGROUND.key, true);
        small.volume = 0;
        idle(3000);
        assertNull(buttons());
    }

    @Test
    public void pageGoesOnInFullSize() {
        FrameLayout page = new FrameLayout(screen.get());
        page.addView(reel.view);
        screen.get().setContentView(page);
        open();
        screen.get().moveTaskToBack(true); // Robolectric closes the small window with that.
        assertFalse(screen.get().isInPictureInPictureMode());
        screen.resume();
        assertFalse(SmallWindow.keepsSound());
        assertNull(buttons());
        reel.play();
        assertEquals(TestVideo.State.PLAYING, reel.state);
        idle(2000);
        assertTrue(reel.calls.toString(), reel.calls.contains("resize"));
        assertFalse(small.calls.contains("resize"));
    }

    private void back() {
        screen.get().moveTaskToBack(true); // Robolectric closes the small window with that.
        screen.resume();
    }

    @Test
    public void pageGoesOnWhereTheWindowWas() {
        open();
        small.position = 12_000;
        idle(1000);
        back();
        reel.position = 40;
        reel.play();
        idle(1000);
        assertTrue(reel.calls.toString(), reel.calls.contains("seek 12000"));
    }

    /** Its state says that it is paused, or Instagram has taken the inner player away. */
    @Test
    public void closedWindowIsSilentWhateverItsStateSays() {
        open();
        idle(1000);
        small.state = TestVideo.State.PAUSED;
        assertTrue(small.isHeard());
        back();
        assertFalse(small.isHeard());
    }

    @Test
    public void closedWindowIsSilentWithoutItsInnerPlayer() {
        open();
        idle(1000);
        small.released = true;
        assertTrue(small.isHeard());
        back();
        assertFalse(small.isHeard());
        reel.play();
        idle(5000);
        assertTrue(reel.isHeard());
    }

    @Test
    public void anotherReelStartsWhereItIs() {
        open();
        small.position = 12_000;
        idle(1000);
        back();
        reel.duration = 9000;
        reel.position = 40;
        reel.play();
        idle(5000);
        assertFalse(reel.calls.toString(), reel.calls.toString().contains("seek"));
    }

    /** Instagram does not always stop the video of a window that was closed. */
    @Test
    public void nothingIsLeftOfAClosedWindow() {
        open();
        back();
        assertFalse(small.isHeard());
        small.play();
        assertFalse("not again", small.isHeard());
        reel.play();
        assertTrue(reel.isHeard());

        TestVideo next = video("clips_viewer_clips_tab");
        next.play();
        idle(2000);
        assertFalse("the reel before it", reel.isHeard());
        assertTrue(next.isHeard());
    }

    /** The picture is too small also when nothing was known about the small window. */
    @Test
    public void pageGetsItsSizeBackWithoutTheVideoOfTheWindow() {
        FrameLayout page = new FrameLayout(screen.get());
        page.addView(reel.view);
        screen.get().setContentView(page);
        idle(100);
        screen.pause();
        reel.pause("fragment_paused");
        screen.get().enterPictureInPictureMode();
        screen.stop();
        idle(1000);
        screen.get().moveTaskToBack(true); // Robolectric closes the small window with that.
        screen.restart().resume();
        reel.play();
        assertTrue(reel.isHeard());
        idle(4000);
        assertTrue(reel.calls.toString(), reel.calls.contains("resize"));

        reel.calls.clear();
        screen.pause().resume();
        idle(4000);
        assertTrue("only after the small window", reel.calls.isEmpty());
    }

    @Test
    public void endsWhenItIsClosed() {
        open();
        screen.get().moveTaskToBack(true); // Robolectric closes the small window with that.
        assertFalse(screen.get().isInPictureInPictureMode());
        screen.stop();
        small.pause("fragment_paused");
        idle(5000);
        assertNull(buttons());
    }

    @Test
    public void anotherScreenIsNotBelowIt() {
        open();
        ActivityController<Activity> next = Robolectric.buildActivity(Activity.class).setup();
        assertFalse(SmallWindow.keepsSound());
        TestVideo other = video("clips_viewer_direct");
        other.play();
        assertTrue(other.isHeard());
        idle(5000);
        assertNotNull("still open", buttons());
        next.pause();
    }

    private void turnScreen(boolean on) {
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getSystemService(PowerManager.class)).turnScreenOn(on);
    }

    @Test
    public void waitsWithTheScreenOffWithoutTheSetting() {
        SharedPref.setBooleanPref(BackgroundPlayback.BACKGROUND.key, false);
        open();
        turnScreen(false);
        screen.stop();
        assertFalse(small.isHeard());
        idle(60_000);
        assertFalse(small.isHeard());
        turnScreen(true);
        screen.restart();
        assertTrue("goes on", small.isHeard());

        // Some phones do not stop the screen.
        turnScreen(false);
        idle(2000);
        assertFalse(small.isHeard());
        turnScreen(true);
        idle(2000);
        assertTrue(small.isHeard());

        // Paused by the user.
        small.pause("pip_stashed");
        small.innerPlaying = false;
        turnScreen(false);
        idle(2000);
        turnScreen(true);
        idle(2000);
        assertFalse(small.isHeard());
    }

    /** Instagram takes the video away when the window closes, also while nobody sees the app. */
    private void closeAndComeBack(int after) {
        open();
        small.position = 12_000;
        idle(1500);
        screen.get().moveTaskToBack(true); // Robolectric closes the small window with that.
        small.released = true;
        screen.stop();
        idle(after);
        screen.restart().resume();
        reel.position = 40;
        reel.play();
        idle(1000);
        assertTrue(reel.calls.toString(), reel.calls.toString().contains("seek 12"));
    }

    @Test
    public void pageGoesOnWhereAClosedWindowWas() {
        closeAndComeBack(500);
    }

    @Test
    public void pageGoesOnWhereAWindowWasThatIsClosedForLong() {
        closeAndComeBack(60_000);
    }

    /** Reels have a screen of their own sometimes, and the main one is shown behind the small window then. */
    @Test
    public void staysOpenWhenAnotherScreenComesBack() {
        ActivityController<Activity> main = screen;
        main.pause();
        screen = Robolectric.buildActivity(Activity.class).setup();
        main.stop();
        screen.get().enterPictureInPictureMode();
        screen.pause();
        reel.pause("fragment_paused");
        small = video("clips_pip");
        small.tag = "CLIPS_PIP";
        small.play();
        main.restart().resume();
        main.pause().stop();
        idle(10_000);
        assertNotNull("still open", buttons());
        assertTrue(small.isHeard());
    }
}
