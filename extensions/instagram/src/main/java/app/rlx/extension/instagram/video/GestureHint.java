/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.morphe.extension.shared.ResourceUtils;

/**
 * A short text or an icon over the video for what a gesture did, such as <i>+10 s</i>. It goes away by itself.
 */
final class GestureHint implements Runnable {

    private static final int SHOWN_MS = 700;
    private static final int FADE_MS = 200;
    private static final float SIDE_DP = 40;
    private static final float ICON_DP = 24;

    @Nullable
    private static GestureHint current;

    private final TextView view;

    private GestureHint(FrameLayout window) {
        Context context = window.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        view = new TextView(context);
        view.setTextColor(Color.WHITE);
        view.setTextSize(16);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        int horizontal = Math.round(16 * density);
        int vertical = Math.round(9 * density);
        view.setPadding(horizontal, vertical, horizontal, vertical);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0x99000000);
        background.setCornerRadius(100 * density);
        view.setBackground(background);

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        params.leftMargin = Math.round(SIDE_DP * density);
        params.rightMargin = params.leftMargin;
        window.addView(view, params);
    }

    /**
     * @param source  Any view of the window.
     * @param gravity Where in the window.
     */
    static void show(@NonNull View source, String text, int gravity) {
        show(source, text, null, gravity, 0);
    }

    /**
     * @param video The icon is shown in the middle of it.
     * @param name  One of the icons of Instagram.
     */
    static void showIcon(@NonNull View video, String name) {
        View content = video.getRootView().findViewById(android.R.id.content);
        Drawable icon = ResourceUtils.getDrawable(name);
        if (content == null || icon == null) return;
        icon = icon.mutate();
        icon.setTint(Color.WHITE);
        int size = Math.round(ICON_DP * content.getResources().getDisplayMetrics().density);
        icon.setBounds(0, 0, size, size);

        int[] place = new int[2];
        content.getLocationOnScreen(place);
        int middle = -place[1] + video.getHeight() / 2 - content.getHeight() / 2;
        video.getLocationOnScreen(place);
        show(video, "", icon, Gravity.CENTER, middle + place[1]);
    }

    private static void show(View source, String text, @Nullable Drawable icon, int gravity, int down) {
        View content = source.getRootView().findViewById(android.R.id.content);
        if (!(content instanceof FrameLayout)) return;

        GestureHint hint = current;
        if (hint == null || hint.view.getParent() != content) {
            if (hint != null) hint.remove();
            hint = new GestureHint((FrameLayout) content);
            current = hint;
        }
        TextView view = hint.view;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        if (params.gravity != gravity) {
            params.gravity = gravity;
            view.setLayoutParams(params);
        }
        view.setTranslationY(down);
        view.setCompoundDrawables(icon, null, null, null);
        view.setText(text);
        view.animate().cancel();
        view.setAlpha(1);
        view.removeCallbacks(hint);
        view.postDelayed(hint, SHOWN_MS);
    }

    @Override
    public void run() {
        view.animate().alpha(0).setDuration(FADE_MS).withEndAction(this::remove);
    }

    private void remove() {
        if (current == this) current = null;
        view.removeCallbacks(this);
        ViewParent parent = view.getParent();
        if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(view);
    }
}
