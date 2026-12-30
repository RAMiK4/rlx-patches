/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.reels;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;

/**
 * The screen around the pages of Reels. The pages begin below the status bar and end above the comment box or the
 * navigation bar of the system, so a video can only cover the whole screen if it leaves its page.
 * <p>
 * While a video is filled, the layouts around the pages do not cut them off, each page is cut where the next one
 * begins, as if the pages were as high as the screen, and the video shines through the bars above and below. The title
 * bar loses the shade behind it, which would begin with an edge below the one on the status bar. Everything is put back
 * when the last filled video is gone.
 */
final class ReelScreen implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {

    /** With more space around the pages than this part of their height, something else is on the screen too. */
    private static final float MAX_SPACE = 0.3f;
    private static final int TOLERANCE_PX = 4;
    /** The shade on the status bar, as the one of Instagram. */
    private static final int TOP_SHADE_ALPHA = 0x66;
    /**
     * What is left of the background of the bars below the pages: as dark as the shade of Instagram is at the lower end
     * of a page, so there is no edge. The comment box has a background of its own.
     */
    private static final int BOTTOM_SHADE_ALPHA = 0x36;

    private static final String REELS_ID = "root_clips_layout";
    /** Holds the comment box and other bars below the pages. */
    private static final String BARS_ID = "clips_footer_mask_container";
    private static final String COMMENT_BOX_ID = "comment_composer_inner_layout";
    private static final String NAVIGATION_BAR_ID = "tab_bar";
    /** Over the pages, with a shade as its background. */
    private static final String TITLE_BAR_ID = "clips_viewer_action_bar";

    private static int reelsId;
    private static int barsId;
    private static int commentBoxId;
    private static int navigationBarId;
    private static int titleBarId;

    /** The screens with a filled video, by the list of the pages. */
    private static final Map<View, ReelScreen> OPEN = new HashMap<>();

    /** A layout that cuts its children off. */
    private static final class Clipping {
        final ViewGroup layout;
        final boolean children;
        final boolean padding;

        Clipping(ViewGroup layout) {
            this.layout = layout;
            children = layout.getClipChildren();
            padding = layout.getClipToPadding();
        }

        void remove() {
            if (layout.getClipChildren()) layout.setClipChildren(false);
            if (layout.getClipToPadding()) layout.setClipToPadding(false);
        }

        void restore() {
            layout.setClipChildren(children);
            layout.setClipToPadding(padding);
        }
    }

    /** The background of a bar, and how opaque it was. */
    private static final class Background {
        final Drawable drawable;
        final int alpha;
        /** What was set last, and what the drawable made of it, which can be a bit less. */
        private int wanted = -1;
        private int result;

        Background(Drawable drawable) {
            this.drawable = drawable;
            alpha = drawable.getAlpha();
        }

        void setAlpha(int newAlpha) {
            if (wanted == newAlpha && drawable.getAlpha() == result) return;
            drawable.setAlpha(newAlpha);
            wanted = newAlpha;
            result = drawable.getAlpha();
        }
    }

    /** Holds the pages. */
    private final ViewGroup list;
    /** The whole screen of Reels with its bars. */
    private View reels;
    /** The navigation bar of Instagram. */
    @Nullable
    private final View navigationBar;
    private final Set<ReelFill.Video> videos = new LinkedHashSet<>();
    private final List<Clipping> clippings = new ArrayList<>();
    private final Map<View, Rect> pages = new HashMap<>();
    /** Views of Reels by their ID, which are needed for every frame. */
    private final Map<Integer, View> found = new HashMap<>();
    private final Map<View, Background> backgrounds = new HashMap<>();
    @Nullable
    private Window window;
    /** Colors of the bars of the system, null while they are not changed. */
    @Nullable
    private Integer statusBarColor;
    @Nullable
    private Integer navigationBarColor;

    /** The shade on the status bar, and the layout it is drawn on. */
    @Nullable
    private GradientDrawable shade;
    @Nullable
    private ViewGroup shaded;

    /** From the edges of the pages to the edges of the screen. */
    private int above;
    private int below;

    private ReelScreen(ViewGroup list) {
        if (reelsId == 0) {
            reelsId = id(REELS_ID);
            barsId = id(BARS_ID);
            commentBoxId = id(COMMENT_BOX_ID);
            navigationBarId = id(NAVIGATION_BAR_ID);
            titleBarId = id(TITLE_BAR_ID);
        }
        this.list = list;
        navigationBar = list.getRootView().findViewById(navigationBarId);
        measure();
    }

