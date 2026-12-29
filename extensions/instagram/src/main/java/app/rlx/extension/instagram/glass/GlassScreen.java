/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.glass;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceScreen;

import java.util.function.BooleanSupplier;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.rlx.extension.instagram.glassmenus.GlassMenus;

/**
 * Appearance → Glass effect: the settings of the glass navigation bar and of the glass menus.
 */
@SuppressWarnings("deprecation")
public final class GlassScreen {
    /** Piko opens keys with this prefix as a screen of their own. */
    public static final String FRAGMENT = "piko_frag_rlx_glass";
    public static final String TITLE = "piko_rlx_glass_title";

    private static final String UNIT_DP = "piko_rlx_glass_unit_dp";
    private static final String UNIT_PERCENT = "piko_rlx_glass_unit_percent";

    private GlassScreen() {
    }

    /**
     * @return If one of the two patches is included.
     */
    public static boolean isAvailable() {
        return SettingsStatus.glassNavigationBar || GlassMenus.isIncluded();
    }

    public static void build(Context context, PreferenceScreen screen, PreferenceHelper helper) {
        if (SettingsStatus.glassNavigationBar) {
            PreferenceCategory category = helper.addCategory(screen, str("piko_rlx_glass_navigation_category"));
            category.addPreference(helper.switchPreference(
                    str("piko_glass_navigation_bar"), str("piko_glass_navigation_bar_desc"),
                    Settings.GLASS_NAVIGATION_BAR));
            BooleanSupplier on = () -> SharedPref.getBooleanPref(Settings.GLASS_NAVIGATION_BAR);
            // Only Android 12 and newer can blur the content behind the bar.
            addSlider(context, category, helper, "piko_rlx_glass_blur", GlassSettings.NAVIGATION_BLUR, UNIT_DP,
                    () -> on.getAsBoolean() && GlassMenus.isAvailable());
            addSlider(context, category, helper, "piko_rlx_glass_tint", GlassSettings.NAVIGATION_TINT, UNIT_PERCENT,
                    () -> on.getAsBoolean() && GlassMenus.isAvailable());
            addSlider(context, category, helper, "piko_rlx_glass_navigation_height",
                    GlassSettings.NAVIGATION_HEIGHT, UNIT_DP, on);
            addSlider(context, category, helper, "piko_rlx_glass_navigation_gap",
                    GlassSettings.NAVIGATION_GAP, UNIT_DP, on);
        }

        if (GlassMenus.isIncluded()) {
            PreferenceCategory category = helper.addCategory(screen, str("piko_rlx_glass_menus"));
            category.addPreference(helper.availableWhen(helper.switchPreference(
                    str("piko_rlx_glass_menus"), str("piko_rlx_glass_menus_desc"), GlassMenus.GLASS_MENUS),
                    GlassMenus::isAvailable));
            addMenu(category, helper, "piko_rlx_glass_sheets", GlassMenus.SHEETS);
            addMenu(category, helper, "piko_rlx_glass_comments", GlassMenus.COMMENTS);
            addMenu(category, helper, "piko_rlx_glass_context_menus", GlassMenus.CONTEXT_MENUS);
            addMenu(category, helper, "piko_rlx_glass_dialogs", GlassMenus.DIALOGS);
            addMenu(category, helper, "piko_rlx_glass_comment_box", GlassMenus.REELS_COMMENT_BOX);
            addSlider(context, category, helper, "piko_rlx_glass_blur", GlassSettings.MENU_BLUR, UNIT_DP,
                    GlassMenus::isEnabled);
            addSlider(context, category, helper, "piko_rlx_glass_tint", GlassSettings.MENU_TINT, UNIT_PERCENT,
                    GlassMenus::isEnabled);
        }
    }

    private static void addMenu(PreferenceCategory category, PreferenceHelper helper, String name,
                                BooleanSetting setting) {
        category.addPreference(helper.availableWhen(
                helper.switchPreference(str(name), str(name + "_desc"), setting), GlassMenus::isEnabled));
    }

    private static void addSlider(Context context, PreferenceCategory category, PreferenceHelper helper, String name,
                                  GlassSettings.Range setting, String unit, BooleanSupplier available) {
        Preference slider = new GlassSliderPreference(context, str(name), setting, unit);
        category.addPreference(helper.availableWhen(slider, available));
    }
}
