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
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Looper;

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
        TestVideo.videos.clear();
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
        assertEquals("what Instagram sees", "PAUSED", video.state);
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
        video.state = "PAUSED";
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
        assertTrue("without a break", video.innerPlaying);
        assertFalse(BackgroundPlayback.isActive());
        assertTrue(Shadows.shadowOf((Service) service.get()).isStoppedBySelf());
        video.play();
        video.pause("single_tap_paused");
        assertFalse(video.innerPlaying);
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
}
