/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.piko.glass;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableContainer;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CompoundButton;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

import app.morphe.extension.shared.Logger;

/**
 * A panel of a menu drawn as glass, from when it is attached to its window until it is detached.
 * <p>
 * Before every frame, the views behind the panel are recorded into a render node, which refers to the drawings of
 * the views, so it is fast. The node is blurred with a render effect, made more vivid, and drawn as the background
 * of the panel under a translucent tint of the panel color, a top highlight and a light edge, as the glass
 * navigation bar of Instagram. Backgrounds inside the panel with the panel color are hidden, so they do not cover
 * the glass. A panel whose background is not one opaque color, such as a sheet Instagram blurs itself,
 * keeps its look.
 * <p>
 * Shared by the glass menus of Instagram and X: each app gives the panel its setting.
 */
@RequiresApi(Build.VERSION_CODES.S)
public final class GlassPanel implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {

    /**
     * A bottom sheet, a view in the window of the activity. Its top corners are round, and the bottom corners
     * too if it does not reach the bottom of the screen.
     */
    public static final int KIND_SHEET = 0;
    /**
     * A context menu, a popup window over the window of the activity. All its corners are round.
     */
    public static final int KIND_POPUP = 1;
    /**
     * A dialog of Piko, such as the download options, a window over the window of the activity, which dims it.
     * All its corners are round.
     */
    public static final int KIND_DIALOG = 2;
    /**
     * The comment box at the bottom of Reels, a view in the window of the activity, drawn as a glass pill.
     */
    public static final int KIND_PILL = 3;
    /**
     * A bottom sheet in a window of its own over the window of the activity, such as a sheet of Piko in X, which
     * dims the activity. Its top corners are round, and the bottom corners too if it does not reach the bottom of
     * the screen.
     */
    public static final int KIND_WINDOW_SHEET = 4;
    /**
     * A view that fills a window of its own over the window of the activity, behind the content of that window, such
     * as a sheet of X drawn by Compose. It draws the window of the activity blurred, without a tint, a highlight, an
     * edge or round corners, so whatever is translucent in front of it looks like glass.
     */
    public static final int KIND_BACKDROP = 5;

    /** Blur radius of the content behind the panel, in dp, unless the app has a setting for it. */
    private static final int BLUR_DP = 24;
    /** Opacity of the panel color over the blurred content, in percent, unless the app has a setting for it. */
    private static final int TINT_OPACITY = 30;
    private static final float SATURATION = 1.7f;
    private static final float EDGE_WIDTH_DP = 1;
    /** Height of the highlight at the top of the panel. */
    private static final float SHEEN_DP = 32;
    /** Corner radius of a panel whose background gives none. */
    private static final float DEFAULT_SHEET_RADIUS_DP = 16;
    private static final float DEFAULT_POPUP_RADIUS_DP = 14;
    /** How much a background color may differ from the panel color, per channel, to be the panel color. */
    private static final int COLOR_TOLERANCE = 8;
    /** How often the views of the panel are checked for backgrounds with the panel color. */
    private static final long SCAN_INTERVAL_MS = 150;
    /** Time between copies of a video frame, about 15 frames a second. */
    private static final long SURFACE_COPY_INTERVAL_MS = 66;
    /** Failed copies in a row after which the last frame is dropped as stale. */
    private static final int SURFACE_STALE_FAILURES = 3;
    /** A button or pill inside the panel is at most this share of the width of the panel. */
    private static final float CHIP_MAX_WIDTH_RATIO = 0.9f;
    private static final float CHIP_MAX_HEIGHT_DP = 160;
    /** Largest difference between the color channels of a neutral color, such as a gray button. */
    private static final int CHIP_MAX_CHROMA = 24;
    /** Opacity of the color of a button or pill inside the panel. */
    private static final int CHIP_OPACITY = 0x8C;

    /** How many wrappers are unwrapped to find the color of a drawable. */
    private static final int MAX_DRAWABLE_DEPTH = 4;

    /**
     * Android 12.0 can keep showing the old blurred content after a node is recorded again,
     * until the node is given a new render effect.
     */
    private static final boolean RENEW_EFFECT_AFTER_RECORDING = Build.VERSION.SDK_INT == Build.VERSION_CODES.S;

    private static final PorterDuffColorFilter TRANSPARENT_FILTER =
            new PorterDuffColorFilter(Color.TRANSPARENT, PorterDuff.Mode.SRC);

    private static final String[] KIND_NAMES = {"sheet", "context menu", "dialog", "comment box", "window sheet", "backdrop"};

    /** Views drawn as glass, each keeps its panel as its attach listener. */
    private static final Set<View> panels = Collections.newSetFromMap(new WeakHashMap<>());

    /** getSurface() of each surface view class, or null if it has none. */
    private static final Map<Class<?>, Method> playerSurfaceMethods = new HashMap<>();

    private final View view;
    private final int kind;
    /** The setting of the app: if the glass is on. */
    private final BooleanSupplier enabled;
    /** The settings of the app for the look of the glass, and the values the glass is drawn with. */
    private final IntSupplier blur;
    private final IntSupplier tint;
    private int blurDp;
    private int tintPercent;
    private final float density;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final RenderNode node = new RenderNode("RlxGlassMenu");
    private final GlassDrawable glass;
    private final ColorMatrix backdropColors = new ColorMatrix();

    /** The background the app gave the panel, while the glass replaces it. */
    @Nullable
    private Drawable originalBackground;
    @Nullable
    private ViewOutlineProvider originalOutlineProvider;
    private boolean originalClipToOutline;
    /** Background color of the panel, opaque. */
    @ColorInt
    private int panelColor;
    private boolean dark;

