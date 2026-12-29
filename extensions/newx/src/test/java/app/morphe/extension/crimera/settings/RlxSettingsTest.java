/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.morphe.extension.crimera.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;
import android.preference.SwitchPreference;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.SeekBar;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.Arrays;
import java.util.List;

import app.morphe.extension.newx.settings.NewXSettingsHost;
import app.morphe.extension.shared.StringRef;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.StringSetting;
import app.rlx.extension.newx.glass.GlassSettings;

/** RLX: the sections and the sliders in the settings of X. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@SuppressWarnings("deprecation")
public class RlxSettingsTest {
    public static class Host extends PreferenceActivity {}

    private static int run;

    private Host host;
    private String prefix;
    private StringSetting blur;

    @Before
    public void setUp() {
        host = Robolectric.buildActivity(Host.class).create().get();
        Utils.setContext(host.getApplicationContext());
        NewXSettingsHost.install();
        // Settings cannot be made twice with one key.
        prefix = "test." + run++ + ".";
    }

    private static StringRef text(String value) {
        return StringRef.constant(value);
    }

    private SettingsNode.Toggle toggle(String name, int order) {
        return new SettingsNode.Toggle(prefix + name, text(name), null, order,
                new BooleanSetting(prefix + name, true, false), true);
    }

    private SettingsNode.Group section(String name, int order, SettingsNode... children) {
        return new SettingsNode.Group(prefix + name + "_section", text(name), null, null, order,
                Arrays.asList(children));
    }

    private PreferenceScreen render() {
        blur = new StringSetting(prefix + "blur", "30", false);
        SettingsNode.TextInput slider = new SettingsNode.TextInput(prefix + "blur", text("Blur"), null, 130, blur,
                SettingsNode.InputKind.TEXT, "L" + GlassSettings.MenuBlur.class.getName().replace('.', '/') + ";",
                true);
        SettingsNode.Group page = new SettingsNode.Group(prefix + "glass", text("Glass"), null, null, 0, List.of(
                section("menus", 200, toggle("menus", 110), toggle("sheets", 120), slider),
                section("bar", 100, toggle("bar", 120), toggle("expanded", 130))));

        PreferenceScreen screen = host.getPreferenceManager().createPreferenceScreen(host);
        host.setPreferenceScreen(screen);
        SettingsRenderer.renderGroup(host, screen, page, group -> { }, custom -> { });
        return screen;
    }

    @Test
    public void sectionsKeepTheirOrder() {
        PreferenceScreen screen = render();
        StringBuilder titles = new StringBuilder();
        for (int i = 0; i < screen.getPreferenceCount(); i++) {
            titles.append(screen.getPreference(i).getTitle()).append(' ');
        }
        assertEquals("bar bar expanded menus menus sheets Blur ", titles.toString());
        assertNull(screen.getPreference(0).getKey());
    }

    @Test
    public void settingsFollowTheSwitchOfTheirSection() {
        PreferenceScreen screen = render();
        SwitchPreference menus = (SwitchPreference) screen.findPreference(prefix + "menus");
        assertTrue(screen.findPreference(prefix + "blur").isEnabled());

        menus.setChecked(false);
        assertFalse(screen.findPreference(prefix + "blur").isEnabled());
        assertFalse(screen.findPreference(prefix + "sheets").isEnabled());
        assertTrue(screen.findPreference(prefix + "expanded").isEnabled());
        menus.setChecked(true);
        assertTrue(screen.findPreference(prefix + "blur").isEnabled());
    }

    @Test
    public void everyRowIsDrawn() {
        PreferenceScreen screen = render();
        for (int i = 0; i < screen.getPreferenceCount(); i++) {
            Preference preference = screen.getPreference(i);
            View row = preference.getView(null, new FrameLayout(host));
            // The list uses a row again.
            preference.getView(row, new FrameLayout(host));
        }
    }

    @Test
    public void sliderSavesItsValueWhenItIsReleased() {
        Preference preference = render().findPreference(prefix + "blur");
        SeekBar slider = preference.getView(null, new FrameLayout(host)).findViewWithTag("rlx_slider");
        assertEquals(30, slider.getProgress());
        assertEquals(40, slider.getMax());

        SeekBar.OnSeekBarChangeListener listener = ReflectionHelpers.getField(slider, "mOnSeekBarChangeListener");
        listener.onStartTrackingTouch(slider);
        listener.onProgressChanged(slider, 10, true);
        assertEquals("30", blur.get());
        listener.onStopTrackingTouch(slider);
        assertEquals("10", blur.get());
    }
}
