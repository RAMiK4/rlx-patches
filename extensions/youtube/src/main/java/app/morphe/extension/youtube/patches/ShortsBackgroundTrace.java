/*
 * Test build only (21.51.370), not part of the feature: shows why the media notification of a Short is missing.
 */

package app.morphe.extension.youtube.patches;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Map;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.youtube.shared.ShortsPlayerState;

@SuppressWarnings({"unused", "deprecation"})
public final class ShortsBackgroundTrace {
    private static final int MAX_LINES = 160;
    private static final StringBuilder log = new StringBuilder();
    private static int lines;
    private static long start;
    private static int run;
    private static boolean paused;
    private static boolean stopped;
    private static WeakReference<Object> fragmentRef = new WeakReference<>(null);
    private static WeakReference<Activity> activityRef = new WeakReference<>(null);

    public static synchronized void add(String text) {
        if (!paused || lines >= MAX_LINES) return;
        lines++;
        String line = (SystemClock.elapsedRealtime() - start) + " " + text;
        log.append(line).append('\n');
        Logger.printDebug(() -> "TRACE " + line);
    }

    static synchronized void activityPaused() {
        log.setLength(0);
        lines = 0;
        run++;
        stopped = false;
        paused = ShortsPlayerState.isOpen();
        start = SystemClock.elapsedRealtime();
        add("pause");
    }

    static void activityStopped(Activity activity, boolean result) {
        stopped = true;
        activityRef = new WeakReference<>(activity);
        add("stop open=" + ShortsPlayerState.isOpen() + " pip=" + activity.isInPictureInPictureMode()
                + " bg=" + result);
    }

    static void moved(Object fragment, String event) {
        fragmentRef = new WeakReference<>(fragment);
        add(event);
        state();
    }

    static void watch() {
        final int currentRun = run;
        delayed(currentRun, 500, () -> state());
        delayed(currentRun, 2500, () -> state());
        delayed(currentRun, 4000, () -> {
            add("TRY A: show the notification");
            Object transition = field(player(), "e");
            call(transition, "i");
        });
        delayed(currentRun, 5500, () -> state());
        delayed(currentRun, 7000, () -> {
            add("TRY B: use the video information of the Short");
            Object player = player();
            Object source = field(field(field(field(player, "t"), "d"), "l"), "b");
            Object session = field(field(player, "e"), "y");
            for (Method method : session.getClass().getDeclaredMethods()) {
                if (method.getName().equals("k") && method.getParameterCount() == 1) {
                    method.setAccessible(true);
                    method.invoke(session, source);
                }
            }
            call(session, "e", -1);
        });
        delayed(currentRun, 8500, () -> state());
        delayed(currentRun, 9000, () -> {
            add("TRY A again");
            call(field(player(), "e"), "i");
        });
        delayed(currentRun, 10500, () -> state());
    }

    private interface Action {
        void run() throws Exception;
    }

    private static void delayed(int currentRun, long delay, Action action) {
        Utils.runOnMainThreadDelayed(() -> {
            if (!paused || run != currentRun) return;
            try {
                action.run();
            } catch (Exception ex) {
                add("ERROR " + ex + " cause " + ex.getCause());
            }
        }, delay);
    }

    /**
     * Injection point.
     */
    public static void onCall() {
        if (!paused) return;
        StackTraceElement[] stack = new Throwable().getStackTrace();
        StringBuilder text = new StringBuilder("CALL");
        for (int i = 1; i < Math.min(stack.length, 7); i++) {
            String name = stack[i].getClassName();
            text.append(' ').append(name.substring(name.lastIndexOf('.') + 1))
                    .append('.').append(stack[i].getMethodName());
        }
        add(text.toString());
    }

    private static Object player() throws Exception {
        return field(fragmentRef.get(), "aX");
    }

