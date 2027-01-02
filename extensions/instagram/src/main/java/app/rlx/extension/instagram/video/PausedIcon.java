/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;

/** The play icon in the middle of a feed video that the user has paused. It moves with the video. */
final class PausedIcon implements View.OnAttachStateChangeListener {

    private static final String ICON = "instagram_play_filled_24";
    private static final float SIZE_DP = 60;
    private static final float PADDING_DP = 17;

    @Nullable
    private static PausedIcon current;

    private final View video;
    private final ImageView view;

    private PausedIcon(View video, FrameLayout container, Drawable icon) {
        this.video = video;
        float density = container.getResources().getDisplayMetrics().density;
        view = new ImageView(container.getContext());
        // Touches go to the video.
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        view.setImageDrawable(icon);
        int padding = Math.round(PADDING_DP * density);
        view.setPadding(padding, padding, padding, padding);
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.OVAL);
        background.setColor(0x99000000);
        view.setBackground(background);
        int size = Math.round(SIZE_DP * density);
        container.addView(view, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        video.addOnAttachStateChangeListener(this);
    }

    static void show(@Nullable View video) {
        ViewParent parent = video == null ? null : video.getParent();
        if (!(parent instanceof FrameLayout)) return;
        if (current != null && current.video == video && current.view.getParent() == parent) {
            // Instagram can put the cover of the video over it.
            FrameLayout container = (FrameLayout) parent;
            if (container.getChildAt(container.getChildCount() - 1) != current.view) current.view.bringToFront();
            return;
        }
        hide();
        Drawable icon = ResourceUtils.getDrawable(ICON);
        if (icon == null) return;
        icon = icon.mutate();
        icon.setTint(Color.WHITE);
        current = new PausedIcon(video, (FrameLayout) parent, icon);
    }

    static void hide() {
        if (current != null) current.remove();
    }

    private void remove() {
        if (current == this) current = null;
        video.removeOnAttachStateChangeListener(this);
        ViewParent parent = view.getParent();
        if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(view);
    }

    @Override
    public void onViewAttachedToWindow(@NonNull View view) {
    }

    /** Another post is shown in its place. */
    @Override
    public void onViewDetachedFromWindow(@NonNull View view) {
        // Not while the views are being taken away.
        Utils.runOnMainThread(this::remove);
    }
}