    /**
     * @param page A page of Reels.
     */
    static ReelScreen around(View page) {
        ViewGroup list = (ViewGroup) page.getParent();
        ReelScreen open = OPEN.get(list);
        return open == null ? new ReelScreen(list) : open;
    }

    int above() {
        return above;
    }

    int below() {
        return below;
    }

    /**
     * @return If the space around the pages is not the same as before.
     */
    private boolean measure() {
        View root = list;
        reels = list;
        for (ViewParent parent = root.getParent(); parent instanceof View; parent = root.getParent()) {
            root = (View) parent;
            if (root.getId() == reelsId) reels = root;
        }

        int top = ReelProgressBar.top(list, root);
        int bottom = root.getHeight();
        // Normally Reels end above the navigation bar of Instagram, which stays as it is. A floating one is over them.
        View bar = navigationBar;
        if (bar != null && bar.isShown() && bar.getHeight() > 0 && bar.getRootView() == root) {
            int barTop = ReelProgressBar.top(bar, root);
            if (ReelProgressBar.top(reels, root) + reels.getHeight() <= barTop + TOLERANCE_PX) bottom = barTop;
        }

        int newAbove = Math.max(0, top);
        int newBelow = Math.max(0, bottom - top - list.getHeight());
        if (newAbove + newBelow > list.getHeight() * MAX_SPACE
                || Math.abs(root.getWidth() - list.getWidth()) > TOLERANCE_PX) {
            newAbove = 0;
            newBelow = 0;
        }
        if (above == newAbove && below == newBelow) return false;
        above = newAbove;
        below = newBelow;
        return true;
    }

    private static int id(String name) {
        return ResourceUtils.getIdentifier(ResourceType.ID, name);
    }

    /** A video leaves its page. */
    void open(ReelFill.Video video) {
        if (!videos.add(video) || videos.size() > 1) return;
        OPEN.put(list, this);
        window = window(list.getContext());
        list.addOnAttachStateChangeListener(this);
        list.getViewTreeObserver().addOnPreDrawListener(this);
        openLayouts();
    }

    /** A video is back in its page. */
    void close(ReelFill.Video video) {
        if (!videos.remove(video) || !videos.isEmpty()) return;
        close();
    }

    private void close() {
        videos.clear();
        if (OPEN.get(list) != this) return;
        OPEN.remove(list);
        list.removeOnAttachStateChangeListener(this);
        list.getViewTreeObserver().removeOnPreDrawListener(this);

        restoreLayouts();
        for (Map.Entry<View, Background> entry : backgrounds.entrySet()) {
            Background background = entry.getValue();
            if (entry.getKey().getBackground() == background.drawable) {
                background.drawable.setAlpha(background.alpha);
            }
        }
        backgrounds.clear();
        if (window != null) {
            if (statusBarColor != null && window.getStatusBarColor() == Color.TRANSPARENT) {
                window.setStatusBarColor(statusBarColor);
            }
            if (navigationBarColor != null && window.getNavigationBarColor() == Color.TRANSPARENT) {
                window.setNavigationBarColor(navigationBarColor);
            }
        }
        statusBarColor = null;
        navigationBarColor = null;
    }

    @Override
    public void onViewAttachedToWindow(@NonNull View view) {
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull View view) {
        close();
    }

    /** Instagram changes some of this itself, and the pages move, so it is checked before every frame. */
    @Override
    public boolean onPreDraw() {
        try {
            if (measure()) {
                restoreLayouts();
                for (ReelFill.Video video : new ArrayList<>(videos)) video.update(false);
            }
            if (!videos.isEmpty()) openLayouts();
        } catch (Exception ex) {
            Logger.printException(() -> "Could not open the screen around the reel", ex);
        }
        return true;
    }

    private void openLayouts() {
        if (above == 0 && below == 0) return;
        if (clippings.isEmpty()) findClippings();
        for (Clipping clipping : clippings) clipping.remove();
        clipPages();
        clearBars();
        drawShade();
    }

    private void restoreLayouts() {
        if (shaded != null) shaded.getOverlay().remove(shade);
        shaded = null;
        for (Clipping clipping : clippings) clipping.restore();
        clippings.clear();
        for (View page : pages.keySet()) page.setClipBounds(null);
        pages.clear();
    }

