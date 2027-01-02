/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.reels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, shadows = {CleanScreenTest.Bridges.class, CleanScreenTest.Ids.class},
        instrumentedPackages = {"app.rlx.extension.instagram.reels", "app.morphe.extension.shared"})
public class CleanScreenTest {
    private static final int HEIGHT = 400;
    private static final int BAR_ID = 7;
    private static final int CONTAINER_ID = 8;

    enum Source { OVERFLOW_MENU, EXIT_BUTTON, REELS_VIEWER_SWIPE_OR_EXIT, TAP }

    /** The viewer of Instagram: it knows only the reel on the screen, and leaves the clean screen with it. */
    private static final class Viewer {
        final List<String> reels = new ArrayList<>(Arrays.asList("0", "1", "2", "3", "4", "5"));
        final Set<Object> clean = new HashSet<>();
        final List<View> pages = new ArrayList<>();
        int index;
        /** The window does not allow screenshots, and what is over the reels is hidden. */
        boolean hidden;

        void enter(Source source) {
            CleanScreen.onEnter(source, this);
            clean.add(reels.get(index));
            hidden = true;
        }

        void leave(Object reel, Source source) {
            if (CleanScreen.onLeave(reel, source, this)) return;
            if (!clean.remove(reel)) return;
            hidden = false;
        }
    }

    /** What the patch fills in. */
    @Implements(CleanScreen.class)
    public static class Bridges {
        @Implementation
        protected static Object pages(Object handler) { return handler; }

        @Implementation
        protected static int index(Object pages) { return ((Viewer) pages).index; }

        @Implementation
        protected static Object reel(Object pages, int index) {
            List<String> reels = ((Viewer) pages).reels;
            return index < reels.size() ? reels.get(index) : null;
        }

        @Implementation
        protected static View page(Object pages, int index) { return ((Viewer) pages).pages.get(index); }

        @Implementation
        protected static boolean isClean(Object handler, Object reel) {
            return ((Viewer) handler).clean.contains(reel);
        }

        @Implementation
        protected static void setClean(Object handler, Object reel, boolean clean) {
            if (clean) ((Viewer) handler).clean.add(reel);
            else ((Viewer) handler).clean.remove(reel);
        }

        @Implementation
        protected static void enter(Object handler) { ((Viewer) handler).enter(Source.OVERFLOW_MENU); }

        @Implementation
        protected static void leave(Object reel, Object handler) {
            ((Viewer) handler).leave(reel, Source.OVERFLOW_MENU);
        }
    }

    @Implements(ResourceUtils.class)
    public static class Ids {
        @Implementation
        protected static int getIdentifier(ResourceType type, String name) {
            return name.equals("scrubber") ? BAR_ID : CONTAINER_ID;
        }
    }

    private final Viewer viewer = new Viewer();
    private Activity host;
    private FrameLayout list;

    @Before
    public void setUp() {
        host = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setContext(host.getApplicationContext());
        reset();
        list = new FrameLayout(host);
        for (int i = 0; i < 8; i++) {
            FrameLayout page = new FrameLayout(host);
            // Every other one has the variant of the progress bar with a line and the time.
            FrameLayout around = new FrameLayout(host);
            if (i % 2 == 1) around.setId(CONTAINER_ID);
            View bar = new View(host);
            bar.setId(BAR_ID);
            around.addView(bar);
            page.addView(around);
            viewer.pages.add(page);
            list.addView(page);
        }
        host.setContentView(list, new FrameLayout.LayoutParams(300, HEIGHT));
        idle(100);
        layout();
    }

    @After
    public void tearDown() {
        reset();
    }

    private static void reset() {
        ReflectionHelpers.setStaticField(CleanScreen.class, "kept", null);
        ReflectionHelpers.setStaticField(CleanScreen.class, "on", false);
        try {
            ReflectionHelpers.setStaticField(Class.forName(CleanScreen.class.getName() + "$ProgressBars"),
                    "current", null);
        } catch (ClassNotFoundException ex) {
            throw new AssertionError(ex);
        }
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private void layout() {
        for (int i = 0; i < viewer.pages.size(); i++) {
            int top = (i - viewer.index) * HEIGHT;
            viewer.pages.get(i).layout(0, top, 300, top + HEIGHT);
        }
    }

    private static void idle(int millis) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }

    private void draw() {
        list.getViewTreeObserver().dispatchOnPreDraw();
        idle(20);
        layout();
    }

    private void swipe(int to) {
        String left = viewer.reels.get(viewer.index);
        viewer.index = to;
        layout();
        viewer.leave(left, Source.REELS_VIEWER_SWIPE_OR_EXIT);
        draw();
    }

    private void enter() {
        viewer.enter(Source.OVERFLOW_MENU);
        idle(20);
        layout();
    }

