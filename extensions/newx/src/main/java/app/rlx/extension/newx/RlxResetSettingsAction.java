/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.newx;

import android.app.Activity;
import android.content.Context;

import app.morphe.extension.crimera.settings.SettingsActionHandler;
import app.morphe.extension.crimera.ui.ButtonView;
import app.morphe.extension.crimera.ui.DialogView;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.StringRef;
import app.morphe.extension.shared.Utils;

/**
 * Backup and restore → Reset settings: sets every setting of the X patches back to its default (the
 * RLX default, or Piko's where RLX has none) and restarts X. Bookmark folders are kept: they are not
 * settings.
 */
@SuppressWarnings("unused")
public final class RlxResetSettingsAction implements SettingsActionHandler {

    @Override
    public void run(Activity activity) {
        DialogView dialog = new DialogView(activity)
                .setTitle(StringRef.str("piko_newx_rlx_reset_title"))
                .setSubtitle(StringRef.str("piko_newx_rlx_reset_confirm"));
        dialog.getDialog().setCanceledOnTouchOutside(true);

        ButtonView cancel = new ButtonView(activity, ButtonView.ButtonStyle.TEXT,
                StringRef.str("piko_newx_settings_cancel"));
        cancel.setOnClickListener(ignored -> dialog.dismiss());

        ButtonView reset = new ButtonView(activity, ButtonView.ButtonStyle.FILLED,
                StringRef.str("piko_newx_rlx_reset_button"));
        reset.setOnClickListener(ignored -> {
            dialog.dismiss();
            reset(activity);
        });
        dialog.addButton(cancel).addButton(reset).show();
    }

    private static void reset(Activity activity) {
        try {
            // The settings in memory are dropped by the restart.
            if (!activity.getSharedPreferences(RlxDefaults.PREFERENCES, Context.MODE_PRIVATE)
                    .edit().clear().commit()) {
                throw new IllegalStateException("Could not clear the settings");
            }
            RlxDefaults.apply(activity);
            Utils.restartApp(activity);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not reset the settings", ex);
            Utils.showToastShort(StringRef.str("piko_newx_rlx_reset_failed"));
        }
    }
}
