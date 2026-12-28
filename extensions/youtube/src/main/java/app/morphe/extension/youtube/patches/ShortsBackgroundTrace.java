/*
 * Test build only (21.51.370), not part of the feature: shows why a Short stopped in the background.
 */

package app.morphe.extension.youtube.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Build;
import android.os.SystemClock;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.youtube.settings.Settings;
import app.morphe.extension.youtube.shared.ShortsPlayerState;

@SuppressWarnings("unused")
public final class ShortsBackgroundTrace {
    private static final int MAX_LINES = 45;
    private static final StringBuilder log = new StringBuilder();
    private static int lines;
    private static long start;
    private static boolean paused;
    private static boolean stopped;
    private static WeakReference<Object> fragmentRef = new WeakReference<>(null);

    private static WeakReference<Activity> activityRef = new WeakReference<>(null);

    public static synchronized void add(String text) {
        if (!paused || lines >= MAX_LINES) return;
        lines++;
        log.append(SystemClock.elapsedRealtime() - start).append(' ').append(text).append('\n');
    }

    static synchronized void activityPaused() {
        log.setLength(0);
        lines = 0;
        stopped = false;
        paused = ShortsPlayerState.isOpen();
        start = SystemClock.elapsedRealtime();
        add("pause");
    }

    static void activityStopped(Activity activity, boolean interactive, int importance, boolean result) {
        stopped = true;
        activityRef = new WeakReference<>(activity);
        add("stop open=" + ShortsPlayerState.isOpen() + " scr=" + interactive + " imp=" + importance
                + " pip=" + activity.isInPictureInPictureMode() + " bg=" + result);
    }

    static void fragment(Object fragment, String event) {
        fragmentRef = new WeakReference<>(fragment);
        add(event + " " + state());
    }

    static void watch() {
        for (long delay : new long[]{300, 1000, 3000, 8000, 20000}) {
            Utils.runOnMainThreadDelayed(() -> add("+" + delay + " " + state()), delay);
        }
    }

    /**
     * Injection point. Start of the methods of the player that pause or stop it.
     */
    public static void onPlayerCall() {
        if (!paused) return;
        StackTraceElement[] stack = new Throwable().getStackTrace();
        StringBuilder text = new StringBuilder("CALL");
        for (int i = 1; i < Math.min(stack.length, 8); i++) {
            String name = stack[i].getClassName();
            text.append(' ').append(name.substring(name.lastIndexOf('.') + 1))
                    .append('.').append(stack[i].getMethodName());
        }
        add(text.toString());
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

    private static String state() {
        Object fragment = fragmentRef.get();
        if (fragment == null) return "-";
        try {
            Object player = field(fragment, "aX");
            return "play=" + player.getClass().getMethod("at").invoke(player)
                    + " st=" + field(field(player, "l"), "g")
                    + " o=" + field(field(player, "e"), "o")
                    + " i=" + field(field(player, "f"), "i");
        } catch (Exception ex) {
            return ex.toString();
        }
    }

    static synchronized void activityResumed() {
        if (!paused) return;
        add("resume " + state());
        paused = false;
        Activity activity = activityRef.get();
        if (!stopped || activity == null) return;

        String text = "SDK " + Build.VERSION.SDK_INT + " " + Build.MODEL
                + " rm=" + Settings.REMOVE_BACKGROUND_PLAYBACK_RESTRICTIONS.get()
                + " dis=" + Settings.DISABLE_SHORTS_BACKGROUND_PLAYBACK.get()
                + " lock=" + Settings.AUTO_PAUSE_ON_LOCK.get() + "\n" + log;
        new AlertDialog.Builder(activity)
                .setTitle("Shorts test")
                .setMessage(text)
                .setPositiveButton("Copy", (dialog, which) -> Utils.setClipboard(text))
                .setNegativeButton("Close", null)
                .show();
    }
}
