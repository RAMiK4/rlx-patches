/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.reels;

import static app.morphe.extension.instagram.settings.RestartPolicy.NOT_REQUIRED;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.graphics.ColorFilter;
import android.graphics.drawable.Drawable;
import android.preference.PreferenceScreen;
import android.view.View;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.entity.MediaData;
import app.morphe.extension.instagram.patches.download.ReelDownload;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

/**
 * Two buttons in the action column of Reels, below the download button: fill the screen ({@link ReelFill}) and clean
 * screen, Instagram's own fullscreen view of a reel, which {@link CleanScreen} keeps for the next ones.
 * <p>
 * The buttons are copies of the save button, made and drawn the way of Piko's download button
 * ({@link ReelDownload}). The hooks of that one in the save button come here first, and everything that is not one of
 * these two buttons is passed on to it.
 */
@SuppressWarnings("unused")
public final class ReelButtons {

    public static final BooleanSetting FILL_BUTTON =
            new BooleanSetting("rlx_reel_fill_button", true, NOT_REQUIRED);
    /** Fill the next reels too, until the app is closed. Otherwise only the reel the button was tapped on. */
    public static final BooleanSetting FILL_NEXT_REELS =
            new BooleanSetting("rlx_reel_fill_next", true, NOT_REQUIRED);
    public static final BooleanSetting CLEAN_SCREEN_BUTTON =
            new BooleanSetting("rlx_reel_clean_screen_button", true, NOT_REQUIRED);
    /** Keep the clean screen until its X is tapped. Otherwise it ends with the reel, as Instagram has it. */
    public static final BooleanSetting CLEAN_NEXT_REELS =
            new BooleanSetting("rlx_reel_clean_screen_next", true, NOT_REQUIRED);

    /** A button and the action column it is in, which leads to the viewer. */
    private static final class Button {
        final CornersDrawable.Kind kind;
        /** Weak, as the column leads to the screen that holds the button. */
        final WeakReference<Object> column;

        Button(CornersDrawable.Kind kind, Object column) {
            this.kind = kind;
            this.column = new WeakReference<>(column);
        }
    }

    /** The button that is drawn on this thread. */
    private static final class Rendering {
        final CornersDrawable.Kind kind;
        @Nullable
        final Object column;
        final Object component;
        @Nullable
        final ColorFilter tint;

        Rendering(Button button, Object component) {
            kind = button.kind;
            column = button.column.get();
            this.component = component;
            tint = ReelDownload.tint(component);
        }
    }

    /** The copies the patch made. Weak, because the column makes new ones every time it is drawn. */
    private static final Map<Object, Button> BUTTONS = Collections.synchronizedMap(new WeakHashMap<>());

    private static final ThreadLocal<Rendering> CURRENT = new ThreadLocal<>();

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

    private ReelButtons() {
    }

    /**
     * Injection point.
     */
    public static void enable() {
        included = true;
    }

    public static boolean isIncluded() {
        return included;
    }

    /**
     * Injection point.
     */
    public static boolean isFillEnabled() {
        return SharedPref.getBooleanPref(FILL_BUTTON);
    }

    /**
     * Injection point.
     */
    public static boolean isCleanEnabled() {
        return SharedPref.getBooleanPref(CLEAN_SCREEN_BUTTON);
    }

    /**
     * @return If the column needs the save button to copy, also if the save button itself is hidden.
     */
    public static boolean isAnyEnabled() {
        return included && (isFillEnabled() || isCleanEnabled());
    }

    /**
     * Injection point.
     *
     * @return If the button is added to the column: a reel of photos has no video to fill the screen with.
     */
    public static boolean registerFill(Object component, Object column) {
        try {
            Object media = ReelDownload.media(component);
            if (media == null || !new MediaData(media).isVideo()) return false;
        } catch (Exception ex) {
            Logger.printException(() -> "Could not read the kind of the reel", ex);
        }
        BUTTONS.put(component, new Button(CornersDrawable.Kind.FILL, column));
        return true;
    }

    /**
     * Injection point.
     */
    public static boolean registerClean(Object component, Object column) {
        BUTTONS.put(component, new Button(CornersDrawable.Kind.CLEAN_SCREEN, column));
        return true;
    }

    // The hooks of ReelDownload in the save button.

