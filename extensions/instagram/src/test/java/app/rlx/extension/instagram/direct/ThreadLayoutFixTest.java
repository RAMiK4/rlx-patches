/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.direct;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Insets;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import app.morphe.extension.shared.Utils;

/**
 * The views of a chat as Instagram nests them: a container with space for the status bar, the screen of the chat and
 * the message box at its bottom.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public class ThreadLayoutFixTest {
    private static final int WIDTH = 400;
    private static final int HEIGHT = 800;
    private static final int STATUS_BAR = 48;
    private static final int NAVIGATION_BAR = 20;

    private static final int HOST = 101;
    private static final int THREAD = 102;
    private static final int MESSAGE_BOX = 103;
    private static final int BAR = 104;

    /** The decor view of the window: it gives the insets. */
    private static final class Decor extends FrameLayout {
        boolean keyboard;

        Decor(Activity activity) {
            super(activity);
        }

        @Override
        public WindowInsets getRootWindowInsets() {
            return new WindowInsets.Builder()
                    .setInsetsIgnoringVisibility(WindowInsets.Type.statusBars(), Insets.of(0, STATUS_BAR, 0, 0))
                    .setInsetsIgnoringVisibility(
                            WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, NAVIGATION_BAR))
                    .setVisible(WindowInsets.Type.ime(), keyboard)
                    .build();
        }
    }

    private Activity activity;
    private Decor decor;
    private FrameLayout container;
    private FrameLayout screen;
    private View bar;
    private ThreadLayoutFix fix;

    @Before
    public void setUp() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        activity = controller.get();
        activity.setTheme(android.R.style.Theme_Material_NoActionBar);
        controller.setup();
        Utils.setContext(activity.getApplicationContext());
        decor = new Decor(activity);
        container = new FrameLayout(activity);
        container.setId(HOST);
        screen = new FrameLayout(activity);
        FrameLayout thread = new FrameLayout(activity);
        thread.setId(THREAD);
        View box = new View(activity);
        box.setId(MESSAGE_BOX);
        bar = new View(activity);
        bar.setId(BAR);

        FrameLayout.LayoutParams boxParams = new FrameLayout.LayoutParams(300, 40, android.view.Gravity.BOTTOM);
        boxParams.bottomMargin = 8;
        thread.addView(box, boxParams);
        screen.addView(thread);
        container.addView(screen);
        decor.addView(container);
        decor.addView(bar, new FrameLayout.LayoutParams(WIDTH, 60, android.view.Gravity.BOTTOM));
        activity.setContentView(decor, new FrameLayout.LayoutParams(WIDTH, HEIGHT));

        fix = ReflectionHelpers.callConstructor(ThreadLayoutFix.class, ClassParameter.from(View.class, decor));
        // The names of Instagram's views are not in the resources of the test.
        ReflectionHelpers.setField(fix, "threadId", THREAD);
        ReflectionHelpers.setField(fix, "messageBoxId", MESSAGE_BOX);
        ReflectionHelpers.setField(fix, "navigationBarId", BAR);
        ((int[]) ReflectionHelpers.getField(fix, "hostIds"))[0] = HOST;
    }

    /** Lays out the views as before a frame, in the place of a full screen window. */
    private boolean frame() {
        decor.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, WIDTH, HEIGHT);
        int[] place = new int[2];
        decor.getLocationInWindow(place);
        assertEquals("The views fill the window", 0, place[1]);
        ReflectionHelpers.setField(fix, "laidOut", true);
        return fix.onPreDraw();
    }

    @Test
    public void chatInTheRightPlaceIsNotChanged() {
        container.setPadding(0, STATUS_BAR, 0, 0);
        screen.setPadding(0, 0, 0, NAVIGATION_BAR);
        bar.setVisibility(View.GONE);

        assertTrue(frame());
        assertEquals(STATUS_BAR, container.getPaddingTop());
        assertEquals(0, screen.getPaddingTop());
        assertEquals(NAVIGATION_BAR, screen.getPaddingBottom());
        assertEquals(0f, bar.getTranslationX(), 0f);
    }

    @Test
    public void secondStatusBarSpaceIsRemovedFromTheScreen() {
        container.setPadding(0, STATUS_BAR, 0, 0);
        screen.setPadding(0, STATUS_BAR, 0, NAVIGATION_BAR);

        assertFalse(frame());
        assertEquals(STATUS_BAR, container.getPaddingTop());
        assertEquals(0, screen.getPaddingTop());
        assertTrue(frame());
    }

    @Test
    public void messageBoxOverTheSystemNavigationBarGetsItsSpaceOnce() {
        container.setPadding(0, STATUS_BAR, 0, 0);

        assertFalse(frame());
        assertEquals(NAVIGATION_BAR, screen.getPaddingBottom());
        assertTrue(frame());
        assertEquals(NAVIGATION_BAR, screen.getPaddingBottom());
    }

    @Test
    public void messageBoxIsNotCheckedWhileTheKeyboardIsOpen() {
        container.setPadding(0, STATUS_BAR, 0, 0);
        decor.keyboard = true;

        assertTrue(frame());
        assertEquals(0, screen.getPaddingBottom());
    }

    @Test
    public void navigationBarIsAwayOnlyWhileTheChatIsShown() {
        container.setPadding(0, STATUS_BAR, 0, 0);
        screen.setPadding(0, 0, 0, NAVIGATION_BAR);

        frame();
        assertEquals(2f * WIDTH, bar.getTranslationX(), 0f);

        container.removeView(screen);
        frame();
        assertEquals(0f, bar.getTranslationX(), 0f);
    }

    @Test
    public void navigationBarStaysWhenAnotherScreenCoversTheChat() {
        screen.setPadding(0, 0, 0, NAVIGATION_BAR);
        View feed = new View(activity);
        feed.setBackgroundColor(Color.WHITE);
        container.addView(feed);

        frame();
        assertEquals(0f, bar.getTranslationX(), 0f);
    }

    @Test
    public void chatIsLeftAloneWhenInstagramUndoesEveryCorrection() {
        container.setPadding(0, STATUS_BAR, 0, 0);
        int corrected = 0;
        for (int i = 0; i < 50; i++) {
            screen.setPadding(0, STATUS_BAR, 0, NAVIGATION_BAR);
            if (!frame()) corrected++;
        }
        assertEquals(20, corrected);
    }
}
