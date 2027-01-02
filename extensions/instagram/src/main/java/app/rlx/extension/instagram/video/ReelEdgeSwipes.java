/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static app.morphe.extension.instagram.settings.RestartPolicy.NOT_REQUIRED;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.media.AudioManager;
import android.preference.PreferenceGroup;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.shared.Logger;
import app.rlx.extension.instagram.reels.ReelFill;

/**
 * A swipe up or down at the left edge of Reels changes the brightness, at the right edge the volume. The layout around
 * the pages sees the touches first, so the pages do not move then.
 */
@SuppressWarnings("unused")
public final class ReelEdgeSwipes {

    public static final BooleanSetting BRIGHTNESS =
            new BooleanSetting("rlx_reel_swipe_brightness", false, NOT_REQUIRED);
    public static final BooleanSetting VOLUME =
            new BooleanSetting("rlx_reel_swipe_volume", false, NOT_REQUIRED);

    /** From both sides of the screen, the width of the buttons: the thumb swipes to the next reel further inside. */
    private static final float EDGE_DP = 56;
    /** There are no buttons on a video that is turned to the side, and the camera can be there. */
    private static final float TURNED_EDGE_DP = 140;
    /** A thumb that reaches over the screen moves in a curve. Only a clear swipe to the side is not up or down. */
    private static final float MIN_SLOPE = 0.6f;
    private static final int SIDE_SLOPS = 3;
    /** The tabs at the top, and the progress bar and the navigation bar at the bottom. */
    private static final float TOP_DP = 96;
    private static final float BOTTOM_DP = 112;
    /** Of the height, from nothing to everything. */
    private static final float RANGE = 0.6f;
    /** Android turns the screen off at 0 on some devices. */
    private static final float MIN_BRIGHTNESS = 0.01f;
    /** The brightest setting of Android, and of the devices that have more steps. */
    private static final int[] MAX_BRIGHTNESS = {255, 1023, 2047, 4095, 8191, 16383, 32767, 65535};

    /**
     * Set when the patches are included, from the settings initialization of Piko.
     */
    private static boolean included;

    /** The swipe at the moment, or the one that can become one. */
    @Nullable
    private static ReelEdgeSwipes swipe;
    /** The touch is taken away from the pages right now. */
    private static boolean cancelling;
    @Nullable
    private static Brightness brightness;

    private final boolean isBrightness;
    /** How far the video is turned: the swipe goes up and down on the video. */
    private final int turned;
    private final float downX;
    private final float downY;
    private final int slop;
    private boolean claimed;
    private float startY;
    private float startValue;

    private ReelEdgeSwipes(View reels, MotionEvent event, int turned, boolean isBrightness) {
        this.isBrightness = isBrightness;
        downX = x(reels, event, turned);
        downY = y(reels, event, turned);
        this.turned = turned;
        slop = ViewConfiguration.get(reels.getContext()).getScaledTouchSlop();
    }

    /**
     * Injection point.
     */
    public static void enable() {
        included = true;
        Screens.follow();
    }

    public static boolean isIncluded() {
        return included;
    }

