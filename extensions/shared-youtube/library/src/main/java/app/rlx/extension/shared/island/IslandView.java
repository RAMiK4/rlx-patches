/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import static app.morphe.extension.shared.StringRef.str;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Display;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.ui.Dim;
import app.rlx.extension.shared.island.IslandGeometry.Box;
import app.rlx.extension.shared.island.IslandSettings.Indicator;

/**
 * The island: a black capsule around the camera, which grows to a card with the playback controls.
 * It draws itself at the place of the screen it is given, whatever the size of its window is.
 */
@SuppressLint("ViewConstructor")
final class IslandView extends ViewGroup {

    interface Listener {
        void onExpand();

        void onCollapse();

        /** The island is swiped away or closed. */
        void onDismiss();

        void onOpenApp();

        void onPlayPause();

        void onPrevious();

        void onNext();

        void onSeek(long position);

        /** The button of the app, such as to like a song. */
        void onCustomAction();

        /** The expanded island is touched, so it is not collapsed yet. */
        void onInteraction();
    }

    private static final int CARD_CORNER = Dim.dp32;
    private static final int CARD_PADDING = Dim.dp24;
    private static final int ARTWORK_HEIGHT = Dim.dp48;
    private static final int ARTWORK_CORNER = Dim.dp8;
    private static final int SEEK_BAR_MAX = 1000;
    /** A thin edge, so the island is seen on a black screen. */
    private static final int EDGE_COLOR = 0x38FFFFFF;
    private static final float EDGE_WIDTH = Math.max(Dim.dp1 / 3f, 1);
    /** Opacity of the colors of the thumbnail in the lower corners of the card. */
    private static final int GLOW_ALPHA = 0x58;

    // Of the collapsed island, as a fraction of its height.
    private static final float CONTENT_MARGIN = 0.31f;
    private static final float CONTENT_SIZE = 0.625f;

    private static final long EXPAND_MILLISECONDS = 360;
    private static final long COLLAPSE_MILLISECONDS = 280;
    private static final long APPEAR_MILLISECONDS = 260;

    /** The equalizer moves at 20 frames per second, which looks smooth and needs little power. */
    private static final long EQUALIZER_FRAME_MILLISECONDS = 50;
    private static final long TIME_FRAME_MILLISECONDS = 500;
    /** How fast each bar of the equalizer moves, in radians per second. */
    private static final float[] EQUALIZER_SPEEDS = {5.1f, 7.3f, 6.2f, 8.4f, 5.8f};
    /** The largest height of each bar. */
    private static final float[] EQUALIZER_HEIGHTS = {0.65f, 1, 0.9f, 0.75f, 0.55f};

    private final Listener listener;
    private final GestureDetector gestures;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint artworkPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix artworkMatrix = new Matrix();
    private final Paint leftGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rightGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix glowMatrix = new Matrix();
    private final RectF pill = new RectF();
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final Path iconPath = new Path();

    private final LinearLayout card;
    private final View artworkSpace;
    private final TextView titleView;
    private final TextView artistView;
    private final TextView elapsedView;
    private final TextView durationView;
    private final SeekBar seekBar;
    private final IslandButton previousButton;
    private final IslandButton playButton;
    private final IslandButton nextButton;
    private final IslandButton appButton;
    /** The button of the app, or to close the island if it has none. */
    private final IslandButton lastButton;
    @Nullable
    private PlaybackState.CustomAction customAction;

    private IslandMedia media = new IslandMedia();
    private Indicator indicator = Indicator.EQUALIZER;
    @Nullable
    private Bitmap artwork;

    private Box window = new Box(0, 0, 0, 0);
    private Box collapsed = window;
    private Box expanded = window;
    private int cardTop;
    private int indicatorMaxWidth;

    /** 0 collapsed, 1 expanded. */
    private float expansion;
    /** 0 hidden, 1 shown. */
    private float appearance;
    @Nullable
    private ValueAnimator expansionAnimator;
    @Nullable
    private ValueAnimator appearanceAnimator;

    private boolean seeking;
    /** If the view changes with the time, such as the equalizer. */
    private boolean moving;

    private final Runnable frame = this::onFrame;

    IslandView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setWillNotDraw(false);
        // For accessibility services, the touches are handled by the gestures.
        setClickable(true);