    /**
     * Injection point.
     */
    public static void begin(Object component, Object composer) {
        Button button = BUTTONS.get(component);
        if (button == null) {
            CURRENT.remove();
            ReelDownload.begin(component, composer);
        } else {
            CURRENT.set(new Rendering(button, component));
        }
    }

    /**
     * Injection point.
     */
    public static void end() {
        CURRENT.remove();
        ReelDownload.end();
    }

    /**
     * Injection point.
     */
    public static Drawable icon(Drawable original) {
        Rendering button = CURRENT.get();
        if (button == null) return ReelDownload.icon(original);

        CornersDrawable icon = new CornersDrawable(button.kind,
                original == null ? 0 : original.getIntrinsicWidth());
        if (button.tint != null) icon.setColorFilter(button.tint);
        return icon;
    }

    /**
     * Injection point.
     */
    public static CharSequence description(CharSequence original) {
        Rendering button = CURRENT.get();
        if (button == null) return ReelDownload.description(original);
        return str(button.kind == CornersDrawable.Kind.FILL
                ? "piko_rlx_reel_fill" : "piko_rlx_reel_clean_screen");
    }

    /**
     * Injection point.
     */
    public static boolean selected(boolean original) {
        return CURRENT.get() == null && ReelDownload.selected(original);
    }

    /**
     * Injection point. The ID of the save button stays with the save button.
     */
    public static int viewId(int original) {
        return CURRENT.get() == null ? ReelDownload.viewId(original) : View.NO_ID;
    }

    /**
     * Injection point.
     */
    public static Function1<Object, Object> click(Function1<Object, Object> original) {
        Rendering button = CURRENT.get();
        if (button == null) return ReelDownload.click(original);
        return event -> {
            onClick(button, event);
            return Unit.INSTANCE;
        };
    }

    /**
     * Injection point. Without a handler nothing happens on a long press.
     */
    @Nullable
    public static Function1<Object, Object> longClick(Function1<Object, Object> original) {
        return CURRENT.get() == null ? ReelDownload.longClick(original) : null;
    }

    private static void onClick(Rendering button, Object event) {
        try {
            if (button.kind == CornersDrawable.Kind.FILL) {
                // A wide video turned to the side has the screen for itself.
                if (ReelFill.toggle(ReelDownload.eventView(event))) {
                    Object viewer = button.column == null ? null : cleanScreen(button.column);
                    CleanScreen.once();
                    if (viewer != null && !isCleanScreen(button.component)) enterCleanScreen(viewer);
                }
                return;
            }

            Object viewer = button.column == null ? null : cleanScreen(button.column);
            if (viewer != null && isCleanScreen(button.component)) {
                leaveCleanScreen(viewer, button.component);
            } else if (viewer == null || !enterCleanScreen(viewer)) {
                Utils.showToastShort(str("piko_rlx_reel_clean_screen_unavailable"));
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Reels button failed", ex);
        }
    }

    // Filled in by the patch, which knows the types of Instagram.

    /** The fullscreen view of the viewer with this action column, or null. */
    @Nullable
    private static Object cleanScreen(Object column) { return null; }
    private static boolean isCleanScreen(Object component) { return false; }
    private static boolean enterCleanScreen(Object cleanScreen) { return false; }
    private static void leaveCleanScreen(Object cleanScreen, Object component) {}

    /** The settings, in Piko's page of Reels. */
    public static void addSettings(PreferenceScreen screen, PreferenceHelper helper) {
        if (!included) return;
        screen.addPreference(helper.switchPreference(
                str("piko_rlx_reel_fill_button"), str("piko_rlx_reel_fill_button_desc"), FILL_BUTTON));
        screen.addPreference(helper.availableWhen(helper.switchPreference(
                        str("piko_rlx_reel_fill_next"), str("piko_rlx_reel_fill_next_desc"), FILL_NEXT_REELS),
                ReelButtons::isFillEnabled));
        screen.addPreference(helper.switchPreference(
                str("piko_rlx_reel_clean_screen_button"), str("piko_rlx_reel_clean_screen_button_desc"),
                CLEAN_SCREEN_BUTTON));
        screen.addPreference(helper.availableWhen(helper.switchPreference(
                        str("piko_rlx_reel_clean_screen_next"), str("piko_rlx_reel_clean_screen_next_desc"),
                        CLEAN_NEXT_REELS),
                ReelButtons::isCleanEnabled));
    }
}
