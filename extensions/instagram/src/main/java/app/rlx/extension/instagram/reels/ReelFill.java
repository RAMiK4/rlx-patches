/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.reels;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.OrientationEventListener;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewPropertyAnimator;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;

/**
 * Fill the screen: enlarges the video of a reel until it covers the whole screen, also behind the status bar and the
 * comment box ({@link ReelScreen}), so the bars above and below a 9:16 video are gone and its sides are cut instead.
 * Instagram gives a video the height that fits its width, so the view of the video is scaled, together with the cover
 * image and nothing else.
 * <p>
 * The button turns it on for the reel on the screen and, unless the setting is off, for the next ones until the app is
 * closed. The next ones are filled only if they are upright: of a wide video nearly nothing would be left.
 * <p>
 * A wide video is turned to the side instead, so that it is seen as a whole with the phone held sideways, and turns
 * around with the phone ({@link Turn}). Instagram itself stays upright, as its pages are not made for anything else.
 * <p>
 * Everything here runs on the main thread, except {@link #onVideoLayout(View)}.
 */
@SuppressWarnings("unused")
public final class ReelFill {

    /** Width by height of the widest video that is filled without a tap on its own button (9:16 is 0.56). */
    private static final float UPRIGHT_MAX_ASPECT = 0.7f;
    /** Width by height from which a video is turned to the side (4:3 is 1.33). */
    private static final float WIDE_MIN_ASPECT = 1.2f;
    /** Below this the video covers the screen already. */
    private static final float MIN_SCALE = 1.01f;
    /** How much smaller than its page the area of the video can be, for bars at the top or the bottom of the page. */
    private static final float MIN_AREA = 0.9f;
    private static final int TOLERANCE_PX = 4;
    private static final long ANIMATION_MS = 220;

    private static final String PAGER_CLASS = "androidx.viewpager2.widget.ViewPager2";
    private static final String PAGER_ID = "clips_viewer_view_pager";
    private static final String VIDEO_AREA_ID = "clips_single_media_component";

    /** The videos on the screen or close to it, of Reels and of everything else. */
    private static final Set<Video> VIDEOS = new LinkedHashSet<>();
    /** The icons of the button, which show if the video is filled. */
    private static final Set<Drawable> ICONS = Collections.newSetFromMap(new WeakHashMap<>());

    /** Fill every upright reel. Not saved, so it ends with the app. */
    private static boolean fillReels;
    /** If the videos get a view that can be turned, once that was asked. */
    @Nullable
    @VisibleForTesting
    static volatile Boolean canTurn;

    private static int pagerId;
    private static int videoAreaId;

    private ReelFill() {
    }

    /**
     * Injection point. Any thread, as Litho also makes views in the background.
     *
     * @param layout The new layout around the video of a post or a reel.
     */
    public static void onVideoLayout(View layout) {
        Video video = new Video(layout);
        layout.addOnAttachStateChangeListener(video);
        layout.addOnLayoutChangeListener(video);
    }

    /**
     * Injection point: Instagram shows a video with a SurfaceView or with a TextureView. Only the second kind can be
     * turned to the side: the picture of the other one is squeezed into its upright bounds instead. A video of the feed
     * goes on in Reels with the view it has, so this is also for the feed.
     *
     * @param module  The screen the video was made for, such as <i>clips_viewer_clips_tab</i>.
     * @param surface What Instagram wants.
     */
    public static boolean useSurface(boolean surface, String module) {
        if (!surface || module == null
                || !module.startsWith("clips_viewer") && !module.startsWith("feed_")
                && !module.equals("single_media_feed")) return surface;
        try {
            // Instagram asks more than once for the same video, and the answer has to stay the same.
            if (canTurn == null) canTurn = SharedPref.getBooleanPref(ReelButtons.FILL_BUTTON);
            return !canTurn;
        } catch (Exception ex) {
            Logger.printException(() -> "Could not choose the view of the video", ex);
            return surface;
        }
    }

