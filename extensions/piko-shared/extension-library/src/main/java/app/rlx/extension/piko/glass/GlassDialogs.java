/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.piko.glass;

import android.os.Build;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.function.BooleanSupplier;

import app.morphe.extension.shared.Logger;

/**
 * The sheets and dialogs of Piko as glass ({@link GlassPanel}), in the apps whose glass menus turn it on.
 * <p>
 * Piko's sheet ({@code crimera.sheet.BottomSheetView}) and dialog ({@code crimera.ui.DialogView}) are shared by the
 * apps, and each calls this class when it is shown (one RLX line in each). Nothing changes until an app registers
 * its setting, so an app without glass menus for these keeps their look.
 */
@SuppressWarnings("unused")
public final class GlassDialogs {

    @Nullable
    private static volatile BooleanSupplier enabled;

    private GlassDialogs() {
    }

    /**
     * Turns the glass on for the sheets and dialogs of Piko, while {@code setting} gives true.
     */
    public static void register(BooleanSupplier setting) {
        enabled = setting;
    }

    private static boolean isEnabled() {
        final BooleanSupplier setting = enabled;
        return setting != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && setting.getAsBoolean();
    }

    /**
     * Injection point: a sheet of Piko was shown.
     *
     * @param panel     The sheet, with its background of one color.
     * @param ownWindow If the sheet is a window of its own (a dialog), not a view in the window of the activity.
     */
    public static void onSheet(@Nullable View panel, boolean ownWindow) {
        if (panel == null || !isEnabled()) return;
        try {
            final BooleanSupplier setting = enabled;
            if (setting == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
            GlassPanel.apply(panel, ownWindow ? GlassPanel.KIND_WINDOW_SHEET : GlassPanel.KIND_SHEET, setting);
        } catch (Throwable ex) {
            Logger.printException(() -> "Glass menus: Piko sheet failure", ex);
        }
    }

    /**
     * Injection point: a dialog of Piko was shown. Its panel is the view with its background of one color.
     */
    public static void onDialog(@Nullable View panel) {
        if (panel == null || !isEnabled()) return;
        try {
            final BooleanSupplier setting = enabled;
            if (setting == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
            GlassPanel.apply(panel, GlassPanel.KIND_DIALOG, setting);
        } catch (Throwable ex) {
            Logger.printException(() -> "Glass menus: Piko dialog failure", ex);
        }
    }
}
