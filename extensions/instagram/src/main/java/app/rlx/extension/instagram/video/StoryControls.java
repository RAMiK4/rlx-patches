/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.lang.ref.WeakReference;
import java.util.Locale;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;

/**
 * The bar and the speed button over the video of a story. They are above all of the story viewer, whose gestures would
 * otherwise take the touches, at the lower end of the video or, where that is higher, above the reply box.
 * <p>
 * They follow the video a few times per second, and are only there while it plays and does not move: a story that is
 * held, left or under a sheet does not play.
 */
final class StoryControls implements Runnable, VideoSeekBar.Listener {

    private static final int INTERVAL_MS = 100;
    /** Without a new position for this long, the video does not play. */
    private static final int STOPPED_MS = 700;
    /** The page does not move anymore after this time: a slow finger can stay in place for a moment. */
    private static final int STILL_MS = 150;
    /** Without a video for this long, the stories are closed. */
    private static final int GONE_MS = 4000;

    private static final float SIDE_DP = 12;
    private static final float BUTTON_WIDTH_DP = 46;
    private static final float BUTTON_HEIGHT_DP = 28;
    private static final float BOTTOM_DP = 4;

    private static final String SEEK = "seek";
    private static final String RESUME = "resume";

    /**
     * What is at the bottom of a story, over the video on a short screen. Some of them can be as large as the page: see
     * {@link #bottom}.
     */
    private static final String[] BOTTOM_IDS = {
            "reel_viewer_message_composer", "reel_viewer_message_composer_container",
            "reel_item_toolbar_inner_container", "reel_item_toolbar_container"};

    @Nullable
    private static StoryControls current;

    private final WeakReference<FrameLayout> window;
    private final LinearLayout row;
    private final VideoSeekBar bar;
    private final TextView speed;
    private final float density;

    /** Only used while the stories are open. */
    private WeakReference<Object> player;
    private int position = -1;
    private long movedAt;
    private long seenAt;
    /** Where the video was at the last check. */
    private int videoX;
    private int videoY;
    private long pageMovedAt;