    private static boolean hasSurface(View view) {
        if (view instanceof SurfaceView) return true;
        if (!(view instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0, count = group.getChildCount(); i < count; i++) {
            if (hasSurface(group.getChildAt(i))) return true;
        }
        return false;
    }

    /** The window of the video that is turned to the side, or null. */
    @Nullable
    static Window turnedWindow() {
        for (Video video : VIDEOS) {
            if (!video.isTurned()) continue;
            Context context = video.layout.getContext();
            while (context instanceof ContextWrapper && !(context instanceof Activity)) {
                context = ((ContextWrapper) context).getBaseContext();
            }
            if (context instanceof Activity) return ((Activity) context).getWindow();
        }
        return null;
    }

    /** How far the video on the screen is turned, in degrees: 0, 90 or -90. */
    public static int turned() {
        for (Video video : VIDEOS) {
            if (video.isTurned()) return Turn.degrees;
        }
        return 0;
    }

    /** Everything else is on the screen again, so the video is upright too. */
    static void endTurned() {
        for (Video video : new ArrayList<>(VIDEOS)) {
            if (!video.isTurned()) continue;
            video.setTapped(false);
            video.update(true);
        }
    }

    /**
     * Which way a wide video is turned: its top is where the top of the phone is held sideways. Also when the rotation
     * of the screen is locked, as the button was tapped for it.
     */
    private static final class Turn extends OrientationEventListener {
        /** To the right, for a phone that is held with its upper end to the left. */
        static int degrees = 90;
        /** Set while a video is turned. */
        @Nullable
        private static Turn current;

        private static final int TOLERANCE = 50;

        private Turn(Context context) {
            super(context);
        }

        static void follow(View view) {
            boolean needed = turned() != 0;
            if (needed == (current != null)) return;
            if (needed) {
                current = new Turn(view.getContext().getApplicationContext());
                current.enable();
            } else {
                current.disable();
                current = null;
            }
        }

        static int degrees(int orientation, int before) {
            if (orientation == ORIENTATION_UNKNOWN) return before;
            if (Math.abs(orientation - 270) <= TOLERANCE) return 90;
            if (Math.abs(orientation - 90) <= TOLERANCE) return -90;
            return before;
        }

        @Override
        public void onOrientationChanged(int orientation) {
            int now = degrees(orientation, degrees);
            if (now == degrees) return;
            degrees = now;
            for (Video video : new ArrayList<>(VIDEOS)) {
                if (video.isTurned()) video.update(true);
            }
        }
    }

    /**
     * The tap on the button.
     *
     * @return If the video is turned to the side now.
     */
    static boolean toggle(@Nullable View button) {
        Video video = find(button);
        if (video == null) {
            Utils.showToastShort(str("piko_rlx_reel_fill_none"));
            return false;
        }

        if (video.isWide()) {
            if (!video.isTurned() && hasSurface(video.layout)) {
                Utils.showToastShort(str("piko_rlx_reel_fill_restart"));
                return false;
            }
            // The other reels stay as they are.
            video.setTapped(!video.isTurned());
            video.update(true);
            return video.isTurned();
        }

        if (video.isFilled()) {
            fillReels = false;
            for (Video tapped : VIDEOS) tapped.setTapped(false);
        } else {
            fillReels = SharedPref.getBooleanPref(ReelButtons.FILL_NEXT_REELS);
            video.setTapped(true);
        }
        video.update(true);
        for (Video other : new ArrayList<>(VIDEOS)) {
            if (other != video) other.update(false);
        }

        if (video.tapped && !video.isFilled()) {
            video.setTapped(false);
            Utils.showToastShort(str("piko_rlx_reel_fill_done"));
        }
        return false;
    }

    /**
     * @return If the video of the reel with this icon is filled.
     */
    static boolean isFilledBehind(Drawable icon) {
        ICONS.add(icon);
        Drawable.Callback callback = icon.getCallback();
        while (callback instanceof Drawable) callback = ((Drawable) callback).getCallback();
        if (!(callback instanceof View)) return false;
        Video video = find((View) callback);
        return video != null && video.isFilled();
    }

    /**
     * @return The video of the reel this view belongs to, or null.
     */
    @Nullable
    private static Video find(@Nullable View view) {
        List<View> path = view == null || VIDEOS.isEmpty() ? null : pathInPage(view);
        if (path == null) return null;
        View page = path.get(path.size() - 1);

        Video found = null;
        for (Video video : VIDEOS) {
            List<View> videoPath = video.layout.isShown() ? pathInPage(video.layout) : null;
            if (videoPath == null || videoPath.get(videoPath.size() - 1) != page) continue;
            if (found == null || area(video.layout) > area(found.layout)) found = video;
        }
        return found;
    }

    private static int area(View view) {
        return view.getWidth() * view.getHeight();
    }

    /**
     * @return The view and its parents up to the page of its reel, or null outside of Reels.
     */
    @Nullable
    private static List<View> pathInPage(View view) {
        if (pagerId == 0) {
            pagerId = ResourceUtils.getIdentifier(ResourceType.ID, PAGER_ID);
            videoAreaId = ResourceUtils.getIdentifier(ResourceType.ID, VIDEO_AREA_ID);
        }

        List<View> path = new ArrayList<>();
        path.add(view);
        for (ViewParent parent = view.getParent(); parent instanceof View; parent = parent.getParent()) {
            View next = (View) parent;
            // The pager holds a list, the list holds the pages.
            if (next.getId() == pagerId && isPager(next)) {
                path.remove(path.size() - 1);
                return path.isEmpty() ? null : path;
            }
            path.add(next);
        }
        return null;
    }

    private static boolean isPager(View view) {
        for (Class<?> type = view.getClass(); type != null; type = type.getSuperclass()) {
            if (PAGER_CLASS.equals(type.getName())) return true;
        }
        return false;
    }

    /**
     * The scale of a video that covers the screen, and the point it is scaled around. The video does not have to be in
     * the middle, so the point is the one that brings its center there without moving the view.
     */
    static final class Fit {
        final float scale;
        final float pivotX;
        final float pivotY;
        /** Only for a video that is turned to the side. */
        int degrees;
        float moveX;
        float moveY;

        private Fit(float scale, float pivotX, float pivotY) {
            this.scale = scale;
            this.pivotX = pivotX;
            this.pivotY = pivotY;
        }

        /** The whole video, turned to the side in the middle of the screen. */
        @Nullable
        static Fit turned(Rect video, int width, int height, int degrees) {
            if (video.isEmpty() || width <= 0 || height <= 0) return null;
            // Around its own center, so that it can turn around there.
            Fit fit = new Fit(Math.min((float) height / video.width(), (float) width / video.height()),
                    video.exactCenterX(), video.exactCenterY());
            fit.degrees = degrees;
            fit.moveX = width / 2f - video.exactCenterX();
            fit.moveY = height / 2f - video.exactCenterY();
            return fit;
        }

        /**
         * @param video Bounds of the video on the screen.
         * @return Null if the video covers the screen already, or if something else made it smaller than the screen
         * in both directions, such as a panel over the reel.
         */
        @Nullable
        static Fit of(Rect video, int width, int height) {
            if (video.isEmpty() || width <= 0 || height <= 0) return null;
            if (video.width() < width - TOLERANCE_PX && video.height() < height - TOLERANCE_PX) return null;
            float scale = Math.max((float) width / video.width(), (float) height / video.height());
            if (scale < MIN_SCALE) return null;
            return new Fit(scale,
                    (width / 2f - scale * video.exactCenterX()) / (1 - scale),
                    (height / 2f - scale * video.exactCenterY()) / (1 - scale));
        }
    }

    static final class Video implements View.OnAttachStateChangeListener, View.OnLayoutChangeListener,
            ViewTreeObserver.OnScrollChangedListener {

        final View layout;
        /** The button of this reel was tapped, which ends when the reel leaves the screen. */
        boolean tapped;

        /** The view that is scaled, null if the video is not filled. */
        @Nullable
        private View target;
        private float scale;
        private float moveX;
        private float moveY;
        /** How the target is turned, 0 if it is only enlarged. */
        private int degrees;
        /** The layouts between the target and the page that would cut the video at its old size. */
        private final List<ViewGroup> unclipped = new ArrayList<>();
        /** The screen around the page, null while the video does not leave the page. */
        @Nullable
        private ReelScreen screen;
        /** The page, the area of the video and the target: they can move or grow without a new layout of the video. */
        private final List<View> watched = new ArrayList<>();

        Video(View layout) {
            this.layout = layout;
        }

        boolean isFilled() {
            return target != null;
        }

        boolean isWide() {
            return layout.getWidth() >= layout.getHeight() * WIDE_MIN_ASPECT;
        }

        boolean isTurned() {
            return target != null && degrees != 0;
        }

        void setTapped(boolean tapped) {
            if (this.tapped == tapped) return;
            this.tapped = tapped;
            ViewTreeObserver observer = layout.getViewTreeObserver();
            if (tapped) {
                observer.addOnScrollChangedListener(this);
            } else if (observer.isAlive()) {
                observer.removeOnScrollChangedListener(this);
            }
        }

        @Override
        public void onViewAttachedToWindow(View view) {
            VIDEOS.add(this);
            update(false);
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            // The views are used again for other reels.
            VIDEOS.remove(this);
            setTapped(false);
            watch();
            View old = target;
            clear(false);
            release();
            // A new layout can take the place of this one inside the same view before this one is gone.
            for (Video other : new ArrayList<>(VIDEOS)) {
                if (old != null && other.target == old) other.update(false);
            }
        }

        @Override
        public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                   int oldLeft, int oldTop, int oldRight, int oldBottom) {
            update(false);
        }

        @Override
        public void onScrollChanged() {
            List<View> path = pathInPage(layout);
            if (path == null || isAway(path.get(path.size() - 1))) {
                setTapped(false);
                update(false);
            }
        }

        private static boolean isAway(View page) {
            return page.getBottom() <= 0 || page.getTop() >= ((View) page.getParent()).getHeight()
                    || !page.getGlobalVisibleRect(new Rect());
        }

        void update(boolean animate) {
            try {
                boolean fillAll = fillReels && SharedPref.getBooleanPref(ReelButtons.FILL_NEXT_REELS);
                List<View> path = tapped || fillAll ? pathInPage(layout) : null;
                boolean upright = layout.getWidth() <= layout.getHeight() * UPRIGHT_MAX_ASPECT;
                if (path == null || !(tapped || upright)) {
                    watch();
                    clear(animate);
                } else if (!fill(path, animate)) {
                    clear(animate);
                }
            } catch (Exception ex) {
                Logger.printException(() -> "Could not fill the reel", ex);
            }
        }

        /**
         * @param path The layout of the video and its parents up to the page.
         */
        private boolean fill(List<View> path, boolean animate) {
            int last = path.size() - 1;
            View page = path.get(last);
            int areaIndex = -1;
            for (int i = 1; i <= last && videoAreaId != 0; i++) {
                if (path.get(i).getId() == videoAreaId) areaIndex = i;
            }

            // Normally the layout of the video area is as high as the page and holds only the video. Where it is
            // smaller, as on very tall screens, it is enlarged itself.
            int targetIndex;
            if (areaIndex > 0 && path.get(areaIndex).getHeight() >= page.getHeight() * MIN_AREA) {
                targetIndex = areaIndex - 1;
            } else {
                targetIndex = Math.max(areaIndex, 0);
                while (areaIndex < 0 && targetIndex + 1 < last
                        && hasSizeOf(path.get(targetIndex + 1), layout)) targetIndex++;
                areaIndex = last;
            }
            if (targetIndex >= areaIndex) return false;

            watch(page, path.get(areaIndex), path.get(targetIndex));
            Rect video = new Rect(0, 0, layout.getWidth(), layout.getHeight());
            int targetLeft = 0;
            int targetTop = 0;
            for (int i = 0; i < last; i++) {
                View view = path.get(i);
                View parent = path.get(i + 1);
                int x = view.getLeft() - parent.getScrollX();
                int y = view.getTop() - parent.getScrollY();
                video.offset(x, y);
                if (i >= targetIndex) {
                    targetLeft += x;
                    targetTop += y;
                }
            }

            ReelScreen around = ReelScreen.around(page);
            video.offset(0, around.above());
            int height = around.above() + page.getHeight() + around.below();
            Fit fit = tapped && isWide() ? Fit.turned(video, page.getWidth(), height, Turn.degrees)
                    : Fit.of(video, page.getWidth(), height);
            if (fit == null) return false;
            apply(path, targetIndex, fit, fit.pivotX - targetLeft, fit.pivotY - around.above() - targetTop, animate);
            if (screen != around) {
                if (screen != null) screen.close(this);
                screen = around;
                screen.open(this);
            }
            return true;
        }

        private void apply(List<View> path, int targetIndex, Fit fit, float pivotX, float pivotY, boolean animate) {
            View view = path.get(targetIndex);
            if (target != view) {
                clear(false);
                target = view;
                refreshIcons();
            } else if (scale == fit.scale && degrees == fit.degrees && view.getPivotX() == pivotX
                    && view.getPivotY() == pivotY && view.getScaleX() != 1
                    && (degrees == 0 || moveX == fit.moveX && moveY == fit.moveY)) {
                return;
            }

            restoreClipping();
            for (int i = targetIndex + 2; i < path.size(); i++) {
                ViewGroup parent = (ViewGroup) path.get(i);
                if (parent.getClipChildren()) {
                    parent.setClipChildren(false);
                    unclipped.add(parent);
                }
            }

            scale = fit.scale;
            view.animate().cancel();
            view.setPivotX(pivotX);
            view.setPivotY(pivotY);
            boolean turn = degrees != 0 || fit.degrees != 0;
            degrees = fit.degrees;
            moveX = fit.moveX;
            moveY = fit.moveY;
            // The page grows while everything else goes away.
            if (animate || turn) {
                ViewPropertyAnimator animator = view.animate().scaleX(scale).scaleY(scale)
                        .setDuration(ANIMATION_MS).setInterpolator(new DecelerateInterpolator());
                if (turn) animator.rotation(degrees).translationX(moveX).translationY(moveY);
            } else {
                view.setScaleX(scale);
                view.setScaleY(scale);
            }
            Turn.follow(view);
        }

        private void clear(boolean animate) {
            View view = target;
            if (view == null) return;
            target = null;
            boolean turned = degrees != 0;
            degrees = 0;
            refreshIcons();
            Turn.follow(view);

            view.animate().cancel();
            if (animate) {
                ViewPropertyAnimator animator = view.animate().scaleX(1).scaleY(1).setDuration(ANIMATION_MS)
                        .setInterpolator(new DecelerateInterpolator()).withEndAction(() -> {
                            resetPivot(view);
                            // Not before, as the video is still larger than its page.
                            if (target == null) release();
                        });
                if (turned) animator.rotation(0).translationX(0).translationY(0);
            } else {
                view.setScaleX(1);
                view.setScaleY(1);
                // An animation back may have been stopped here.
                view.setRotation(0);
                if (turned) {
                    view.setTranslationX(0);
                    view.setTranslationY(0);
                }
                resetPivot(view);
                release();
            }
        }

        /** The layouts around the video cut it off again. */
        private void release() {
            restoreClipping();
            if (screen != null) screen.close(this);
            screen = null;
        }

        private void watch(View... views) {
            for (View view : watched) {
                if (view != layout) view.removeOnLayoutChangeListener(this);
            }
            watched.clear();
            for (View view : views) {
                if (view != layout) view.addOnLayoutChangeListener(this);
                watched.add(view);
            }
        }

        private void restoreClipping() {
            for (ViewGroup parent : unclipped) parent.setClipChildren(true);
            unclipped.clear();
        }

        private static void resetPivot(View view) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                view.resetPivot();
            } else {
                view.setPivotX(view.getWidth() / 2f);
                view.setPivotY(view.getHeight() / 2f);
            }
        }

        private static boolean hasSizeOf(View view, View other) {
            return Math.abs(view.getWidth() - other.getWidth()) <= TOLERANCE_PX
                    && Math.abs(view.getHeight() - other.getHeight()) <= TOLERANCE_PX;
        }

        private static void refreshIcons() {
            for (Drawable icon : new ArrayList<>(ICONS)) icon.invalidateSelf();
        }
    }
}
