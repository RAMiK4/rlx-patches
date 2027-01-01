/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.settings.SettingsBackup;
import app.rlx.extension.piko.RlxDefaultSettings;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class RlxDefaultsTest {

    private static final String QUALITY = "23744::0,55416::7,76431::0,116170::0";
    private static final String SWIPEABLE_TABS = "79665::16";
    private static final String EDIT_STORIES = "118413";

    private final Application context = RuntimeEnvironment.getApplication();
    private final SharedPreferences settings = context.getSharedPreferences(Constants.PIKO_SETTINGS, 0);
    private final SharedPreferences flags = context.getSharedPreferences(Constants.REC_FLAGS, 0);

    private static Path file(String path) {
        for (Path root = Paths.get("").toAbsolutePath(); root != null; root = root.getParent()) {
            if (Files.isRegularFile(root.resolve(path))) return root.resolve(path);
        }
        throw new AssertionError("Not found: " + path);
    }

    @Test
    public void theFirstStartGetsTheSettingsAndTheFlags() {
        RlxDefaults.apply(context);

        assertTrue(settings.getBoolean("hide_reels_comment_bar", false));
        assertTrue("downloads with sound", settings.getBoolean("dash_audio_aac_lc", false));
        assertFalse(settings.contains("rlx_feed_start_with_sound"));
        assertFalse(settings.contains("loop_story"));
        assertFalse(settings.contains("mark_story_seen_after_interaction"));
        assertEquals(2, PreferenceManager.getDefaultSharedPreferences(context).getInt("dark_mode_toggle_setting", -1));

        assertEquals(14, flags.getAll().size());
        assertEquals("enable", flags.getString(EDIT_STORIES, null));
        assertEquals("enable", flags.getString(QUALITY, null));
        assertEquals("disable", flags.getString(SWIPEABLE_TABS, null));
    }

    @Test
    public void whatIsSavedIsKept() {
        settings.edit().putInt(RlxDefaultSettings.VERSION_KEY, 3).putBoolean("hide_reels_comment_bar", false)
                .putBoolean("loop_story", false).commit();
        flags.edit().putString(EDIT_STORIES, "disable").putString(QUALITY, "default").putString("73245", "enable")
                .commit();

        RlxDefaults.apply(context);

        assertFalse(settings.getBoolean("hide_reels_comment_bar", true));
        assertFalse(settings.getBoolean("loop_story", true));
        assertEquals("disable", flags.getString(EDIT_STORIES, null));
        assertEquals("default", flags.getString(QUALITY, null));
        assertEquals("enable", flags.getString("73245", null));
        // The other flags are new in this version.
        assertEquals("disable", flags.getString(SWIPEABLE_TABS, null));
    }

    @Test
    public void theEarlierDefaultsGoBackOnce() {
        settings.edit().putInt(RlxDefaultSettings.VERSION_KEY, 3).putBoolean("loop_story", true)
                .putBoolean("mark_story_seen_after_interaction", true).commit();
        RlxDefaults.apply(context);
        assertFalse(settings.contains("loop_story"));
        assertFalse(settings.contains("mark_story_seen_after_interaction"));

        settings.edit().putBoolean("loop_story", true).commit();
        flags.edit().remove(EDIT_STORIES).commit();
        RlxDefaults.apply(context);
        assertTrue(settings.getBoolean("loop_story", false));
        assertFalse(flags.contains(EDIT_STORIES));
    }

    @Test
    public void backupAndResetWorkWithTheFlags() throws Exception {
        RlxDefaults.apply(context);
        flags.edit().putString(EDIT_STORIES, "disable").commit();
        Map<String, ?> savedSettings = settings.getAll();
        ByteArrayOutputStream backup = new ByteArrayOutputStream();
        SettingsBackup.write(context, backup);

        // The reset clears the flags too, and the next start gives the RLX defaults again.
        SettingsBackup.reset(context);
        assertFalse(flags.contains(EDIT_STORIES));
        RlxDefaults.apply(context);
        assertEquals("enable", flags.getString(EDIT_STORIES, null));

        SettingsBackup.restore(context, new ByteArrayInputStream(backup.toByteArray()));
        RlxDefaults.apply(context);
        assertEquals(savedSettings, settings.getAll());
        assertEquals("disable", flags.getString(EDIT_STORIES, null));
        assertEquals("disable", flags.getString(SWIPEABLE_TABS, null));
    }

    @Test
    public void anInterruptedImportKeepsItsFlags() {
        settings.edit().putString("piko_backup_recommended_flags_v3", "{\"" + EDIT_STORIES + "\":\"disable\"}").commit();
        flags.edit().putString(QUALITY, "disable").commit();

        RlxDefaults.apply(context);

        assertFalse(settings.contains("piko_backup_recommended_flags_v3"));
        assertEquals("disable", flags.getString(EDIT_STORIES, null));
        assertEquals("enable", flags.getString(QUALITY, null));
    }

    /** The defaults have to be in the settings file of the repository, and Piko has to accept that file. */
    @Test
    public void theSettingsFileHasTheDefaults() throws Exception {
        RlxDefaults.apply(context);
        Map<String, Object> defaults = new HashMap<>(settings.getAll());
        Map<String, ?> defaultFlags = new HashMap<>(flags.getAll());
        defaults.remove(RlxDefaultSettings.VERSION_KEY);
        // State of the app, left out of the file.
        defaults.remove("first_time_piko");

        try (InputStream in = Files.newInputStream(file("rlx/piko-defaults/instagram.xml"))) {
            SettingsBackup.restore(context, in);
        }
        for (Map.Entry<String, Object> setting : defaults.entrySet()) {
            assertEquals(setting.getKey(), setting.getValue(), settings.getAll().get(setting.getKey()));
        }
        for (Map.Entry<String, ?> flag : defaultFlags.entrySet()) {
            assertEquals(flag.getKey(), flag.getValue(), flags.getString(flag.getKey(), null));
        }
    }

    /** Piko can rename or drop a flag with a new Instagram version: its default has to follow. */
    @Test
    public void theFlagsAreSwitchesOfPikosList() throws Exception {
        String json = new String(Files.readAllBytes(file("docs/mappings/recommended_flags.json")), StandardCharsets.UTF_8);
        Map<String, JSONObject> entries = new HashMap<>();
        JSONArray list = new JSONObject(json).getJSONArray("flags");
        for (int i = 0; i < list.length(); i++) {
            JSONObject entry = list.getJSONObject(i);
            entries.put(entry.optString("key", entry.getString("code")), entry);
        }
        RlxDefaults.apply(context);
        for (String key : flags.getAll().keySet()) {
            JSONObject entry = entries.get(key);
            assertNotNull("Not in Piko's list: " + key, entry);
            assertEquals(key, "bool", entry.optString("type", "bool"));
        }
    }
}
