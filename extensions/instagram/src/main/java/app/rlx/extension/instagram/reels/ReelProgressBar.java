/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.reels;

import static app.morphe.extension.instagram.settings.RestartPolicy.NOT_REQUIRED;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.os.Build;
import android.preference.PreferenceScreen;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;

/**
 * Keeps the progress bar of Reels out of the area at the bottom of the screen where a swipe to the side switches to
 * another app. The bar is the lower end of a page, and without the comment box below them the pages end there.
 * <p>
 * The box is in a layout below the pages, which gets a minimum height here: higher than the area of the gestures, and
 * lower than the comment box, so nothing changes while that one is shown.
 */
@SuppressWarnings("unused")
public final class ReelProgressBar implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {

    public static final BooleanSetting RAISE =
            new BooleanSetting("rlx_reel_progress_bar_raise", true, NOT_REQUIRED);

    /** From the bottom of the screen to the progress bar. The area of the gestures is 32 dp high on most phones. */
    private static final float MIN_SPACE_DP = 32;
    private static final float MAX_SPACE_DP = 48;
    /** Above the area of the gestures, as a finger is not that precise. */
    private static final float MARGIN_DP = 4;

    private static final String BARS_ID = "clips_footer_mask_container";
    private static final String NAVIGATION_BAR_ID = "tab_bar";

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

    /** Below the pages: the comment box and other bars. */
    private final View bars;
    /** The navigation bar of Instagram, in the same window. */
    @Nullable
    private View navigationBar;
    /** The minimum height set here, and the one of Instagram. */
    private int height = -1;
    private int originalHeight;

    private ReelProgressBar(View bars) {
        this.bars = bars;
    }

    /**
     * Injection point.
     */
    public static void enable() {
        included = true;
    }

    public static boolean isIncluded() {
        return included;
    }

    /**
     * Injection point.
     *
     * @param screen The new screen of Reels.
     */
    public static void onScreen(View screen) {
        try {
            if (screen == null || !SharedPref.getBooleanPref(RAISE)) return;
            View bars = screen.findViewById(ResourceUtils.getIdentifier(ResourceType.ID, BARS_ID));
            if (bars == null) return;

            ReelProgressBar progressBar = new ReelProgressBar(bars);
            bars.addOnAttachStateChangeListener(progressBar);
            if (bars.isAttachedToWindow()) progressBar.onViewAttachedToWindow(bars);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not raise the progress bar of Reels", ex);
        }
    }

    @Override
    public void onViewAttachedToWindow(@NonNull View view) {
        navigationBar = bars.getRootView().findViewById(
                ResourceUtils.getIdentifier(ResourceType.ID, NAVIGATION_BAR_ID));
        bars.getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull View view) {
        bars.getViewTreeObserver().removeOnPreDrawListener(this);
        navigationBar = null;
    }

    /**
     * Before the first frame, so the pages are never seen at their old height, and later for the bars that come and go.
     */
    @Override
    public boolean onPreDraw() {
        try {
            int current = bars.getMinimumHeight();
            if (current != height) originalHeight = current;
            int wanted = Math.max(originalHeight, minimumHeight());
            height = wanted;
            if (wanted != current) {
                bars.setMinimumHeight(wanted);
                // Without a comment box the pages have to be laid out again first.
                return bars.getHeight() >= wanted;
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Could not raise the progress bar of Reels", ex);
        }
        return true;
    }

    private int minimumHeight() {
        if (bars.getVisibility() != View.VISIBLE || !bars.isLaidOut()) return 0;
        View root = bars.getRootView();
        int bottom = top(bars, root) + bars.getHeight();

        // A floating one is over the pages, and Instagram keeps the progress bar above it.
        View bar = navigationBar;
        if (bar != null && bar.isShown() && bar.getHeight() > 0 && bar.getRootView() == root
                && top(bar, root) < bottom) return 0;

        WindowInsets insets = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ? null : bars.getRootWindowInsets();
        return Math.max(0, space(insets) - (root.getHeight() - bottom));
    }

    /**
     * @param insets Null if unknown.
     * @return The space from the bottom of the screen to the progress bar.
     */
    int space(@Nullable WindowInsets insets) {
        float density = bars.getResources().getDisplayMetrics().density;
        float gestures = insets == null ? 0 : insets.getMandatorySystemGestureInsets().bottom / density;
        float space = Math.max(MIN_SPACE_DP, Math.min(MAX_SPACE_DP, gestures + MARGIN_DP));
        return Math.round(space * density);
    }

    /** Where the view is laid out in the window, without animations. */
    static int top(View view, View root) {
        int top = 0;
        for (View current = view; current != root; current = (View) current.getParent()) {
            top += current.getTop() - ((View) current.getParent()).getScrollY();
        }
        return top;
    }

    /** The setting, in Piko's page of Reels. */
    public static void addSettings(PreferenceScreen screen, PreferenceHelper helper) {
        if (!included) return;
        screen.addPreference(helper.switchPreference(
                str("piko_rlx_reel_progress_bar"), str("piko_rlx_reel_progress_bar_desc"), RAISE));
    }
}
