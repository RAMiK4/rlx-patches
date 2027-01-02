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
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Looper;
import android.view.SurfaceView;
import android.view.View;
import android.view.Window;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.viewpager2.widget.ViewPager2;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.util.Collection;
import java.util.Map;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public class ReelFillTest {
    private static final int PAGER_ID = 71;
    private static final int AREA_ID = 72;
    private static final int WIDTH = 1080;
    private static final int HEIGHT = 2200;

    private static final String WINDOW_SIZE = "w1080dp-h2400dp-mdpi";

    private Activity host;
    private FrameLayout list;

    /** A page of Reels: the area of the video with its host and layout, and a button over it. */
    private final class Reel {
        final FrameLayout page = new FrameLayout(host);
        final FrameLayout area = new FrameLayout(host);
        final FrameLayout videoHost = new FrameLayout(host);
        final View video = new View(host);
        final View button = new View(host);

        Reel(int top, int width, int height) {
            area.setId(AREA_ID);
            page.addView(area, new FrameLayout.LayoutParams(-1, -1));
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height);
            params.topMargin = top;
            area.addView(videoHost, params);
            page.addView(button, new FrameLayout.LayoutParams(100, 100));
            ReelFill.onVideoLayout(video);
            videoHost.addView(video, new FrameLayout.LayoutParams(-1, -1));
        }

        Reel show() {
            list.addView(page, new FrameLayout.LayoutParams(-1, -1));
            layout();
            return this;
        }

        /** What the view covers in its parent, with its scale. */
        RectF drawn(View target) {
            RectF rect = new RectF(0, 0, target.getWidth(), target.getHeight());
            target.getMatrix().mapRect(rect);
            rect.offset(target.getLeft(), target.getTop());
            return rect;
        }
    }

    @Before
    public void setUp() {
        host = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setContext(host.getApplicationContext());
        resetStore();
        reset();
        ReflectionHelpers.setStaticField(ReelFill.class, "pagerId", PAGER_ID);
        ReflectionHelpers.setStaticField(ReelFill.class, "videoAreaId", AREA_ID);

        ViewPager2 pager = new ViewPager2(host);
        pager.setId(PAGER_ID);
        list = new FrameLayout(host);
        pager.addView(list, new FrameLayout.LayoutParams(-1, -1));
        host.setContentView(pager, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        layout();
    }

    @After
    public void tearDown() {
        reset();
        resetStore();
    }

    private static void reset() {
        ReelFill.canTurn = null;
        ReflectionHelpers.setStaticField(ReelFill.class, "fillReels", false);
        ReflectionHelpers.<Collection<?>>getStaticField(ReelFill.class, "VIDEOS").clear();
        ReflectionHelpers.<Map<?, ?>>getStaticField(ReelScreen.class, "OPEN").clear();
        ReflectionHelpers.setStaticField(ReelScreen.class, "reelsId", 0);
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private void layout() {
        layout(HEIGHT);
    }

    private void layout(int height) {
        ViewGroup pager = (ViewGroup) list.getParent();
        // The window of the test is smaller, and gets a layout of its own while the animations run.
        pager.getLayoutParams().height = height;
        pager.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        pager.layout(0, 0, WIDTH, height);
    }

    private static void finishAnimations() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
    }

    private static void assertCovers(RectF drawn, int width, int height) {
        assertTrue(drawn.toString(), drawn.left <= 0.5f && drawn.top <= 0.5f
                && drawn.right >= width - 0.5f && drawn.bottom >= height - 0.5f);
        assertEquals(width / 2f, drawn.centerX(), 0.5f);
        assertEquals(height / 2f, drawn.centerY(), 0.5f);
    }

    @Test
    public void tapFillsTheScreenAndTheNextTapFitsAgain() {
        Reel reel = new Reel(100, WIDTH, 1920).show();
        ReelFill.toggle(reel.button);
        finishAnimations();
        assertCovers(reel.drawn(reel.videoHost), WIDTH, HEIGHT);
        assertEquals(1, reel.button.getScaleX(), 0);
        assertEquals(1, reel.area.getScaleX(), 0);

        ReelFill.toggle(reel.button);
        finishAnimations();
        assertEquals(new RectF(0, 100, WIDTH, 2020), reel.drawn(reel.videoHost));
    }

    @Test
    public void narrowVideoIsFilledToTheSides() {
        Reel reel = new Reel(0, 900, HEIGHT).show();
        ReelFill.toggle(reel.button);
        finishAnimations();
        assertCovers(reel.drawn(reel.videoHost), WIDTH, HEIGHT);
    }

    @Test
    public void nextUprightReelsStayFilled() {
        Reel first = new Reel(0, WIDTH, 1920).show();
        ReelFill.toggle(first.button);

        Reel next = new Reel(140, WIDTH, 1920).show();
        assertCovers(next.drawn(next.videoHost), WIDTH, HEIGHT);
        Reel wide = new Reel(700, WIDTH, 608).show();
        assertEquals(1, wide.videoHost.getScaleX(), 0);

        // The tap on any reel turns it off for all of them.
        ReelFill.toggle(next.button);
        finishAnimations();
        assertEquals(1, first.videoHost.getScaleX(), 0);
        assertEquals(1, next.videoHost.getScaleX(), 0);
    }

    @Test
    public void withoutTheSettingOnlyTheTappedReelIsFilled() {
        SharedPref.setBooleanPref(ReelButtons.FILL_NEXT_REELS.key, false);
        Reel first = new Reel(0, WIDTH, 1920).show();
        ReelFill.toggle(first.button);
        finishAnimations();
        assertTrue(first.videoHost.getScaleX() > 1.1f);
        Reel next = new Reel(0, WIDTH, 1920).show();
        assertEquals(1, next.videoHost.getScaleX(), 0);

        // It leaves the screen.
        first.page.layout(0, -HEIGHT, WIDTH, 0);
        host.getWindow().getDecorView().getViewTreeObserver().dispatchOnPreDraw();
        ReflectionHelpers.callInstanceMethod(
                host.getWindow().getDecorView().getViewTreeObserver(), "dispatchOnScrollChanged");
        assertEquals(1, first.videoHost.getScaleX(), 0);
    }

    @Test
    public void wideVideoIsTurnedOnlyByItsOwnTap() {
        Reel upright = new Reel(0, WIDTH, 1920).show();
        ReelFill.toggle(upright.button);
        finishAnimations();
        Reel wide = new Reel(700, WIDTH, 608).show();
        assertEquals(0, ReelFill.turned());

        assertTrue(ReelFill.toggle(wide.button));
        finishAnimations();
        assertEquals(90, ReelFill.turned());
        assertEquals(90, wide.videoHost.getRotation(), 0);
        // All of it, as large as possible.
        RectF drawn = wide.drawn(wide.videoHost);
        assertEquals(WIDTH, drawn.width(), 1);
        assertEquals(1918, drawn.height(), 3);
        assertEquals(WIDTH / 2f, drawn.centerX(), 0.5f);
        assertEquals(HEIGHT / 2f, drawn.centerY(), 0.5f);

        assertFalse(ReelFill.toggle(wide.button));
        finishAnimations();
        assertEquals(0, ReelFill.turned());
        assertEquals(new RectF(0, 700, WIDTH, 1308), wide.drawn(wide.videoHost));
        assertTrue("the others stay filled", upright.videoHost.getScaleX() > 1.1f);
    }

    /** Its picture would be squeezed into the bounds of the page. */
    @Test
    public void videoThatCanNotBeTurnedStaysAsItIs() {
        Reel wide = new Reel(700, WIDTH, 608);
        wide.videoHost.removeView(wide.video);
        FrameLayout video = new FrameLayout(host);
        video.addView(new SurfaceView(host));
        ReelFill.onVideoLayout(video);
        wide.videoHost.addView(video, new FrameLayout.LayoutParams(-1, -1));
        wide.show();
        assertFalse(ReelFill.toggle(wide.button));
        finishAnimations();
        assertEquals(0, ReelFill.turned());
        assertEquals(1, wide.videoHost.getScaleX(), 0);
        assertEquals(1, ShadowToast.shownToastCount());
    }

    @Test
    public void videosGetAViewThatCanBeTurned() {
        for (String module : new String[]{"clips_viewer_clips_tab", "feed_timeline", "single_media_feed"}) {
            assertFalse(module, ReelFill.useSurface(true, module));
            assertFalse(module, ReelFill.useSurface(false, module));
        }
        for (String module : new String[]{"reel_feed_timeline", "live", null}) {
            assertTrue(ReelFill.useSurface(true, module));
        }

        SharedPref.setBooleanPref(ReelButtons.FILL_BUTTON.key, false);
        assertFalse("the same until the app is closed", ReelFill.useSurface(true, "feed_timeline"));
        ReelFill.canTurn = null;
        assertTrue(ReelFill.useSurface(true, "feed_timeline"));
        assertFalse(ReelFill.useSurface(false, "feed_timeline"));
    }

    @Test
    public void screenshotsStayAllowedForATurnedVideo() {
        int secure = WindowManager.LayoutParams.FLAG_SECURE;
        Window window = host.getWindow();
        Reel wide = new Reel(700, WIDTH, 608).show();
        CleanScreen.onEnter("", new Object());
        window.addFlags(secure);
        finishAnimations();
        assertEquals("as in Instagram", secure, window.getAttributes().flags & secure);
        window.clearFlags(secure);

        ReelFill.toggle(wide.button);
        CleanScreen.onEnter("", new Object());
        window.addFlags(secure);
        finishAnimations();
        assertEquals(0, window.getAttributes().flags & secure);

        window.addFlags(secure);
        CleanScreen.onEnter("", new Object());
        finishAnimations();
        assertEquals("was there before", secure, window.getAttributes().flags & secure);
    }

    @Test
    public void turnedVideoFollowsThePhone() {
        Reel wide = new Reel(700, WIDTH, 810).show(); // 4:3
        ReelFill.toggle(wide.button);
        finishAnimations();
        android.view.OrientationEventListener turn = ReflectionHelpers.getStaticField(
                ReflectionHelpers.loadClass(getClass().getClassLoader(), ReelFill.class.getName() + "$Turn"),
                "current");
        int[][] held = {{0, 90}, {80, -90}, {180, -90}, {-1, -90}, {265, 90}, {350, 90}, {95, -90}, {270, 90}};
        for (int[] step : held) {
            turn.onOrientationChanged(step[0]);
            finishAnimations();
            assertEquals("held at " + step[0], step[1], wide.videoHost.getRotation(), 0);
            assertEquals(HEIGHT / 2f, wide.drawn(wide.videoHost).centerY(), 0.5f);
        }
        // The comment box goes away for the clean screen.
        layout(2400);
        finishAnimations();
        assertEquals(1200, wide.drawn(wide.videoHost).centerY(), 0.5f);

        ReelFill.endTurned();
        finishAnimations();
        assertEquals(0, wide.videoHost.getRotation(), 0);
        assertEquals(0, wide.videoHost.getTranslationY(), 0);
        assertEquals(1, wide.videoHost.getScaleX(), 0);
        assertNull(ReflectionHelpers.getStaticField(turn.getClass(), "current"));
    }

    @Test
    public void turnedVideoIsGivenBackAsItWas() {
        Reel wide = new Reel(700, WIDTH, 608).show();
        ReelFill.toggle(wide.button);
        list.removeView(wide.page);
        finishAnimations();
        assertEquals(0, ReelFill.turned());
        assertEquals(0, wide.videoHost.getRotation(), 0);
        assertEquals(0, wide.videoHost.getTranslationY(), 0);
        assertEquals(1, wide.videoHost.getScaleX(), 0);
    }

    @Test
    public void squareVideoIsFilled() {
        Reel square = new Reel(560, WIDTH, WIDTH).show();
        assertFalse(ReelFill.toggle(square.button));
        finishAnimations();
        assertCovers(square.drawn(square.videoHost), WIDTH, HEIGHT);
    }

    @Test
    public void followsTheHeightOfThePage() {
        Reel reel = new Reel(0, WIDTH, 1920).show();
        ReelFill.toggle(reel.button);
        finishAnimations();
        layout(2400);
        assertCovers(reel.drawn(reel.videoHost), WIDTH, 2400);
        // The video fits the page exactly.
        layout(1920);
        assertEquals(1, reel.videoHost.getScaleX(), 0);
        layout(HEIGHT);
        assertCovers(reel.drawn(reel.videoHost), WIDTH, HEIGHT);
    }

    @Test
    public void viewsAreGivenBackAsTheyWere() {
        Reel reel = new Reel(0, WIDTH, 1920).show();
        ReelFill.toggle(reel.button);
        finishAnimations();
        list.removeView(reel.page);
        assertEquals(1, reel.videoHost.getScaleX(), 0);
        assertFalse(reel.videoHost.isPivotSet());

        // The same page again.
        list.addView(reel.page);
        layout();
        assertCovers(reel.drawn(reel.videoHost), WIDTH, HEIGHT);
    }

    @Test
    public void enlargesTheAreaOnVeryTallScreens() {
        Reel reel = new Reel(0, WIDTH, 1920);
        FrameLayout middle = new FrameLayout(host);
        reel.page.removeView(reel.area);
        middle.addView(reel.area, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, 1920);
        params.topMargin = 60;
        reel.page.addView(middle, 0, params);
        reel.show();
        layout(2520);

        ReelFill.toggle(reel.button);
        finishAnimations();
        assertEquals(1, reel.videoHost.getScaleX(), 0);
        RectF drawn = reel.drawn(reel.area);
        drawn.offset(0, 60);
        assertCovers(drawn, WIDTH, 2520);
        assertFalse(reel.page.getClipChildren());

        ReelFill.toggle(reel.button);
        finishAnimations();
        assertTrue(reel.page.getClipChildren());
        assertEquals(1, reel.area.getScaleX(), 0);
    }

    /** Reels as Instagram has them: the pages between the status bar and the comment box, in a window. */
    private final class Screen {
        static final int STATUS_BAR = 126;
        static final int COMMENT_BOX = 180;
        static final int WINDOW = 2400;

        final FrameLayout root = new FrameLayout(host);
        final FrameLayout reels = new FrameLayout(host);
        final FrameLayout bars = new FrameLayout(host);
        final FrameLayout commentBox = new FrameLayout(host);
        final View navigationBar = new View(host);
        /** The titles over the pages, with the shade of Instagram. */
        final View titleBar = new View(host);
        final ViewGroup pager = (ViewGroup) list.getParent();

        Screen() {
            ReflectionHelpers.setStaticField(ReelScreen.class, "reelsId", 81);
            ReflectionHelpers.setStaticField(ReelScreen.class, "barsId", 82);
            ReflectionHelpers.setStaticField(ReelScreen.class, "commentBoxId", 83);
            ReflectionHelpers.setStaticField(ReelScreen.class, "navigationBarId", 84);
            ReflectionHelpers.setStaticField(ReelScreen.class, "titleBarId", 85);
            titleBar.setId(85);
            titleBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x66000000, Color.TRANSPARENT}));
            reels.setId(81);
            bars.setId(82);
            navigationBar.setId(84);
            View text = new View(host);
            text.setId(83);
            commentBox.addView(text);
            commentBox.setBackgroundColor(0xff0d1015);
            bars.setBackgroundColor(0xff0d1015);
            bars.addView(commentBox);
            reels.setPadding(0, STATUS_BAR, 0, 0);

            ((ViewGroup) pager.getParent()).removeView(pager);
            reels.addView(pager);
            reels.addView(titleBar, new FrameLayout.LayoutParams(WIDTH, 200));
            reels.addView(bars);
            root.addView(reels);
            root.addView(navigationBar);
            navigationBar.setVisibility(View.GONE);
            host.getWindowManager().addView(root, new WindowManager.LayoutParams(WIDTH, WINDOW));
            show(COMMENT_BOX);
        }

        /** Lays everything out, with a bar of this height at the bottom. */
        void show(int bar) {
            int pages = WINDOW - STATUS_BAR - bar;
            pager.setLayoutParams(new FrameLayout.LayoutParams(WIDTH, pages));
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(WIDTH, bar);
            params.topMargin = pages;
            bars.setLayoutParams(params);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(WINDOW, root.getHeight());
            assertEquals(pages, list.getHeight());
        }

        void draw() {
            root.getViewTreeObserver().dispatchOnPreDraw();
        }

        int pixel(int y) {
            Bitmap bitmap = Bitmap.createBitmap(WIDTH, WINDOW, Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(bitmap));
            return bitmap.getPixel(WIDTH / 2, y);
        }

        /** What the video covers in the window. */
        RectF drawn(Reel reel) {
            RectF rect = reel.drawn(reel.videoHost);
            rect.offset(0, STATUS_BAR + reel.page.getTop());
            return rect;
        }
    }

    @Test
    @Config(qualifiers = WINDOW_SIZE)
    public void coversTheScreenBehindTheBars() {
        Screen screen = new Screen();
        // Instagram has cut the video to the size of the page already.
        Reel reel = new Reel(0, WIDTH, 2094);
        list.addView(reel.page, new FrameLayout.LayoutParams(-1, -1));
        screen.show(Screen.COMMENT_BOX);
        ReelFill.toggle(reel.button);
        finishAnimations();
        assertCovers(screen.drawn(reel), WIDTH, Screen.WINDOW);
        assertNull(ShadowToast.getTextOfLatestToast());

        for (View view : new View[]{reel.page, list, screen.pager, screen.reels}) {
            assertFalse(((ViewGroup) view).getClipChildren());
        }
        assertFalse(screen.reels.getClipToPadding());
        // Only as far as needed.
        assertTrue(screen.root.getClipChildren());
        assertEquals(new Rect(0, -Screen.STATUS_BAR, WIDTH, 2094 + Screen.COMMENT_BOX), reel.page.getClipBounds());
        assertEquals(0x36, screen.bars.getBackground().getAlpha(), 1);
        assertEquals(0, screen.commentBox.getBackground().getAlpha());
        assertEquals(0, screen.titleBar.getBackground().getAlpha());

        // The comment box goes away: the pages grow, the screen stays the same.
        screen.commentBox.setVisibility(View.GONE);
        screen.show(36);
        screen.draw();
        assertCovers(screen.drawn(reel), WIDTH, Screen.WINDOW);
        assertEquals(0x36, screen.bars.getBackground().getAlpha(), 1);
        screen.commentBox.setVisibility(View.VISIBLE);

        ReelFill.toggle(reel.button);
        finishAnimations();
        assertEquals(1, reel.videoHost.getScaleX(), 0);
        for (View view : new View[]{reel.page, list, screen.pager, screen.reels}) {
            assertTrue(((ViewGroup) view).getClipChildren());
        }
        assertTrue(screen.reels.getClipToPadding());
        assertNull(reel.page.getClipBounds());
        assertEquals(255, screen.bars.getBackground().getAlpha());
        assertEquals(255, screen.commentBox.getBackground().getAlpha());
        assertEquals(255, screen.titleBar.getBackground().getAlpha());
    }

    @Test
    @Config(qualifiers = WINDOW_SIZE)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void isDrawnOutsideOfThePage() {
        Screen screen = new Screen();
        Reel reel = new Reel(0, WIDTH, 1920);
        Reel next = new Reel(0, WIDTH, 1920);
        reel.video.setBackgroundColor(Color.RED);
        next.video.setBackgroundColor(Color.BLUE);
        list.addView(reel.page, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams below = new FrameLayout.LayoutParams(-1, -1);
        below.topMargin = 2094;
        list.addView(next.page, below);
        screen.show(Screen.COMMENT_BOX);
        next.page.layout(0, 2094, WIDTH, 2 * 2094);

        int[] edges = {10, 130, 1200, 2210, 2230, 2395};
        // Without the button the video keeps the size Instagram gave it, and the bars are dark.
        for (int y : new int[]{10, 2100, 2230, 2395}) assertTrue(Color.red(screen.pixel(y)) < 32);

        ReelFill.toggle(reel.button);
        finishAnimations();
        next.page.layout(0, 2094, WIDTH, 2 * 2094);
        screen.draw();
        for (int y : edges) {
            int color = screen.pixel(y);
            assertTrue("at " + y + ": " + Integer.toHexString(color), Color.red(color) > 100);
            assertEquals("at " + y + ": " + Integer.toHexString(color), 0, Color.blue(color), 16);
        }
    }

    @Test
    @Config(qualifiers = WINDOW_SIZE)
    public void pagesEndWhereTheNextOneBegins() {
        Screen screen = new Screen();
        Reel reel = new Reel(0, WIDTH, 1920);
        Reel next = new Reel(0, WIDTH, 1920);
        list.addView(reel.page, new FrameLayout.LayoutParams(-1, -1));
        list.addView(next.page, new FrameLayout.LayoutParams(-1, -1));
        screen.show(Screen.COMMENT_BOX);
        int height = list.getHeight();
        ReelFill.toggle(reel.button);

        for (int scrolled : new int[]{0, 500, height}) {
            reel.page.layout(0, -scrolled, WIDTH, height - scrolled);
            next.page.layout(0, height - scrolled, WIDTH, 2 * height - scrolled);
            screen.draw();
            Rect upper = reel.page.getClipBounds();
            Rect lower = next.page.getClipBounds();
            assertEquals(upper.bottom + reel.page.getTop(), lower.top + next.page.getTop(), 1);
            if (scrolled == 0) assertEquals(Screen.WINDOW, Screen.STATUS_BAR + upper.bottom);
            if (scrolled == height) assertEquals(0, Screen.STATUS_BAR + lower.top);
        }

        // The view is used again somewhere else.
        list.removeView(reel.page);
        screen.draw();
        assertNull(reel.page.getClipBounds());
    }

    @Test
    @Config(qualifiers = WINDOW_SIZE)
    public void stopsAtTheNavigationBarOfInstagram() {
        Screen screen = new Screen();
        screen.navigationBar.setVisibility(View.VISIBLE);
        FrameLayout.LayoutParams bar = new FrameLayout.LayoutParams(WIDTH, 150);
        bar.topMargin = Screen.WINDOW - 150;
        screen.navigationBar.setLayoutParams(bar);
        ((FrameLayout.LayoutParams) screen.reels.getLayoutParams()).bottomMargin = 150;
        Reel reel = new Reel(0, WIDTH, 1920);
        list.addView(reel.page, new FrameLayout.LayoutParams(-1, -1));
        screen.show(150);
        // The bar of Reels is behind it here, so the pages end at the navigation bar.
        ReelFill.toggle(reel.button);
        finishAnimations();
        assertCovers(screen.drawn(reel), WIDTH, Screen.WINDOW - 150);
    }

    @Test
    @Config(qualifiers = WINDOW_SIZE)
    public void somethingElseBelowThePagesIsNotCovered() {
        Screen screen = new Screen();
        Reel reel = new Reel(0, WIDTH, 1000);
        list.addView(reel.page, new FrameLayout.LayoutParams(-1, -1));
        screen.show(1000);
        ReelFill.toggle(reel.button);
        finishAnimations();
        assertCovers(reel.drawn(reel.videoHost), WIDTH, list.getHeight());
        assertTrue(screen.reels.getClipChildren());
    }

    @Test
    public void nothingToFill() {
        Reel full = new Reel(0, WIDTH, HEIGHT).show();
        ReelFill.toggle(full.button);
        assertEquals("piko_rlx_reel_fill_done", ShadowToast.getTextOfLatestToast());
        assertEquals(1, full.videoHost.getScaleX(), 0);

        ReelFill.toggle(new View(host));
        assertEquals("piko_rlx_reel_fill_none", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void videosOutsideOfReelsAreLeftAlone() {
        ReflectionHelpers.setStaticField(ReelFill.class, "fillReels", true);
        ((View) list.getParent()).setId(PAGER_ID + 10);
        Reel reel = new Reel(0, WIDTH, 1920).show();
        assertEquals(1, reel.videoHost.getScaleX(), 0);
    }

    @Test
    public void iconShowsTheStateOfItsReel() {
        Reel reel = new Reel(0, WIDTH, 1920).show();
        CornersDrawable icon = new CornersDrawable(CornersDrawable.Kind.FILL, 44);
        reel.button.setBackground(icon);
        assertFalse(ReelFill.isFilledBehind(icon));
        ReelFill.toggle(reel.button);
        assertTrue(ReelFill.isFilledBehind(icon));
    }

    @Test
    public void videoThatIsSmallerInBothDirectionsIsNotTouched() {
        assertNull(ReelFill.Fit.of(new Rect(100, 0, 980, 1500), WIDTH, HEIGHT));
        assertNull(ReelFill.Fit.of(new Rect(), WIDTH, HEIGHT));
    }
}
