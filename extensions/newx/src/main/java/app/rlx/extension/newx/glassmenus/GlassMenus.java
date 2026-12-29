/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.newx.glassmenus;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.ChecksSdkIntAtLeast;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;

import app.morphe.extension.crimera.settings.SettingsRegistry;
import app.morphe.extension.newx.settings.NewXLogger;
import app.rlx.extension.newx.glass.GlassSettings;
import app.rlx.extension.piko.glass.GlassDialogs;
import app.rlx.extension.piko.glass.GlassPanel;

/**
 * Glass menus of X: the bottom sheets of X (the menu of a post, the share sheet and the other sheets of the app)
 * as frosted glass, with the content behind them blurred, and the sheets and dialogs of Piko, such as the download
 * options, as the glass menus of Instagram.
 * <p>
 * The sheets of X are Compose sheets of Material 3, each in a window of its own over the window of the activity. The
 * color of the sheet is made translucent, and a backdrop behind the sheet in its window draws the window of the
 * activity blurred ({@link GlassPanel#KIND_BACKDROP}), so the blur does not need the blur of windows of Android,
 * which some phones do not have. The backdrop fades in when the window is shown, and out with the scrim of the sheet
 * when the sheet closes. Needs Android 12.
 * <p>
 * Each kind of menu has a switch of its own. The kind of a sheet of X is known when its color is drawn: the sheets
 * of Material 3 have an opaque container, and the trays of X draw their own surface in a transparent one.
 */
@SuppressWarnings("unused")
public final class GlassMenus {

    private static final String SETTING = "newx.appearance.glass_menus";

    /** The sheets of X that are not trays. */
    private static final String SHEETS = "newx.appearance.glass_menus_sheets";
    /** The trays of X that are as high as their content: the menu of a post and the other menus. */
    private static final String TRAYS = "newx.appearance.glass_menus_trays";
    /** The trays of X of a fixed height: the share sheet and the other high panels. */
    private static final String SHARE = "newx.appearance.glass_menus_share";
    /** The sheets and dialogs of Piko. */
    private static final String DIALOGS = "newx.appearance.glass_menus_dialogs";
    /** The size of a tray that is as high as its content, in the text of the settings of a tray of X. */
    private static final String CONTENT_SIZE = "sizing=Intrinsic";

    /** Time the backdrop takes to fade in or out, about the time of the scrim. */
    private static final long FADE_MS = 250;

    /** {@code Color.Unspecified} of Compose. */
    private static final long UNSPECIFIED_COLOR = 16L;
    /** The bits of the color space of a Compose color: 0 is sRGB, where the color is the ARGB int shifted up. */
    private static final long COLOR_SPACE_BITS = 0x3FL;
    /**
     * Any other color space: red, green and blue are half floats in the top 48 bits, the alpha is 10 bits above the
     * color space.
     */
    private static final long WIDE_ALPHA_BITS = 0x3FFL << 6;

    /** The backdrop of the newest sheet of X. */
    @Nullable
    private static WeakReference<Backdrop> currentBackdrop;

    /** The kind of the tray that is composed. */
    private static String currentTray = TRAYS;

    /** If the scrim of the newest sheet was shown: before that, a hidden scrim is the sheet that is opening. */
    private static boolean scrimShown;

    private static boolean loggedColor;
    private static boolean loggedTrayHost;

    private GlassMenus() {
    }