    private static Object field(Object object, String name) throws Exception {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(object);
            } catch (NoSuchFieldException ignored) {
                // Declared in a super class.
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object call(Object object, String name, Object... arguments) throws Exception {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (!method.getName().equals(name) || method.getParameterCount() != arguments.length) continue;
                if (arguments.length == 1 && method.getParameterTypes()[0] != int.class) continue;
                method.setAccessible(true);
                return method.invoke(object, arguments);
            }
        }
        throw new NoSuchMethodException(name);
    }

    private static String value(Action2 action) {
        try {
            return String.valueOf(action.get());
        } catch (Throwable ex) {
            return "?" + ex.getClass().getSimpleName();
        }
    }

    private interface Action2 {
        Object get() throws Exception;
    }

    private static String source(Object source) {
        return Integer.toHexString(System.identityHashCode(source)) + " state=" + value(() -> call(source, "a"))
                + " title=" + shorten(value(() -> call(source, "q")));
    }

    private static String shorten(String text) {
        return text.length() > 24 ? text.substring(0, 24) : text;
    }

    private static MediaSession findSession(Object object, int depth, Map<Object, Object> visited) throws Exception {
        if (object == null || depth < 0 || visited.put(object, object) != null) return null;
        if (object instanceof MediaSession) return (MediaSession) object;
        String name = object.getClass().getName();
        if (name.startsWith("java") || name.startsWith("android.")) return null;
        for (Class<?> type = object.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getType().isPrimitive() || Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                MediaSession session = findSession(field.get(object), depth - 1, visited);
                if (session != null) return session;
            }
        }
        return null;
    }

    private static void state() {
        try {
            Context context = Utils.getContext();
            Object player = player();
            Object transition = field(player, "e");
            Object playerState = field(player, "f");
            Object session = field(transition, "y");
            Object flags = field(transition, "d");
            Object notification = call(field(transition, "h"), "pl");
            Object poster = field(notification, "n");

            add("T play=" + value(() -> call(player, "at")) + " o=" + field(transition, "o")
                    + " j=" + field(transition, "j") + " i=" + field(transition, "i")
                    + " l=" + field(transition, "l") + " n=" + (field(transition, "n") != null)
                    + " allowed=" + value(() -> call(transition, "l"))
                    + " service=" + value(() -> call(field(transition, "c"), "c"))
                    + " bg=" + field(playerState, "h") + " inline=" + value(() -> call(playerState, "w")));
            StringBuilder flagText = new StringBuilder("F");
            for (String flag : new String[]{"L", "y", "H", "z", "cG", "Y", "aC", "ar"}) {
                flagText.append(' ').append(flag).append('=').append(value(() -> call(flags, flag)));
            }
            add(flagText.toString());
            add("N shown=" + field(notification, "u") + " wait=" + field(notification, "x")
                    + " posted=" + (field(poster, "g") != null) + " fg=" + field(poster, "h")
                    + " services=" + ((Collection<?>) field(poster, "m")).size()
                    + "/" + ((Collection<?>) field(poster, "i")).size()
                    + " source " + source(field(notification, "o")));

            Object shortSource = field(field(field(field(player, "t"), "d"), "l"), "b");
            add("V short " + source(field(shortSource, "a")) + " | session " + source(field(session, "I")));

            MediaSession mediaSession = findSession(field(session, "e"), 5, new IdentityHashMap<>());
            if (mediaSession == null) {
                add("S none");
            } else {
                MediaController controller = mediaSession.getController();
                MediaMetadata metadata = controller.getMetadata();
                PlaybackState state = controller.getPlaybackState();
                add("S active=" + mediaSession.isActive() + " title=" + (metadata == null ? "null"
                        : shorten(String.valueOf(metadata.getString(MediaMetadata.METADATA_KEY_TITLE))))
                        + " state=" + (state == null ? "null" : state.getState() + " actions=" + state.getActions()));
            }

            NotificationManager manager = context.getSystemService(NotificationManager.class);
            StringBuilder active = new StringBuilder("A enabled=" + manager.areNotificationsEnabled());
            for (StatusBarNotification item : manager.getActiveNotifications()) {
                Notification value = item.getNotification();
                active.append(" [").append(item.getId()).append(' ').append(value.getChannelId())
                        .append(" flags=").append(Integer.toHexString(value.flags))
                        .append(" title=").append(shorten(String.valueOf(value.extras.get(Notification.EXTRA_TITLE))))
                        .append(" ").append(shorten(String.valueOf(value.extras.get(Notification.EXTRA_TEMPLATE)))
                                .replace("android.app.Notification$", ""))
                        .append(" token=").append(value.extras.get(Notification.EXTRA_MEDIA_SESSION) != null)
                        .append(" actions=").append(value.actions == null ? 0 : value.actions.length).append(']');
            }
            ActivityManager activities = context.getSystemService(ActivityManager.class);
            for (ActivityManager.RunningServiceInfo service : activities.getRunningServices(Integer.MAX_VALUE)) {
                String name = service.service.getClassName();
                active.append(" {").append(name.substring(name.lastIndexOf('.') + 1))
                        .append(" fg=").append(service.foreground).append('}');
            }
            add(active.toString());
        } catch (Throwable ex) {
            add("ERROR " + ex + " cause " + ex.getCause());
        }
    }

    static synchronized void activityResumed() {
        if (!paused) return;
        add("resume");
        paused = false;
        Activity activity = activityRef.get();
        if (!stopped || activity == null) return;

        String text = "SDK " + Build.VERSION.SDK_INT + " " + Build.MODEL + "\n" + log;
        new AlertDialog.Builder(activity)
                .setTitle("Shorts test")
                .setMessage(text)
                .setPositiveButton("Copy", (dialog, which) -> Utils.setClipboard(text))
                .setNegativeButton("Close", null)
                .show();
    }
}
