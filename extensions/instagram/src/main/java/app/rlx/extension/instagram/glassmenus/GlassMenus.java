/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.glassmenus;

import static app.morphe.extension.instagram.settings.RestartPolicy.NOT_REQUIRED;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.PopupWindow;

import androidx.annotation.ChecksSdkIntAtLeast;
import androidx.annotation.Nullable;

import java.util.function.BooleanSupplier;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.rlx.extension.instagram.direct.MessageMenuFix;
import app.rlx.extension.instagram.glass.GlassSettings;
import app.rlx.extension.piko.glass.GlassPanel;

/**
 * Glass menus: Instagram's bottom sheets (the menu of a post or a reel, the share sheet, the comments and the
 * other sheets of the app), its context menus and the dialogs of Piko, such as the download options, drawn as
 * frosted glass with the content behind them blurred. The comment box at the bottom of Reels is a glass pill.
 * <p>
 * The sheets of Instagram are views inside the window of the activity, so the views behind a sheet are recorded
 * into a blurred render node ({@link GlassPanel}). A context menu is a popup window of its own, and the window of
 * the activity behind it is recorded the same way. Videos are copied frame by frame, as a video surface is not part
 * of the views. Needs Android 12.
 */
@SuppressWarnings("unused")
public final class GlassMenus {

    /** Turns all of the glass menus on or off, the settings below one kind each. */
    public static final BooleanSetting GLASS_MENUS = new BooleanSetting("rlx_glass_menus", true, NOT_REQUIRED);
    public static final BooleanSetting SHEETS = new BooleanSetting("rlx_glass_menus_sheets", true, NOT_REQUIRED);
    public static final BooleanSetting COMMENTS = new BooleanSetting("rlx_glass_menus_comments", true, NOT_REQUIRED);
    public static final BooleanSetting CONTEXT_MENUS =
            new BooleanSetting("rlx_glass_menus_context_menus", true, NOT_REQUIRED);
    public static final BooleanSetting DIALOGS = new BooleanSetting("rlx_glass_menus_dialogs", true, NOT_REQUIRED);
    public static final BooleanSetting REELS_COMMENT_BOX =
            new BooleanSetting("rlx_glass_menus_reels_comment_box", true, NOT_REQUIRED);

    /** Views only the comments have inside a sheet: the composer, or the stub it is made from. */
    private static final String[] COMMENTS_VIEW_IDS = {
            "comment_composer_parent_updated",
            "comment_composer_container_updated_stub",
            "comment_overswipe_dismiss_container",
    };
    /** How long a new sheet is searched for the comments: its content can come later than the sheet. */
    private static final long COMMENTS_SEARCH_MS = 3000;

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

    private static int sheetPanelId;
    @Nullable
    private static int[] commentsViewIds;

    /** How deep the panel of a dialog is searched inside the content of its window. */
    private static final int DIALOG_PANEL_SEARCH_LEVELS = 3;

    /** How many parents of the text of the comment box of Reels are searched for its pill. */
    private static final int COMMENT_PILL_SEARCH_LEVELS = 3;

    private GlassMenus() {
    }

    /**
     * Injection point: settings initialization, once at app start.
     */
    public static void enable() {
        included = true;
    }