    private void assertClean(String... reels) {
        assertEquals(new HashSet<>(Arrays.asList(reels)), viewer.clean);
    }

    /** A wide video that is turned to the side has the clean screen only for itself. */
    @Test
    public void canBeForOneReelOnly() {
        CleanScreen.once();
        viewer.enter(Source.OVERFLOW_MENU);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(java.util.Collections.singleton("0"), viewer.clean);
        viewer.index = 1;
        viewer.leave("0", Source.REELS_VIEWER_SWIPE_OR_EXIT);
        assertFalse(viewer.hidden);

        viewer.enter(Source.OVERFLOW_MENU);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue("the next one is kept again", viewer.clean.contains("2"));
    }

    @Test
    public void staysUntilTheXIsTapped() {
        enter();
        // The next ones are ready before they are swiped to.
        assertClean("0", "1", "2");
        swipe(1);
        assertTrue(viewer.hidden);
        assertTrue(CleanScreen.isOn());
        assertClean("0", "1", "2", "3");
        swipe(2);
        swipe(3);
        assertClean("2", "3", "4", "5");
        swipe(2);
        assertTrue(viewer.hidden);

        viewer.leave("2", Source.EXIT_BUTTON);
        assertFalse(viewer.hidden);
        assertFalse(CleanScreen.isOn());
        assertClean();
        swipe(3);
        assertClean();
        assertFalse(viewer.hidden);
    }

    private void assertBars(boolean shown) {
        for (int i = 0; i < viewer.pages.size(); i++) {
            View bar = viewer.pages.get(i).findViewById(BAR_ID);
            float alpha = bar.getAlpha() * ((View) bar.getParent()).getAlpha();
            assertEquals("bar " + i, shown ? 1 : 0, alpha, 0);
        }
    }

    @Test
    public void progressBarsStayHiddenUntilTheEnd() {
        assertBars(true);
        enter();
        draw();
        assertBars(false);
        // Instagram takes a bar off a page and uses it again somewhere else.
        ViewGroup page = (ViewGroup) viewer.pages.get(5);
        View around = page.getChildAt(0);
        page.removeView(around);
        draw();
        assertEquals(1, around.getAlpha() * around.findViewById(BAR_ID).getAlpha(), 0);
        page.addView(around);
        swipe(1);
        assertBars(false);

        viewer.leave("1", Source.EXIT_BUTTON);
        draw();
        assertBars(true);
        // Again, and without the viewer.
        enter();
        draw();
        assertBars(false);
        ((ViewGroup) list.getParent()).removeView(list);
        assertBars(true);
    }

    @Test
    public void progressBarsComeBackWithTheNextReel() {
        SharedPref.setBooleanPref(ReelButtons.CLEAN_NEXT_REELS.key, false);
        enter();
        draw();
        assertBars(false);
        swipe(1);
        draw();
        assertBars(true);
    }

    @Test
    public void lateReelsAreCleanToo() {
        viewer.reels.subList(2, 6).clear();
        enter();
        swipe(1);
        viewer.reels.add("late");
        // Instagram shows everything again for a reel that is not marked.
        viewer.index = 2;
        layout();
        draw();
        assertTrue(viewer.clean.contains("late"));

        viewer.reels.add("later");
        idle(600);
        draw();
        assertTrue(viewer.clean.contains("later"));
    }

    @Test
    public void endsWithTheViewer() {
        enter();
        swipe(1);
        // Another tab: the reel is still in its place.
        list.setVisibility(View.GONE);
        viewer.leave("1", Source.REELS_VIEWER_SWIPE_OR_EXIT);
        assertFalse(viewer.hidden);
        assertClean();
    }

    @Test
    public void endsWithTheViewerWithoutAWordOfInstagram() {
        enter();
        swipe(1);
        ((FrameLayout) list.getParent()).removeView(list);
        assertFalse(viewer.hidden);
        assertFalse(CleanScreen.isOn());
        assertClean();
    }

    @Test
    public void withoutTheSettingItEndsWithTheReel() {
        SharedPref.setBooleanPref(ReelButtons.CLEAN_NEXT_REELS.key, false);
        enter();
        assertClean("0");
        swipe(1);
        assertClean();
        assertFalse(viewer.hidden);
    }

    @Test
    public void otherWaysInAreLeftToInstagram() {
        viewer.enter(Source.TAP);
        idle(20);
        assertClean("0");
        assertNull(ReflectionHelpers.getStaticField(CleanScreen.class, "kept"));
    }

    @Test
    public void comesBackWithTheApp() {
        enter();
        viewer.hidden = false;
        ReflectionHelpers.callInstanceMethod(list.getViewTreeObserver(), "dispatchOnWindowFocusChange",
                ReflectionHelpers.ClassParameter.from(boolean.class, true));
        idle(500);
        assertTrue(viewer.hidden);
    }
}
