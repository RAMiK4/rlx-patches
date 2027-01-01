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
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.PowerManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;

/**
 * The notification of a video in the background. Android stops an app that plays without one.
 */
public final class PlaybackService extends Service {

    private static final String CHANNEL = "rlx_video_playback";
    private static final int NOTIFICATION = 0x524C58;
    private static final String PLAY = "app.rlx.instagram.PLAY";
    private static final String PAUSE = "app.rlx.instagram.PAUSE";
    private static final String STOP = "app.rlx.instagram.STOP";
    private static final String ICON = "instagram_reels_outline_24";
    /** Only so that a mistake can not drain the battery. */
    private static final long MAX_AWAKE_MS = 3 * 60 * 60_000;

    @Nullable
    private static PlaybackService running;

    private MediaSession session;
    private PowerManager.WakeLock wakeLock;
    private int lastStart;

    /**
     * Only while the app is still visible: later Android does not allow it.
     *
     * @return If the service will start.
     */
    static boolean start(Context context) {
        try {
            return context.startService(new Intent(context, PlaybackService.class)) != null;
        } catch (RuntimeException ex) {
            Logger.printException(() -> "Could not start the background playback", ex);
            return false;
        }
    }

    /** The video is paused or goes on. */
    static void update() {
        if (running != null) running.show();
    }

    static void stop() {
        if (running != null) running.finish();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        wakeLock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rlx:video_playback");
        wakeLock.setReferenceCounted(false);

        session = new MediaSession(this, CHANNEL);
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                BackgroundPlayback.play();
            }

            @Override
            public void onPause() {
                BackgroundPlayback.pause();
            }

            @Override
            public void onStop() {
                BackgroundPlayback.stop();
            }

            @Override
            public void onCustomAction(@NonNull String action, @Nullable Bundle extras) {
                if (STOP.equals(action)) BackgroundPlayback.stop();
            }
        });

        // Without a sound or a place at the top: it is only there to control the video.
        NotificationChannel channel = new NotificationChannel(
                CHANNEL, str("piko_rlx_video_background"), NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        // The next video can come before Android has stopped the service of the last one.
        running = this;
        lastStart = startId;
        String action = intent == null ? null : intent.getAction();
        if (PLAY.equals(action)) {
            BackgroundPlayback.play();
        } else if (PAUSE.equals(action)) {
            BackgroundPlayback.pause();
        } else if (STOP.equals(action)) {
            BackgroundPlayback.stop();
        }
        if (BackgroundPlayback.isActive()) {
            show();
        } else {
            finish();
        }
        return START_NOT_STICKY;
    }

    private void show() {
        boolean playing = BackgroundPlayback.isPlaying();
        if (playing) {
            wakeLock.acquire(MAX_AWAKE_MS);
        } else if (wakeLock.isHeld()) {
            wakeLock.release();
        }
        MediaMetadata.Builder video = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, appName())
                .putString(MediaMetadata.METADATA_KEY_ARTIST, str("piko_rlx_video_background_playing"));
        int duration = BackgroundPlayback.duration();
        if (duration > 0) video.putLong(MediaMetadata.METADATA_KEY_DURATION, duration);
        session.setMetadata(video.build());
        session.setActive(true);
        session.setPlaybackState(new PlaybackState.Builder()
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        BackgroundPlayback.position(), playing ? 1 : 0)
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP)
                // Newer versions of Android take the buttons from here.
                .addCustomAction(STOP, str("piko_rlx_video_background_stop"),
                        android.R.drawable.ic_menu_close_clear_cancel)
                .build());
        try {
            Notification notification = notification(playing);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION, notification);
            }
        } catch (RuntimeException ex) {
            Logger.printException(() -> "Android does not allow the background playback", ex);
            BackgroundPlayback.stop();
        }
    }

    private Notification notification(boolean playing) {
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(ResourceUtils.getIdentifier(ResourceType.DRAWABLE, ICON))
                .setContentTitle(appName())
                .setContentText(str("piko_rlx_video_background_playing"))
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
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (open != null) {
            // The same as a tap on the icon: the app comes back as it was left.
            builder.setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE));
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }

    private Notification.Action action(int icon, String name, String action) {
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), str(name), intent(action)).build();
    }

    private PendingIntent intent(String action) {
        return PendingIntent.getService(this, 0,
                new Intent(this, PlaybackService.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
    }

    private String appName() {
        return String.valueOf(getApplicationInfo().loadLabel(getPackageManager()));
    }

    private void finish() {
        if (running == this) running = null;
        if (wakeLock.isHeld()) wakeLock.release();
        session.setActive(false);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf(lastStart);
    }

    /** The app was swiped away in the list of the recent apps. */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        BackgroundPlayback.stop();
        finish();
    }

    @Override
    public void onDestroy() {
        if (running == this) running = null;
        BackgroundPlayback.stop();
        if (wakeLock.isHeld()) wakeLock.release();
        session.release();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
