/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;

/**
 * The buttons for a video that plays outside Instagram: in the notification, on the lock screen and on a headset.
 * {@link PlaybackService} keeps the app awake for it, but the buttons are also there without the service.
 */
final class PlaybackControls extends MediaSession.Callback {

    /** The video behind the buttons. */
    interface Video {
        boolean isPlaying();

        int position();

        /** In milliseconds, 0 when it is not known. */
        int duration();

        void play();

        void pause();

        void stop();
    }

    static final int NOTIFICATION = 0x524C58;
    private static final String CHANNEL = "rlx_video_playback";
    private static final String PLAY = "app.rlx.instagram.PLAY";
    private static final String PAUSE = "app.rlx.instagram.PAUSE";
    private static final String STOP = "app.rlx.instagram.STOP";
    /**
     * The one of Instagram's own notifications, a picture. Most icons of Instagram are drawn by a class of the app,
     * which Android does not have: it closes the app for such an icon.
     */
    private static final String ICON = "notification_icon";
    /** Only so that a mistake can not drain the battery. */
    private static final long MAX_AWAKE_MS = 3 * 60 * 60_000;

    @Nullable
    private static PlaybackControls current;

    private final Context context;
    private final Video video;
    private final MediaSession session;
    private final PowerManager.WakeLock wakeLock;

    private PlaybackControls(Context context, Video video) {
        this.context = context;
        this.video = video;
        wakeLock = context.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rlx:video_playback");
        wakeLock.setReferenceCounted(false);

        session = new MediaSession(context, CHANNEL);
        session.setCallback(this);
        session.setSessionActivity(openApp());

        // Without a sound or a place at the top: it is only there to control the video.
        NotificationChannel channel = new NotificationChannel(
                CHANNEL, str("piko_rlx_video_background"), NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        notifications().createNotificationChannel(channel);
    }

    /** Shows the buttons for this video instead of the one before it. */
    static void show(Context context, Video video) {
        if (current != null) current.remove();
        current = new PlaybackControls(context.getApplicationContext(), video);
        current.refresh();
        PlaybackService.start(current.context);
    }

    /** The video is paused, goes on, or starts again. */
    static void update() {
        if (current != null) current.refresh();
    }

    static void hide(Video video) {
        if (isShown(video)) current.remove();
    }

    static boolean isShown() {
        return current != null;
    }

    static boolean isShown(Video video) {
        return current != null && current.video == video;
    }

    @Nullable
    static Notification notification() {
        return current == null ? null : current.build();
    }

    /** One of the buttons of the notification, or the app was swiped away. */
    static void onAction(@Nullable String action) {
        PlaybackControls controls = current;
        if (controls == null || action == null) return;
        PlaybackLog.add("button " + action);
        switch (action) {
            case PLAY: controls.onPlay(); break;
            case PAUSE: controls.onPause(); break;
            case STOP: controls.onStop(); break;
            default: break;
        }
    }

    static void stopVideo() {
        if (current != null) current.onStop();
    }

    @Override
    public void onPlay() {
        video.play();
        update();
    }

    @Override
    public void onPause() {
        video.pause();
        update();
    }

    @Override
    public void onStop() {
        video.stop();
        hide(video);
    }

    @Override
    public void onCustomAction(@NonNull String action, @Nullable Bundle extras) {
        if (STOP.equals(action)) onStop();
    }

    private NotificationManager notifications() {
        return context.getSystemService(NotificationManager.class);
    }

    private void refresh() {
        try {
            boolean playing = video.isPlaying();
            if (playing) {
                wakeLock.acquire(MAX_AWAKE_MS);
            } else if (wakeLock.isHeld()) {
                wakeLock.release();
            }
            MediaMetadata.Builder data = new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, appName())
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, str("piko_rlx_video_background_playing"));
            int duration = video.duration();
            if (duration > 0) data.putLong(MediaMetadata.METADATA_KEY_DURATION, duration);
            session.setMetadata(data.build());
            session.setPlaybackState(new PlaybackState.Builder()
                    .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                            video.position(), playing ? 1 : 0)
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                            | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP)
                    // Newer versions of Android take the buttons from here.
                    .addCustomAction(STOP, str("piko_rlx_video_background_stop"),
                            android.R.drawable.ic_menu_close_clear_cancel)
                    .build());
            session.setActive(true);
            // The same number as the notification of the service, which is changed by this as well.
            notifications().notify(NOTIFICATION, build());
        } catch (RuntimeException ex) {
            PlaybackLog.add("no buttons", ex);
            Logger.printException(() -> "Could not show the buttons of the video", ex);
        }
    }

    private Notification build() {
        boolean playing = video.isPlaying();
        int icon = ResourceUtils.getIdentifier(ResourceType.DRAWABLE, ICON);
        Notification.Builder builder = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(icon == 0 ? android.R.drawable.ic_media_play : icon)
                .setContentTitle(appName())
                .setContentText(str("piko_rlx_video_background_playing"))
                .setContentIntent(openApp())
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setShowWhen(false)
                .setOngoing(playing)
                .addAction(playing
                        ? action(android.R.drawable.ic_media_pause, "piko_rlx_video_background_pause", PAUSE)
                        : action(android.R.drawable.ic_media_play, "piko_rlx_video_background_play", PLAY))
                .addAction(action(android.R.drawable.ic_menu_close_clear_cancel,
                        "piko_rlx_video_background_stop", STOP))
                .setDeleteIntent(intent(STOP))
                .setStyle(new Notification.MediaStyle()
                        .setMediaSession(session.getSessionToken())
                        .setShowActionsInCompactView(0, 1));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }

    private Notification.Action action(int icon, String name, String action) {
        return new Notification.Action.Builder(
                Icon.createWithResource(context, icon), str(name), intent(action)).build();
    }

    private PendingIntent intent(String action) {
        return PendingIntent.getService(context, 0,
                new Intent(context, PlaybackService.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
    }

    /** The same as a tap on the icon: the app comes back as it was left. */
    @Nullable
    private PendingIntent openApp() {
        Intent open = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        return open == null ? null : PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE);
    }

    private String appName() {
        return String.valueOf(context.getApplicationInfo().loadLabel(context.getPackageManager()));
    }

    private void remove() {
        if (current == this) current = null;
        if (wakeLock.isHeld()) wakeLock.release();
        session.setActive(false);
        session.release();
        PlaybackService.stop();
        notifications().cancel(NOTIFICATION);
    }
}
