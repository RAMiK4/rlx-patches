/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.instagram.ui.InstagramUi;
import app.morphe.extension.instagram.settings.preference.fragments.FragmentHook;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceUtils;

/**
 * A Piko settings row at the top of Instagram's own settings (the main screen of its settings,
 * {@code SettingsScreenFragment} with {@code MAIN_SETTINGS_SCREEN}). Instagram draws the list with
 * Compose, so the row is placed above the list.
 */
@SuppressWarnings("unused")
public final class RlxSettingsEntry {
    private static final String MAIN_SCREEN = "MAIN_SETTINGS_SCREEN";

    private RlxSettingsEntry() {
    }

    /** Injection point: the view {@code SettingsScreenFragment.onCreateView} returns. */
    public static View wrap(Object fragment, View view) {
        try {
            if (view == null || !isMainScreen(fragment)) return view;
            Context context = view.getContext();
            LinearLayout layout = new LinearLayout(context);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.addView(row(context), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            layout.addView(view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            return layout;
        } catch (Throwable ex) {
            Logger.printException(() -> "Could not add the Piko settings row", ex);
            return view;
        }
    }

    private static boolean isMainScreen(Object fragment) {
        try {
            Object arguments = fragment.getClass().getMethod("getArguments").invoke(fragment);
            if (arguments instanceof Bundle) {
                Object screen = ((Bundle) arguments).getSerializable("screen_id");
                if (screen instanceof Enum) return MAIN_SCREEN.equals(((Enum<?>) screen).name());
            }
        } catch (Throwable ex) {
            Logger.printDebug(() -> "No screen id: " + ex);
        }
        try {
            Object module = fragment.getClass().getMethod("getModuleName").invoke(fragment);
            return module != null && MAIN_SCREEN.equalsIgnoreCase(module.toString());
        } catch (Throwable ex) {
            return false;
        }
    }

    private static View row(Context context) {
        int height = dp(context, 56);
        int padding = dp(context, 16);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(height);
        row.setPadding(padding, 0, padding, 0);
        row.setClickable(true);
        row.setFocusable(true);
        int text = colour(context, "igds_color_primary_text", InstagramUi.getThemedColor("igds_color_primary_text"));
        int secondary = colour(context, "igds_color_secondary_icon", InstagramUi.getThemedColor("igds_color_secondary_icon"));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf((text & 0x00FFFFFF) | 0x26000000),
                null, new ColorDrawable(Color.WHITE)));
        row.setOnClickListener(ignored -> {
            try {
                FragmentHook.startSettings();
            } catch (Exception ex) {
                Logger.printException(() -> "Could not open the Piko settings", ex);
            }
        });

        ImageView icon = new ImageView(context);
        icon.setImageDrawable(ResourceUtils.getDrawable(InstagramUi.DRAWABLE_GEAR_ICON));
        icon.setColorFilter(text);
        int iconSize = dp(context, 24);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(iconSize, iconSize);
        iconParams.setMarginEnd(padding);
        row.addView(icon, iconParams);

        TextView title = new TextView(context);
        title.setText(str("piko_title_settings"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTextColor(text);
        title.setSingleLine(true);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView chevron = new ImageView(context);
        chevron.setImageDrawable(ResourceUtils.getDrawable(context.getResources().getConfiguration()
                .getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                ? InstagramUi.DRAWABLE_CHEVRON_RIGHT_RTL : InstagramUi.DRAWABLE_CHEVRON_RIGHT));
        chevron.setColorFilter(secondary);
        int chevronSize = dp(context, 16);
        row.addView(chevron, new LinearLayout.LayoutParams(chevronSize, chevronSize));
        return row;
    }

    /** A colour of Instagram's theme, resolved with the theme of the screen. */
    private static int colour(Context context, String attrName, int fallback) {
        try {
            int attr = ResourceUtils.getAttrIdentifier(attrName);
            TypedValue value = new TypedValue();
            if (attr == 0 || !context.getTheme().resolveAttribute(attr, value, true)) return fallback;
            if (value.resourceId != 0) return context.getColor(value.resourceId);
            if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                return value.data;
            }
        } catch (RuntimeException ignored) {
        }
        return fallback;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