    /**
     * @return If the setting is shown in Piko settings.
     */
    public static boolean isIncluded() {
        return included;
    }

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    public static boolean isAvailable() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
    }

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    public static boolean isEnabled() {
        return included && isAvailable() && SharedPref.getBooleanPref(GLASS_MENUS);
    }

    private static boolean isEnabled(BooleanSetting kind) {
        return isEnabled() && SharedPref.getBooleanPref(kind);
    }

    private static void apply(View view, int kind, BooleanSupplier enabled) {
        GlassPanel.apply(view, kind, enabled, GlassSettings.MENU_BLUR::get, GlassSettings.MENU_TINT::get);
    }

    /**
     * The setting of a sheet, from what is inside: the comments have a setting of their own.
     */
    private static final class SheetSetting implements BooleanSupplier {
        private final View panel;
        private final long createdAt = SystemClock.uptimeMillis();
        private boolean comments;

        SheetSetting(View panel) {
            this.panel = panel;
        }

        @Override
        public boolean getAsBoolean() {
            if (!isEnabled()) return false;
            final boolean sheets = SharedPref.getBooleanPref(SHEETS);
            // The content only matters if the two settings differ.
            if (sheets == SharedPref.getBooleanPref(COMMENTS)) return sheets;
            if (!comments && SystemClock.uptimeMillis() - createdAt < COMMENTS_SEARCH_MS) {
                comments = holdsComments(panel);
            }
            // The setting of the comments is the opposite of the one of the other sheets here.
            return comments ? !sheets : sheets;
        }
    }

    static boolean holdsComments(View panel) {
        if (commentsViewIds == null) {
            int[] ids = new int[COMMENTS_VIEW_IDS.length];
            for (int i = 0; i < ids.length; i++) {
                ids[i] = ResourceUtils.getIdentifier(ResourceType.ID, COMMENTS_VIEW_IDS[i]);
            }
            commentsViewIds = ids;
        }
        for (int id : commentsViewIds) {
            if (id != 0 && panel.findViewById(id) != null) return true;
        }
        return false;
    }

    /**
     * Injection point: the view of a bottom sheet of Instagram was created
     * ({@code BottomSheetFragment.onViewCreated}). The panel of the sheet is its view {@code bottom_sheet_container}.
     */
    public static void onBottomSheetView(@Nullable View view) {
        if (view == null || !isEnabled()) return;
        try {
            if (sheetPanelId == 0) {
                sheetPanelId = ResourceUtils.getIdentifier(ResourceType.ID, "bottom_sheet_container");
            }
            View panel = sheetPanelId == 0 ? null : view.findViewById(sheetPanelId);
            if (panel == null) {
                Logger.printDebug(() -> "Glass menus: no panel in bottom sheet " + view);
                return;
            }
            apply(panel, GlassPanel.KIND_SHEET, new SheetSetting(panel));
        } catch (Throwable ex) {
            Logger.printException(() -> "Glass menus: bottom sheet failure", ex);
        }
    }

    /**
     * Injection point: a context menu of Instagram was created, the popup of a long press
     * ({@code IgdsContextMenu}). Its content view is the panel of the menu.
     */
    public static void onContextMenu(@Nullable PopupWindow popup) {
        MessageMenuFix.onContextMenu(popup);
        if (popup == null || !isEnabled(CONTEXT_MENUS)) return;
        try {
            View content = popup.getContentView();
            if (content != null) {
                apply(content, GlassPanel.KIND_POPUP, () -> isEnabled(CONTEXT_MENUS));
            }
        } catch (Throwable ex) {
            Logger.printException(() -> "Glass menus: context menu failure", ex);
        }
    }

    /**
     * Injection point (RLX in Piko's {@code InstagramDialogBox.getDialog}): a dialog of Piko, such as the download
     * options, before it is shown. Its panel is the window background, which is moved to the content of the window,
     * so the glass has the shape of the panel and not of the window.
     */
    public static void onDialog(@Nullable Dialog dialog) {
        if (dialog == null || !isEnabled(DIALOGS)) return;
        try {
            Window window = dialog.getWindow();
            if (window == null) return;
            View decor = window.getDecorView();
            // After Instagram sets the window background, which it can do when the dialog is shown.
            decor.post(() -> styleDialog(window, decor));
        } catch (Throwable ex) {
            Logger.printException(() -> "Glass menus: dialog failure", ex);
        }
    }

    private static void styleDialog(Window window, View decor) {
        try {
            View content = decor.findViewById(android.R.id.content);
            if (!(content instanceof ViewGroup group) || group.getChildCount() == 0) return;
            // The panel of a dialog with a title is a view inside the content, with a background of one color.
            View panel = findDialogPanel(group);
            if (panel == null) panel = group.getChildAt(0);
            Drawable background = decor.getBackground();
            final boolean opaqueWindow = background != null
                    && Color.alpha(GlassPanel.colorOf(background, null)) >= 0xF0;
            if (panel.getBackground() == null && !opaqueWindow) {
                Logger.printDebug(() -> "Glass menus: dialog without a background");
                return;
            }
            if (opaqueWindow) {
                // The window keeps the margins of its background around the panel, so the dialog keeps its size.
                Rect margins = new Rect();
                background.getPadding(margins);
                window.setBackgroundDrawable(new InsetDrawable(new ColorDrawable(Color.TRANSPARENT),
                        margins.left, margins.top, margins.right, margins.bottom));
                if (panel.getBackground() == null) {
                    // The window background was the panel: it is moved to the content.
                    Drawable inner = background instanceof InsetDrawable inset && inset.getDrawable() != null
                            ? inset.getDrawable()
                            : background;
                    panel.setBackground(inner);
                }
                // The views of the window around the panel can have a background of the theme too.
                for (ViewParent parent = panel.getParent(); parent instanceof View frame && frame != decor;
                     parent = frame.getParent()) {
                    frame.setBackground(null);
                }
            }
            apply(panel, GlassPanel.KIND_DIALOG, () -> isEnabled(DIALOGS));
        } catch (Throwable ex) {
            Logger.printException(() -> "Glass menus: dialog style failure", ex);
        }
    }

    /**
     * @return The first view inside the content of a dialog, at most a few levels deep, with a background of one
     *         opaque color.
     */
    @Nullable
    private static View findDialogPanel(ViewGroup content) {
        java.util.ArrayDeque<View> queue = new java.util.ArrayDeque<>();
        java.util.ArrayDeque<Integer> depths = new java.util.ArrayDeque<>();
        queue.add(content);
        depths.add(0);
        while (!queue.isEmpty()) {
            View current = queue.remove();
            final int depth = depths.remove();
            if (current != content && current.getBackground() != null
                    && Color.alpha(GlassPanel.colorOf(current.getBackground(), null)) >= 0xF0) {
                return current;
            }
            if (depth < DIALOG_PANEL_SEARCH_LEVELS && current instanceof ViewGroup group) {
                for (int i = 0, count = group.getChildCount(); i < count; i++) {
                    queue.add(group.getChildAt(i));
                    depths.add(depth + 1);
                }
            }
        }
        return null;
    }

    /**
     * Injection point: the text of the comment box at the bottom of Reels ({@code comment_composer_text_view}) was
     * found. The pill around the text is drawn as glass, like the glass navigation bar.
     */
    public static void onReelsCommentBox(@Nullable View text) {
        if (text == null || !isEnabled(REELS_COMMENT_BOX)) return;
        try {
            // The pill is known once the views are laid out.
            text.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    if (text.getWidth() <= 0) return true;
                    text.getViewTreeObserver().removeOnPreDrawListener(this);
                    View pill = findCommentPill(text);
                    if (pill != null) {
                        apply(pill, GlassPanel.KIND_PILL, () -> isEnabled(REELS_COMMENT_BOX));
                    } else {
                        Logger.printDebug(() -> "Glass menus: no pill around the Reels comment box");
                    }
                    return true;
                }
            });
        } catch (Throwable ex) {
            Logger.printException(() -> "Glass menus: Reels comment box failure", ex);
        }
    }

    /**
     * @return The text or the nearest parent of it with a background, narrower than the screen.
     */
    @Nullable
    private static View findCommentPill(View text) {
        final int screenWidth = text.getResources().getDisplayMetrics().widthPixels;
        View current = text;
        for (int level = 0; level <= COMMENT_PILL_SEARCH_LEVELS && current != null; level++) {
            if (current.getBackground() != null && current.getWidth() > 0 && current.getWidth() < screenWidth) {
                return current;
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View view ? view : null;
        }
        return null;
    }
}
