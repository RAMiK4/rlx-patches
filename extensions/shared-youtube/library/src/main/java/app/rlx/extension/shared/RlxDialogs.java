/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared;

import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.ui.CustomDialog;

/**
 * RLX: helpers for Morphe's {@link CustomDialog}, whose layout is not public.
 */
public final class RlxDialogs {
    private RlxDialogs() {
    }

    /**
     * @return The rounded layout of the dialog (title, content and buttons), or null if it
     * cannot be found.
     */
    @Nullable
    public static LinearLayout layout(CustomDialog dialog) {
        Window window = dialog.getDialog().getWindow();
        if (window == null) return null;
        View content = window.getDecorView().findViewById(android.R.id.content);
        if (content instanceof ViewGroup group && group.getChildCount() > 0
                && group.getChildAt(0) instanceof LinearLayout layout) {
            return layout;
        }
        return null;
    }
}
