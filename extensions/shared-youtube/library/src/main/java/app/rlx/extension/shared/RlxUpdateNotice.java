/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared;

import static app.morphe.extension.shared.StringRef.str;

import android.app.Activity;
import android.text.Html;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.patches.PatchesUpdateNoticePatch;
import app.morphe.extension.shared.settings.SharedSettings;
import app.morphe.extension.shared.settings.preference.about.RlxAboutPage;
import app.morphe.extension.shared.ui.CustomDialog;

/**
 * RLX: the in-app notice of a new release tells about RLX Patches releases instead of Morphe Patches releases.
 * It takes the place of Morphe's notice (hooked at the start of
 * {@link PatchesUpdateNoticePatch#showNoticeIfNeeded(Activity)}) and keeps its setting, which is switched on the
 * RLX about page. RLX has no dev releases, so both "Stable" and "Dev" notify of every release.
 */
@SuppressWarnings("unused")
public final class RlxUpdateNotice {

    private static volatile boolean checkedThisSession;

    private RlxUpdateNotice() {
    }

    /**
     * Injection point.
     */
    public static void showNoticeIfNeeded(Activity activity) {
        try {
            if (checkedThisSession || !RlxAboutPage.offersUpdateNotice()
                    || SharedSettings.PATCHES_UPDATE_NOTICE.get() == PatchesUpdateNoticePatch.UpdateNoticeType.OFF) {
                return;
            }
            checkedThisSession = true;

            Utils.runOnBackgroundThread(() -> {
                try {
                    final String latest = RlxAboutPage.fetchLatestRelease();
                    if (latest == null || !RlxAboutPage.isNewerThanInstalled(latest)
                            || latest.equals(SharedSettings.PATCHES_UPDATE_NOTICE_DISMISSED_VERSION.get())) {
                        return;
                    }
                    Utils.runOnMainThread(() -> showDialog(activity, latest));
                } catch (Exception ex) {
                    Logger.printInfo(() -> "Could not check for an RLX Patches update", ex);
                }
            });
        } catch (Exception ex) {
            Logger.printException(() -> "showNoticeIfNeeded failure", ex);
        }
    }

    private static void showDialog(Activity activity, String latest) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        try {
            CustomDialog dialog = new CustomDialog.Builder(activity)
                    .setTitle(str("morphe_patches_update_notice_dialog_title"))
                    .setMessage(Html.fromHtml(str("rlx_update_notice_message", latest,
                            RlxInfo.rlxVersion()), Html.FROM_HTML_MODE_COMPACT))
                    .setOkButton(str("morphe_settings_update"), () -> PatchesUpdateNoticePatch.openManager(activity))
                    .setNeutralButton(str("morphe_patches_update_notice_dialog_dismiss"),
                            () -> SharedSettings.PATCHES_UPDATE_NOTICE_DISMISSED_VERSION.save(latest))
                    .build();
            Utils.showDialog(activity, dialog.getDialog());
        } catch (Exception ex) {
            Logger.printException(() -> "Could not show the RLX Patches update notice", ex);
        }
    }
}