    /**
     * Injection point: {@code Application.onCreate} of X. The sheets and dialogs of Piko get the glass too.
     */
    public static void enable() {
        try {
            GlassDialogs.register(() -> isEnabled(DIALOGS), GlassSettings.MENU_BLUR::get,
                    GlassSettings.MENU_TINT::get);
        } catch (Throwable ex) {
            NewXLogger.printException(() -> "Glass menus: enable failure", ex);
        }
    }

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    static boolean isEnabled() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && read(SETTING);
    }

    private static boolean read(String setting) {
        try {
            return SettingsRegistry.getBooleanOrDefault(setting, true);
        } catch (RuntimeException ex) {
            NewXLogger.printException(() -> "Glass menus: setting failure " + setting, ex);
            return false;
        }
    }

    /**
     * @return If the glass is on for this kind of menu.
     */
    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    static boolean isEnabled(String kind) {
        return isEnabled() && read(kind);
    }

    /**
     * The view behind the content of the window of a sheet.
     */
    private static final class Backdrop extends View {
        /** The kind of the sheet, when it is known. */
        @Nullable
        private String kind;

        Backdrop(Context context) {
            super(context);
        }

        boolean isOn() {
            final String known = kind;
            return known == null ? GlassMenus.isEnabled() : GlassMenus.isEnabled(known);
        }

        /** Without glass, the sheet must not be over the plain color of this view. */
        void setKind(String newKind) {
            if (kind != null) return;
            kind = newKind;
            if (!isOn()) setVisibility(INVISIBLE);
        }
    }

    /**
     * Injection point: the window of a sheet of X was made ({@code ModalBottomSheetDialogWrapper} of Material 3),
     * before the sheet is drawn. A backdrop goes behind the content of the window.
     */
    public static void onSheetDialog(@Nullable Dialog dialog) {
        if (dialog == null || !isEnabled()) return;
        try {
            Window window = dialog.getWindow();
            if (window == null) return;
            Backdrop backdrop = new Backdrop(dialog.getContext());
            // The color under the recording, where nothing is drawn.
            backdrop.setBackground(new ColorDrawable(Color.BLACK));
            backdrop.setAlpha(0f);
            backdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            GlassPanel.apply(backdrop, GlassPanel.KIND_BACKDROP, backdrop::isOn, GlassSettings.MENU_BLUR::get,
                    GlassSettings.MENU_TINT::get);
            currentBackdrop = new WeakReference<>(backdrop);
            scrimShown = false;

            final View decor = window.getDecorView();
            addBackdrop(decor, backdrop);
            // The content can still be set after the window is made, which removes the views of the content.
            decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View view) {
                    addBackdrop(decor, backdrop);
                    fade(backdrop, true);
                }

                @Override
                public void onViewDetachedFromWindow(View view) {
                }
            });
            NewXLogger.printInfo(() -> "Glass menus: sheet window " + dialog.getClass().getName());
        } catch (Throwable ex) {
            NewXLogger.printException(() -> "Glass menus: sheet window failure", ex);
        }
    }

    /**
     * Puts the backdrop behind the views of the content of the window, if it is not there.
     */
    private static void addBackdrop(View decor, View backdrop) {
        View content = decor.findViewById(android.R.id.content);
        if (!(content instanceof ViewGroup group)) {
            NewXLogger.printInfo(() -> "Glass menus: sheet window without content " + content);
            return;
        }
        if (backdrop.getParent() == group) return;
        if (backdrop.getParent() instanceof ViewGroup parent) parent.removeView(backdrop);
        group.addView(backdrop, 0, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private static void fade(View backdrop, boolean in) {
        final float target = in ? 1f : 0f;
        if (backdrop.getTag() instanceof Float last && last == target) return;
        backdrop.setTag(target);
        backdrop.animate().alpha(target).setDuration(FADE_MS)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    /**
     * Injection point: a tray of X is composed, before it reads its host.
     *
     * @param settings The settings of the tray, a data class whose text has the size of the tray.
     */
    public static void onTray(@Nullable Object settings) {
        try {
            currentTray = settings == null || settings.toString().contains(CONTENT_SIZE) ? TRAYS : SHARE;
        } catch (Throwable ex) {
            NewXLogger.printException(() -> "Glass menus: tray settings failure", ex);
        }
    }

    /**
     * Injection point: the host that shows a tray of X (such as the menu of a post) over the screen in the window of
     * the activity. Without it, the tray opens in a window of its own, where the backdrop blurs the screen behind it.
     *
     * @return No host while the glass is on for this kind of tray.
     */
    @Nullable
    public static Object trayHost(@Nullable Object host) {
        if (host == null || !isEnabled(currentTray)) return host;
        if (!loggedTrayHost) {
            loggedTrayHost = true;
            NewXLogger.printInfo(() -> "Glass menus: tray in a window of its own");
        }
        return null;
    }

    /**
     * Injection point: the color of a sheet of X (the container color of the sheet of Material 3), a Compose color.
     *
     * @return The color, translucent while the glass is on.
     */
    public static long sheetColor(long color) {
        return menuColor(SHEETS, color);
    }

    /**
     * Injection point: the color of the surface of a tray that is as high as its content.
     */
    public static long trayColor(long color) {
        return menuColor(TRAYS, color);
    }

    /**
     * Injection point: the color of the surface of a tray of a fixed height.
     */
    public static long shareColor(long color) {
        return menuColor(SHARE, color);
    }

    private static long menuColor(String kind, long color) {
        try {
            if (!isEnabled()) return color;
            if (hasColor(color)) {
                final Backdrop backdrop = backdrop();
                if (backdrop != null) backdrop.setKind(kind);
            }
            if (!isEnabled(kind)) return color;
            if (color == UNSPECIFIED_COLOR) {
                logColor(color, color);
                return color;
            }
            if ((color & COLOR_SPACE_BITS) != 0) {
                final long result = wideSheetColor(color);
                logColor(color, result);
                return result;
            }
            final int argb = (int) (color >>> 32);
            if (Color.alpha(argb) < 0xF0) {
                logColor(color, color);
                return color;
            }
            final int translucent = (Math.round(opacity() * 255) << 24) | (argb & 0x00FFFFFF);
            final long result = ((long) translucent) << 32;
            logColor(color, result);
            return result;
        } catch (Throwable ex) {
            NewXLogger.printException(() -> "Glass menus: sheet color failure", ex);
            return color;
        }
    }

    /**
     * A color of another color space than sRGB, such as Display P3.
     */
    private static long wideSheetColor(long color) {
        final int alpha = (int) ((color & WIDE_ALPHA_BITS) >>> 6);
        if (alpha < 0x3FF * 0xF0 / 0xFF) return color;
        final long translucent = Math.round(opacity() * 0x3FF);
        return (color & ~WIDE_ALPHA_BITS) | (translucent << 6);
    }

    private static float opacity() {
        return GlassSettings.MENU_TINT.get() / 100f;
    }

    /**
     * @return If a Compose color is specified and not transparent, as the container of a tray is.
     */
    static boolean hasColor(long color) {
        if (color == UNSPECIFIED_COLOR) return false;
        return (color & COLOR_SPACE_BITS) == 0 ? (color >>> 56) != 0 : (color & WIDE_ALPHA_BITS) != 0;
    }

    @Nullable
    private static Backdrop backdrop() {
        final WeakReference<Backdrop> reference = currentBackdrop;
        return reference == null ? null : reference.get();
    }

    private static void logColor(long color, long result) {
        if (loggedColor) return;
        loggedColor = true;
        NewXLogger.printInfo(() -> "Glass menus: sheet color " + Long.toHexString(color) + " -> "
                + Long.toHexString(result));
    }

    /**
     * Injection point: the scrim of a sheet of X was composed. It is visible while the sheet is open or opening, and
     * not while it closes.
     */
    public static void onSheetScrim(boolean visible) {
        try {
            final Backdrop backdrop = backdrop();
            if (backdrop == null || !backdrop.isAttachedToWindow()) return;
            if (visible) {
                scrimShown = true;
            } else if (!scrimShown) {
                return;
            }
            fade(backdrop, visible);
        } catch (Throwable ex) {
            NewXLogger.printException(() -> "Glass menus: sheet scrim failure", ex);
        }
    }
}
