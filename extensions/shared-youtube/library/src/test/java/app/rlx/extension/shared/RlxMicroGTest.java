/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import app.morphe.extension.shared.TestEnvironment;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.SharedYouTubeSettings;
import app.morphe.extension.shared.spoof.MicroGStreamSpoofingPatch.MicroGStreamSpoofing;

/**
 * Without a patched app MicroG stream spoofing is not available, as in YouTube Music and in clones
 * without a package name of Morphe.
 */
public class RlxMicroGTest {

    private static final String OLD_POTOKEN_PROVIDER_KEY = "morphe_external_potoken_provider";

    private static SharedPreferences preferences;

    @BeforeClass
    public static void bootstrapSettings() {
        TestEnvironment.bootstrap();
        preferences = Setting.preferences.preferences;
    }

    @Before
    public void noSpoofing() {
        preferences.edit().remove(OLD_POTOKEN_PROVIDER_KEY).apply();
        SharedYouTubeSettings.MICROG_STREAM_SPOOFING.save(MicroGStreamSpoofing.DISABLED);
        SharedYouTubeSettings.SPOOF_VIDEO_STREAMS.save(false);
    }

    @Test
    public void theMorpheApiIsNeverTheDefault() {
        assertEquals(MicroGStreamSpoofing.DISABLED, MicroGStreamSpoofing.getDefault());
    }

    @Test
    public void importedMorpheApiIsReplaced() {
        SharedYouTubeSettings.MICROG_STREAM_SPOOFING.save(MicroGStreamSpoofing.API);

        RlxMicroG.migrateStreamSpoofing();

        assertEquals(MicroGStreamSpoofing.DISABLED, SharedYouTubeSettings.MICROG_STREAM_SPOOFING.get());
        assertTrue(SharedYouTubeSettings.SPOOF_VIDEO_STREAMS.get());
    }

    @Test
    public void usersOfTheExternalProviderSpoofVideoStreamsOnce() {
        preferences.edit().putBoolean(OLD_POTOKEN_PROVIDER_KEY, true).apply();

        RlxMicroG.migrateStreamSpoofing();
        assertTrue(SharedYouTubeSettings.SPOOF_VIDEO_STREAMS.get());
        assertFalse(preferences.contains(OLD_POTOKEN_PROVIDER_KEY));

        // The user can turn it off again.
        SharedYouTubeSettings.SPOOF_VIDEO_STREAMS.save(false);
        RlxMicroG.migrateStreamSpoofing();
        assertFalse(SharedYouTubeSettings.SPOOF_VIDEO_STREAMS.get());
    }

    @Test
    public void spoofVideoStreamsStaysOffWithoutTheExternalProvider() {
        preferences.edit().putBoolean(OLD_POTOKEN_PROVIDER_KEY, false).apply();

        RlxMicroG.migrateStreamSpoofing();

        assertFalse(SharedYouTubeSettings.SPOOF_VIDEO_STREAMS.get());
    }
}
