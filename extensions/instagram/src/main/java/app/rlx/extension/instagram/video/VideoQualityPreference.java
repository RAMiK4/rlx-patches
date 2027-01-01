/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.annotation.SuppressLint;
import android.content.Context;

import app.morphe.extension.instagram.settings.preference.widgets.ListPref;

/**
 * The list of the qualities, with the chosen one in the summary.
 */
@SuppressWarnings("deprecation")
@SuppressLint("ViewConstructor")
final class VideoQualityPreference extends ListPref {

    VideoQualityPreference(Context context) {
        super(context);
        String title = str("piko_rlx_video_quality");
        setTitle(title);
        setDialogTitle(title);
        setKey(VideoQuality.QUALITY.key);
        setDefaultValue(VideoQuality.QUALITY.defaultValue);
    }

    @Override
    protected void onSetInitialValue(boolean restoreValue, Object defaultValue) {
        super.onSetInitialValue(restoreValue, defaultValue);
        // The list of Piko only knows its own settings.
        setEntries(VideoQuality.names());
        setEntryValues(VideoQuality.VALUES);
    }

    @Override
    public CharSequence getSummary() {
        CharSequence chosen = getEntry();
        String description = str("piko_rlx_video_quality_desc");
        if (chosen != null) description = chosen + "\n" + description;
        String last = VideoQuality.lastVideo();
        return last == null ? description : description + "\n" + last;
    }

    @Override
    public void setValue(String value) {
        super.setValue(value);
        notifyChanged();
    }
}
