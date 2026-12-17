/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on the offline player gestures of lavinhoque33 (revanced-patches 1.52.0 and 1.55.0):
 * swipe controls in portrait and landscape, and a vertical swipe to enter or leave fullscreen.
 * Written for RLX in Java, on the swipe zone settings of Morphe.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package app.rlx.extension.youtube.savetodevice;

import android.app.Activity;
import android.content.Context;
import android.media.AudioManager;
import android.provider.Settings.System;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.youtube.settings.Settings;
import app.morphe.extension.youtube.swipecontrols.SwipeControlsConfigurationProvider.SwipeZoneAction;

/**
 * Swipe gestures of the offline player, in portrait and landscape alike:
 * <ul>
 *     <li>A vertical swipe on the left or right side changes what Morphe's swipe zone of that side does
 *     (brightness, volume or speed; nothing when the zone is off).</li>
 *     <li>A vertical swipe in the middle, or on a side without a zone, enters fullscreen (up) or leaves it
 *     (down).</li>
 * </ul>
 * Taps and double taps are left to the player.
 */
final class OfflineSwipeControls {
    /** The share of the width that belongs to the left and to the right zone. */
    private static final float SIDE_ZONE_WIDTH = 0.4f;
    /** A swipe over this share of the height goes from the lowest to the highest value. */
    private static final float FULL_RANGE_HEIGHT = 0.7f;
    private static final float MIN_SPEED = 0.25f;
    private static final float MAX_SPEED = 4f;
    private static final float SPEED_STEP = 0.05f;

    private final Activity activity;
    private final View area;
    private final BooleanSupplier fullscreen;
    private final Runnable toggleFullscreen;
    private final Consumer<String> showFeedback;
    private final AudioManager audio;
    private final int touchSlop;
    private final float fullscreenDistance;

    private float originX;
    private float originY;
    /** The action of the touch once it is claimed, null before. */
    private SwipeZoneAction action;
    private boolean fullscreenSwipe;
    private boolean claimed;
    private boolean cancelled;
    private float startValue;

    OfflineSwipeControls(Activity activity, View area, BooleanSupplier fullscreen, Runnable toggleFullscreen,
                         Consumer<String> showFeedback) {
        this.activity = activity;
        this.area = area;
        this.fullscreen = fullscreen;
        this.toggleFullscreen = toggleFullscreen;
        this.showFeedback = showFeedback;
        this.audio = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
        this.touchSlop = ViewConfiguration.get(activity).getScaledTouchSlop();
        this.fullscreenDistance = Math.max(touchSlop * 2f, 48 * activity.getResources().getDisplayMetrics().density);
    }

    /** @return If the touch is a swipe of these controls, which the player must not take as a tap. */
    boolean onTouch(MotionEvent event) {
        try {
            return handle(event);
        } catch (Exception ex) {
            Logger.printException(() -> "Offline swipe failed", ex);
            reset();
            return false;
        }
    }

    private boolean handle(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                reset();
                originX = event.getX();
                originY = event.getY();
                return false;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (cancelled) return false;
                final float dx = event.getX() - originX;
                final float dy = event.getY() - originY;
                if (!claimed) {
                    if (Math.max(Math.abs(dx), Math.abs(dy)) <= touchSlop) return false;
                    if (Math.abs(dy) <= Math.abs(dx)) {
                        // Horizontal: not a gesture of these controls.
                        cancelled = true;
                        return false;
                    }
                    claim();
                }
                if (action != null) apply(-dy / (area.getHeight() * FULL_RANGE_HEIGHT));
                return true;
            }
            case MotionEvent.ACTION_UP -> {
                final boolean wasClaimed = claimed;
                if (wasClaimed && fullscreenSwipe) finishFullscreenSwipe(event);
                reset();
                return wasClaimed;
            }
            case MotionEvent.ACTION_CANCEL -> {
                final boolean wasClaimed = claimed;
                reset();
                return wasClaimed;
            }
            default -> {
                return claimed;
            }
        }
    }

    private void claim() {
        claimed = true;
        final int width = area.getWidth();
        SwipeZoneAction zone = SwipeZoneAction.OFF;
        if (originX < width * SIDE_ZONE_WIDTH) zone = Settings.SWIPE_LEFT_ZONE.get();
        else if (originX > width * (1 - SIDE_ZONE_WIDTH)) zone = Settings.SWIPE_RIGHT_ZONE.get();

        if (zone == SwipeZoneAction.OFF) {
            fullscreenSwipe = true;
            return;
        }
        action = zone;
        startValue = switch (zone) {
            case BRIGHTNESS -> currentBrightness();
            case VOLUME -> audio == null ? 0 : audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            case SPEED -> OfflinePlayer.getSpeed();
            default -> 0;
        };
    }

    /** @param fraction The share of the full range the finger moved since the touch began, up is positive. */
    private void apply(float fraction) {
        switch (action) {
            case BRIGHTNESS -> {
                final float brightness = clamp(startValue + fraction, 0.01f, 1f);
                WindowManager.LayoutParams attributes = activity.getWindow().getAttributes();
                attributes.screenBrightness = brightness;
                activity.getWindow().setAttributes(attributes);
                showFeedback.accept("☀ " + Math.round(brightness * 100) + "%");
            }
            case VOLUME -> {
                if (audio == null) return;
                final int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                final int volume = Math.round(clamp(startValue + fraction * max, 0, max));
                if (volume != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0);
                }
                showFeedback.accept("🔊 " + Math.round(volume * 100f / Math.max(1, max)) + "%");
            }
            case SPEED -> {
                final float steps = Math.round(fraction * (MAX_SPEED - MIN_SPEED) / SPEED_STEP);
                final float speed = clamp(Math.round((startValue + steps * SPEED_STEP) * 100) / 100f,
                        MIN_SPEED, MAX_SPEED);
                if (speed != OfflinePlayer.getSpeed()) OfflinePlayer.setSpeed(speed);
                showFeedback.accept(String.format(Locale.ROOT, "%.2fx", speed));
            }
            default -> {
            }
        }
    }

    /** Up enters fullscreen, down leaves it, once the swipe is long and mostly vertical. */
    private void finishFullscreenSwipe(MotionEvent event) {
        final boolean isFullscreen = fullscreen.getAsBoolean();
        // Up is negative: entering takes an upward swipe, leaving a downward one.
        final float vertical = (event.getY() - originY) * (isFullscreen ? 1 : -1);
        final float horizontal = Math.abs(event.getX() - originX);
        if (vertical >= fullscreenDistance && vertical > horizontal * 1.5f) toggleFullscreen.run();
    }

    /** The brightness of the window, or of the system while the window follows it. */
    private float currentBrightness() {
        final float window = activity.getWindow().getAttributes().screenBrightness;
        if (window >= 0) return window;
        return System.getInt(activity.getContentResolver(), System.SCREEN_BRIGHTNESS, 128) / 255f;
    }

    private void reset() {
        action = null;
        fullscreenSwipe = false;
        claimed = false;
        cancelled = false;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