    /** Drawables inside the panel hidden with a transparent color filter, and their own filter before. */
    private final Map<Drawable, ColorFilter> hiddenDrawables = new IdentityHashMap<>();
    private final Map<SurfaceView, SurfaceFrames> surfaceFrames = new WeakHashMap<>();
    /** Views inside the panel whose fading edge is turned off, and if it was the vertical one. */
    private final Map<View, Boolean> fadingEdges = new WeakHashMap<>();
    /** Buttons and pills inside the panel drawn as glass, and their own background. */
    private final Map<View, Drawable> chips = new WeakHashMap<>();
    private final List<SurfacePatch> surfaces = new ArrayList<>();

    /** The window of the activity behind a popup, while it is attached. */
    @Nullable
    private View app;
    private final ViewTreeObserver.OnDrawListener appDrawListener;
    @Nullable
    private WindowManager windowManager;

    private boolean laidOut = true;
    private final ViewTreeObserver.OnGlobalLayoutListener layoutListener = () -> laidOut = true;
    private long lastScan;
    private boolean redrawScheduled;
    private boolean loggedViews;

    private final int[] location = new int[2];
    private final int[] rootLocation = new int[2];
    private final Rect capture = new Rect();

    /**
     * Draws a panel as glass while {@code enabled} gives true, once for each view.
     */
    public static void apply(View view, int kind, BooleanSupplier enabled) {
        apply(view, kind, enabled, () -> BLUR_DP, () -> TINT_OPACITY);
    }

    /**
     * @param blur The blur radius, in dp. 0 shows the content behind the panel sharp.
     * @param tint The opacity of the panel color over the content, in percent.
     */
    public static void apply(View view, int kind, BooleanSupplier enabled, IntSupplier blur, IntSupplier tint) {
        if (panels.add(view)) {
            new GlassPanel(view, kind, enabled, blur, tint);
        }
    }

    private GlassPanel(View view, int kind, BooleanSupplier enabled, IntSupplier blur, IntSupplier tint) {
        this.view = view;
        this.kind = kind;
        this.enabled = enabled;
        this.blur = blur;
        this.tint = tint;
        blurDp = blur.getAsInt();
        tintPercent = tint.getAsInt();
        density = view.getResources().getDisplayMetrics().density;
        glass = new GlassDrawable();
        appDrawListener = view::postInvalidateOnAnimation;
        view.addOnAttachStateChangeListener(this);
        if (view.isAttachedToWindow()) {
            onViewAttachedToWindow(view);
        }
    }

    @Override
    public void onViewAttachedToWindow(@NonNull View attached) {
        try {
            windowManager = view.getContext().getSystemService(WindowManager.class);
            ViewTreeObserver observer = view.getViewTreeObserver();
            observer.addOnPreDrawListener(this);
            observer.addOnGlobalLayoutListener(layoutListener);
            if (isOwnWindow()) {
                app = activityWindowBehind(view);
                if (app != null) app.getViewTreeObserver().addOnDrawListener(appDrawListener);
            }
            laidOut = true;
            loggedViews = false;
        } catch (Throwable ex) {
            Logger.printException(() -> "Glass menus: attach failure", ex);
        }
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull View detached) {
        try {
            ViewTreeObserver observer = view.getViewTreeObserver();
            observer.removeOnPreDrawListener(this);
            observer.removeOnGlobalLayoutListener(layoutListener);
            if (app != null) {
                app.getViewTreeObserver().removeOnDrawListener(appDrawListener);
                app = null;
            }
            restore();
            surfaceFrames.clear();
            textureFrames.clear();
            textureCopyTimes.clear();
            surfaces.clear();
            windowManager = null;
        } catch (Throwable ex) {
            Logger.printException(() -> "Glass menus: detach failure", ex);
        }
    }

    /**
     * Gives the panel its own look back, also when the setting is turned off while the menu is shown.
     */
    private void restore() {
        for (Map.Entry<Drawable, ColorFilter> entry : hiddenDrawables.entrySet()) {
            entry.getKey().setColorFilter(entry.getValue());
        }
        hiddenDrawables.clear();
        for (Map.Entry<View, Drawable> entry : chips.entrySet()) {
            if (entry.getKey().getBackground() instanceof ChipDrawable) {
                entry.getKey().setBackground(entry.getValue());
            }
        }
        chips.clear();
        for (Map.Entry<View, Boolean> entry : fadingEdges.entrySet()) {
            if (entry.getValue()) {
                entry.getKey().setVerticalFadingEdgeEnabled(true);
            } else {
                entry.getKey().setHorizontalFadingEdgeEnabled(true);
            }
        }
        fadingEdges.clear();
        if (view.getBackground() == glass) {
            view.setBackground(originalBackground);
            view.setOutlineProvider(originalOutlineProvider);
            view.setClipToOutline(originalClipToOutline);
        }
        originalBackground = null;
        node.discardDisplayList();
    }

    /**
     * @return If the panel is a window of its own over the window of the activity.
     */
    private boolean isOwnWindow() {
        return kind == KIND_POPUP || kind == KIND_DIALOG || kind == KIND_WINDOW_SHEET || kind == KIND_BACKDROP;
    }

    private boolean isSheet() {
        return kind == KIND_SHEET || kind == KIND_WINDOW_SHEET;
    }

    @Nullable
    private static View activityWindowBehind(View popup) {
        Context context = popup.getContext();
        while (context instanceof ContextWrapper && !(context instanceof Activity)) {
            context = ((ContextWrapper) context).getBaseContext();
        }
        if (!(context instanceof Activity)) return null;
        View decor = ((Activity) context).getWindow().peekDecorView();
        // A popup in the window of the activity would draw itself into its own background.
        return decor != null && decor != popup.getRootView() ? decor : null;
    }

