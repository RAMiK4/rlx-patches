/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.hardware.display.DisplayManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.ContextThemeWrapper;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.WindowInsets;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.ui.Dim;
import app.morphe.extension.shared.utils.ActivityLifecycleAdapter;
import app.rlx.extension.shared.island.IslandGeometry.Box;
import app.rlx.extension.shared.island.IslandGeometry.Placement;

/**
 * An island around the camera with the playback of the app while it plays in the background.
 * <p>
 * The islands of the phone makers only show the apps of a list, by their package name. This one is a window of the
 * app itself, so it works on every phone. The window belongs to {@link IslandService} if it is turned on, which is
 * above the status bar, and else needs the permission to display over other apps, which is below the status bar.
 */
@SuppressWarnings("unused")
public final class DynamicIsland {

    /** So the island does not flash when the app opens another of its screens. */
    private static final long SHOW_DELAY_MILLISECONDS = 350;
    private static final long COLLAPSE_DELAY_MILLISECONDS = 6000;
    /** Android connects the service after the app is started. */
    private static final long ASK_DELAY_MILLISECONDS = 3000;
    private static final long NOT_CONTINUED = Long.MIN_VALUE / 2;
    private static final int CARD_MARGIN = Dim.dp8;
    private static final int CARD_MAX_WIDTH = Dim.dp(400);
    /** Larger than the thumbnail is shown on any screen. */
    private static final int ARTWORK_MAX_WIDTH = 480;

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());

    private static volatile WeakReference<MediaSession> sessionRef = new WeakReference<>(null);
    /** If the media changed while the island was turned off, so it has to be read from the session. */
    private static volatile boolean mediaMissed;

    // All below is only used on the main thread.
    private static final Set<Activity> STARTED_ACTIVITIES = Collections.newSetFromMap(new WeakHashMap<>());
    private static final IslandMedia MEDIA = new IslandMedia();
    /** Counts the artworks, so a slow one does not replace a newer one. */
    private static int artworkId;
    private static boolean registered;
    private static boolean dismissed;
    /** Time the video was paused while the island was shown, or {@link #NOT_CONTINUED}. */
    private static long pausedAt = NOT_CONTINUED;

    @Nullable
    private static Placement previewPlacement;
    /** The title of a preview without media, which is not shown as media later. */
    @Nullable
    private static String previewTitle;
    /** The host of windows below the status bar, which also knows the size of the screen. */
    @Nullable
    private static Host overlayHost;
    /** The host of {@link #view}. */
    @Nullable
    private static Host viewHost;
    @Nullable
    private static IslandView view;
    @Nullable
    private static Bitmap appIcon;
    private static boolean hiding;

    private static final Runnable UPDATE = DynamicIsland::update;
    private static final Runnable COLLAPSE = DynamicIsland::collapse;

    private static final DisplayManager.DisplayListener DISPLAY_LISTENER = new DisplayManager.DisplayListener() {
        @Override
        public void onDisplayAdded(int displayId) {
        }

        @Override
        public void onDisplayRemoved(int displayId) {
        }

        @Override
        public void onDisplayChanged(int displayId) {
            if (displayId != Display.DEFAULT_DISPLAY) return;
            if (view != null) view.onDisplayChanged();
            // Also called for the brightness and the refresh rate.
            if (!Screen.read().equals(shownScreen)) update();
        }
    };
    /** The screen is turned on or off, or unlocked. */
    private static final BroadcastReceiver SCREEN_RECEIVER = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            update();
        }
    };
    private static boolean listeningToScreen;
    /** Has to be unregistered with the context it was registered with, and the one of the app can change. */
    @Nullable
    private static Context receiverContext;
    @Nullable
    private static Screen shownScreen;

    private DynamicIsland() {
    }

    // region Hooks

    /**
     * Injection point. Called when the main activity is created.
     */
    public static void initialize(Activity activity) {
        try {
            IslandSettings.load();
            HANDLER.postDelayed(() -> askForService(activity), ASK_DELAY_MILLISECONDS);
            if (registered) return;
            registered = true;
            activity.getApplication().registerActivityLifecycleCallbacks(new AppVisibility());
        } catch (Exception ex) {
            Logger.printException(() -> "initialize failure", ex);
        }
    }

    /**
     * Injection point. Can be called on any thread.
     */
    public static void onSetMetadata(MediaSession session, @Nullable MediaMetadata metadata) {
        try {
            if (sessionRef.get() != session) sessionRef = new WeakReference<>(session);
            if (!IslandSettings.ENABLED.get()) {
                mediaMissed = true;
                return;
            }
            Utils.runOnMainThreadNowOrLater(() -> {
                setMetadata(metadata);
                update();
            });
        } catch (Exception ex) {
            Logger.printException(() -> "onSetMetadata failure", ex);
        }
    }

    /**
     * Injection point. Can be called on any thread.
     */
    public static void onSetPlaybackState(@Nullable PlaybackState state) {
        try {
            if (!IslandSettings.ENABLED.get()) {
                mediaMissed = true;
                return;
            }
            Utils.runOnMainThreadNowOrLater(() -> {
                setPlaybackState(state);
                update();
            });
        } catch (Exception ex) {
            Logger.printException(() -> "onSetPlaybackState failure", ex);
        }
    }

    // endregion

    /**
     * Without the service, the icons of the status bar are over the island and take most of the touches on it. Android
     * also turns the service off by itself, such as when the app is force stopped. Asks once each time.
     */
    private static void askForService(Activity activity) {
        try {
            if (!IslandSettings.ENABLED.get() || !IslandService.isDeclared(activity)) return;
            if (IslandService.isOn()) {
                if (IslandSettings.SERVICE_ASKED.get()) IslandSettings.SERVICE_ASKED.save(false);
            } else if (!IslandSettings.SERVICE_ASKED.get() && STARTED_ACTIVITIES.contains(activity)
                    && !IslandService.isTurnedOn(activity)) {
                IslandPermission.requestService(activity, () -> {
                });
            }
        } catch (Exception ex) {
            Logger.printException(() -> "askForService failure", ex);
        }
    }

    /** Called when {@link IslandService} is turned on or off, so the island moves to its other window. */
    static void onWindowChanged() {
        // Also turned on by Android when the phone starts, before the app was opened or plays anything.
        if (!registered && getController() == null) return;
        remove();
        update();
    }

    private static final class AppVisibility extends ActivityLifecycleAdapter {
        @Override
        public void onActivityStarted(@NonNull Activity activity) {
            STARTED_ACTIVITIES.add(activity);
            dismissed = false;
            update();
        }

        @Override
        public void onActivityStopped(@NonNull Activity activity) {
            STARTED_ACTIVITIES.remove(activity);
            if (!STARTED_ACTIVITIES.isEmpty() || !IslandSettings.ENABLED.get()) return;
            readMissedMedia();
            HANDLER.removeCallbacks(UPDATE);
            HANDLER.postDelayed(UPDATE, SHOW_DELAY_MILLISECONDS);
        }
    }

    // region Media

    @Nullable
    private static MediaController getController() {
        MediaSession session = sessionRef.get();
        return session == null ? null : session.getController();
    }

    /** The island may have been turned on after the video started. */
    private static void readMissedMedia() {
        try {
            MediaController controller = getController();
            if (!mediaMissed || controller == null) return;
            mediaMissed = false;
            setMetadata(controller.getMetadata());
            setPlaybackState(controller.getPlaybackState());
        } catch (Exception ex) {
            Logger.printException(() -> "readMissedMedia failure", ex);
        }
    }

    private static void setMetadata(@Nullable MediaMetadata metadata) {
        final int id = ++artworkId;
        String oldTitle = MEDIA.title;
        MEDIA.title = metadata == null ? "" : firstText(metadata,
                MediaMetadata.METADATA_KEY_DISPLAY_TITLE, MediaMetadata.METADATA_KEY_TITLE);
        MEDIA.artist = metadata == null ? "" : firstText(metadata,
                MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
                MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        MEDIA.duration = metadata == null ? 0 : metadata.getLong(MediaMetadata.METADATA_KEY_DURATION);
        showMedia();

        Bitmap artwork = metadata == null ? null : firstBitmap(metadata,
                MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART,
                MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if (artwork == null) {
            // The thumbnail of a video often comes after its title. The old one stays only for the same video.
            if (!MEDIA.title.equals(oldTitle)) setArtwork(null, IslandState.NO_COLOR, IslandState.NO_COLOR);
            return;
        }

        Utils.runOnBackgroundThread(() -> {
            try {
                Bitmap copy = copyArtwork(artwork);
                Bitmap small = Bitmap.createScaledBitmap(copy, 16, 16, true);
                int[] pixels = new int[16 * 16];
                small.getPixels(pixels, 0, 16, 0, 0, 16, 16);
                final int[] colors = IslandState.accentColors(pixels, 16);
                Utils.runOnMainThread(() -> {
                    if (id != artworkId) return;
                    setArtwork(copy, colors[0], colors[1]);
                });
            } catch (Exception ex) {
                Logger.printException(() -> "Could not read the artwork", ex);
            }
        });
    }

    private static void setArtwork(@Nullable Bitmap artwork, int accentColor, int secondAccentColor) {
        MEDIA.artwork = artwork;
        MEDIA.accentColor = accentColor;
        MEDIA.secondAccentColor = secondAccentColor;
        showMedia();
    }

    /** The app can recycle its bitmap, and the pixels of a hardware bitmap cannot be read. */
    private static Bitmap copyArtwork(Bitmap artwork) {
        final float scale = Math.min((float) ARTWORK_MAX_WIDTH / artwork.getWidth(), 1);
        Bitmap software = artwork.copy(Bitmap.Config.ARGB_8888, false);
        return Bitmap.createScaledBitmap(software,
                Math.max(Math.round(artwork.getWidth() * scale), 1),
                Math.max(Math.round(artwork.getHeight() * scale), 1), true);
    }

    private static String firstText(MediaMetadata metadata, String... keys) {
        for (String key : keys) {
            CharSequence text = metadata.getText(key);
            if (text != null && text.length() > 0) return text.toString();
        }
        return "";
    }

    @Nullable
    private static Bitmap firstBitmap(MediaMetadata metadata, String... keys) {
        for (String key : keys) {
            Bitmap bitmap = metadata.getBitmap(key);
            if (bitmap != null && !bitmap.isRecycled()) return bitmap;
        }
        return null;
    }

    private static void setPlaybackState(@Nullable PlaybackState state) {
        final boolean wasPlaying = MEDIA.playing;
        MEDIA.setPlaybackState(state);

        final int value = state == null ? PlaybackState.STATE_NONE : state.getState();
        if (MEDIA.playing || value == PlaybackState.STATE_NONE || value == PlaybackState.STATE_STOPPED) {
            pausedAt = NOT_CONTINUED;
        } else if (wasPlaying) {
            // A video that is paused in the app is not shown after leaving it.
            pausedAt = view != null && STARTED_ACTIVITIES.isEmpty() ? SystemClock.elapsedRealtime() : NOT_CONTINUED;
        }

        if (view != null) view.updatePlayback();
    }

    // endregion

    // region Visibility

    private static void update() {
        try {
            HANDLER.removeCallbacks(UPDATE);
            if (view == null && previewPlacement == null
                    && (!STARTED_ACTIVITIES.isEmpty() || !IslandSettings.ENABLED.get())) {
                listenToScreen(false);
                return;
            }
            final boolean allowed = IslandPermission.isGranted(Utils.getContext());

            if (previewPlacement != null) {
                if (allowed) show(previewPlacement);
                return;
            }

            final long pausedLimit = IslandSettings.PAUSED_SECONDS.get() * 1000L;
            final long paused = MEDIA.playing ? 0 : SystemClock.elapsedRealtime() - pausedAt;
            Screen screen = Screen.read();
            IslandState.Conditions conditions = new IslandState.Conditions(
                    IslandSettings.ENABLED.get(),
                    allowed,
                    !STARTED_ACTIVITIES.isEmpty(),
                    !MEDIA.title.isEmpty() && getController() != null,
                    MEDIA.playing,
                    paused,
                    pausedLimit,
                    dismissed,
                    isScreenLocked(),
                    screen.width > screen.height,
                    IslandSettings.HIDE_IN_LANDSCAPE.get()
            );

            // Comes back when the screen is unlocked or turned to portrait.
            listenToScreen(conditions.isWaiting());
            if (conditions.isShown()) {
                show(savedPlacement());
                if (!MEDIA.playing) HANDLER.postDelayed(UPDATE, pausedLimit - paused);
            } else if (conditions.locked()) {
                // Animations wait for the screen, so the island would be seen for a moment when it is turned on.
                remove();
            } else {
                hide();
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Island update failure", ex);
        }
    }

    /** If the screen is off, or locked and the island is not shown there. */
    private static boolean isScreenLocked() {
        Context context = Utils.getContext();
        if (!context.getSystemService(PowerManager.class).isInteractive()) return true;
        // Android hides windows below the status bar on the lock screen.
        final boolean shownOnLockScreen = IslandService.isOn() && IslandSettings.ON_LOCK_SCREEN.get();
        return !shownOnLockScreen && context.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private static void show(Placement placement) {
        if (view != null && !hiding) {
            layout(placement);
            return;
        }
        // Hidden a moment ago and still on the screen.
        remove();

        viewHost = IslandService.isOn() ? Host.ofService(IslandService.get()) : getOverlayHost();
        view = new IslandView(viewHost.context, new Controls());
        showMedia();
        layout(placement);
        view.animateAppearance(true, null);
    }

    private static void hide() {
        HANDLER.removeCallbacks(COLLAPSE);
        if (view == null || hiding) return;
        hiding = true;
        IslandView hidden = view;
        hidden.animateAppearance(false, () -> {
            if (view == hidden) remove();
        });
    }

    private static void remove() {
        HANDLER.removeCallbacks(COLLAPSE);
        IslandView removed = view;
        Host host = viewHost;
        view = null;
        viewHost = null;
        hiding = false;
        shownScreen = null;
        if (removed == null || host == null) return;
        try {
            if (removed.getParent() != null) host.windowManager.removeViewImmediate(removed);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not remove the island", ex);
        }
    }

    private static void listenToScreen(boolean listen) {
        if (listeningToScreen == listen) return;
        listeningToScreen = listen;
        if (listen) {
            getDisplayManager().registerDisplayListener(DISPLAY_LISTENER, HANDLER);
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            // Only Android can send these, so the receiver needs no flag that says if it is exported.
            receiverContext = Utils.getContext();
            receiverContext.registerReceiver(SCREEN_RECEIVER, filter);
        } else {
            getDisplayManager().unregisterDisplayListener(DISPLAY_LISTENER);
            if (receiverContext != null) receiverContext.unregisterReceiver(SCREEN_RECEIVER);
            receiverContext = null;
        }
    }

    private static void showMedia() {
        if (view != null) view.setMedia(MEDIA, IslandSettings.INDICATOR.get(), getAppIcon());
    }

    /** The round icon of the app, which opens it, and is shown for media without a thumbnail. */
    private static Bitmap getAppIcon() {
        if (appIcon == null) {
            Context context = Utils.getContext();
            appIcon = drawRound(loadAppIcon(context), Dim.dp(64));
        }
        return appIcon;
    }

    /** The icon the launcher shows, which can be another one than the icon of the application. */
    private static Drawable loadAppIcon(Context context) {
        PackageManager manager = context.getPackageManager();
        try {
            Intent launch = manager.getLaunchIntentForPackage(context.getPackageName());
            if (launch != null && launch.getComponent() != null) return manager.getActivityIcon(launch.getComponent());
        } catch (Exception ex) {
            Logger.printException(() -> "Could not load the launcher icon", ex);
        }
        return manager.getApplicationIcon(context.getApplicationInfo());
    }

    private static Bitmap drawRound(Drawable icon, int size) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Path circle = new Path();
        circle.addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW);
        canvas.clipPath(circle);
        if (icon instanceof AdaptiveIconDrawable adaptive) {
            // The launcher cuts the layers to its own shape. They are larger than the icon on each side.
            final int extra = Math.round(size * AdaptiveIconDrawable.getExtraInsetFraction());
            for (Drawable layer : new Drawable[]{adaptive.getBackground(), adaptive.getForeground()}) {
                if (layer == null) continue;
                layer.setBounds(-extra, -extra, size + extra, size + extra);
                layer.draw(canvas);
            }
        } else {
            icon.setBounds(0, 0, size, size);
            icon.draw(canvas);
        }
        return bitmap;
    }

    // endregion

    // region Window

    /** The size of the screen and what is at its top, in pixels. */
    record Screen(int width, int height, int statusBarHeight, @Nullable Box camera) {
        static Screen read() {
            Display display = getDisplayManager().getDisplay(Display.DEFAULT_DISPLAY);
            Point size = new Point();
            display.getRealSize(size);
            return new Screen(size.x, size.y, readStatusBarHeight(), readCamera(display));
        }

        private static int readStatusBarHeight() {
            Host host = getOverlayHost();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                final int height = host.windowManager.getMaximumWindowMetrics().getWindowInsets()
                        .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top;
                if (height > 0) return height;
            }
            Resources resources = host.context.getResources();
            final int id = resources.getIdentifier("status_bar_height", "dimen", "android");
            return id == 0 ? Dim.dp24 : resources.getDimensionPixelSize(id);
        }

        @Nullable
        private static Box readCamera(Display display) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null;
            DisplayCutout cutout = display.getCutout();
            if (cutout == null) return null;
            Rect rect = cutout.getBoundingRectTop();
            return rect.isEmpty() ? null : IslandGeometry.camera(rect.left, rect.top, rect.right, rect.bottom);
        }
    }

    static Placement savedPlacement() {
        return placement(IslandSettings.WIDTH.get(), IslandSettings.HEIGHT.get(),
                IslandSettings.OFFSET_X.get(), IslandSettings.OFFSET_Y.get(), IslandSettings.TAP_AREA.get());
    }

    /** All in dp. */
    static Placement placement(int width, int height, int offsetX, int offsetY, int tapArea) {
        return new Placement(Dim.dp(width), Dim.dp(height), Dim.dp(offsetX), Dim.dp(offsetY), Dim.dp(tapArea));
    }

    private static void layout(Placement placement) {
        IslandView island = view;
        if (island == null || viewHost == null) return;

        final boolean aboveStatusBar = viewHost.aboveStatusBar();
        Screen screen = Screen.read();
        shownScreen = screen;
        Box camera = screen.camera;
        Box collapsed = IslandGeometry.collapsed(screen.width, screen.statusBarHeight, camera, placement);
        final int cardTop = aboveStatusBar
                ? IslandGeometry.contentTopOverStatusBar(collapsed, camera, Dim.dp24, Dim.dp4)
                : IslandGeometry.contentTopBelowStatusBar(collapsed, screen.statusBarHeight, camera, Dim.dp12);
        final int cardWidth = IslandGeometry.expanded(
                screen.width, collapsed, CARD_MAX_WIDTH, 0, CARD_MARGIN).width();
        Box expanded = IslandGeometry.expanded(screen.width, collapsed, CARD_MAX_WIDTH,
                cardTop + island.measureCard(cardWidth), CARD_MARGIN);

        island.setBoxes(collapsed, expanded, cardTop,
                IslandGeometry.spaceRightOfCamera(collapsed, camera));
        Box window = island.isExpanded()
                ? expanded
                : IslandGeometry.collapsedWindow(collapsed, screen.statusBarHeight, aboveStatusBar, placement);
        setWindow(viewHost, island, window, island.isExpanded());
    }

    private static void setWindow(Host host, IslandView island, Box box, boolean expanded) {
        island.setWindow(box);

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                box.width(), box.height(), box.left(), box.top(),
                host.windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                        | (expanded ? WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH : 0),
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.setTitle("RLX Dynamic Island");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.setFitInsetsTypes(0);
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }

        if (island.getParent() == null) {
            host.windowManager.addView(island, params);
        } else {
            host.windowManager.updateViewLayout(island, params);
        }
    }

    /** What a window is added with. */
    private record Host(Context context, WindowManager windowManager, int windowType) {
        static Host of(Context context, int windowType) {
            return new Host(
                    new ContextThemeWrapper(context, android.R.style.Theme_Material_NoActionBar),
                    context.getSystemService(WindowManager.class),
                    windowType
            );
        }

        static Host ofService(IslandService service) {
            // The window manager of the service adds its windows with the token Android gave to the service.
            return of(service, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
        }

        boolean aboveStatusBar() {
            return windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        }
    }

    private static Host getOverlayHost() {
        if (overlayHost == null) {
            Context context = Utils.getContext();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context = context
                        .createDisplayContext(getDisplayManager().getDisplay(Display.DEFAULT_DISPLAY))
                        .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
            }
            overlayHost = Host.of(context, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        }
        return overlayHost;
    }

    private static DisplayManager getDisplayManager() {
        return Utils.getContext().getSystemService(DisplayManager.class);
    }

    // endregion

    // region Controls

    private static void expand() {
        if (view == null || hiding || view.isExpanded()) return;
        IslandView island = view;
        // The window grows first, so there is space for the animation.
        island.animateExpansion(true, null);
        layout(currentPlacement());
        collapseLater();
    }

    private static void collapse() {
        HANDLER.removeCallbacks(COLLAPSE);
        if (view == null || !view.isExpanded()) return;
        view.animateExpansion(false, () -> {
            if (view != null) layout(currentPlacement());
        });
    }

    private static void collapseLater() {
        HANDLER.removeCallbacks(COLLAPSE);
        HANDLER.postDelayed(COLLAPSE, COLLAPSE_DELAY_MILLISECONDS);
    }

    private static Placement currentPlacement() {
        return previewPlacement == null ? savedPlacement() : previewPlacement;
    }

    private static final class Controls implements IslandView.Listener {
        @Override
        public void onExpand() {
            expand();
        }

        @Override
        public void onCollapse() {
            collapse();
        }

        @Override
        public void onInteraction() {
            collapseLater();
        }

        @Override
        public void onDismiss() {
            if (previewPlacement != null) {
                collapse();
                return;
            }
            dismissed = true;
            update();
        }

        @Override
        public void onOpenApp() {
            if (previewPlacement != null) return;
            try {
                Context context = Utils.getContext();
                Intent intent = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
                if (intent == null) return;
                // As from the launcher, so the app comes back as it was left.
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
                collapse();
            } catch (Exception ex) {
                Logger.printException(() -> "Could not open the app", ex);
            }
        }

        @Override
        public void onPlayPause() {
            final boolean playing = MEDIA.playing;
            control(controls -> {
                if (playing) controls.pause();
                else controls.play();
            });
        }

        @Override
        public void onPrevious() {
            control(MediaController.TransportControls::skipToPrevious);
        }

        @Override
        public void onNext() {
            control(MediaController.TransportControls::skipToNext);
        }

        @Override
        public void onCustomAction() {
            PlaybackState.CustomAction action = MEDIA.customAction;
            if (action != null) control(controls -> controls.sendCustomAction(action, action.getExtras()));
        }

        @Override
        public void onSeek(long position) {
            MEDIA.seekTo(position);
            control(controls -> controls.seekTo(position));
        }

        private interface Command {
            void run(MediaController.TransportControls controls);
        }

        private static void control(Command command) {
            try {
                MediaController controller = getController();
                if (controller != null) command.run(controller.getTransportControls());
            } catch (Exception ex) {
                Logger.printException(() -> "Could not control playback", ex);
            }
        }
    }

    // endregion

    // region Settings

    /**
     * Shows the island over the settings, with the app icon if nothing was played yet.
     */
    static void showPreview(Placement placement) {
        previewPlacement = placement;
        if (MEDIA.title.isEmpty()) {
            readMissedMedia();
            if (MEDIA.title.isEmpty()) {
                MEDIA.title = Utils.getApplicationName();
                previewTitle = MEDIA.title;
            }
        }
        update();
    }

    static void hidePreview() {
        previewPlacement = null;
        if (MEDIA.title.equals(previewTitle)) MEDIA.title = "";
        previewTitle = null;
        update();
    }

    // endregion
}
