/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.direct;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.PopupWindow;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;

/**
 * Keeps the reactions above the menu of a message in a chat.
 * <p>
 * Instagram places the row with the reactions as if its container started at the top of the screen. With space for
 * the status bar in the container ({@link ThreadLayoutFix}), the row is lower by that space, and the menu, a popup
 * window, covers it. The row is moved up again while the menu covers it.
 */
public final class MessageMenuFix {
    private static final String REACTIONS_ID = "reactions_container";
    /** Space between the reactions and the menu. */
    private static final int GAP_DP = 8;

    private MessageMenuFix() {
    }

    /**
     * Called for every context menu of Instagram, when it is created.
     */
    public static void onContextMenu(@Nullable PopupWindow popup) {
        View menu = popup == null ? null : popup.getContentView();
        if (menu == null) return;
        try {
            menu.addOnAttachStateChangeListener(new Corrector(menu));
        } catch (Throwable ex) {
            Logger.printException(() -> "Message menu: attach failure", ex);
        }
    }

    /**
     * Checks the place of the reactions before every frame of the activity, while the menu is shown.
     */
    private static final class Corrector implements View.OnAttachStateChangeListener,
            ViewTreeObserver.OnPreDrawListener, View.OnLayoutChangeListener {
        private final View menu;
        @Nullable
        private View decor;
        @Nullable
        private View reactions;

        Corrector(View menu) {
            this.menu = menu;
        }

        @Override
        public void onViewAttachedToWindow(View view) {
            try {
                Activity activity = activityOf(menu.getContext());
                if (activity == null) return;
                View window = activity.getWindow().getDecorView();
                final int id = ResourceUtils.getIdentifier(ResourceType.ID, REACTIONS_ID);
                View row = id == 0 ? null : window.findViewById(id);
                if (row == null) return;
                decor = window;
                reactions = row;
                window.getViewTreeObserver().addOnPreDrawListener(this);
                menu.addOnLayoutChangeListener(this);
            } catch (Throwable ex) {
                Logger.printException(() -> "Message menu: start failure", ex);
            }
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            if (decor == null) return;
            decor.getViewTreeObserver().removeOnPreDrawListener(this);
            menu.removeOnLayoutChangeListener(this);
            decor = null;
            reactions = null;
        }

        @Override
        public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                   int oldLeft, int oldTop, int oldRight, int oldBottom) {
            // The menu has a place now: the reactions are checked again, also if nothing else changes.
            if (decor != null) decor.postInvalidateOnAnimation();
        }

        @Override
        public boolean onPreDraw() {
            View row = reactions;
            if (row == null || !row.isShown() || row.getHeight() <= 0 || !(row.getParent() instanceof View parent)
                    || menu.getHeight() <= 0) {
                return true;
            }
            int[] location = new int[2];
            menu.getLocationOnScreen(location);
            final int menuTop = location[1];
            // Not the location of the row itself, which moves while Instagram makes it grow.
            parent.getLocationOnScreen(location);
            final float top = location[1] + row.getTop() + row.getTranslationY();
            final float overlap = top + row.getHeight() - menuTop;
            // A menu above the reactions, or beside them, is where Instagram wants it.
            if (overlap <= 0 || top >= menuTop) return true;
            final int gap = Math.round(GAP_DP * row.getResources().getDisplayMetrics().density);
            row.setTranslationY(row.getTranslationY() - Math.min(overlap + gap, Math.max(0, top)));
            return true;
        }
    }

    @Nullable
    private static Activity activityOf(Context context) {
        while (context instanceof ContextWrapper wrapper) {
            if (context instanceof Activity activity) return activity;
            context = wrapper.getBaseContext();
        }
        return null;
    }
}
