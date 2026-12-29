/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.direct;

import android.app.Activity;
import android.app.Application;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;

/**
 * Corrects the layout of a chat in the main activity of Instagram.
 * <p>
 * The floating navigation bar needs Instagram's edge-to-edge layout, where the screens and not their containers keep
 * clear of the system bars. The accounts for which Instagram opens a chat inside the messages tab are not ready for
 * it: the container and the chat both leave out the status bar, so there is an empty space above the chat, neither
 * leaves out the navigation bar of the system, so the message box is too low and partly behind the keyboard, and the
 * navigation bar comes back over the message box when the app is opened again.
 * <p>
 * Nothing is changed unless the views are really in the wrong place, so chats that are right stay as they are.
 */
@RequiresApi(Build.VERSION_CODES.R)
public final class ThreadLayoutFix implements ViewTreeObserver.OnPreDrawListener {
    private static final String MAIN_ACTIVITY = "com.instagram.mainactivity.InstagramMainActivity";

    /** Views of a chat. */
    private static final String THREAD_ID = "thread_fragment_container";
    private static final String MESSAGE_BOX_ID = "row_thread_composer_edittext";
    /** Containers Instagram shows its screens in: the child of the first one above a chat is the view of the chat. */
    private static final String[] HOST_IDS = {
            "child_container_view",
            "layout_container_main",
            "layout_container_main_panel",
            "layout_container_right",
            "layout_container_swipeable",
            "modal_container",
    };
    private static final String NAVIGATION_BAR_ID = "tab_bar";

    /** Corrections of the same chat after which it is left alone, if Instagram keeps undoing them. */
    private static final int MAX_CORRECTIONS = 20;
    /** The message box and the pill around it: a parent at most this much higher than the text. */
    private static final int MESSAGE_BOX_EXTRA_DP = 24;

    private static final Map<Activity, ThreadLayoutFix> fixes = new HashMap<>();

    private final View decor;
    private final int threadId = id(THREAD_ID);
    private final int messageBoxId = id(MESSAGE_BOX_ID);
    private final int navigationBarId = id(NAVIGATION_BAR_ID);
    private final int[] hostIds = new int[HOST_IDS.length];
    private final int[] location = new int[2];

    private final ViewTreeObserver.OnGlobalLayoutListener layoutListener = () -> laidOut = true;
    private boolean laidOut = true;
    /** The chat on the screen, or null. */
    @Nullable
    private View thread;
    /** The navigation bar while it is moved off the screen. */
    @Nullable
    private View movedBar;
    /** Bottom padding set on the view of a chat. */
    private final Map<View, Integer> bottomPaddings = new WeakHashMap<>();
    private final Map<View, Integer> corrections = new WeakHashMap<>();
    private boolean failed;

    private ThreadLayoutFix(View decor) {
        this.decor = decor;
        for (int i = 0; i < hostIds.length; i++) hostIds[i] = id(HOST_IDS[i]);
    }

    private static int id(String name) {
        return ResourceUtils.getIdentifier(ResourceType.ID, name);
    }

    /**
     * Called once, from the start of the glass navigation bar.
     */
    public static void register() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return;
        try {
            Application app = (Application) Utils.getContext().getApplicationContext();
            app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                @Override
                public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
                    if (!MAIN_ACTIVITY.equals(activity.getClass().getName())) return;
                    try {
                        ThreadLayoutFix fix = new ThreadLayoutFix(activity.getWindow().getDecorView());
                        fixes.put(activity, fix);
                        fix.start();
                    } catch (Throwable ex) {
                        Logger.printException(() -> "Chat layout: attach failure", ex);
                    }
                }

                @Override
                public void onActivityDestroyed(@NonNull Activity activity) {
                    ThreadLayoutFix fix = fixes.remove(activity);
                    if (fix != null) fix.stop();
                }

