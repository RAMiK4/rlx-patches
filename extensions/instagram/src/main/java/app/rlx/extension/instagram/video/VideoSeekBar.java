/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import java.util.Locale;

/**
 * A thin progress bar over a video that can be dragged. Only the lower part takes touches: while the bar is dragged,
 * the time is shown above it.
 */
public final class VideoSeekBar extends View {

    public interface Listener {
        /** The bar is held: the position it shows is the one of the finger from now on. */
        void onScrubStart();

        /** The finger is up again. */
        void onSeek(int position);

        /** Something else took the touch: the video goes on where it was. */
        void onScrubCancel();
    }

    /** The height of the area that takes touches. */
    static final float TOUCH_HEIGHT_DP = 36;
    private static final float LABEL_HEIGHT_DP = 30;
    private static final float LINE_DP = 3;
    private static final float HELD_LINE_DP = 6;
    private static final float THUMB_DP = 7;
    private static final float TEXT_DP = 13;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final int touchSlop;
    private final Listener listener;

    private int position;
    private int duration;
    private boolean touching;
    private boolean scrubbing;
    private int scrubPosition;
    private float downX;
    private float downY;

    public VideoSeekBar(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        paint.setTextSize(TEXT_DP * density);
        paint.setTextAlign(Paint.Align.CENTER);
        setContentDescription(str("piko_rlx_video_seek_bar"));
    }

    /** The height of the view, with the space for the time above the bar. */
    static int height(Context context) {
        return Math.round((TOUCH_HEIGHT_DP + LABEL_HEIGHT_DP) * context.getResources().getDisplayMetrics().density);
    }

    public void setProgress(int position, int duration) {
        if (this.position == position && this.duration == duration) return;
        this.position = position;
        this.duration = duration;
        if (!scrubbing) invalidate();
    }

    public boolean isScrubbing() {
        return scrubbing;
    }

    @VisibleForTesting
    int shownPosition() {
        return scrubbing ? scrubPosition : position;
    }

    private float inset() {
        return THUMB_DP * density;
    }

    private int positionAt(float x) {
        float width = getWidth() - 2 * inset();
        if (width <= 0) return position;
        float fraction = Math.max(0, Math.min(1, (x - inset()) / width));
        return Math.round(fraction * duration);
    }

    @SuppressLint("ClickableViewAccessibility") // The whole bar is a gesture, there is nothing to click.
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (duration <= 0 || event.getY() < getHeight() - TOUCH_HEIGHT_DP * density) return false;
                touching = true;
                downX = event.getX();
                downY = event.getY();
                keepTouch(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!touching) return false;
                if (!scrubbing) {
                    float dx = Math.abs(event.getX() - downX);
                    float dy = Math.abs(event.getY() - downY);
                    if (dy > touchSlop && dy > dx) {
                        // A scroll that started on the bar.
                        touching = false;
                        keepTouch(false);
                        return false;
                    }
                    if (dx <= touchSlop / 2f) return true;
                    startScrubbing();
                }
                scrubTo(event.getX());
                return true;
            case MotionEvent.ACTION_UP:
                if (!touching) return false;
                if (!scrubbing) startScrubbing();
                scrubTo(event.getX());
                stopScrubbing();
                position = scrubPosition;
                listener.onSeek(scrubPosition);
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (scrubbing) {
                    stopScrubbing();
                    listener.onScrubCancel();
                }
                touching = false;
                return true;
            default:
                return touching;
        }
    }

    private void startScrubbing() {
        scrubbing = true;
        scrubPosition = position;
        listener.onScrubStart();
    }

    private void scrubTo(float x) {
        scrubPosition = positionAt(x);
        invalidate();
    }

    private void stopScrubbing() {
        scrubbing = false;
        touching = false;
        keepTouch(false);
        invalidate();
    }

    private void keepTouch(boolean keep) {
        ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(keep);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (duration <= 0) return;
        float left = inset();
        float right = getWidth() - inset();
        if (right <= left) return;

        float half = (scrubbing ? HELD_LINE_DP : LINE_DP) * density / 2;
        float y = getHeight() - TOUCH_HEIGHT_DP * density / 2;
        float end = left + (right - left) * Math.min(1, (float) shownPosition() / duration);

        // A dark edge, for bright videos.
        paint.setColor(0x40000000);
        line(canvas, left - density, right + density, y, half + density);
        paint.setColor(0x66FFFFFF);
        line(canvas, left, right, y, half);
        paint.setColor(0xFFFFFFFF);
        line(canvas, left, Math.max(end, left + 2 * half), y, half);
        if (!scrubbing) return;

        canvas.drawCircle(end, y, THUMB_DP * density, paint);
        String label = time(scrubPosition) + " / " + time(duration);
        float width = paint.measureText(label) / 2 + 10 * density;
        float middle = Math.max(width, Math.min(getWidth() - width, end));
        float labelY = LABEL_HEIGHT_DP * density / 2;
        paint.setColor(0xB3000000);
        line(canvas, middle - width, middle + width, labelY, 13 * density);
        paint.setColor(0xFFFFFFFF);
        canvas.drawText(label, middle, labelY - (paint.ascent() + paint.descent()) / 2, paint);
    }

    private void line(Canvas canvas, float left, float right, float y, float half) {
        canvas.drawRoundRect(left, y - half, right, y + half, half, half, paint);
    }

    /** Minutes and seconds, such as <i>1:05</i>. */
    @VisibleForTesting
    static String time(int milliseconds) {
        int seconds = milliseconds / 1000;
        if (seconds >= 3600) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
        }
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }
}