    private StoryControls(FrameLayout window, Object player) {
        this.window = new WeakReference<>(window);
        this.player = new WeakReference<>(player);
        Context context = window.getContext();
        density = context.getResources().getDisplayMetrics().density;

        row = new LinearLayout(context);
        row.setGravity(Gravity.BOTTOM);
        row.setClipChildren(false);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setVisibility(View.INVISIBLE);

        bar = new VideoSeekBar(context, this);
        row.addView(bar, new LinearLayout.LayoutParams(0, VideoSeekBar.height(context), 1));

        speed = speedButton(context);
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(dp(BUTTON_WIDTH_DP), dp(BUTTON_HEIGHT_DP));
        params.leftMargin = dp(6);
        params.bottomMargin = dp((VideoSeekBar.TOUCH_HEIGHT_DP - BUTTON_HEIGHT_DP) / 2);
        row.addView(speed, params);
        window.addView(row, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.LEFT));
    }

    private TextView speedButton(Context context) {
        TextView button = new TextView(context);
        button.setTextColor(Color.WHITE);
        button.setTextSize(13);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0x73000000);
        background.setCornerRadius(dp(BUTTON_HEIGHT_DP / 2));
        button.setBackground(background);
        button.setContentDescription(str("piko_rlx_story_speed"));
        button.setOnClickListener(view -> {
            Object player = this.player.get();
            if (player == null) return;
            StoryVideo.nextSpeed(player);
            showSpeed();
        });
        return button;
    }

    private int dp(float dp) {
        return Math.round(dp * density);
    }

    /** From now on for this player, in the window of its video. */
    static void show(Object player) {
        StoryControls controls = current;
        if (controls != null && controls.row.isAttachedToWindow()) {
            controls.player = new WeakReference<>(player);
            controls.start();
            return;
        }
        if (controls != null) controls.close();

        // The player gets its video view with the first video, which can be a moment later.
        attach(player, 20);
    }

    private static void attach(Object player, int attempts) {
        View video = StoryVideo.view(player);
        View root = video == null || !video.isAttachedToWindow() ? null : video.getRootView();
        View content = root == null ? null : root.findViewById(android.R.id.content);
        if (content instanceof FrameLayout) {
            if (current != null) current.close();
            current = new StoryControls((FrameLayout) content, player);
            current.start();
        } else if (attempts > 0) {
            app.morphe.extension.shared.Utils.runOnMainThreadDelayed(() -> {
                try {
                    if (current == null) attach(player, attempts - 1);
                } catch (Exception ex) {
                    Logger.printException(() -> "Could not show the story controls", ex);
                }
            }, INTERVAL_MS);
        }
    }

    private void start() {
        position = -1;
        seenAt = SystemClock.uptimeMillis();
        bar.setVisibility(StoryVideo.hasSeekBar() ? View.VISIBLE : View.INVISIBLE);
        speed.setVisibility(StoryVideo.hasSpeedButton() ? View.VISIBLE : View.GONE);
        showSpeed();
        row.removeCallbacks(this);
        row.postDelayed(this, INTERVAL_MS);
    }

    private void close() {
        row.removeCallbacks(this);
        ViewParent parent = row.getParent();
        if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(row);
        if (current == this) current = null;
    }

    private void showSpeed() {
        speed.setText(label(StoryVideo.chosenSpeed()));
    }

    /** Such as <i>1.5x</i>. */
    @VisibleForTesting
    static String label(float speed) {
        return speed == Math.round(speed)
                ? String.format(Locale.ROOT, "%dx", Math.round(speed))
                : String.format(Locale.ROOT, "%.1fx", speed);
    }

    @Override
    public void run() {
        try {
            long now = SystemClock.uptimeMillis();
            Object player = this.player.get();
            FrameLayout window = this.window.get();
            View video = player == null ? null : StoryVideo.view(player);
            boolean seen = window != null && video != null && video.isShown() && video.getRootView() == window.getRootView();
            if (seen) {
                seenAt = now;
            } else if (now - seenAt > GONE_MS || window == null) {
                close();
                return;
            }
            boolean still = seen && isStill(video, now);
            boolean shown = seen && follow(player, now) && still && place(window, video);
            int visibility = shown ? View.VISIBLE : View.INVISIBLE;
            if (row.getVisibility() != visibility) row.setVisibility(visibility);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not update the story controls", ex);
            close();
            return;
        }
        row.postDelayed(this, INTERVAL_MS);
    }

    /** If there is a video that plays. */
    private boolean follow(Object player, long now) {
        int duration = StoryVideo.duration(player);
        int position = StoryVideo.position(player);
        if (duration <= 0 || position > duration) return false; // Also a live video.
        if (position != this.position) {
            // The first position can be the one of a video that is paused.
            if (this.position >= 0) movedAt = now;
            this.position = position;
        }
        bar.setProgress(position, duration);
        return bar.isScrubbing() || movedAt > 0 && now - movedAt < STOPPED_MS;
    }

    /** The page turns to the next story, or is pulled down. */
    private boolean isStill(View video, long now) {
        int[] location = new int[2];
        video.getLocationInWindow(location);
        if (location[0] != videoX || location[1] != videoY) pageMovedAt = now;
        videoX = location[0];
        videoY = location[1];
        return now - pageMovedAt >= STILL_MS;
    }

    /** If the video is where a story is: not while it moves to another one. */
    private boolean place(FrameLayout window, View video) {
        int[] location = new int[2];
        window.getLocationInWindow(location);
        int windowX = location[0];
        int windowY = location[1];
        video.getLocationInWindow(location);
        int left = location[0] - windowX;
        int width = video.getWidth();
        if (width <= 0 || left < -width / 2 || left + width > window.getWidth() + width / 2) return false;
        // A video that is enlarged to the screen is wider than it.
        int right = Math.min(left + width, window.getWidth());
        left = Math.max(left, 0);

        int top = location[1] - windowY;
        int bottom = bottom(video, top, Math.min(top + video.getHeight(), window.getHeight()), windowY);

        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) row.getLayoutParams();
        int rowLeft = left + dp(SIDE_DP);
        int rowWidth = right - left - 2 * dp(SIDE_DP);
        int rowTop = bottom - dp(BOTTOM_DP) - VideoSeekBar.height(window.getContext());
        if (params.leftMargin != rowLeft || params.topMargin != rowTop || params.width != rowWidth) {
            params.leftMargin = rowLeft;
            params.topMargin = rowTop;
            params.width = rowWidth;
            row.setLayoutParams(params);
        }
        return rowTop > 0;
    }

    /** The lower end of the video, or the upper one of what is over it there. */
    private static int bottom(View video, int top, int bottom, int windowY) {
        int middle = (top + bottom) / 2;
        int[] location = new int[2];
        for (String id : BOTTOM_IDS) {
            View view = near(video, ResourceUtils.getIdentifier(ResourceType.ID, id));
            if (view == null || !view.isShown() || view.getHeight() <= 0) continue;
            view.getLocationInWindow(location);
            int viewTop = location[1] - windowY;
            // One that begins further up is only the space for it.
            if (viewTop > middle) bottom = Math.min(bottom, viewTop);
        }
        return bottom;
    }

    /** The view with this id on the page of the video: the pages before and after it have one too. */
    @Nullable
    @VisibleForTesting
    static View near(View video, int id) {
        if (id == 0) return null;
        ViewParent parent = video.getParent();
        while (parent instanceof ViewGroup) {
            View view = ((ViewGroup) parent).findViewById(id);
            if (view != null) return view;
            parent = parent.getParent();
        }
        return null;
    }

    @Override
    public void onScrubStart() {
        Object player = this.player.get();
        if (player != null) StoryVideo.pause(player, SEEK);
    }

    @Override
    public void onSeek(int position) {
        Object player = this.player.get();
        if (player == null) return;
        // At the very end the story is over before it can go on.
        StoryVideo.seek(player, Math.max(0, Math.min(position, StoryVideo.duration(player) - INTERVAL_MS)));
        StoryVideo.resume(player, RESUME);
        movedAt = SystemClock.uptimeMillis();
    }

    @Override
    public void onScrubCancel() {
        Object player = this.player.get();
        if (player != null) StoryVideo.resume(player, RESUME);
    }
}