    /** The layouts from the list of the pages up to the first one that is as high as the screen. */
    private void findClippings() {
        int top = 0;
        for (View view = list; view instanceof ViewGroup; view = (View) view.getParent()) {
            clippings.add(new Clipping((ViewGroup) view));
            if (top >= above && view.getHeight() - top - list.getHeight() >= below) return;
            if (!(view.getParent() instanceof View)) return;
            top += view.getTop() - ((View) view.getParent()).getScrollY();
        }
    }

    /** Cuts every page where the next one begins. */
    private void clipPages() {
        int count = list.getChildCount();
        for (int i = 0; i < count; i++) {
            View page = list.getChildAt(i);
            float top = page.getTop() + page.getTranslationY();
            Rect clip = new Rect(0, Math.round(edge(top) - top),
                    page.getWidth(), Math.round(edge(top + page.getHeight()) - top));
            if (clip.equals(pages.put(page, clip))) continue;
            page.setClipBounds(clip);
        }

        for (Iterator<View> old = pages.keySet().iterator(); old.hasNext(); ) {
            View page = old.next();
            if (page.getParent() == list) continue;
            page.setClipBounds(null);
            old.remove();
        }
    }

    /**
     * @param edge Edge between two pages in the list: 0 if the lower page is on the screen, the height of the list if
     *             the upper one is.
     * @return Where one page ends and the other one begins on the screen.
     */
    private float edge(float edge) {
        int height = list.getHeight();
        if (height <= 0) return edge;
        float part = Math.max(0, Math.min(1, edge / height));
        return -above + part * (above + height + below);
    }

    @Nullable
    private View find(int id) {
        View view = found.get(id);
        if (view == null || !view.isAttachedToWindow()) {
            view = reels.findViewById(id);
            found.put(id, view);
        }
        return view;
    }

    private void clearBars() {
        if (above > 0) {
            View titleBar = find(titleBarId);
            if (titleBar != null) clearBackground(titleBar, 0);
        }
        if (below > 0) {
            View bars = find(barsId);
            if (bars instanceof ViewGroup) {
                ViewGroup container = (ViewGroup) bars;
                clearBackground(container, CleanScreen.isOn() ? 0 : BOTTOM_SHADE_ALPHA);
                for (int i = 0, count = container.getChildCount(); i < count; i++) {
                    View bar = container.getChildAt(i);
                    if (bar.getVisibility() == View.VISIBLE && bar.findViewById(commentBoxId) != null) {
                        clearBackground(bar, 0);
                    }
                }
            }
        }

        if (window == null) return;
        // Bars with a color are drawn over the video. Newer versions of Android have none.
        if (above > 0 && Color.alpha(window.getStatusBarColor()) != 0) {
            statusBarColor = window.getStatusBarColor();
            window.setStatusBarColor(Color.TRANSPARENT);
        }
        if (below > 0 && Color.alpha(window.getNavigationBarColor()) != 0) {
            navigationBarColor = window.getNavigationBarColor();
            window.setNavigationBarColor(Color.TRANSPARENT);
        }
    }

    private void clearBackground(View view, int alpha) {
        Drawable drawable = view.getBackground();
        if (drawable == null) return;
        Background background = backgrounds.get(view);
        if (background == null || background.drawable != drawable) {
            // Instagram can use the old one again.
            if (background != null) background.drawable.setAlpha(background.alpha);
            background = new Background(drawable.mutate());
            backgrounds.put(view, background);
        }
        background.setAlpha(Math.min(alpha, background.alpha));
    }

    /** Keeps the clock readable, as the status bar has no background of its own. */
    private void drawShade() {
        if (above == 0) return;
        ViewGroup layout = clippings.get(clippings.size() - 1).layout;
        if (shaded == null) {
            shade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{TOP_SHADE_ALPHA << 24, Color.TRANSPARENT});
            shaded = layout;
            layout.getOverlay().add(shade);
        }
        int bottom = ReelProgressBar.top(list, layout);
        Rect bounds = new Rect(0, bottom - above, layout.getWidth(), bottom);
        if (!bounds.equals(shade.getBounds())) shade.setBounds(bounds);
    }

    @Nullable
    private static Window window(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return ((Activity) context).getWindow();
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }
}
