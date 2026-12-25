/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import static java.lang.Boolean.FALSE;
import static java.lang.Boolean.TRUE;
import static app.morphe.extension.shared.settings.Setting.ImportExport;
import static app.morphe.extension.shared.settings.Setting.parent;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.EnumSetting;
import app.morphe.extension.shared.settings.IntegerSetting;
import app.morphe.extension.shared.settings.preference.SeekBarPreference;
import app.morphe.extension.shared.settings.preference.SeekBarPreference.SeekBarConfig;

/**
 * Settings of the Dynamic Island. Sizes and offsets are in dp. All of them apply without a restart.
 */
public final class IslandSettings {

    /** What the island shows on its right side while it is collapsed. */
    public enum Indicator {
        EQUALIZER,
        TIME_LEFT,
        PROGRESS
    }

    public static final BooleanSetting ENABLED =
            new BooleanSetting("morphe_dynamic_island", FALSE);

    public static final EnumSetting<Indicator> INDICATOR =
            new EnumSetting<>("morphe_dynamic_island_indicator", Indicator.EQUALIZER, parent(ENABLED));

    public static final IntegerSetting WIDTH =
            new IntegerSetting("morphe_dynamic_island_width", 128, parent(ENABLED));

    public static final IntegerSetting HEIGHT =
            new IntegerSetting("morphe_dynamic_island_height", 32, parent(ENABLED));

    /** From the camera, or from the middle of the screen without a camera there. */
    public static final IntegerSetting OFFSET_X =
            new IntegerSetting("morphe_dynamic_island_offset_x", 0, parent(ENABLED));

    /** From the camera, or from the middle of the status bar without a camera there. */
    public static final IntegerSetting OFFSET_Y =
            new IntegerSetting("morphe_dynamic_island_offset_y", 0, parent(ENABLED));

    /**
     * Android gives touches on the status bar to the system, so the island also reacts right below it. Not used while
     * the island is above the status bar.
     */
    public static final IntegerSetting TAP_AREA =
            new IntegerSetting("morphe_dynamic_island_tap_area", 12, parent(ENABLED));

    /** Only above the status bar, as Android has no other window above the lock screen for an app. */
    public static final BooleanSetting ON_LOCK_SCREEN =
            new BooleanSetting("morphe_dynamic_island_lock_screen", TRUE, parent(ENABLED));

    public static final BooleanSetting HIDE_IN_LANDSCAPE =
            new BooleanSetting("morphe_dynamic_island_hide_landscape", TRUE, parent(ENABLED));

    /** Seconds the island stays after playback is paused. */
    public static final IntegerSetting PAUSED_SECONDS =
            new IntegerSetting("morphe_dynamic_island_paused_seconds", 30, parent(ENABLED));

    /** If the user was asked for the accessibility service since it was last turned on. */
    static final BooleanSetting SERVICE_ASKED =
            new BooleanSetting("morphe_dynamic_island_service_asked", FALSE, false, ImportExport.EXCLUDE);

    static {
        SeekBarPreference.register(new SeekBarConfig(WIDTH, 100, 340, 2, " dp"));
        SeekBarPreference.register(new SeekBarConfig(HEIGHT, 22, 56, 1, " dp"));
        SeekBarPreference.register(new SeekBarConfig(OFFSET_X, -160, 160, 2, " dp"));
        SeekBarPreference.register(new SeekBarConfig(OFFSET_Y, -30, 90, 1, " dp"));
        SeekBarPreference.register(new SeekBarConfig(TAP_AREA, 0, 32, 2, " dp"));
        SeekBarPreference.register(new SeekBarConfig(PAUSED_SECONDS, 0, 120, 5, " s"));
    }

    private IslandSettings() {
    }

    /** Registers the settings, so they are known to the settings screen and the settings import and export. */
    static void load() {
    }
}
