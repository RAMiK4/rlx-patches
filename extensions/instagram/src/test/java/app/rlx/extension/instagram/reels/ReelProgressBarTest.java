/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.reels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Insets;
import android.os.Looper;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w400dp-h800dp-xhdpi",
        shadows = ReelProgressBarTest.Ids.class, instrumentedPackages = "app.morphe.extension.shared")
public class ReelProgressBarTest {
    private static final int BARS = 71;
    private static final int NAVIGATION_BAR = 72;
    private static final int DP = 2;

    @Implements(ResourceUtils.class)
    public static class Ids {
        @Implementation
        protected static int getIdentifier(ResourceType type, String name) {
            return name.equals("clips_footer_mask_container") ? BARS : name.equals("tab_bar") ? NAVIGATION_BAR : 0;
        }
    }

    private Activity host;
    /** The area Instagram can use in the window, with its navigation bar. */
    private FrameLayout window;
    private LinearLayout reels;
    private View pages;
    private LinearLayout bars;
    private View commentBox;

    @Before
    public void setUp() {
        host = Robolectric.buildActivity(Activity.class).setup().get();
        host.getWindow().setDecorFitsSystemWindows(false);
        Utils.setContext(host.getApplicationContext());
        resetStore();

        window = new FrameLayout(host);
        reels = new LinearLayout(host);
        reels.setOrientation(LinearLayout.VERTICAL);
        pages = new View(host);
        reels.addView(pages, new LinearLayout.LayoutParams(-1, -1, 1));
        bars = new LinearLayout(host);
        bars.setOrientation(LinearLayout.VERTICAL);
        bars.setId(BARS);
        commentBox = new View(host);
        commentBox.setVisibility(View.GONE);
        bars.addView(commentBox, new LinearLayout.LayoutParams(-1, 60 * DP));
        reels.addView(bars, new LinearLayout.LayoutParams(-1, -2));
        window.addView(reels);
    }

    @After
    public void tearDown() {
        resetStore();
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private void open() {
        ReelProgressBar.onScreen(reels);
        host.setContentView(window);
        draw();
    }

    private void draw() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        window.getViewTreeObserver().dispatchOnPreDraw();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** From the bottom of the screen to the end of the pages, where the progress bar is. */
    private int space() {
        View root = window.getRootView();
        return root.getHeight() - ReelProgressBar.top(pages, root) - pages.getHeight();
    }

    private static WindowInsets gestures(int dp) {
        return new WindowInsets.Builder()
                .setInsets(WindowInsets.Type.mandatorySystemGestures(), Insets.of(0, 0, 0, dp * DP)).build();
    }

    @Test
    public void isAboveTheGesturesWithoutACommentBox() {
        open();
        assertEquals(32 * DP, space());
    }

    @Test
    public void keepsTheSpaceThatIsThereAlready() {
        // Such as the bar of the system.
        window.setPadding(0, 0, 0, 14 * DP);
        open();
        assertEquals(32 * DP, space());
        assertEquals(18 * DP, bars.getHeight());
    }

    @Test
    public void commentBoxStaysInItsPlace() {
        commentBox.setVisibility(View.VISIBLE);
        open();
        assertEquals(60 * DP, space());
        assertEquals(60 * DP, bars.getHeight());

        // The comment box comes and goes.
        commentBox.setVisibility(View.GONE);
        draw();
        assertEquals(32 * DP, space());
        commentBox.setVisibility(View.VISIBLE);
        draw();
        assertEquals(60 * DP, space());
    }

    @Test
    public void firstFrameHasTheRightHeight() {
        ReelProgressBar.onScreen(reels);
        host.setContentView(window);
        int[] seen = {0};
        window.getViewTreeObserver().addOnDrawListener(() -> {
            if (window.isLaidOut() && seen[0] == 0) seen[0] = space();
        });
        draw();
        assertTrue("" + seen[0], seen[0] == 0 || seen[0] == 32 * DP);
        assertEquals(32 * DP, space());
    }

    @Test
    public void minimumHeightOfInstagramIsKept() {
        open();
        bars.setMinimumHeight(48 * DP);
        draw();
        assertEquals(48 * DP, space());
        bars.setMinimumHeight(0);
        draw();
        assertEquals(32 * DP, space());
    }

    @Test
    public void navigationBarOfInstagramIsSpaceEnough() {
        View navigationBar = new View(host);
        navigationBar.setId(NAVIGATION_BAR);
        window.addView(navigationBar, new FrameLayout.LayoutParams(-1, 50 * DP, android.view.Gravity.BOTTOM));
        ((FrameLayout.LayoutParams) reels.getLayoutParams()).bottomMargin = 50 * DP;
        open();
        assertEquals(50 * DP, space());
        assertEquals(0, bars.getHeight());

        // A floating one: the pages go on behind it.
        ((FrameLayout.LayoutParams) reels.getLayoutParams()).bottomMargin = 0;
        reels.requestLayout();
        draw();
        assertEquals(0, space());

        // Hidden, as on a reel that was opened from a chat.
        navigationBar.setVisibility(View.GONE);
        draw();
        assertEquals(32 * DP, space());
    }

    @Test
    public void nothingChangesWithoutTheSetting() {
        SharedPref.setBooleanPref(ReelProgressBar.RAISE.key, false);
        open();
        assertEquals(0, space());
    }

    @Test
    public void followsTheHeightOfTheGestures() {
        open();
        ReelProgressBar progressBar = ReflectionHelpers.callConstructor(ReelProgressBar.class,
                ReflectionHelpers.ClassParameter.from(View.class, bars));
        assertEquals(32 * DP, progressBar.space(null));
        assertEquals(32 * DP, progressBar.space(gestures(16)));
        assertEquals(36 * DP, progressBar.space(gestures(32)));
        assertEquals(48 * DP, progressBar.space(gestures(60)));
    }
}