    @Override
    public boolean onPreDraw() {
        try {
            if (!enabled.getAsBoolean()) {
                restore();
                return true;
            }
            if (!takeOverBackground()) {
                // The app gave the panel a background that is not one color: the panel keeps its own look.
                if (!hiddenDrawables.isEmpty()) restore();
                return true;
            }

            final long now = SystemClock.uptimeMillis();
            if (kind != KIND_BACKDROP && (laidOut || now - lastScan >= SCAN_INTERVAL_MS)) {
                laidOut = false;
                lastScan = now;
                hidePanelColorBackgrounds(view);
            }
            updateLook();
            updateCorners();
            record();

            if (!loggedViews) {
                loggedViews = true;
                view.postDelayed(this::logViewTree, 800);
            }
        } catch (Throwable ex) {
            Logger.printException(() -> "Glass menus: frame failure", ex);
        }
        return true;
    }

    /**
     * Replaces the background of the panel with the glass if it is one opaque color. The app can set the background
     * after the view is created, and again later.
     *
     * @return If the panel is drawn as glass.
     */
    private boolean takeOverBackground() {
        Drawable background = view.getBackground();
        if (background == glass) return true;
        if (background == null) return false;

        final int color = colorOf(background, null);
        if (Color.alpha(color) < 0xF0) return false;

        originalBackground = background;
        if (view.getOutlineProvider() != null && !(view.getOutlineProvider() instanceof GlassOutline)) {
            originalOutlineProvider = view.getOutlineProvider();
        }
        originalClipToOutline = view.getClipToOutline();
        panelColor = color | 0xFF000000;
        dark = isDark(panelColor);
        float radius = cornerRadiusOf(background);
        if (kind == KIND_BACKDROP) {
            radius = 0;
        } else if (kind == KIND_PILL) {
            // A pill: the ends are half circles.
            radius = radius <= 0 ? view.getHeight() / 2f : Math.min(radius, view.getHeight() / 2f);
        } else if (radius <= 0) {
            radius = (isSheet() ? DEFAULT_SHEET_RADIUS_DP : DEFAULT_POPUP_RADIUS_DP) * density;
        }
        updateBackdropColors();
        glass.setStyle(radius);
        view.setBackground(glass);
        view.setOutlineProvider(new GlassOutline(glass));
        view.setClipToOutline(true);
        Logger.printDebug(() -> "Glass menus: glass " + KIND_NAMES[kind] + " color "
                + Integer.toHexString(panelColor) + " over " + background.getClass().getName());
        return true;
    }

    /**
     * Follows the settings of the app while the panel is shown.
     */
    private void updateLook() {
        final int newBlur = blur.getAsInt();
        final int newTint = tint.getAsInt();
        if (newBlur != blurDp) {
            blurDp = newBlur;
            setRenderEffect();
        }
        if (newTint != tintPercent) {
            tintPercent = newTint;
            glass.updateTint();
        }
    }

    private void updateBackdropColors() {
        backdropColors.setSaturation(SATURATION);
        // The backdrop of a sheet has the sheet and the scrim over it, which darken it enough.
        final float scale = kind == KIND_BACKDROP ? 1f : 0.9f;
        final float offset = dark ? 0f : 0.1f * 255f;
        backdropColors.postConcat(new ColorMatrix(new float[]{
                scale, 0, 0, 0, offset,
                0, scale, 0, 0, offset,
                0, 0, scale, 0, offset,
                0, 0, 0, 1, 0,
        }));
        setRenderEffect();
    }