                @Override public void onActivityStarted(@NonNull Activity activity) {}
                @Override public void onActivityResumed(@NonNull Activity activity) {}
                @Override public void onActivityPaused(@NonNull Activity activity) {}
                @Override public void onActivityStopped(@NonNull Activity activity) {}
                @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {}
            });
        } catch (Throwable ex) {
            Logger.printException(() -> "Chat layout: register failure", ex);
        }
    }

    private void start() {
        decor.getViewTreeObserver().addOnPreDrawListener(this);
        decor.getViewTreeObserver().addOnGlobalLayoutListener(layoutListener);
    }

    private void stop() {
        ViewTreeObserver observer = decor.getViewTreeObserver();
        if (!observer.isAlive()) return;
        observer.removeOnPreDrawListener(this);
        observer.removeOnGlobalLayoutListener(layoutListener);
    }

    @Override
    public boolean onPreDraw() {
        if (failed) return true;
        try {
            if (laidOut) {
                laidOut = false;
                thread = threadId == 0 ? null : findShown(decor, threadId);
            }
            final boolean corrected = thread != null && correctInsets(thread);
            hideNavigationBar(thread != null && isInFront(thread));
            // The views are laid out again before anything in the wrong place is drawn.
            return !corrected;
        } catch (Throwable ex) {
            failed = true;
            Logger.printException(() -> "Chat layout: disabled after a failure", ex);
            return true;
        }
    }

    private boolean correctInsets(View chat) {
        WindowInsets insets = decor.getRootWindowInsets();
        View screen = screenOf(chat);
        if (insets == null || screen == null) return false;
        Integer count = corrections.get(screen);
        if (count != null && count >= MAX_CORRECTIONS) return false;

        Insets bars = insets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        boolean corrected = removeSecondStatusBar(screen, bars.top);
        // While the keyboard is open or opens, the message box is moved up by the keyboard.
        if (!insets.isVisible(WindowInsets.Type.ime())) {
            corrected |= addNavigationBar(screen, bars.bottom);
        }
        if (corrected) corrections.put(screen, count == null ? 1 : count + 1);
        return corrected;
    }

    /**
     * Takes out the space for the status bar if both the screen of the chat and a container around it have it. The
     * inner one goes, since the containers are also used by the other screens.
     */
    private boolean removeSecondStatusBar(View screen, int statusBar) {
        if (statusBar <= 0) return false;
        View inner = null;
        int found = 0;
        for (View view = screen; view != null && view != decor; view = parentOf(view)) {
            if (view.getPaddingTop() != statusBar && topMargin(view) != statusBar) continue;
            if (inner == null) inner = view;
            found++;
        }
        if (found < 2) return false;
        screen.getLocationInWindow(location);
        if (location[1] + screen.getPaddingTop() < 2 * statusBar) return false;

        if (inner.getPaddingTop() == statusBar) {
            inner.setPadding(inner.getPaddingLeft(), 0, inner.getPaddingRight(), inner.getPaddingBottom());
        } else {
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) inner.getLayoutParams();
            params.topMargin = 0;
            inner.setLayoutParams(params);
        }
        Logger.printDebug(() -> "Chat layout: second status bar space removed");
        return true;
    }

    /**
     * Leaves out the navigation bar of the system below the chat if the message box is over it, the same way as
     * Instagram does it for the chats it opens over the messages.
     */
    private boolean addNavigationBar(View screen, int navigationBar) {
        if (navigationBar <= 0) return false;
        Integer added = bottomPaddings.get(screen);
        // Still over the navigation bar with the space: something else moves the message box.
        if (added != null && screen.getPaddingBottom() == added) return false;
        View box = messageBoxId == 0 ? null : findShown(screen, messageBoxId);
        if (box == null || box.getHeight() <= 0) return false;

        final float density = decor.getResources().getDisplayMetrics().density;
        if (messageBoxBottom(box, screen) <= decor.getHeight() - navigationBar + Math.round(density)) return false;

        final int padding = screen.getPaddingBottom() + navigationBar;
        bottomPaddings.put(screen, padding);
        screen.setPadding(screen.getPaddingLeft(), screen.getPaddingTop(), screen.getPaddingRight(), padding);
        Logger.printDebug(() -> "Chat layout: space for the system navigation bar added");
        return true;
    }

    /**
     * @return The bottom of the pill around the text of the message box, in the window.
     */
    private int messageBoxBottom(View box, View screen) {
        final int maxHeight = box.getHeight()
                + Math.round(MESSAGE_BOX_EXTRA_DP * decor.getResources().getDisplayMetrics().density);
        int bottom = 0;
        for (View view = box; view != null && view != screen && view.getHeight() <= maxHeight; view = parentOf(view)) {
            view.getLocationInWindow(location);
            bottom = Math.max(bottom, location[1] + view.getHeight() - view.getPaddingBottom());
        }
        return bottom;
    }

    /**
     * Moves the navigation bar of Instagram off the screen while a chat is shown. Its visibility stays as Instagram
     * set it, so the bar is where Instagram expects it as soon as the chat is closed.
     */
    private void hideNavigationBar(boolean hide) {
        if (!hide) {
            if (movedBar != null) {
                movedBar.setTranslationX(0);
                movedBar = null;
            }
            return;
        }
        View bar = movedBar != null && movedBar.isAttachedToWindow() ? movedBar
                : navigationBarId == 0 ? null : decor.findViewById(navigationBarId);
        if (bar == null || !bar.isShown()) return;
        final float away = decor.getWidth() * 2f;
        if (bar.getTranslationX() == away) return;
        movedBar = bar;
        bar.setTranslationX(away);
        Logger.printDebug(() -> "Chat layout: navigation bar hidden over a chat");
    }

    /**
     * @return If the chat is on the screen and no other screen covers it. A chat can stay in the messages tab while
     *         another tab is shown.
     */
    private boolean isInFront(View chat) {
        if (!chat.isAttachedToWindow() || !chat.isShown() || chat.getWidth() <= 0) return false;
        chat.getLocationInWindow(location);
        final int x = location[0] + chat.getWidth() / 2;
        final int y = location[1] + chat.getHeight() / 2;
        // Halfway through a swipe back or a change of tabs, the chat no longer counts.
        if (x < 0 || x >= decor.getWidth() || y < 0 || y >= decor.getHeight()) return false;

        for (View view = chat; parentOf(view) instanceof ViewGroup parent; view = parent) {
            final int index = parent.indexOfChild(view);
            for (int i = 0, count = parent.getChildCount(); i < count; i++) {
                View other = parent.getChildAt(i);
                if (other == view) continue;
                final boolean above = i > index ? other.getZ() >= view.getZ() : other.getZ() > view.getZ();
                if (above && covers(other, x, y)) return false;
            }
        }
        return true;
    }

    /**
     * @return If the view draws an opaque background at a place of the window.
     */
    private boolean covers(View view, int x, int y) {
        if (view.getVisibility() != View.VISIBLE || view.getAlpha() < 1f || !contains(view, x, y)) return false;
        if (view.getBackground() instanceof ColorDrawable color && Color.alpha(color.getColor()) == 0xFF) return true;
        if (view instanceof ViewGroup group) {
            for (int i = 0, count = group.getChildCount(); i < count; i++) {
                if (covers(group.getChildAt(i), x, y)) return true;
            }
        }
        return false;
    }

    private boolean contains(View view, int x, int y) {
        view.getLocationInWindow(location);
        return x >= location[0] && x < location[0] + view.getWidth()
                && y >= location[1] && y < location[1] + view.getHeight();
    }

    /**
     * @return The view of the screen the chat belongs to: the child of the container Instagram shows it in.
     */
    @Nullable
    private View screenOf(View chat) {
        View view = chat;
        for (View parent = parentOf(view); parent != null; parent = parentOf(view)) {
            for (int host : hostIds) {
                if (host != 0 && parent.getId() == host) return view;
            }
            view = parent;
        }
        return null;
    }

    /**
     * @return The last visible view with the id: the one of the screen that was opened last.
     */
    @Nullable
    private static View findShown(View view, int id) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (view.getId() == id) return view;
        if (view instanceof ViewGroup group) {
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View found = findShown(group.getChildAt(i), id);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static int topMargin(View view) {
        return view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams params ? params.topMargin : 0;
    }

    @Nullable
    private static View parentOf(View view) {
        ViewParent parent = view.getParent();
        return parent instanceof View ? (View) parent : null;
    }
}
