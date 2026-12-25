/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;

import java.util.Arrays;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.IntegerSetting;
import app.morphe.extension.shared.settings.preference.SeekBarsPreviewPreference;
import app.morphe.extension.shared.ui.Dim;
import app.rlx.extension.shared.island.DynamicIsland.Screen;
import app.rlx.extension.shared.island.IslandGeometry.Box;
import app.rlx.extension.shared.island.IslandGeometry.Placement;

/**
 * Sets the size and the position of the island. The real island is shown at the top of the screen and follows the
 * sliders, and a small picture of the screen shows it also without the permission.
 */
@SuppressWarnings("unused")
public class IslandPlacementPreference extends SeekBarsPreviewPreference {

    private static final IntegerSetting[] SETTINGS = {
            IslandSettings.OFFSET_Y,
            IslandSettings.OFFSET_X,
            IslandSettings.HEIGHT,
            IslandSettings.WIDTH,
            IslandSettings.TAP_AREA
    };

    private static final String[] TITLES = {
            "morphe_dynamic_island_offset_y_title",
            "morphe_dynamic_island_offset_x_title",
            "morphe_dynamic_island_height_title",
            "morphe_dynamic_island_width_title",
            "morphe_dynamic_island_tap_area_title"
    };

    public IslandPlacementPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    /** The last one, the touch area, is only needed for a window below the status bar. */
    private static int count() {
        return IslandService.isOn() ? SETTINGS.length - 1 : SETTINGS.length;
    }

    @Override
    protected IntegerSetting[] getSettings() {
        return Arrays.copyOf(SETTINGS, count());
    }

    @Override
    protected String[] getTitleKeys() {
        return Arrays.copyOf(TITLES, count());
    }

    @Override
    protected View createPreview(Context context, int[] values) {
        return new PreviewView(context, values);
    }

    @Override
    protected void updatePreview(View preview, int[] values) {
        ((PreviewView) preview).update();
    }

    /** The top of the screen with the island, and the area below the status bar that reacts to touches. */
    private static final class PreviewView extends View {
        private static final int HEIGHT = Dim.dp(120);

        private final int[] values;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        PreviewView(Context context, int[] values) {
            super(context);
            this.values = values;
        }

        private Placement placement() {
            return DynamicIsland.placement(values[3], values[2], values[1], values[0],
                    values.length > 4 ? values[4] : 0);
        }

        void update() {
            invalidate();
            if (isAttachedToWindow()) DynamicIsland.showPreview(placement());
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            DynamicIsland.showPreview(placement());
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            DynamicIsland.hidePreview();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), widthMeasureSpec), HEIGHT);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            drawPreviewScreen(canvas, paint, rect, getWidth(), getHeight(), 1);

            Screen screen = Screen.read();
            Placement placement = placement();
            Box island = IslandGeometry.collapsed(
                    screen.width(), screen.statusBarHeight(), screen.camera(), placement);
            Box window = IslandGeometry.collapsedWindow(
                    island, screen.statusBarHeight(), IslandService.isOn(), placement);

            final int save = canvas.save();
            final float scale = (float) getWidth() / screen.width();
            canvas.scale(scale, scale);

            paint.setColor(Utils.isDarkModeEnabled() ? 0x40FFFFFF : 0x30000000);
            drawBox(canvas, window, Dim.dp12);
            paint.setColor(0xFF000000);
            drawBox(canvas, island, island.height() / 2f);
            if (screen.camera() != null) {
                paint.setColor(0xFF303030);
                drawBox(canvas, screen.camera(), Math.min(screen.camera().width(), screen.camera().height()) / 2f);
            }
            canvas.restoreToCount(save);
        }

        private void drawBox(Canvas canvas, Box box, float corner) {
            rect.set(box.left(), box.top(), box.right(), box.bottom());
            canvas.drawRoundRect(rect, corner, corner, paint);
        }
    }
}
