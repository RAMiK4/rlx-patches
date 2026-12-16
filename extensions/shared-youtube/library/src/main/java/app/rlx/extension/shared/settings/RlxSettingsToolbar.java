/*
 * RLX Patches
 * https://github.com/Ramik4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.settings;

import static app.morphe.extension.shared.StringRef.str;

import android.text.TextUtils;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Toolbar;

import app.morphe.extension.shared.Logger;

/**
 * RLX: the toolbar of the settings has no language button next to the search bar. The language of the settings is
 * set in RLX Customizations ("Settings language").
 */
@SuppressWarnings("unused")
public final class RlxSettingsToolbar {

    private RlxSettingsToolbar() {
    }

    /**
     * Injection point, at the end of BaseSearchViewController.setupToolbarMenu().
     * The button is hidden rather than removed: every button of the toolbar has the same item id.
     */
    public static void hideLanguageButton(Toolbar toolbar) {
        try {
            Menu menu = toolbar.getMenu();
            String title = str("morphe_language_title");
            for (int i = 0, count = menu.size(); i < count; i++) {
                MenuItem item = menu.getItem(i);
                if (TextUtils.equals(item.getTitle(), title)) {
                    item.setVisible(false);
                }
            }
        } catch (Exception ex) {
            Logger.printException(() -> "hideLanguageButton failure", ex);
        }
    }
}