        gestures = new GestureDetector(context, new Gestures());

        titleView = createText(15, Color.WHITE);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        // A long title moves while the card is open.
        titleView.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        titleView.setMarqueeRepeatLimit(-1);
        artistView = createText(13, 0x99FFFFFF);
        elapsedView = createText(11, 0x99FFFFFF);
        elapsedView.setFontFeatureSettings("tnum");
        durationView = createText(11, 0x99FFFFFF);
        durationView.setFontFeatureSettings("tnum");

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(titleView);
        texts.addView(artistView);

        artworkSpace = new View(context);
        LinearLayout header = createRow();
        header.addView(artworkSpace, new LinearLayout.LayoutParams(ARTWORK_HEIGHT, ARTWORK_HEIGHT));
        LinearLayout.LayoutParams textParams =
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        textParams.setMarginStart(Dim.dp12);
        header.addView(texts, textParams);

        seekBar = new SeekBar(context);
        seekBar.setMax(SEEK_BAR_MAX);
        seekBar.setPadding(Dim.dp10, 0, Dim.dp10, 0);
        seekBar.setProgressDrawable(new IslandSeekLine());
        seekBar.setThumb(null);
        seekBar.setSplitTrack(false);
        seekBar.setBackground(null);
        seekBar.setOnSeekBarChangeListener(new SeekListener());
        LinearLayout times = createRow();
        times.addView(elapsedView);
        times.addView(seekBar, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
        times.addView(durationView);

        LinearLayout buttons = createRow();
        buttons.setGravity(Gravity.CENTER);
        previousButton = new IslandButton(context, IslandButton.Icon.PREVIOUS,
                str("morphe_dynamic_island_previous"), Dim.dp20, listener::onPrevious);
        playButton = new IslandButton(context, IslandButton.Icon.PLAY,
                str("morphe_dynamic_island_play"), Dim.dp20, listener::onPlayPause);
        nextButton = new IslandButton(context, IslandButton.Icon.NEXT,
                str("morphe_dynamic_island_next"), Dim.dp20, listener::onNext);
        appButton = new IslandButton(context, IslandButton.Icon.CLOSE,
                str("morphe_dynamic_island_open"), Dim.dp24, listener::onOpenApp);
        lastButton = new IslandButton(context, IslandButton.Icon.CLOSE,
                str("morphe_dynamic_island_close"), Dim.dp20, this::onLastButton);
        addButton(buttons, appButton);
        addButton(buttons, previousButton);
        addButton(buttons, playButton);
        addButton(buttons, nextButton);
        addButton(buttons, lastButton);

        card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(0, 0, 0, Dim.dp12);
        card.addView(header, createRowParams(LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams timesParams = createRowParams(Dim.dp28);
        timesParams.topMargin = Dim.dp2;
        card.addView(times, timesParams);
        // From one edge of the card to the other, so the first and the last one are below the thumbnail and the time.
        card.addView(buttons, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        // The controls are played left to right in every language.
        card.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        card.setVisibility(INVISIBLE);
        addView(card);
    }

    private LinearLayout createRow() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private static LinearLayout.LayoutParams createRowParams(int height) {
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height);
        params.leftMargin = CARD_PADDING;
        params.rightMargin = CARD_PADDING;
        return params;
    }

    private TextView createText(int size, int color) {
        TextView view = new TextView(getContext());
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setTextColor(color);
        view.setSingleLine();
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setTextDirection(TEXT_DIRECTION_LOCALE);
        return view;
    }

    private static void addButton(LinearLayout row, View button) {
        row.addView(button, new LinearLayout.LayoutParams(0, Dim.dp(44), 1));
    }

    // region Media

    /**
     * @param appIcon The round icon of the app.
     */
    void setMedia(IslandMedia media, Indicator indicator, @NonNull Bitmap appIcon) {
        this.media = media;
        this.indicator = indicator;
        appButton.setPicture(new BitmapDrawable(getResources(), appIcon), str("morphe_dynamic_island_open"));

        titleView.setText(media.title);
        artistView.setText(media.artist);
        artistView.setVisibility(media.artist.isEmpty() ? GONE : VISIBLE);
        setContentDescription(media.title);

        Bitmap newArtwork = media.artwork == null ? appIcon : media.artwork;
        if (artwork != newArtwork) {
            artwork = newArtwork;
            artworkPaint.setShader(new BitmapShader(newArtwork, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));

            // The thumbnail of a video is wide, the cover of a song is not.
            final boolean wide = newArtwork.getWidth() > newArtwork.getHeight() * 1.3f;
            artworkSpace.getLayoutParams().width = wide ? ARTWORK_HEIGHT * 16 / 9 : ARTWORK_HEIGHT;
            artworkSpace.requestLayout();
        }

        leftGlow.setShader(createGlow(media.accentColor));
        rightGlow.setShader(createGlow(media.secondAccentColor));
        updatePlayback();
    }

    void updatePlayback() {
        playButton.setIcon(media.playing ? IslandButton.Icon.PAUSE : IslandButton.Icon.PLAY,
                str(media.playing ? "morphe_dynamic_island_pause" : "morphe_dynamic_island_play"));
        previousButton.setEnabled(media.canSkipToPrevious());
        nextButton.setEnabled(media.canSkipToNext());
        seekBar.setEnabled(media.canSeek());

        final int timeVisibility = media.duration > 0 ? VISIBLE : INVISIBLE;
        durationView.setVisibility(timeVisibility);
        durationView.setText(IslandState.formatPaddedTime(media.duration));
        elapsedView.setVisibility(timeVisibility);
        seekBar.setVisibility(timeVisibility);

        updateLastButton();
        updateTime();
        restartFrames();
        invalidate();
    }

    private void updateLastButton() {
        PlaybackState.CustomAction action = media.customAction;
        Drawable icon = null;
        if (action != null) {
            try {
                // An icon of the app itself, which the app also gives to the media controls of Android.
                icon = Utils.getContext().getDrawable(action.getIcon());
            } catch (Exception ex) {
                Logger.printDebug(() -> "No icon for " + action.getAction(), ex);
            }
        }
        if (icon == null) {
            customAction = null;
            lastButton.setIcon(IslandButton.Icon.CLOSE, str("morphe_dynamic_island_close"));
        } else {
            customAction = action;
            icon = icon.mutate();
            icon.setTint(Color.WHITE);
            lastButton.setPicture(icon, action.getName().toString());
        }
    }

    private void onLastButton() {
        if (customAction == null) listener.onDismiss();
        else listener.onCustomAction();
    }

    private void updateTime() {
        if (seeking) return;
        final long position = media.position();
        seekBar.setProgress(Math.round(media.progress() * SEEK_BAR_MAX));
        showTime(position);
    }

    private void showTime(long position) {
        elapsedView.setText(IslandState.formatPaddedTime(position));
    }

    // endregion

    // region Geometry

    /**
     * @param cardWidth Width of the expanded island.
     * @return The height of the content of the expanded island.
     */
    int measureCard(int cardWidth) {
        card.measure(MeasureSpec.makeMeasureSpec(cardWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        return card.getMeasuredHeight();
    }

    /**
     * @param cardTop           Top of the content in the expanded island.
     * @param indicatorMaxWidth Space next to the camera.
     */
    void setBoxes(Box collapsed, Box expanded, int cardTop, int indicatorMaxWidth) {
        this.collapsed = collapsed;
        this.expanded = expanded;
        this.cardTop = cardTop;
        this.indicatorMaxWidth = indicatorMaxWidth;
        requestLayout();
        invalidate();
    }

    /** The part of the screen this view covers. */
    void setWindow(Box window) {
        this.window = window;
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        measureCard(expanded.width());
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        final int cardLeft = expanded.left() - window.left();
        final int top2 = expanded.top() - window.top() + cardTop;
        card.layout(cardLeft, top2, cardLeft + card.getMeasuredWidth(), top2 + card.getMeasuredHeight());
    }

    // endregion

    // region Animation

    boolean isExpanded() {
        return expansion > 0 || expansionAnimator != null;
    }

    void animateExpansion(boolean expand, @Nullable Runnable onEnd) {
        cancel(expansionAnimator);
        card.setVisibility(VISIBLE);
        titleView.setSelected(expand);
        updateTime();

        expansionAnimator = animate(expansion, expand ? 1 : 0,
                expand ? EXPAND_MILLISECONDS : COLLAPSE_MILLISECONDS,
                value -> {
                    expansion = value;
                    // The controls come in when the card is large enough for them.
                    card.setAlpha(IslandGeometry.lerp(-0.8f, 1, value));
                },
                () -> {
                    expansionAnimator = null;
                    if (!expand) card.setVisibility(INVISIBLE);
                    restartFrames();
                    if (onEnd != null) onEnd.run();
                });
    }

    void animateAppearance(boolean show, @Nullable Runnable onEnd) {
        cancel(appearanceAnimator);
        appearanceAnimator = animate(appearance, show ? 1 : 0, APPEAR_MILLISECONDS,
                value -> appearance = value,
                () -> {
                    appearanceAnimator = null;
                    if (onEnd != null) onEnd.run();
                });
    }

    private interface OnValue {
        void accept(float value);
    }

    @Nullable
    private ValueAnimator animate(float from, float to, long duration, OnValue onValue, Runnable onEnd) {
        ValueAnimator animator = ValueAnimator.ofFloat(from, to);
        animator.setDuration(duration);
        animator.setInterpolator(new PathInterpolator(0.2f, 0, 0, 1));
        animator.addUpdateListener(animation -> {
            onValue.accept((float) animation.getAnimatedValue());
            invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (cancelled) return;
                onValue.accept(to);
                invalidate();
                onEnd.run();
            }
        });
        animator.start();
        // Ended already if animations are turned off in Android.
        return animator.isStarted() ? animator : null;
    }

    private static void cancel(@Nullable ValueAnimator animator) {
        if (animator != null) animator.cancel();
    }

    /** Shows the island at once, for tests. */
    void showNow(boolean expand) {
        appearance = 1;
        expansion = expand ? 1 : 0;
        card.setAlpha(expansion);
        card.setVisibility(expand ? VISIBLE : INVISIBLE);
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        restartFrames();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(frame);
        cancel(expansionAnimator);
        cancel(appearanceAnimator);
    }

    /** Called when the display is turned on or off, among others. */
    void onDisplayChanged() {
        if (isMoving() != moving) restartFrames();
    }

    /** Nothing moves while the screen is off or shows the always-on display, to save power. */
    private boolean isMoving() {
        Display display = getDisplay();
        return media.playing && display != null && display.getState() == Display.STATE_ON;
    }

    private void restartFrames() {
        removeCallbacks(frame);
        moving = isMoving();
        if (moving) {
            postDelayed(frame, !isExpanded() && currentIndicator() == Indicator.EQUALIZER
                    ? EQUALIZER_FRAME_MILLISECONDS
                    : TIME_FRAME_MILLISECONDS);
        }
    }

    private void onFrame() {
        if (isExpanded()) updateTime();
        invalidate();
        restartFrames();
    }

    // endregion

    // region Drawing

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (appearance <= 0) return;

        // Appears out of the camera.
        final float collapsedWidth = IslandGeometry.lerp(collapsed.height(), collapsed.width(), appearance);
        final float collapsedLeft = collapsed.left() + (collapsed.width() - collapsedWidth) / 2;
        pill.left = IslandGeometry.lerp(collapsedLeft, expanded.left(), expansion);
        pill.right = IslandGeometry.lerp(collapsedLeft + collapsedWidth, expanded.right(), expansion);
        pill.top = IslandGeometry.lerp(collapsed.top(), expanded.top(), expansion);
        pill.bottom = IslandGeometry.lerp(collapsed.bottom(), expanded.bottom(), expansion);
        pill.offset(-window.left(), -window.top());

        final float corner = IslandGeometry.lerp(collapsed.height() / 2f, CARD_CORNER, expansion);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.BLACK);
        paint.setAlpha(Math.round(255 * Math.min(appearance * 2, 1)));
        canvas.drawRoundRect(pill, corner, corner, paint);

        final int save = canvas.save();
        path.reset();
        path.addRoundRect(pill, corner, corner, Path.Direction.CW);
        canvas.clipPath(path);
        if (expansion > 0) {
            drawGlow(canvas, leftGlow, pill.left);
            drawGlow(canvas, rightGlow, pill.right);
        }
        super.draw(canvas);
        canvas.restoreToCount(save);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(EDGE_WIDTH);
        paint.setColor(EDGE_COLOR);
        paint.setAlpha(Math.round(Color.alpha(EDGE_COLOR) * appearance));
        rect.set(pill);
        rect.inset(EDGE_WIDTH / 2, EDGE_WIDTH / 2);
        canvas.drawRoundRect(rect, corner, corner, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    /** A circle of light with a radius of 1, which {@link #drawGlow} makes larger. */
    private static Shader createGlow(int color) {
        final int rgb = color & 0xFFFFFF;
        // White thumbnails have no light, it would make the card gray.
        final int alpha = color == IslandState.NO_COLOR ? 0 : GLOW_ALPHA;
        return new RadialGradient(0, 0, 1,
                new int[]{alpha << 24 | rgb, alpha * 2 / 5 << 24 | rgb, rgb},
                new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP);
    }

    private void drawGlow(Canvas canvas, Paint glow, float centerX) {
        if (glow.getShader() == null) return;
        glowMatrix.setScale(pill.width() * 0.42f, pill.height() * 0.5f);
        glowMatrix.postTranslate(centerX, pill.bottom);
        glow.getShader().setLocalMatrix(glowMatrix);
        glow.setAlpha(Math.round(255 * expansion));
        canvas.drawRect(pill, glow);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        // The content comes in after the capsule has some width.
        final int contentAlpha = Math.round(255 * IslandGeometry.lerp(-1, 1, appearance));
        if (contentAlpha <= 0) return;

        drawArtwork(canvas, contentAlpha);

        final int indicatorAlpha = Math.round(contentAlpha * IslandGeometry.lerp(1, -1.5f, expansion));
        if (indicatorAlpha > 0) drawIndicator(canvas, indicatorAlpha);
    }

    private void drawArtwork(Canvas canvas, int alpha) {
        if (artwork == null) return;

        final float size = collapsed.height() * CONTENT_SIZE;
        rect.left = pill.left + IslandGeometry.lerp(collapsed.height() * CONTENT_MARGIN, CARD_PADDING, expansion);
        rect.top = pill.top + IslandGeometry.lerp((collapsed.height() - size) / 2, cardTop, expansion);
        rect.right = rect.left + IslandGeometry.lerp(size, artworkSpace.getLayoutParams().width, expansion);
        rect.bottom = rect.top + IslandGeometry.lerp(size, ARTWORK_HEIGHT, expansion);

        // Fills the shape and keeps the middle of the picture.
        final float scale = Math.max(rect.width() / artwork.getWidth(), rect.height() / artwork.getHeight());
        artworkMatrix.setScale(scale, scale);
        artworkMatrix.postTranslate(
                rect.centerX() - artwork.getWidth() * scale / 2,
                rect.centerY() - artwork.getHeight() * scale / 2
        );
        artworkPaint.getShader().setLocalMatrix(artworkMatrix);
        artworkPaint.setAlpha(alpha);
        final float corner = IslandGeometry.lerp(size * 0.23f, ARTWORK_CORNER, expansion);
        canvas.drawRoundRect(rect, corner, corner, artworkPaint);
    }

    /** A live stream has no end, so it shows the equalizer. */
    private Indicator currentIndicator() {
        return media.duration > 0 ? indicator : Indicator.EQUALIZER;
    }

    private void drawIndicator(Canvas canvas, int alpha) {
        final float height = collapsed.height();
        final float right = pill.right - height * CONTENT_MARGIN;
        final float centerY = collapsed.centerY() - window.top();
        paint.setColor(media.accentColor);
        paint.setAlpha(alpha);

        switch (currentIndicator()) {
            case EQUALIZER -> drawEqualizer(canvas, right, centerY, height, alpha);
            case PROGRESS -> drawProgress(canvas, right, centerY, height * CONTENT_SIZE / 2, alpha);
            case TIME_LEFT -> drawTimeLeft(canvas, right, centerY, height);
        }
    }

    /** Bars in the colors of the thumbnail, or a row of dots while paused. */
    private void drawEqualizer(Canvas canvas, float right, float centerY, float height, int alpha) {
        final int last = EQUALIZER_SPEEDS.length - 1;
        final float barWidth = height * 0.064f;
        final float maxHeight = height * 0.4f;
        final float seconds = SystemClock.uptimeMillis() % 3_600_000 / 1000f;

        for (int i = 0; i <= last; i++) {
            final float level = 0.25f + 0.75f * (float) Math.abs(Math.sin(seconds * EQUALIZER_SPEEDS[i] / 2 + i * 1.3f));
            final float barHeight = media.playing
                    ? Math.max(maxHeight * EQUALIZER_HEIGHTS[i] * level, barWidth)
                    : barWidth;
            final float barRight = right - (last - i) * barWidth * 2;
            paint.setColor(IslandState.blend(media.accentColor, media.secondAccentColor, (float) i / last));
            paint.setAlpha(alpha);
            rect.set(barRight - barWidth, centerY - barHeight / 2, barRight, centerY + barHeight / 2);
            canvas.drawRoundRect(rect, barWidth / 2, barWidth / 2, paint);
        }
    }

    private void drawProgress(Canvas canvas, float right, float centerY, float radius, int alpha) {
        final float centerX = right - radius;
        final float stroke = Math.max(radius * 0.2f, Dim.dp2);
        final float ring = radius - stroke / 2;
        rect.set(centerX - ring, centerY - ring, centerX + ring, centerY + ring);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setAlpha(alpha / 4);
        canvas.drawOval(rect, paint);
        paint.setAlpha(alpha);
        canvas.drawArc(rect, -90, 360 * media.progress(), false, paint);

        IslandButton.drawIcon(canvas, media.playing ? IslandButton.Icon.PAUSE : IslandButton.Icon.PLAY,
                centerX, centerY, radius * 0.75f, paint, iconPath);
    }

    private void drawTimeLeft(Canvas canvas, float right, float centerY, float height) {
        String text = IslandState.formatTime(media.duration - media.position());
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setFontFeatureSettings("tnum");
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setTextSize(height * 0.42f);

        // The time is not drawn behind the camera.
        final float space = indicatorMaxWidth - height * (CONTENT_MARGIN + 0.1f);
        final float width = paint.measureText(text);
        if (space > 0 && width > space) paint.setTextSize(height * 0.42f * space / width);

        canvas.drawText(text, right, centerY - (paint.ascent() + paint.descent()) / 2, paint);
    }

    // endregion

    // region Touch

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_OUTSIDE) {
            listener.onCollapse();
            return true;
        }
        if (isExpanded()) listener.onInteraction();
        return super.dispatchTouchEvent(event);
    }

    @SuppressLint("ClickableViewAccessibility") // The gestures call performClick().
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return gestures.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (!isExpanded()) listener.onExpand();
        return true;
    }