    private void setRenderEffect() {
        final float radius = blurDp * density;
        RenderEffect colors = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(backdropColors));
        // A blur effect needs a radius.
        node.setRenderEffect(radius <= 0 ? colors : RenderEffect.createChainEffect(
                colors, RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)));
    }

    /**
     * A sheet at the bottom of the screen has round top corners only, a floating sheet has all corners round.
     */
    private void updateCorners() {
        boolean bottom = true;
        if (isSheet() && windowManager != null) {
            view.getLocationOnScreen(location);
            final int screenBottom = windowManager.getCurrentWindowMetrics().getBounds().bottom;
            bottom = location[1] + view.getHeight() < screenBottom - Math.round(2 * density);
        }
        if (glass.setRoundBottom(bottom)) {
            view.invalidateOutline();
        }
    }

    // region Recording

    /**
     * Records the views behind the panel, in the coordinates of the panel.
     */
    private void record() {
        final int width = view.getWidth();
        final int height = view.getHeight();
        if (width <= 0 || height <= 0) return;

        final View root;
        final int x;
        final int y;
        if (isOwnWindow()) {
            root = app;
            if (root == null || !root.isAttachedToWindow()) return;
            view.getLocationOnScreen(location);
            root.getLocationOnScreen(rootLocation);
            x = location[0] - rootLocation[0];
            y = location[1] - rootLocation[1];
        } else {
            root = view.getRootView();
            view.getLocationInWindow(location);
            root.getLocationInWindow(rootLocation);
            x = location[0] - rootLocation[0];
            y = location[1] - rootLocation[1];
        }
        capture.set(x, y, x + width, y + height);

        surfaces.clear();
        collectSurfaces(root, root);

        node.setPosition(0, 0, width, height);
        RecordingCanvas canvas = node.beginRecording(width, height);
        try {
            // Without a color below, blurred text would be mostly clear and the sharp text would show.
            canvas.drawColor(panelColor);
            canvas.translate(-x, -y);
            if (isOwnWindow()) {
                drawWithoutSurfaces(canvas, root);
            } else {
                drawBehind(canvas, root, view);
            }
            drawSurfaces(canvas);
            if (isOwnWindow()) {
                // The system dims the activity behind a dialog, which is not part of the recording.
                final float dim = windowDimAmount();
                if (dim > 0) canvas.drawColor(Color.argb(dim, 0f, 0f, 0f));
            }
        } finally {
            node.endRecording();
        }
        if (RENEW_EFFECT_AFTER_RECORDING) setRenderEffect();
    }

    private float windowDimAmount() {
        if (!(view.getRootView().getLayoutParams() instanceof WindowManager.LayoutParams params)
                || (params.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) == 0) {
            return 0;
        }
        return params.dimAmount;
    }

    /**
     * Draws, in root coordinates, every view that Android draws underneath {@code target}. Views drawn above it and
     * the target with its own views are left out, so the panel never records itself.
     */
    private static void drawBehind(Canvas canvas, View root, View target) {
        List<View> chain = new ArrayList<>();
        for (View current = target; current != null; ) {
            chain.add(current);
            if (current == root) break;
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        if (chain.get(chain.size() - 1) != root) return;
        Collections.reverse(chain);

        final int start = canvas.save();
        enter(canvas, root, true);
        for (int level = 0; level < chain.size() - 1; level++) {
            ViewGroup parent = (ViewGroup) chain.get(level);
            View branch = chain.get(level + 1);
            final float branchZ = branch.getZ();
            final int branchIndex = parent.indexOfChild(branch);

            List<View> below = new ArrayList<>();
            for (int i = 0, count = parent.getChildCount(); i < count; i++) {
                View child = parent.getChildAt(i);
                if (child == branch || child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0f
                        || isSurface(child)) continue;
                final float z = child.getZ();
                if (i < branchIndex ? z <= branchZ : z < branchZ) below.add(child);
            }
            // A stable sort keeps the order of the children with the same Z, as ViewGroup does.
            Collections.sort(below, (a, b) -> Float.compare(a.getZ(), b.getZ()));

            for (View child : below) {
                final int save = canvas.save();
                enter(canvas, child, false);
                if (child.getAlpha() < 1f) {
                    canvas.saveLayerAlpha(null, Math.round(child.getAlpha() * 255));
                }
                drawWithoutSurfaces(canvas, child);
                canvas.restoreToCount(save);
            }
            // Ancestors of the panel are not drawn as a whole, so their own background is drawn on the way.
            enter(canvas, branch, branch != target);
            if (branch != target && branch.getAlpha() < 1f) {
                canvas.saveLayerAlpha(null, Math.round(branch.getAlpha() * 255));
            }
        }
        canvas.restoreToCount(start);
    }

    /**
     * Draws a view like {@link View#draw(Canvas)}, without the video surfaces in it. A surface view moves its surface
     * to where it is drawn, so a video drawn here too would move to the panel, and the app would show a black hole
     * where it was. Texture views share their layer with every place they are drawn in. The glass navigation bar
     * draws a recording of the views behind it, with the videos, so its glass is left out as well. Only the groups
     * that hold such a view are drawn view by view. The other views are drawn from their own drawings, which stay
     * up to date.
     */
    private static void drawWithoutSurfaces(Canvas canvas, View view) {
        if (isSurface(view)) return;
        if (!(view instanceof ViewGroup group) || !holdsSurface(group)) {
            if (!drawsBackdrop(view)) view.draw(canvas);
            return;
        }

        // The canvas is already moved by the scroll of the group, as when the group draws itself.
        final int scrollX = group.getScrollX();
        final int scrollY = group.getScrollY();
        final int groupSave = canvas.save();
        Drawable background = group.getBackground();
        if (background != null && !isBackdrop(background)) {
            // The background does not scroll.
            canvas.translate(scrollX, scrollY);
            background.draw(canvas);
            canvas.translate(-scrollX, -scrollY);
        }
        if (group.getClipToPadding()) {
            canvas.clipRect(scrollX + group.getPaddingLeft(), scrollY + group.getPaddingTop(),
                    scrollX + group.getWidth() - group.getPaddingRight(),
                    scrollY + group.getHeight() - group.getPaddingBottom());
        }
        for (int i = 0, count = group.getChildCount(); i < count; i++) {
            View child = group.getChildAt(i);
            if (isSurface(child) || child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0f) continue;

            final int save = canvas.save();
            canvas.translate(child.getLeft(), child.getTop());
            if (!child.getMatrix().isIdentity()) canvas.concat(child.getMatrix());
            if (group.getClipChildren()) canvas.clipRect(0, 0, child.getWidth(), child.getHeight());
            if (child.getAlpha() < 1f) {
                canvas.saveLayerAlpha(0, 0, child.getWidth(), child.getHeight(), Math.round(child.getAlpha() * 255));
            }
            canvas.translate(-child.getScrollX(), -child.getScrollY());
            drawWithoutSurfaces(canvas, child);
            canvas.restoreToCount(save);
        }
        canvas.restoreToCount(groupSave);
    }

    private static boolean isSurface(View view) {
        return view instanceof SurfaceView || view instanceof TextureView;
    }

    /**
     * The glass of the navigation bar of Piko. It draws a recording of the views behind the bar, with the video
     * surfaces in it, so a video would move here too.
     */
    private static final String NAVIGATION_BAR_GLASS =
            "app.morphe.extension.instagram.patches.navigation.GlassNavigationBar$GlassDrawable";

    /**
     * A background that draws a recording of other views: the glass of a menu or of the navigation bar.
     */
    private static boolean isBackdrop(@Nullable Drawable drawable) {
        return drawable instanceof GlassDrawable
                || (drawable != null && NAVIGATION_BAR_GLASS.equals(drawable.getClass().getName()));
    }

    /**
     * Whether the view draws a recording that can hold a video surface. The glass of the menus leaves the videos
     * out, so only the glass of the navigation bar counts.
     */
    private static boolean drawsBackdrop(View view) {
        Drawable background = view.getBackground();
        return background != null && NAVIGATION_BAR_GLASS.equals(background.getClass().getName());
    }

    /**
     * Whether the group holds a video surface, or a view that draws one.
     */
    private static boolean holdsSurface(ViewGroup group) {
        if (drawsBackdrop(group)) return true;
        for (int i = 0, count = group.getChildCount(); i < count; i++) {
            View child = group.getChildAt(i);
            if (isSurface(child) || drawsBackdrop(child)
                    || (child instanceof ViewGroup childGroup && holdsSurface(childGroup))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Moves the canvas into the content coordinates of the view, as a parent does before it draws a child.
     */
    private static void enter(Canvas canvas, View view, boolean withBackground) {
        canvas.translate(view.getLeft(), view.getTop());
        if (!view.getMatrix().isIdentity()) canvas.concat(view.getMatrix());
        if (withBackground) {
            Drawable background = view.getBackground();
            if (background != null && !isBackdrop(background)) background.draw(canvas);
        }
        canvas.translate(-view.getScrollX(), -view.getScrollY());
    }

    // endregion

    // region Videos

    /**
     * A video surface behind the panel, in root coordinates.
     */
    private static final class SurfacePatch {
        final RectF bounds = new RectF();
        @Nullable
        Bitmap frame;
    }

    /**
     * Copies of the frames of a video surface, double buffered.
     */
    private static final class SurfaceFrames {
        @Nullable
        Bitmap front;
        @Nullable
        Bitmap back;
        boolean pending;
        long requestedAt;
        int failuresInRow;
        /** Copy from the surface of the holder instead of the player, after the player failed. */
        boolean useHolder;
    }

    /**
     * Finds the video surfaces behind the panel. A video surface is a hole in the window, so its frames are copied
     * and drawn where it is, or the video would show sharp through the glass.
     */
    private void collectSurfaces(View root, View current) {
        if (current == view || current.getVisibility() != View.VISIBLE) return;
        if (isSurface(current)) {
            if (current.getWidth() <= 0 || current.getHeight() <= 0) return;
            current.getLocationInWindow(location);
            root.getLocationInWindow(rootLocation);
            final float left = location[0] - rootLocation[0];
            final float top = location[1] - rootLocation[1];
            if (!Rect.intersects(capture, new Rect((int) left, (int) top,
                    (int) left + current.getWidth(), (int) top + current.getHeight()))) {
                return;
            }
            SurfacePatch patch = new SurfacePatch();
            patch.bounds.set(left, top, left + current.getWidth(), top + current.getHeight());
            patch.frame = current instanceof SurfaceView surfaceView
                    ? copyFrame(surfaceView)
                    : copyFrame((TextureView) current);
            surfaces.add(patch);
            return;
        }
        if (current instanceof ViewGroup group) {
            for (int i = 0, count = group.getChildCount(); i < count; i++) {
                collectSurfaces(root, group.getChildAt(i));
            }
        }
    }

    private void drawSurfaces(Canvas canvas) {
        if (surfaces.isEmpty()) return;
        Paint framePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        Paint veilPaint = new Paint();
        // Without a frame, the video shows through the hole softened by a neutral veil.
        veilPaint.setColor(dark ? 0x592A2A2E : 0x4DE2E2E6);
        for (SurfacePatch surface : surfaces) {
            if (surface.frame != null) {
                canvas.drawBitmap(surface.frame, null, surface.bounds, framePaint);
            } else {
                canvas.drawRect(surface.bounds, veilPaint);
            }
        }
    }

    /**
     * The latest copied frame of a video surface, made smaller since it is blurred anyway, and requests the next one.
     * Each finished copy draws the panel again, which keeps the copies coming while a video plays behind the menu.
     */
    @Nullable
    private Bitmap copyFrame(SurfaceView surfaceView) {
        SurfaceFrames copies = surfaceFrames.get(surfaceView);
        if (copies == null) {
            copies = new SurfaceFrames();
            surfaceFrames.put(surfaceView, copies);
        }
        if (copies.pending) return copies.front;

        final long wait = copies.requestedAt + SURFACE_COPY_INTERVAL_MS - SystemClock.uptimeMillis();
        if (wait > 0) {
            scheduleRedraw(wait);
            return copies.front;
        }

        // The video views of Instagram hand the player a surface of their own, returned by getSurface(). The surface
        // of the holder then stays empty, and copies of it have no data.
        Surface player = copies.useHolder ? null : playerSurface(surfaceView);
        final boolean fromPlayer = player != null && player.isValid();
        Surface surface = fromPlayer ? player : surfaceView.getHolder().getSurface();
        if (surface == null || !surface.isValid()) {
            copies.requestedAt = SystemClock.uptimeMillis();
            if (++copies.failuresInRow >= SURFACE_STALE_FAILURES) copies.front = null;
            return copies.front;
        }

        final int scale = Math.max(2, Math.min(8, Math.round(blurDp * density / 6f)));
        final int width = Math.max(1, surfaceView.getWidth() / scale);
        final int height = Math.max(1, surfaceView.getHeight() / scale);
        Bitmap target = copies.back;
        if (target == null || target.getWidth() != width || target.getHeight() != height) {
            target = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        }
        final SurfaceFrames requested = copies;
        final Bitmap destination = target;
        requested.pending = true;
        requested.requestedAt = SystemClock.uptimeMillis();
        try {
            PixelCopy.OnPixelCopyFinishedListener listener = result -> {
                requested.pending = false;
                if (result == PixelCopy.SUCCESS) {
                    requested.failuresInRow = 0;
                    // A write marks the pixels as changed, so the renderer uploads the new frame.
                    destination.setPixel(0, 0, destination.getPixel(0, 0));
                    requested.back = requested.front;
                    requested.front = destination;
                } else {
                    requested.back = destination;
                    if (player != null || requested.useHolder) requested.useHolder = !requested.useHolder;
                    if (++requested.failuresInRow >= SURFACE_STALE_FAILURES) requested.front = null;
                }
                if (view.isAttachedToWindow()) view.invalidate();
            };
            if (fromPlayer) {
                PixelCopy.request(surface, destination, listener, handler);
            } else {
                PixelCopy.request(surfaceView, destination, listener, handler);
            }
        } catch (RuntimeException ex) {
            // The surface went away between the check and the request.
            requested.pending = false;
        }
        return copies.front;
    }

    /** The last copied frame of each texture view, and when it was copied. */
    private final Map<TextureView, Bitmap> textureFrames = new WeakHashMap<>();
    private final Map<TextureView, Long> textureCopyTimes = new WeakHashMap<>();

    /**
     * The latest frame of a video texture, made smaller, copied at most about 15 times a second.
     */
    @Nullable
    private Bitmap copyFrame(TextureView texture) {
        Bitmap frame = textureFrames.get(texture);
        Long copiedAt = textureCopyTimes.get(texture);
        final long now = SystemClock.uptimeMillis();
        if (copiedAt != null && now - copiedAt < SURFACE_COPY_INTERVAL_MS) {
            scheduleRedraw(SURFACE_COPY_INTERVAL_MS - (now - copiedAt));
            return frame;
        }
        textureCopyTimes.put(texture, now);
        if (!texture.isAvailable()) return frame;
        final int scale = Math.max(2, Math.min(8, Math.round(blurDp * density / 6f)));
        final int width = Math.max(1, texture.getWidth() / scale);
        final int height = Math.max(1, texture.getHeight() / scale);
        try {
            if (frame == null || frame.getWidth() != width || frame.getHeight() != height) {
                frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            }
            texture.getBitmap(frame);
            textureFrames.put(texture, frame);
            scheduleRedraw(SURFACE_COPY_INTERVAL_MS);
        } catch (RuntimeException ex) {
            return null;
        }
        return frame;
    }

    @Nullable
    private static Surface playerSurface(SurfaceView surfaceView) {
        Class<?> type = surfaceView.getClass();
        Method method;
        if (playerSurfaceMethods.containsKey(type)) {
            method = playerSurfaceMethods.get(type);
        } else {
            method = null;
            try {
                Method found = type.getMethod("getSurface");
                if (found.getReturnType() == Surface.class) method = found;
            } catch (Throwable ignored) {
                // Not one of the video views of Instagram.
            }
            playerSurfaceMethods.put(type, method);
        }
        if (method == null) return null;
        try {
            Surface surface = (Surface) method.invoke(surfaceView);
            return surface == surfaceView.getHolder().getSurface() ? null : surface;
        } catch (Throwable ex) {
            return null;
        }
    }

    private void scheduleRedraw(long delay) {
        if (redrawScheduled) return;
        redrawScheduled = true;
        handler.postDelayed(() -> {
            redrawScheduled = false;
            if (view.isAttachedToWindow()) view.invalidate();
        }, delay);
    }

    // endregion

    // region Backgrounds inside the panel

    /**
     * Hides the backgrounds inside the panel that have the panel color, such as the rows and the header of a menu,
     * so they do not cover the glass. Small views, such as buttons, keep their background.
     */
    private void hidePanelColorBackgrounds(View parent) {
        if (!(parent instanceof ViewGroup group)) return;
        final int minWidth = view.getWidth() / 2;
        for (int i = 0, count = group.getChildCount(); i < count; i++) {
            View child = group.getChildAt(i);
            Drawable background = child.getBackground();
            if (background != null && !hiddenDrawables.containsKey(background) && child.getWidth() >= minWidth
                    && !(child instanceof Button && !(child instanceof CompoundButton))) {
                List<Drawable> chain = new ArrayList<>();
                if (isPanelColor(colorOf(background, chain))) {
                    // A wrapper may not pass the filter on, so every drawable down to the color gets it.
                    for (Drawable link : chain) {
                        if (!hiddenDrawables.containsKey(link)) {
                            hiddenDrawables.put(link, link.getColorFilter());
                            link.setColorFilter(TRANSPARENT_FILTER);
                        }
                    }
                    background.invalidateSelf();
                }
            }
            if (background != null && !(background instanceof ChipDrawable) && !hiddenDrawables.containsKey(background)) {
                glassChip(child, background);
            }
            // A fade into the panel color over the end of a list, which shows as a dark band on the glass.
            if (background != null && !hiddenDrawables.containsKey(background) && isPanelColorFade(background)) {
                hiddenDrawables.put(background, background.getColorFilter());
                background.setColorFilter(TRANSPARENT_FILTER);
            }
            // A list fades its edges into a solid color of the app, which shows as a dark band on the glass.
            if (child.isVerticalFadingEdgeEnabled() || child.isHorizontalFadingEdgeEnabled()) {
                fadingEdges.put(child, child.isVerticalFadingEdgeEnabled());
                if (child.isVerticalFadingEdgeEnabled()) {
                    child.setVerticalFadingEdgeEnabled(false);
                } else {
                    child.setHorizontalFadingEdgeEnabled(false);
                }
            }
            hidePanelColorBackgrounds(child);
        }
    }

    /**
     * Draws a button or a pill of one neutral color inside the panel, such as the Save button at the top of the menu
     * of a reel or the speed selector, as a lighter or darker glass on the glass of the panel.
     */
    private void glassChip(View chip, Drawable background) {
        if (chip.getWidth() <= 0 || chip.getHeight() <= 0 || chip.getHeight() > CHIP_MAX_HEIGHT_DP * density) {
            return;
        }
        final int color = colorOf(background, null);
        if (Color.alpha(color) < 0xF0 || isPanelColor(color) || !isNeutral(color)) return;
        float radius = cornerRadiusOf(background);
        // A bar as wide as the panel, such as the strip that names the comment a reply answers, has square corners.
        final boolean bar = chip.getWidth() > view.getWidth() * CHIP_MAX_WIDTH_RATIO;
        if (bar) {
            radius = 0;
        } else if (radius <= 0) {
            return;
        }
        chips.put(chip, background);
        chip.setBackground(new ChipDrawable(background, color, Math.min(radius, chip.getHeight() / 2f)));
    }

    /**
     * @return If the drawable is a gradient of the panel color from transparent, or between black and transparent.
     */
    private boolean isPanelColorFade(Drawable drawable) {
        if (!(drawable instanceof GradientDrawable gradient)) return false;
        int[] colors = gradient.getColors();
        if (colors == null || colors.length < 2) return false;
        boolean transparent = false;
        for (int color : colors) {
            if (Color.alpha(color) < 0x20) {
                transparent = true;
                continue;
            }
            final int opaque = color | 0xFF000000;
            if (!isPanelColor(opaque) && opaque != Color.BLACK) return false;
        }
        return transparent;
    }

    private static boolean isNeutral(@ColorInt int color) {
        final int max = Math.max(Color.red(color), Math.max(Color.green(color), Color.blue(color)));
        final int min = Math.min(Color.red(color), Math.min(Color.green(color), Color.blue(color)));
        return max - min <= CHIP_MAX_CHROMA;
    }

    private boolean isPanelColor(@ColorInt int color) {
        return Color.alpha(color) >= 0xF0
                && Math.abs(Color.red(color) - Color.red(panelColor)) <= COLOR_TOLERANCE
                && Math.abs(Color.green(color) - Color.green(panelColor)) <= COLOR_TOLERANCE
                && Math.abs(Color.blue(color) - Color.blue(panelColor)) <= COLOR_TOLERANCE;
    }

    /**
     * The color a drawable fills its bounds with, from its state. Nothing is drawn.
     *
     * @param chain Gets the drawable and the drawables it wraps, down to the one with the color.
     * @return The color, or transparent if the drawable is not one color.
     */
    @ColorInt
    public static int colorOf(@Nullable Drawable drawable, @Nullable List<Drawable> chain) {
        for (int depth = 0; drawable != null && depth <= MAX_DRAWABLE_DEPTH; depth++) {
            if (drawable instanceof DrawableContainer container) {
                // A selector: the drawable of the current state. Only it is hidden, so the pressed state of a
                // row still shows.
                Drawable current = container.getCurrent();
                drawable = current == container ? null : current;
                continue;
            }
            if (chain != null) chain.add(drawable);
            if (drawable instanceof ColorDrawable color) {
                return color.getColor();
            }
            if (drawable instanceof ShapeDrawable shape) {
                return shape.getPaint().getColor();
            }
            if (drawable instanceof GradientDrawable gradient) {
                // A gradient of more than one color is not a fill of one color.
                int[] colors = gradient.getColors();
                if (colors != null && colors.length > 1) return Color.TRANSPARENT;
                ColorStateList list = gradient.getColor();
                if (list == null) return Color.TRANSPARENT;
                return list.getColorForState(drawable.getState(), list.getDefaultColor());
            }
            if (drawable instanceof DrawableWrapper wrapper) {
                drawable = wrapper.getDrawable();
                continue;
            }
            if (drawable instanceof LayerDrawable layers
                    && layers.getNumberOfLayers() == 1 && !(drawable instanceof RippleDrawable)) {
                drawable = layers.getDrawable(0);
                continue;
            }
            return Color.TRANSPARENT;
        }
        return Color.TRANSPARENT;
    }

    private static float cornerRadiusOf(Drawable background) {
        Drawable drawable = background;
        for (int depth = 0; depth <= MAX_DRAWABLE_DEPTH; depth++) {
            if (drawable instanceof GradientDrawable gradient) {
                float[] radii = gradient.getCornerRadii();
                if (radii != null && radii.length > 0) return radii[0];
                return gradient.getCornerRadius();
            }
            if (drawable instanceof DrawableWrapper wrapper) {
                drawable = wrapper.getDrawable();
            } else if (drawable instanceof DrawableContainer container && container.getCurrent() != container) {
                drawable = container.getCurrent();
            } else if (drawable instanceof LayerDrawable layers && layers.getNumberOfLayers() == 1) {
                drawable = layers.getDrawable(0);
            } else {
                break;
            }
        }
        if (!background.getBounds().isEmpty()) {
            Outline outline = new Outline();
            background.getOutline(outline);
            if (outline.getRadius() > 0) return outline.getRadius();
        }
        return 0;
    }

    private static boolean isDark(@ColorInt int color) {
        return (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) < 128;
    }

    // endregion

    /**
     * Writes the views of the panel to the debug log, to find backgrounds that are not hidden.
     */
    private void logViewTree() {
        Logger.printDebug(() -> {
            StringBuilder builder = new StringBuilder("Glass menus views:\n");
            appendViewTree(builder, view, 0);
            return builder.toString();
        });
    }

    private void appendViewTree(StringBuilder builder, View current, int depth) {
        if (depth > 12) return;
        for (int i = 0; i < depth; i++) builder.append("  ");
        builder.append(current.getClass().getName());
        if (current.getId() != View.NO_ID) {
            try {
                builder.append(" #").append(current.getResources().getResourceEntryName(current.getId()));
            } catch (Resources.NotFoundException ex) {
                builder.append(" #").append(Integer.toHexString(current.getId()));
            }
        }
        builder.append(' ').append(current.getWidth()).append('x').append(current.getHeight());
        Drawable background = current.getBackground();
        if (background != null) {
            builder.append(" bg=").append(background.getClass().getSimpleName())
                    .append(String.format("(#%08X%s)", colorOf(background, null),
                            hiddenDrawables.containsKey(background) ? " hidden" : ""));
        }
        builder.append('\n');
        if (current instanceof ViewGroup group) {
            for (int i = 0, count = group.getChildCount(); i < count; i++) {
                appendViewTree(builder, group.getChildAt(i), depth + 1);
            }
        }
    }

    /**
     * A button or pill inside the panel: its own color, translucent, with a light edge. The original background stays
     * the outline of the view, so its shape and its clip are kept.
     */
    private final class ChipDrawable extends Drawable {
        private final Drawable original;
        private final float radius;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        ChipDrawable(Drawable original, @ColorInt int color, float radius) {
            this.original = original;
            this.radius = radius;
            fillPaint.setColor((color & 0x00FFFFFF) | (CHIP_OPACITY << 24));
            edgePaint.setStyle(Paint.Style.STROKE);
            edgePaint.setStrokeWidth(Math.max(1f, EDGE_WIDTH_DP * density));
            edgePaint.setColor(isDark(color) ? 0x26FFFFFF : 0x1A000000);
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            original.setBounds(bounds);
        }

        @Override
        protected boolean onStateChange(@NonNull int[] state) {
            // The pressed state of the original, such as a ripple, is not drawn: a pressed button is a little darker.
            boolean pressed = false;
            for (int item : state) {
                if (item == android.R.attr.state_pressed) pressed = true;
            }
            final int alpha = pressed ? Math.min(0xFF, CHIP_OPACITY + 0x40) : CHIP_OPACITY;
            if (fillPaint.getAlpha() == alpha) return false;
            fillPaint.setAlpha(alpha);
            return true;
        }

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            rect.set(getBounds());
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
            if (radius <= 0) {
                // A bar: a light line at the top only, as its sides are the sides of the panel.
                canvas.drawLine(rect.left, rect.top, rect.right, rect.top, edgePaint);
                return;
            }
            final float inset = edgePaint.getStrokeWidth() / 2f;
            rect.inset(inset, inset);
            canvas.drawRoundRect(rect, Math.max(0, radius - inset), Math.max(0, radius - inset), edgePaint);
        }

        @Override
        public void getOutline(@NonNull Outline outline) {
            outline.setRoundRect(getBounds(), radius);
            outline.setAlpha(0f);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * The outline of the glass, which clips the views of the panel to its round corners.
     */
    private static final class GlassOutline extends ViewOutlineProvider {
        private final GlassDrawable glass;

        GlassOutline(GlassDrawable glass) {
            this.glass = glass;
        }

        @Override
        public void getOutline(View outlineView, Outline outline) {
            glass.getOutline(outline);
        }
    }

    /**
     * The blurred content behind the panel, under a translucent tint of the panel color, a highlight at the top and
     * a light edge.
     */
    private final class GlassDrawable extends Drawable {
        private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();
        private final Path edge = new Path();
        private final RectF rect = new RectF();
        private float radius;
        private boolean roundBottom = true;

        GlassDrawable() {
            edgePaint.setStyle(Paint.Style.STROKE);
            edgePaint.setStrokeWidth(Math.max(1f, EDGE_WIDTH_DP * density));
        }

        void setStyle(float radius) {
            this.radius = radius;
            updateTint();
            updateShape();
        }

        void updateTint() {
            tintPaint.setColor((panelColor & 0x00FFFFFF) | (Math.round(tintPercent * 2.55f) << 24));
            invalidateSelf();
        }

        /**
         * @return If the corners changed.
         */
        boolean setRoundBottom(boolean round) {
            if (round == roundBottom) return false;
            roundBottom = round;
            updateShape();
            invalidateSelf();
            return true;
        }

        private float[] radii(float top, float bottom) {
            return new float[]{top, top, top, top, bottom, bottom, bottom, bottom};
        }

        private void updateShape() {
            Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            final float bottom = roundBottom ? radius : 0;
            rect.set(bounds);
            clip.reset();
            clip.addRoundRect(rect, radii(radius, bottom), Path.Direction.CW);

            // The edge is drawn inside the panel, so the outline does not cut it.
            final float inset = edgePaint.getStrokeWidth() / 2f;
            rect.inset(inset, inset);
            edge.reset();
            edge.addRoundRect(rect, radii(Math.max(0, radius - inset), Math.max(0, bottom - inset)),
                    Path.Direction.CW);

            edgePaint.setShader(new LinearGradient(0, bounds.top, 0, bounds.top + Math.max(1, radius * 2),
                    0x4DFFFFFF, dark ? 0x1FFFFFFF : 0x33FFFFFF, Shader.TileMode.CLAMP));
            final int sheen = dark ? 0x1AFFFFFF : 0x4DFFFFFF;
            sheenPaint.setShader(new LinearGradient(0, bounds.top, 0, bounds.top + SHEEN_DP * density,
                    sheen, sheen & 0x00FFFFFF, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            updateShape();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            final int save = canvas.save();
            canvas.clipPath(clip);
            // The node is a drawing of the views, which only a canvas with hardware acceleration can draw. It is left
            // out of a picture of the panel drawn without it.
            if (canvas.isHardwareAccelerated() && node.hasDisplayList()) {
                canvas.translate(bounds.left, bounds.top);
                canvas.drawRenderNode(node);
                canvas.translate(-bounds.left, -bounds.top);
            } else {
                canvas.drawColor(panelColor);
            }
            if (kind == KIND_BACKDROP) {
                canvas.restoreToCount(save);
                return;
            }
            canvas.drawRect(bounds, tintPaint);
            canvas.drawRect(bounds.left, bounds.top, bounds.right,
                    Math.min(bounds.bottom, bounds.top + SHEEN_DP * density), sheenPaint);
            canvas.restoreToCount(save);
            canvas.drawPath(edge, edgePaint);
        }

        @Override
        public void getOutline(@NonNull Outline outline) {
            Rect bounds = getBounds();
            if (roundBottom) {
                outline.setRoundRect(bounds, radius);
            } else {
                // Round top corners only: the outline reaches below the bottom of the panel.
                outline.setRoundRect(bounds.left, bounds.top, bounds.right,
                        bounds.bottom + (int) Math.ceil(radius), radius);
            }
            // A translucent panel lets an elevation shadow show through it.
            outline.setAlpha(0f);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
