/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.direct;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public class MessageMenuFixTest {
    private static final int STATUS_BAR = 48;

    /** The top of the reactions after a frame, with the menu at 300 and reactions of 60 placed at the given top. */
    private static float reactionsTop(int containerPadding, int translation) throws Exception {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.get();
        activity.setTheme(android.R.style.Theme_Material_NoActionBar);
        controller.setup();

        FrameLayout root = new FrameLayout(activity);
        FrameLayout container = new FrameLayout(activity);
        container.setPadding(0, containerPadding, 0, 0);
        FrameLayout reactions = new FrameLayout(activity);
        container.addView(reactions, new FrameLayout.LayoutParams(200, 60));
        View menu = new View(activity);
        FrameLayout.LayoutParams menuParams = new FrameLayout.LayoutParams(200, 100);
        menuParams.topMargin = 300;
        root.addView(container);
        root.addView(menu, menuParams);
        activity.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(470, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 320, 470);
        // Instagram sets the place as a translation from the top of the container.
        reactions.setTranslationY(translation);

        Object corrector = ReflectionHelpers.callConstructor(
                Class.forName(MessageMenuFix.class.getName() + "$Corrector"), ClassParameter.from(View.class, menu));
        ReflectionHelpers.setField(corrector, "reactions", reactions);
        for (int frame = 0; frame < 3; frame++) {
            assertTrue(((ViewTreeObserver.OnPreDrawListener) corrector).onPreDraw());
        }
        return reactions.getTop() + reactions.getTranslationY();
    }

    @Test
    public void reactionsAboveTheMenuStay() throws Exception {
        assertEquals(232f, reactionsTop(0, 232), 0f);
    }

    @Test
    public void reactionsUnderTheMenuMoveAboveIt() throws Exception {
        assertEquals(300f - 60 - 8, reactionsTop(STATUS_BAR, 232), 0f);
    }

    @Test
    public void reactionsBelowTheMenuStay() throws Exception {
        assertEquals(404f, reactionsTop(0, 404), 0f);
    }
}