    /**
     * Injection point.
     *
     * @param reels The layout around the pages of Reels.
     * @return If the touch belongs to a swipe at the edge.
     */
    public static boolean onTouch(ViewGroup reels, MotionEvent event) {
        try {
            if (cancelling) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                swipe = start(reels, event);
                return false;
            }
            ReelEdgeSwipes active = swipe;
            if (active == null) return false;
            boolean handled = active.follow(reels, event, action);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) swipe = null;
            return handled;
        } catch (Exception ex) {
            Logger.printException(() -> "Swipe at the edge of Reels failed", ex);
            swipe = null;
            return false;
        }
    }

    @Nullable
    private static ReelEdgeSwipes start(ViewGroup reels, MotionEvent event) {
        float density = reels.getResources().getDisplayMetrics().density;
        int turned = ReelFill.turned();
        float x = x(reels, event, turned);
        float y = y(reels, event, turned);
        float edge = (turned == 0 ? EDGE_DP : TURNED_EDGE_DP) * density;
        if (turned == 0 && (y < TOP_DP * density || y > reels.getHeight() - BOTTOM_DP * density)) return null;
        boolean left = x < edge;
        boolean right = x > (turned == 0 ? reels.getWidth() : reels.getHeight()) - edge;
        if (left == right || !SharedPref.getBooleanPref(left ? BRIGHTNESS : VOLUME)) return null;
        // The tabs around Reels would take it at the first move to the side.
        keepTouch(reels, true);
        return new ReelEdgeSwipes(reels, event, turned, left);
    }

    /** From the left of the video, as it is held. */
    private static float x(View reels, MotionEvent event, int turned) {
        return turned == 0 ? event.getX() : turned > 0 ? event.getY() : reels.getHeight() - event.getY();
    }

    /** From the top of the video, as it is held. */
    private static float y(View reels, MotionEvent event, int turned) {
        return turned == 0 ? event.getY() : turned > 0 ? reels.getWidth() - event.getX() : event.getX();
    }

    private static void keepTouch(ViewGroup reels, boolean keep) {
        ViewParent parent = reels.getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(keep);
    }

    private static boolean giveUp(ViewGroup reels) {
        swipe = null;
        keepTouch(reels, false);
        return false;
    }

    private boolean follow(ViewGroup reels, MotionEvent event, int action) {
        if (!claimed) {
            if (action != MotionEvent.ACTION_MOVE) return giveUp(reels); // Also with a second finger.
            float dx = Math.abs(x(reels, event, turned) - downX);
            float dy = Math.abs(y(reels, event, turned) - downY);
            if (dx <= slop && dy <= slop) return false;
            // A held finger plays the reel faster, and a swipe to the side belongs to the tabs.
            if (event.getEventTime() - event.getDownTime() > ViewConfiguration.getLongPressTimeout()) {
                return giveUp(reels);
            }
            if (dy <= slop || dy < dx * MIN_SLOPE) return dx > slop * SIDE_SLOPS && giveUp(reels);
            claim(reels, event);
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            float change = (startY - y(reels, event, turned))
                    / ((turned == 0 ? reels.getHeight() : reels.getWidth()) * RANGE);
            float value = Math.max(0, Math.min(1, startValue + change));
            if (isBrightness) {
                setBrightness(reels, value);
            } else {
                setVolume(reels, value);
            }
        }
        return true;
    }

    private void claim(ViewGroup reels, MotionEvent event) {
        claimed = true;
        PlaybackLog.add(isBrightness ? "brightness swipe" : "volume swipe");
        startY = y(reels, event, turned);
        startValue = isBrightness ? (float) Math.sqrt(brightness(reels)) : volume(reels);
        // The pages had the start of the touch.
        MotionEvent cancel = MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        cancelling = true;
        try {
            reels.dispatchTouchEvent(cancel);
        } finally {
            cancelling = false;
            cancel.recycle();
        }
    }

    private static void show(View reels, String name, float value) {
        GestureHint.show(reels, str(name, Math.round(value * 100)), Gravity.CENTER);
    }

    // Volume.

    private static float volume(View reels) {
        AudioManager audio = reels.getContext().getSystemService(AudioManager.class);
        return (float) audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
    }

    private static void setVolume(View reels, float value) {
        AudioManager audio = reels.getContext().getSystemService(AudioManager.class);
        int volume = Math.round(value * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        if (volume != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0);
        }
        show(reels, "piko_rlx_reel_volume", value);
    }

    // Brightness.

    @Nullable
    private static Window window(View view) {
        Context context = view.getContext();
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return ((Activity) context).getWindow();
            context = ((ContextWrapper) context).getBaseContext();
        }
        // Instagram also makes views with the context of the app.
        Activity front = Screens.front();
        return front == null ? null : front.getWindow();
    }

    private static float brightness(View reels) {
        try {
            Window window = window(reels);
            if (window != null) {
                float value = window.getAttributes().screenBrightness;
                if (value >= 0) return value;
            }
            int setting = Settings.System.getInt(
                    reels.getContext().getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
            float value = fromSetting(setting);
            PlaybackLog.add("brightness from " + setting + " of " + systemMax() + ": " + value);
            return value;
        } catch (Exception ex) {
            // The swipe works all the same, only from the middle.
            PlaybackLog.add("no brightness", ex);
            return 0.25f;
        }
    }

    /** Some devices have thousands of steps, and do not say so to apps. */
    @VisibleForTesting
    static float fromSetting(int setting) {
        int max = systemMax();
        for (int i = 0; max < setting && i < MAX_BRIGHTNESS.length; i++) max = Math.max(max, MAX_BRIGHTNESS[i]);
        return Math.max(0, Math.min(1, (float) setting / max));
    }

    private static int systemMax() {
        Resources system = Resources.getSystem();
        int id = system.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android");
        int max = id == 0 ? 0 : system.getInteger(id);
        return max > 0 ? max : MAX_BRIGHTNESS[0];
    }

    private static void setBrightness(View reels, float value) {
        Window window = window(reels);
        if (window == null) {
            PlaybackLog.add("no window for the brightness");
            return;
        }
        if (brightness == null || brightness.reels != reels) {
            if (brightness != null) brightness.end();
            brightness = new Brightness(reels, window);
        }
        // The eye sees a difference in the dark better: otherwise little would change in the upper half.
        brightness.change(Math.max(MIN_BRIGHTNESS, value * value));
        show(reels, "piko_rlx_reel_brightness", value);
    }

    /** The brightness of Reels: the other screens keep the one of the system. */
    private static final class Brightness
            implements ViewTreeObserver.OnGlobalLayoutListener, View.OnAttachStateChangeListener {
        final View reels;
        private final Window window;
        private final float original;
        private float chosen;

        Brightness(View reels, Window window) {
            this.reels = reels;
            this.window = window;
            original = window.getAttributes().screenBrightness;
            reels.addOnAttachStateChangeListener(this);
            reels.getViewTreeObserver().addOnGlobalLayoutListener(this);
        }

        void change(float value) {
            chosen = value;
            apply(value);
        }

        private void apply(float value) {
            WindowManager.LayoutParams attributes = window.getAttributes();
            if (attributes.screenBrightness == value) return;
            attributes.screenBrightness = value;
            window.setAttributes(attributes);
        }

        void end() {
            if (brightness == this) brightness = null;
            reels.removeOnAttachStateChangeListener(this);
            reels.getViewTreeObserver().removeOnGlobalLayoutListener(this);
            apply(original);
        }

        @Override
        public void onGlobalLayout() {
            try {
                apply(reels.isShown() ? chosen : original);
            } catch (Exception ex) {
                Logger.printException(() -> "Could not change the brightness", ex);
            }
        }

        @Override
        public void onViewAttachedToWindow(@NonNull View view) {
        }

        @Override
        public void onViewDetachedFromWindow(@NonNull View view) {
            end();
        }
    }

    /** The settings, in the RLX page of the videos. */
    public static void addSettings(PreferenceGroup group, PreferenceHelper helper) {
        group.addPreference(helper.switchPreference(
                str("piko_rlx_reel_swipe_brightness"), str("piko_rlx_reel_swipe_brightness_desc"), BRIGHTNESS));
        group.addPreference(helper.switchPreference(
                str("piko_rlx_reel_swipe_volume"), str("piko_rlx_reel_swipe_volume_desc"), VOLUME));
    }
}
