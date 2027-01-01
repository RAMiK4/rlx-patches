/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.feedsound;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.media.AudioManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public class FeedSoundTest {
    private AudioManager audio;

    @Before
    public void setUp() {
        Activity host = Robolectric.buildActivity(Activity.class).create().get();
        Utils.setContext(host.getApplicationContext());
        resetStore();
        audio = (AudioManager) host.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
        setRingerMode(AudioManager.RINGER_MODE_NORMAL);
    }

    @After
    public void tearDown() {
        resetStore();
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private void setRingerMode(int mode) {
        audio.setRingerMode(mode);
        ReflectionHelpers.setStaticField(FeedSound.class, "ringerCheckedAt", Long.MIN_VALUE);
    }

    @Test
    public void canBeTurnedOff() {
        assertEquals("on by default", true, FeedSound.choice(null));
        SharedPref.setBooleanPref(FeedSound.START_WITH_SOUND.key, false);
        assertNull(FeedSound.choice(null));
        assertFalse(FeedSound.hidesIcon("SOUND_ON"));
    }

    @Test
    public void hidesTheIconOnlyWithSound() {
        assertTrue(FeedSound.hidesIcon("SOUND_ON"));
        assertFalse(FeedSound.hidesIcon("SOUND_OFF"));
        assertFalse(FeedSound.hidesIcon("NO_SOUND"));
        assertFalse(FeedSound.hidesIcon(null));
    }

    @Test
    public void startsWithSoundUnlessThePhoneIsSilent() {
        SharedPref.setBooleanPref(FeedSound.START_WITH_SOUND.key, true);
        assertEquals(true, FeedSound.choice(null));
        setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
        assertNull(FeedSound.choice(null));
        setRingerMode(AudioManager.RINGER_MODE_SILENT);
        assertNull(FeedSound.choice(null));
    }

    @Test
    public void keepsTheChoiceOfTheUser() {
        SharedPref.setBooleanPref(FeedSound.START_WITH_SOUND.key, true);
        assertEquals(false, FeedSound.choice(false));
        setRingerMode(AudioManager.RINGER_MODE_SILENT);
        assertEquals(true, FeedSound.choice(true));
    }
}
