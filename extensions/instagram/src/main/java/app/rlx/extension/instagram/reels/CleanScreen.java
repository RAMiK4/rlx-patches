/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.reels;

import static android.view.WindowManager.LayoutParams.FLAG_SECURE;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;

/**
 * Keeps the clean screen, Instagram's own fullscreen view of a reel, for the next reels until it is left with its X.
 * <p>
 * Instagram marks the reel as clean, fades out what is drawn over all pages, and leaves this again when the X of the
 * reel is scrolled off the screen. That is skipped here while the pages are swiped, and the reels before and after the
 * one on the screen are marked before they are shown.
 */
@SuppressWarnings("unused")
public final class CleanScreen implements ViewTreeObserver.OnPreDrawListener,
        ViewTreeObserver.OnWindowFocusChangeListener, View.OnAttachStateChangeListener {

    /** Where Instagram enters or leaves the clean screen from: names of an enum. */
    private static final String SOURCE_MENU = "OVERFLOW_MENU";
    private static final String SOURCE_SWIPE = "REELS_VIEWER_SWIPE_OR_EXIT";

    /** Reels that are marked before and after the one on the screen. */
    private static final int BEFORE = 1;
    private static final int AFTER = 2;
    /** Instagram loads more reels while others are watched. */
    private static final long CHECK_MS = 500;
    /** Instagram shows everything again when the app is opened again, which takes a moment. */
    private static final long RESUME_MS = 400;
    private static final long ENTER_MS = 1000;

    /** If a reel is shown on a clean screen, also without the ones after it. */
    private static boolean on;
    /** Until then, the clean screen begins for one reel only. */
    private static long onceUntil;
    /** Set while the clean screen is kept. */
    @Nullable
    private static CleanScreen kept;

    /** The part of the viewer that enters and leaves the clean screen. */
    private final Object handler;
    private final Object pages;
    /** Holds the pages. */
    private final View list;
    private final Set<Object> marked = Collections.newSetFromMap(new IdentityHashMap<>());

    @Nullable
    private Object lastReel;
    private int lastIndex = -1;
    private long lastCheck;

    private CleanScreen(Object handler, Object pages, View list) {
        this.handler = handler;
        this.pages = pages;
        this.list = list;
    }

    /** The clean screen that begins now ends with its reel, also with the setting. */
    static void once() {
        onceUntil = SystemClock.uptimeMillis() + ENTER_MS;
    }

    /** If only the video is on the screen. */
    static boolean isOn() {
        return on;
    }

    /**
     * Injection point: the clean screen begins on the reel on the screen.
     */
    public static void onEnter(Object source, Object handler) {
        on = true;
        // Once Instagram is done with it.
        Utils.runOnMainThread(() -> ProgressBars.hide(handler));
        allowScreenshots();
        if (kept != null && kept.handler == handler) return;
        if (SystemClock.uptimeMillis() < onceUntil) {
            onceUntil = 0;
            return;
        }
        if (!SOURCE_MENU.equals(name(source)) || !SharedPref.getBooleanPref(ReelButtons.CLEAN_NEXT_REELS)) return;
        Utils.runOnMainThread(() -> keep(handler));
    }

    /**
     * Instagram does not allow screenshots of its clean screen. A video that is turned to the side only uses it to have
     * the screen for itself, so there everything stays as it was.
     */
    private static void allowScreenshots() {
        try {
            Window window = ReelFill.turnedWindow();
            if (window == null || (window.getAttributes().flags & FLAG_SECURE) != 0) return;
            window.getDecorView().post(() -> window.clearFlags(FLAG_SECURE));
        } catch (Exception ex) {
            Logger.printException(() -> "Could not allow screenshots", ex);
        }
    }

    /**
     * Injection point: the clean screen of a reel ends.
     *
     * @return If it stays.
     */
    public static boolean onLeave(Object reel, Object source, Object handler) {
        CleanScreen screen = kept;
        if (screen != null && screen.handler == handler) {
            try {
                if (SOURCE_SWIPE.equals(name(source)) && screen.isSwipedAway(reel)) return true;
                screen.end(reel);
            } catch (Exception ex) {
                Logger.printException(() -> "Could not keep the clean screen", ex);
            }
        }
        on = false;
        Utils.runOnMainThread(ReelFill::endTurned);
        return false;
    }

    private static String name(Object source) {
        return source instanceof Enum ? ((Enum<?>) source).name() : "";
    }

    private static void keep(Object handler) {
        try {
            if (!on || kept != null && kept.handler == handler) return;
            Object pages = pages(handler);
            ViewGroup list = list(pages);
            if (list == null) return;

            if (kept != null) kept.end(null);
            kept = new CleanScreen(handler, pages, list);
            kept.begin();
        } catch (Exception ex) {
            Logger.printException(() -> "Could not keep the clean screen", ex);
        }
    }

    /** The view with the pages. */
    @Nullable
    private static ViewGroup list(@Nullable Object pages) {
        View page = pages == null ? null : page(pages, index(pages));
        return page != null && page.getParent() instanceof ViewGroup ? (ViewGroup) page.getParent() : null;
    }

    private void begin() {
        list.addOnAttachStateChangeListener(this);
        list.getViewTreeObserver().addOnPreDrawListener(this);
        list.getViewTreeObserver().addOnWindowFocusChangeListener(this);
        mark();
    }

    /**
     * @param left The reel Instagram leaves itself.
     */
    private void end(@Nullable Object left) {
        kept = null;
        list.removeOnAttachStateChangeListener(this);
        ViewTreeObserver observer = list.getViewTreeObserver();
        observer.removeOnPreDrawListener(this);
        observer.removeOnWindowFocusChangeListener(this);
        List<Object> reels = new ArrayList<>(marked);
        marked.clear();
        for (Object reel : reels) {
            if (reel != left) setClean(handler, reel, false);
        }
    }

    /** Another reel is on the screen now, and the viewer is still open. */
    private boolean isSwipedAway(Object reel) {
        if (!isOnScreen() || !SharedPref.getBooleanPref(ReelButtons.CLEAN_NEXT_REELS)) return false;
        Object current = reel(pages, index(pages));
        if (current != null && current != reel) return true;
        View page = page(pages, index(pages));
        return page == null || page.getBottom() <= 0 || page.getTop() >= list.getHeight();
    }

    private boolean isOnScreen() {
        return list.isAttachedToWindow() && list.isShown() && list.getGlobalVisibleRect(new Rect());
    }

    /** Marks the reels around the one on the screen, and no others. */
    private void mark() {
        int index = index(pages);
        lastIndex = index;
        lastReel = reel(pages, index);
        lastCheck = SystemClock.uptimeMillis();
        // A reel that was loaded late is not clean yet.
        if (lastReel != null && !isClean(handler, lastReel)) enter(handler);

        Set<Object> old = Collections.newSetFromMap(new IdentityHashMap<>());
        old.addAll(marked);
        marked.clear();
        for (int i = index - BEFORE; i <= index + AFTER; i++) {
            Object reel = i < 0 ? null : reel(pages, i);
            if (reel == null) continue;
            if (!isClean(handler, reel)) setClean(handler, reel, true);
            marked.add(reel);
        }
        for (Object reel : old) {
            if (!marked.contains(reel)) setClean(handler, reel, false);
        }
    }

    @Override
    public boolean onPreDraw() {
        try {
            if (!isOnScreen()) {
                leaveNow();
            } else if (index(pages) != lastIndex || reel(pages, lastIndex) != lastReel
                    || SystemClock.uptimeMillis() - lastCheck > CHECK_MS) {
                lastIndex = index(pages);
                lastReel = reel(pages, lastIndex);
                lastCheck = SystemClock.uptimeMillis();
                // Not while the pages are being drawn.
                list.post(() -> run(this::mark));
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Could not follow the clean screen", ex);
        }
        return true;
    }

    private void run(Runnable action) {
        if (kept != this) return;
        try {
            action.run();
        } catch (Exception ex) {
            Logger.printException(() -> "Could not keep the clean screen", ex);
        }
    }

    /** The viewer was left without its X leaving the screen. */
    private void leaveNow() {
        if (kept != this) return;
        Object reel = reel(pages, index(pages));
        if (reel == null) reel = lastReel;
        end(reel);
        if (reel != null) leave(reel, handler);
        on = false;
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        if (!hasFocus) return;
        list.postDelayed(() -> run(() -> {
            if (isOnScreen()) enter(handler);
        }), RESUME_MS);
    }

    @Override
    public void onViewAttachedToWindow(@NonNull View view) {
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull View view) {
        run(this::leaveNow);
    }

    /**
     * Instagram takes everything else off a clean reel, but only fades out the progress bars, and fades them in again
     * when a video goes on after a pause or the app is opened again. Here they are hidden until the clean screen ends.
     */
    private static final class ProgressBars implements ViewTreeObserver.OnPreDrawListener,
            View.OnAttachStateChangeListener {

        private static final String BAR_ID = "scrubber";
        /** Around the bar in one of its variants, with a line and the time. */
        private static final String CONTAINER_ID = "clips_attached_scrubber_container";

        /** Set while the pages are in a window. */
        @Nullable
        private static ProgressBars current;

        private final Object handler;
        private final Object pages;
        private final ViewGroup list;
        private final int barId = ResourceUtils.getIdentifier(ResourceType.ID, BAR_ID);
        private final int containerId = ResourceUtils.getIdentifier(ResourceType.ID, CONTAINER_ID);
        /** The hidden bars, with what they had before. */
        private final Map<View, Float> hidden = new IdentityHashMap<>();

        private ProgressBars(Object handler, Object pages, ViewGroup list) {
            this.handler = handler;
            this.pages = pages;
            this.list = list;
        }

        static void hide(Object handler) {
            try {
                Object pages = pages(handler);
                ViewGroup list = list(pages);
                if (list == null || !list.isAttachedToWindow() || current != null && current.list == list) return;

                ProgressBars bars = new ProgressBars(handler, pages, list);
                list.addOnAttachStateChangeListener(bars);
                bars.onViewAttachedToWindow(list);
            } catch (Exception ex) {
                Logger.printException(() -> "Could not hide the progress bar", ex);
            }
        }

        private boolean isClean() {
            if (kept != null && kept.handler == handler) return true;
            Object reel = reel(pages, index(pages));
            return reel != null && CleanScreen.isClean(handler, reel);
        }

        @Override
        public boolean onPreDraw() {
            try {
                if (!isClean()) {
                    list.removeOnAttachStateChangeListener(this);
                    onViewDetachedFromWindow(list);
                    return true;
                }

                // Instagram can use a bar again somewhere else.
                hidden.entrySet().removeIf(bar -> {
                    if (bar.getKey().isAttachedToWindow()) return false;
                    bar.getKey().setAlpha(bar.getValue());
                    return true;
                });
                for (int i = 0, count = list.getChildCount(); i < count; i++) {
                    View bar = list.getChildAt(i).findViewById(barId);
                    if (bar == null) continue;
                    View parent = (View) bar.getParent();
                    if (parent.getId() == containerId) bar = parent;
                    if (bar.getAlpha() == 0) continue;
                    hidden.put(bar, bar.getAlpha());
                    bar.setAlpha(0);
                }
            } catch (Exception ex) {
                Logger.printException(() -> "Could not hide the progress bar", ex);
            }
            return true;
        }

        @Override
        public void onViewAttachedToWindow(@NonNull View view) {
            current = this;
            list.getViewTreeObserver().addOnPreDrawListener(this);
        }

        @Override
        public void onViewDetachedFromWindow(@NonNull View view) {
            if (current == this) current = null;
            list.getViewTreeObserver().removeOnPreDrawListener(this);
            hidden.forEach(View::setAlpha);
            hidden.clear();
        }
    }

    // Filled in by the patch, which knows the types of Instagram.

    /** The pages of the viewer. */
    @Nullable
    private static Object pages(Object handler) { return null; }
    /** Position of the reel on the screen. */
    private static int index(Object pages) { return 0; }
    @Nullable
    private static Object reel(Object pages, int index) { return null; }
    @Nullable
    private static View page(Object pages, int index) { return null; }
    private static boolean isClean(Object handler, Object reel) { return false; }
    /** Marks a reel, without anything else. */
    private static void setClean(Object handler, Object reel, boolean clean) {}
    /** Enters and leaves the clean screen the way of Instagram. */
    private static void enter(Object handler) {}
    private static void leave(Object reel, Object handler) {}
}
