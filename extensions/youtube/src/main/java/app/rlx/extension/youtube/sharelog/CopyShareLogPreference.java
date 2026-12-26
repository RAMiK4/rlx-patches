/*
 * Copyright 2026 RLX Patches (https://github.com/RAMiK4/rlx-patches).
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.rlx.extension.youtube.sharelog;

import static app.morphe.extension.shared.StringRef.str;

import android.content.Context;
import android.preference.Preference;
import android.util.AttributeSet;

import app.morphe.extension.shared.Utils;

/**
 * Copies the log of {@link ShareCountLogPatch}.
 */
@SuppressWarnings({"unused", "deprecation"})
public class CopyShareLogPreference extends Preference {
    {
        setOnPreferenceClickListener(pref -> {
            final int count = ShareCountLogPatch.getEntryCount();
            if (count == 0) {
                Utils.showToastShort(str("rlx_share_log_empty"));
            } else {
                Utils.setClipboard(ShareCountLogPatch.getLog());
                Utils.showToastShort(str("rlx_share_log_copied", count));
            }
            return true;
        });
    }

    public CopyShareLogPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public CopyShareLogPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public CopyShareLogPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public CopyShareLogPreference(Context context) {
        super(context);
    }
}
