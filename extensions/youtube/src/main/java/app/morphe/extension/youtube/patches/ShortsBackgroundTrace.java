/*
 * Test build only.
 */

package app.morphe.extension.youtube.patches;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.youtube.shared.PlayerType;
import app.morphe.extension.youtube.shared.ShortsPlayerState;

/**
 * Logs what the system gets for the media controls, for Shorts and for regular videos.
 */
@SuppressWarnings("deprecation")
final class ShortsBackgroundTrace {
    private static long start;
    private static int run;
    private static boolean paused;

    static void add(String text) {
        String line = (SystemClock.elapsedRealtime() - start) + " " + text;
        Logger.printDebug(() -> "TRACE " + line);
    }

    static void activityPaused() {
        run++;
        paused = true;
        start = SystemClock.elapsedRealtime();
        add("pause shorts=" + ShortsPlayerState.isOpen() + " player=" + PlayerType.getCurrent());
        final int currentRun = run;
        for (long delay : new long[]{1000, 3000, 6000, 12000}) {
            Utils.runOnMainThreadDelayed(() -> {
                if (paused && run == currentRun) state();
            }, delay);
        }
    }

    static void activityResumed() {
        if (!paused) return;
        state();
        add("resume");
        paused = false;
    }

    static void images(Bitmap image, boolean shorts) {
        Logger.printDebug(() -> "TRACE image=" + size(image) + " shorts=" + shorts);
    }

    private static String size(Bitmap bitmap) {
        return bitmap == null ? "null" : bitmap.getWidth() + "x" + bitmap.getHeight();
    }

    private static void state() {
        try {
            Context context = Utils.getContext();
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            StatusBarNotification[] notifications = manager.getActiveNotifications();
            add("notifications=" + notifications.length);
            for (StatusBarNotification item : notifications) {
                Notification notification = item.getNotification();
                MediaSession.Token token = notification.extras.getParcelable(Notification.EXTRA_MEDIA_SESSION);
                StringBuilder text = new StringBuilder("N id=").append(item.getId())
                        .append(" channel=").append(notification.getChannelId())
                        .append(" flags=").append(Integer.toHexString(notification.flags))
                        .append(" visibility=").append(notification.visibility)
                        .append(" title=").append(notification.extras.get(Notification.EXTRA_TITLE))
                        .append(" text=").append(notification.extras.get(Notification.EXTRA_TEXT))
                        .append(" icon=").append(notification.getLargeIcon() != null)
                        .append(" token=").append(token != null).append(" actions=");
                if (notification.actions != null) {
                    for (Notification.Action action : notification.actions) text.append(action.title).append(',');
                }
                add(text.toString());
                if (token != null) session(new MediaController(context, token));
            }
        } catch (Throwable ex) {
            add("ERROR " + ex);
        }
    }

    private static void session(MediaController controller) {
        MediaMetadata metadata = controller.getMetadata();
        PlaybackState state = controller.getPlaybackState();
        StringBuilder text = new StringBuilder("S ");
        if (metadata == null) {
            text.append("no metadata");
        } else {
            text.append("title=").append(metadata.getString(MediaMetadata.METADATA_KEY_TITLE))
                    .append(" artist=").append(metadata.getString(MediaMetadata.METADATA_KEY_ARTIST))
                    .append(" duration=").append(metadata.getLong(MediaMetadata.METADATA_KEY_DURATION))
                    .append(" keys=");
            for (String key : metadata.keySet()) {
                text.append(key.substring(key.lastIndexOf('.') + 1));
                Bitmap bitmap = key.contains("ART") && !key.contains("ARTIST") ? metadata.getBitmap(key) : null;
                if (bitmap != null) text.append('=').append(size(bitmap));
                text.append(',');
            }
        }
        if (state == null) {
            text.append(" no state");
        } else {
            text.append(" state=").append(state.getState()).append(" position=").append(state.getPosition())
                    .append(" speed=").append(state.getPlaybackSpeed()).append(" actions=").append(state.getActions())
                    .append(" custom=").append(state.getCustomActions().size())
                    .append(" extras=").append(state.getExtras() == null ? null : state.getExtras().keySet());
        }
        MediaController.PlaybackInfo info = controller.getPlaybackInfo();
        text.append(" flags=").append(controller.getFlags())
                .append(" activity=").append(controller.getSessionActivity() != null)
                .append(" type=").append(info.getPlaybackType())
                .append(" audio=").append(info.getAudioAttributes());
        add(text.toString());
    }
}