    private final class Gestures extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onDown(@NonNull MotionEvent event) {
            return true;
        }

        @Override
        public boolean onSingleTapUp(@NonNull MotionEvent event) {
            if (!isExpanded()) {
                performClick();
            } else if (event.getY() < card.getTop() + ARTWORK_HEIGHT && event.getY() >= card.getTop()) {
                // The thumbnail and the title.
                listener.onOpenApp();
            }
            return true;
        }

        @Override
        public void onLongPress(@NonNull MotionEvent event) {
            if (!isExpanded()) listener.onOpenApp();
        }

        @Override
        public boolean onFling(@Nullable MotionEvent down, @NonNull MotionEvent up, float velocityX, float velocityY) {
            final boolean horizontal = Math.abs(velocityX) > Math.abs(velocityY);
            if (isExpanded()) {
                if (!horizontal && velocityY < 0) listener.onCollapse();
            } else if (horizontal || velocityY < 0) {
                listener.onDismiss();
            } else {
                listener.onExpand();
            }
            return true;
        }
    }

    private final class SeekListener implements SeekBar.OnSeekBarChangeListener {
        @Override
        public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
            if (fromUser) showTime(media.duration * progress / SEEK_BAR_MAX);
        }

        @Override
        public void onStartTrackingTouch(SeekBar bar) {
            seeking = true;
        }

        @Override
        public void onStopTrackingTouch(SeekBar bar) {
            seeking = false;
            listener.onSeek(media.duration * bar.getProgress() / SEEK_BAR_MAX);
        }
    }

    // endregion
}
