/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.piko;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import app.morphe.extension.shared.Logger;

/**
 * Links of RLX Patches in the Piko settings of Instagram and X: the line with the Piko and RLX
 * versions opens RLX Patches.
 */
@SuppressWarnings("unused")
public final class RlxLinks {

    public static final String REPOSITORY_URL = "https://github.com/RAMiK4/rlx-patches";

    private RlxLinks() {
    }

    /**
     * Opens the page of RLX Patches in the browser.
     */
    public static void openRepository(Context context) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(REPOSITORY_URL));
            if (!(context instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(intent);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not open RLX Patches", ex);
        }
    }
}
