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
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Looper;
import android.os.PowerManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, shadows = {TestVideo.Players.class, BackgroundPlaybackTest.Icons.class},
        instrumentedPackages = {"app.rlx.extension.instagram.video", "app.morphe.extension.shared"})
public class BackgroundPlaybackTest {
    private static final String LEFT = "fragment_paused";

    @Implements(ResourceUtils.class)
    public static class Icons {
        @Implementation
        protected static int getIdentifier(ResourceType type, String name) {
            return android.R.drawable.ic_media_play;
        }
    }

    private ActivityController<Activity> screen;
    private TestVideo video;
    private ServiceController<PlaybackService> service;

    @Before
    public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        resetStore();
        BackgroundPlayback.enable();
        screen = Robolectric.buildActivity(Activity.class).setup();
        video = video("clips_viewer_clips_tab");
        SharedPref.setBooleanPref(BackgroundPlayback.BACKGROUND.key, true);
    }

    @After
    public void tearDown() {
        BackgroundPlayback.stop();
        if (service != null) service.destroy();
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
        video.play();
        return video;
    }

    private static void idle(int milliseconds) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds));
    }

    /** As Android does it: the service starts after the screen is paused. */
    private void startService() {
        Intent intent = Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService();
        if (intent == null) return;
        service = Robolectric.buildService(PlaybackService.class, intent).create().startCommand(0, 1);
    }

    private void leave() {
        screen.pause();
        video.pause(LEFT);
        startService();
        screen.stop();
    }

    private Notification notification() {
        return Shadows.shadowOf((Service) service.get()).getLastForegroundNotification();
    }

    /** As with a tap on a button of the notification. */
    private void tap(int button) throws Exception {
        Intent intent = Shadows.shadowOf(notification().actions[button].actionIntent).getSavedIntent();
        service.withIntent(intent).startCommand(0, 2);
    }

    private void listen(int milliseconds) {
        for (int i = 0; i < milliseconds; i += 1000) {
            if (video.innerPlaying) video.position += 1000;
            idle(1000);
        }
    }

    @Test
    public void goesOnInTheBackground() {
        leave();
        assertEquals("what Instagram sees", TestVideo.State.PAUSED, video.state);
        assertTrue(video.innerPlaying);
        listen(60_000);
        assertTrue(video.innerPlaying);
        assertNotNull(notification());
        assertEquals(2, notification().actions.length);
    }

    @Test
    public void pausesAsAlwaysWhenItIsOff() {
        SharedPref.setBooleanPref(BackgroundPlayback.BACKGROUND.key, false);
        leave();
        assertFalse(video.innerPlaying);
        assertFalse(BackgroundPlayback.isActive());
    }

    @Test
    public void onlyVideosWithSoundOfTheFeedAndOfReels() {
        video = video("feed_timeline");
        leave();
        assertTrue(video.innerPlaying);
        screen.restart().resume();
        idle(0);

        video = video("reel_feed_timeline");
        leave();
        assertFalse("a story", video.innerPlaying);
        screen.restart().resume();

        video = video("feed_timeline");
        video.volume = 0;
        leave();
        assertFalse("muted", video.innerPlaying);
        screen.restart().resume();

        video = video("clips_viewer_clips_tab");
        video.pause("single_tap_paused");
        leave();
        assertFalse("paused before", video.innerPlaying);
    }

    @Test
    public void pausesWithoutLeavingTheApp() {
        video.pause("single_tap_paused");
        assertFalse(video.innerPlaying);
        video.play();
        video.pause(LEFT);
        assertFalse("another tab", video.innerPlaying);
    }

    @Test
    public void pausesForAnotherScreenOfInstagram() {
        screen.pause();
        video.pause(LEFT);
        startService();
        assertTrue(video.innerPlaying);
        ActivityController<Activity> next = Robolectric.buildActivity(Activity.class).create().start();
        assertFalse(video.innerPlaying);
        assertFalse(BackgroundPlayback.isActive());
        next.resume();
    }

    @Test
    public void pausesWhenTheScreenStaysVisible() {
        screen.pause();
        video.pause(LEFT);
        startService();
        listen(1000);
        assertTrue(video.innerPlaying);
        listen(BackgroundPlayback.VISIBLE_MS);
        assertFalse(video.innerPlaying);
        assertTrue(Shadows.shadowOf((Service) service.get()).isStoppedBySelf());
    }

    @Test
    public void instagramTakesOverWhenItIsOpenedAgain() {
        leave();
        listen(5000);
        screen.restart().resume();
        assertFalse("until Instagram starts it", video.innerPlaying);
        assertFalse(BackgroundPlayback.isActive());
        assertTrue(Shadows.shadowOf((Service) service.get()).isStoppedBySelf());
        video.play();
        video.pause("single_tap_paused");
        assertFalse(video.innerPlaying);
    }

    private long sounds() {
        return TestVideo.videos.stream().filter(video -> video.innerPlaying && !video.innerReleased).count();
    }

    /** Reels give their player back when they are not visible, and start the same video with another one. */
    @Test
    public void neverPlaysTwice() {
        for (int i = 1; i <= 4; i++) {
            TestVideo old = video;
            screen.pause();
            old.pause(LEFT);
            startService();
            screen.stop();
            old.release(LEFT);
            listen(40_000);
            assertTrue("still in the background", BackgroundPlayback.isActive());
            assertEquals(1, sounds());

            screen.restart().resume();
            assertTrue("given back now", old.innerReleased);
            assertFalse(old.innerPlaying);
            video = video("clips_viewer_clips_tab");
            video.position = 1000;
            assertEquals("time " + i, 1, sounds());
            idle(1000);
            assertEquals("goes on from there", "[seek " + old.position + "]", video.calls.toString());
            video.position = old.position;
        }
    }

    @Test
    public void startsAnotherVideoWhereItIs() {
        leave();
        listen(10_000);
        screen.restart().resume();
        video = video("clips_viewer_clips_tab");
        video.duration = 12_345;
        video.position = 100;
        idle(5000);
        assertEquals("[]", video.calls.toString());
    }

    @Test
    public void anotherVideoEndsIt() {
        screen.pause();
        video.pause(LEFT);
        startService();
        TestVideo old = video;
        video("feed_timeline");
        assertFalse(old.innerPlaying);
        assertFalse(BackgroundPlayback.isActive());
    }

    /** Instagram can also start a video that nobody sees, such as the one it has just paused. */
    @Test
    public void nothingElseStartsInTheBackground() {
        leave();
        TestVideo next = new TestVideo(screen.get(), "clips_viewer_clips_tab", 30_000);
        next.state = TestVideo.State.PAUSED;
        next.innerPlaying = false;
        TestVideo.videos.add(next);
        next.play();
        video.play();
        listen(5000);
        assertFalse(next.innerPlaying);
        assertEquals(TestVideo.State.PAUSED, video.state);
        assertTrue(video.isHeard());
        assertNotNull(notification());

        screen.restart().resume();
        next.play();
        assertTrue(next.innerPlaying);
        assertFalse(video.innerPlaying);
    }

    /** On some phones a screen that is turned off is only paused, never stopped. */
    @Test
    public void goesOnWhenTheScreenIsTurnedOff() {
        screen.pause();
        video.pause(LEFT);
        startService();
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getSystemService(PowerManager.class)).turnScreenOn(false);
        listen(20_000);
        assertTrue(video.isHeard());
        video.play();
        assertTrue("Instagram does not take it back yet", BackgroundPlayback.isActive());

        Shadows.shadowOf(RuntimeEnvironment.getApplication().getSystemService(PowerManager.class)).turnScreenOn(true);
        screen.resume();
        video.play();
        assertTrue(video.isHeard());
        assertEquals(TestVideo.State.PLAYING, video.state);
        assertFalse(BackgroundPlayback.isActive());
    }

    @Test
    public void waitsToTakeTheVideoAway() {
        leave();
        assertTrue(BackgroundPlayback.keepPlayer(video.inner, false, false));
        assertFalse("another player", BackgroundPlayback.keepPlayer(new Object(), false, false));
        assertEquals("[]", video.calls.toString());
        screen.restart().resume();
        assertEquals("[reset]", video.calls.toString());
        assertFalse(BackgroundPlayback.keepPlayer(video.inner, false, false));
    }

    /** Instagram has to know that the video plays in the small window, or it can not pause it anymore. */
    @Test
    public void leavesTheSmallWindowToInstagram() {
        screen.pause();
        video.pause(LEFT);
        startService();
        screen.get().enterPictureInPictureMode();
        listen(2000);
        assertEquals(TestVideo.State.PLAYING, video.state);
        assertTrue(video.innerPlaying);
        assertFalse(BackgroundPlayback.isActive());

        screen.stop();
        video.pause(LEFT);
        assertFalse("closed", video.innerPlaying);
    }

    /** Instagram mutes a video when something else gets the sound, also the one it has left. */
    @Test
    public void isNotMutedByInstagram() {
        leave();
        idle(600);
        video.setVolume(0);
        assertTrue(video.isHeard());

        screen.restart().resume();
        video.play();
        video.position = 1000;
        idle(3000);
        assertEquals("the sound is on again", 1, video.volume, 0);
        video.setVolume(0);
        assertFalse(video.isHeard());
    }

    /** With some accounts the inner player asks for the sound itself, and pauses when it loses it. */
    @Test
    public void goesOnWhenTheInnerPlayerPausesByItself() {
        leave();
        idle(600);
        video.innerPlaying = false;
        idle(5000);
        assertTrue(video.innerPlaying);
        AudioManager audio = (AudioManager) RuntimeEnvironment.getApplication().getSystemService(Context.AUDIO_SERVICE);
        Shadows.shadowOf(audio).getLastAudioFocusRequest().listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS);
        listen(5000);
        assertTrue("its own request", video.innerPlaying);

        video.innerPlaying = false;
        idle(5000);
        assertFalse("only once", video.innerPlaying);
    }

    @Test
    public void goesOnWithTheScreenOff() {
        PowerManager power = RuntimeEnvironment.getApplication().getSystemService(PowerManager.class);
        Shadows.shadowOf(power).setIsInteractive(false);
        screen.pause();
        video.pause(LEFT);
        startService();
        listen(BackgroundPlayback.VISIBLE_MS + 2000); // Some phones stop the screen later.
        assertTrue(video.isHeard());
        assertNotNull(notification());
        screen.stop();
        listen(5000);
        assertTrue(video.isHeard());
    }

    @Test
    public void hasButtonsWithoutTheService() {
        screen.pause();
        video.pause(LEFT);
        screen.stop();
        listen(3000);
        NotificationManager notifications =
                RuntimeEnvironment.getApplication().getSystemService(NotificationManager.class);
        assertEquals(1, notifications.getActiveNotifications().length);
        assertTrue(video.isHeard());
        BackgroundPlayback.stop();
        assertEquals(0, notifications.getActiveNotifications().length);
    }

    @Test
    public void hasButtonsToPauseAndToStop() throws Exception {
        leave();
        listen(3000);
        tap(0);
        assertFalse(video.innerPlaying);
        assertTrue(BackgroundPlayback.isActive());
        listen(60_000);
        tap(0);
        assertTrue(video.innerPlaying);
        listen(3000);
        tap(1);
        assertFalse(video.innerPlaying);
        assertFalse(BackgroundPlayback.isActive());
        assertTrue(Shadows.shadowOf((Service) service.get()).isStoppedBySelf());
    }

    @Test
    public void endsWithoutProgressOrAfterALongPause() throws Exception {
        leave();
        idle(BackgroundPlayback.STUCK_MS + 3000);
        assertFalse(BackgroundPlayback.isActive());
        assertFalse(video.innerPlaying);

        screen.restart().resume();
        video.play();
        leave();
        assertTrue("again", BackgroundPlayback.isActive());
        tap(0);
        assertTrue(BackgroundPlayback.isActive());
        idle(BackgroundPlayback.STUCK_MS + 3000);
        assertTrue(BackgroundPlayback.isActive());
        idle(BackgroundPlayback.PAUSED_MS);
        assertFalse(BackgroundPlayback.isActive());
    }

    @Test
    public void makesWayForOtherApps() {
        leave();
        listen(2000);
        AudioManager audio = (AudioManager) RuntimeEnvironment.getApplication().getSystemService(Context.AUDIO_SERVICE);
        AudioManager.OnAudioFocusChangeListener listener =
                Shadows.shadowOf(audio).getLastAudioFocusRequest().listener;
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        assertFalse("a call", video.innerPlaying);
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        assertTrue(video.innerPlaying);
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS);
        assertFalse("music", video.innerPlaying);
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        assertFalse(video.innerPlaying);
    }

    @Test
    public void endsWhenTheAppIsSwipedAway() {
        leave();
        listen(2000);
        service.get().onTaskRemoved(new Intent());
        assertFalse(video.innerPlaying);
        assertFalse(BackgroundPlayback.isActive());
    }

    /** A video of the feed that is opened in Reels goes on there: nothing starts it again. */
    @Test
    public void goesOnWithTheVideoOfTheFeedInReels() {
        video = new TestVideo(screen.get(), "clips_viewer_feed_timeline", 30_000);
        TestVideo.videos.add(video);
        VideoPlayer.onInnerPlayer(video);
        assertEquals(video, VideoPlayer.last());
        leave();
        listen(5000);
        assertTrue(video.isHeard());
        assertTrue(BackgroundPlayback.isActive());
    }

    @Test
    public void aPausedVideoIsNotTheLastOne() {
        TestVideo next = new TestVideo(screen.get(), "clips_viewer_feed_timeline", 30_000);
        next.state = TestVideo.State.PAUSED;
        VideoPlayer.onInnerPlayer(next);
        assertEquals(video, VideoPlayer.last());
    }

    private TestVideo loading(String module) {
        video.pause("scroll");
        TestVideo next = video(module);
        next.state = TestVideo.State.PREPARING;
        next.innerPlaying = false;
        return next;
    }

    @Test
    public void aLoadingVideoDoesNotStartInTheBackgroundWhenItIsOff() {
        SharedPref.setBooleanPref(BackgroundPlayback.BACKGROUND.key, false);
        for (String module : new String[]{"feed_timeline", "clips_viewer_clips_tab"}) {
            video = loading(module);
            leave();
            video.play();
            assertFalse(module, video.innerPlaying);
            idle(5000);
            video.play();
            assertFalse(module, video.innerPlaying);
            screen.restart().resume();
            video.play();
            assertTrue(module, video.innerPlaying);
        }
    }

    @Test
    public void aLoadingVideoStartsInTheBackground() {
        video = loading("clips_viewer_clips_tab");
        leave();
        idle(500);
        video.play();
        video.play(); // Some calls come twice.
        assertTrue(BackgroundPlayback.isActive());
        listen(10_000);
        assertTrue(video.isHeard());
        video.play();
        assertTrue("only once", BackgroundPlayback.isActive());

        screen.restart().resume();
        assertFalse(video.innerPlaying);
        assertFalse(BackgroundPlayback.isActive());
    }

    @Test
    public void aLoadingVideoIsGivenUp() {
        video = loading("clips_viewer_clips_tab");
        leave();
        idle(BackgroundPlayback.LOADING_MS + 1000);
        video.play();
        assertFalse("too late", video.innerPlaying);
        screen.restart().resume();

        TestVideo other = loading("clips_viewer_clips_tab");
        video = loading("clips_viewer_clips_tab");
        leave();
        other.play();
        assertFalse("not the last one", other.innerPlaying);
        screen.restart().resume();

        video = loading("feed_timeline");
        video.volume = 0;
        leave();
        video.play();
        assertFalse("muted", video.innerPlaying);
    }

    /** The pause of Instagram does not always get to the video. */
    @Test
    public void pausesWhatStillPlaysWhenItIsOff() {
        SharedPref.setBooleanPref(BackgroundPlayback.BACKGROUND.key, false);
        video = video("feed_timeline");
        screen.pause().stop();
        listen(2000);
        assertFalse("without any pause", video.innerPlaying);
        assertEquals("what Instagram sees", TestVideo.State.PAUSED, video.state);
        screen.restart().resume();

        video = video("feed_timeline");
        video.state = TestVideo.State.PAUSED;
        screen.pause().stop();
        for (int i = 0; i < 20; i++) {
            if (video.innerPlaying) video.position += 100;
            idle(100);
        }
        assertFalse("only inside", video.innerPlaying);
    }

    @Test
    public void takesOverWhatStillPlays() {
        screen.pause().stop();
        listen(5000);
        assertTrue(video.isHeard());
        assertTrue(BackgroundPlayback.isActive());
    }

    @Test
    public void leavesVideosAloneWhileAScreenIsVisible() {
        SharedPref.setBooleanPref(BackgroundPlayback.BACKGROUND.key, false);
        ActivityController<Activity> next = Robolectric.buildActivity(Activity.class).create();
        screen.pause();
        next.start().resume();
        screen.stop();
        video = video("feed_contextual_profile");
        listen(5000);
        assertTrue(video.innerPlaying);

        next.pause();
        listen(5000);
        assertTrue("under a question of Android", video.innerPlaying);
    }

    /** As reels that were opened a moment ago. */
    @Test
    public void goesOnWhateverTheReasonForThePauseIs() {
        screen.pause();
        video.pause("context_switch");
        startService();
        screen.stop();
        listen(5000);
        assertTrue(video.isHeard());
        assertTrue(BackgroundPlayback.isActive());
    }

    @Test
    public void goesOnWithoutAPause() {
        for (boolean known : new boolean[]{true, false}) {
            if (!known) TestVideo.forget();
            screen.pause();
            video.releaseWithoutPause();
            startService();
            screen.stop();
            listen(5000);
            assertTrue(video.isHeard());
            screen.restart().resume();
            assertTrue("given back now", video.innerReleased);
            assertFalse(BackgroundPlayback.isActive());

            TestVideo old = video;
            video = video("clips_viewer_clips_tab");
            video.position = 50;
            idle(1000);
            assertEquals("[seek " + old.position + "]", video.calls.toString());
        }
    }

    @Test
    public void onlyTheVideoThatPlayedGoesOn() {
        TestVideo old = video;
        video = video("clips_viewer_clips_tab");
        screen.pause();
        old.pause("scroll");
        assertFalse("another one", old.innerPlaying);
        video.pause("single_tap_paused");
        video.innerPlaying = false;
        BackgroundPlayback.stop();
        screen.resume();

        screen.pause();
        video.releaseWithoutPause();
        assertTrue("paused before", video.innerReleased);
        assertFalse(BackgroundPlayback.isActive());
    }

    @Test
    public void anotherScreenOfInstagramEndsItForGood() {
        screen.pause();
        video.releaseWithoutPause();
        assertTrue(BackgroundPlayback.isActive());
        ActivityController<Activity> next = Robolectric.buildActivity(Activity.class).create().start();
        assertFalse(BackgroundPlayback.isActive());
        assertTrue(video.innerReleased);
        assertFalse(video.innerPlaying);
        next.resume();
    }

    @Test
    public void pausesForAnyReasonWhenItIsOff() {
        SharedPref.setBooleanPref(BackgroundPlayback.BACKGROUND.key, false);
        screen.pause();
        video.releaseWithoutPause();
        assertTrue(video.innerReleased);
        assertFalse(BackgroundPlayback.isActive());
    }
}
