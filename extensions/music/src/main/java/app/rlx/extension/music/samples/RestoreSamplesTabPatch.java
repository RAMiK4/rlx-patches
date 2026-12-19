/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.music.samples;

import static java.lang.Boolean.TRUE;
import static app.morphe.extension.shared.StringRef.str;

import androidx.annotation.Nullable;

import com.google.protobuf.MessageLite;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.music.settings.Settings;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.innertube.GuideResponseOuterClass.PivotBarItemRendererBytes;
import app.morphe.extension.shared.innertube.IconOuterClass.YTIconType;
import app.morphe.extension.shared.settings.BooleanSetting;

/**
 * Restore Samples tab (RLX).
 * <p>
 * YouTube Music removed the Samples tab from the navigation bar on the server: the guide response no longer has it,
 * but the app still has the tab and the server still serves its feed. The tab is added back to the navigation
 * buttons, right after Home, with the factory of the app that Morphe's Navigation bar patch uses for its Downloads and
 * Settings buttons.
 * <p>
 * The factory gives the button a browse endpoint, but the app opens Samples in its reel player: the endpoint of the
 * tab is a seedless reel watch endpoint, as the player of the Samples button of album pages uses, marked as the
 * Samples tab ({@link #REEL_TAB_FIELD}), so the app shows the player as the tab {@code FEmusic_immersive} and not
 * over the page.
 */
@SuppressWarnings("unused")
public final class RestoreSamplesTabPatch {
    public static final BooleanSetting RESTORE_SAMPLES_TAB =
            new BooleanSetting("morphe_music_rlx_restore_samples_tab", TRUE, true);

    /**
     * Browse id, and pivot identifier, of the Samples tab.
     */
    private static final String SAMPLES_BROWSE_ID = "FEmusic_immersive";

    private static final String HOME_BROWSE_ID = "FEmusic_home";

    /**
     * Morphe's string of the Samples tab (the preview of the glass navigation bar), translated with the wording
     * YouTube Music used for the tab.
     */
    private static final String SAMPLES_LABEL_STRING_NAME = "morphe_music_navigation_bar_glass_preview_samples";

    private static final String SAMPLES_LABEL_FALLBACK = "Samples";

    //
    // Fields of the protos (InnerTube), as the app parses them.
    //

    /** navigationEndpoint of PivotBarItemRenderer. */
    private static final int PIVOT_NAVIGATION_ENDPOINT_FIELD = 2;

    /** reelWatchEndpoint, an extension of the Command proto. */
    private static final int REEL_WATCH_ENDPOINT_EXTENSION = 139608561;

    // Fields of reelWatchEndpoint.
    private static final int REEL_PARAMS_FIELD = 11;
    private static final int REEL_SEQUENCE_PROVIDER_FIELD = 12;
    private static final int REEL_INPUT_TYPE_FIELD = 15;
    private static final int REEL_PAGE_UI_TYPE_FIELD = 27;
    /** The app opens the player as the Samples tab if this string is not empty, otherwise over the page. */
    private static final int REEL_TAB_FIELD = 30;
    private static final int REEL_VIDEO_TYPE_FIELD = 31;
    private static final int REEL_PRESENTATION_FIELD = 39;
    private static final int REEL_EXPERIENCE_CONFIG_FIELD = 50;

    /** The params of the reel endpoints of Samples: the server answers a seedless request with the Samples feed. */
    private static final String SAMPLES_REEL_PARAMS = "KgIIAjAJ";
    private static final int SEQUENCE_PROVIDER_RPC = 2;
    private static final int INPUT_TYPE_SEEDLESS = 2;
    private static final int PAGE_UI_TYPE_SAMPLES = 171502;
    private static final int VIDEO_TYPE_MUSIC_SAMPLES = 8;
    private static final int PRESENTER_TYPE_SAMPLES = 2;
    private static final int EXPERIENCE_TYPE_MUSIC_SAMPLES = 3;

    /** The parser of the app for the proto of the navigation buttons, found on the first use. */
    @Nullable
    private static Method parseMethod;
    @Nullable
    private static Object parseDefaultInstance;
    @Nullable
    private static Object extensionRegistry;

    /**
     * Injection point, called first in Morphe's {@code NavigationBarPatch.addNavigationButtons}, so the order of the
     * buttons and the hiding of Morphe also apply to the tab.
     * <p>
     * Morphe's "Hide Samples button" wins: while it is on, the tab is not added.
     *
     * @param buttonFactory The object that holds the list of navigation buttons. Since 9.50 it also creates the
     *                      navigation button protos.
     * @param buttons       Proto messages of the navigation buttons, from the guide response or the default buttons
     *                      shown before it is loaded.
     */
    public static List<Object> addSamplesTab(Object buttonFactory, List<Object> buttons) {
        if (buttons == null || !RESTORE_SAMPLES_TAB.get() || Settings.HIDE_NAVIGATION_BAR_SAMPLES_BUTTON.get()) {
            return buttons;
        }

        try {
            int homeIndex = -1;
            for (int i = 0, size = buttons.size(); i < size; i++) {
                String id = getPivotIdentifier(buttons.get(i));
                if (SAMPLES_BROWSE_ID.equals(id)) {
                    // The server still sends the tab (an experiment or another region).
                    return buttons;
                }
                if (homeIndex < 0 && HOME_BROWSE_ID.equals(id)) {
                    homeIndex = i;
                }
            }

            Object browseButton = createNavigationButton(buttonFactory, SAMPLES_BROWSE_ID, getLabel(),
                    YTIconType.TAB_SAMPLES_VALUE);
            if (!(browseButton instanceof MessageLite message)) return buttons;
            Object samples = withReelEndpoint(message);
            if (samples == null) return buttons;

            // Home, Samples, Search, Library, as YouTube Music showed them; first without a Home button.
            List<Object> newButtons = new ArrayList<>(buttons);
            newButtons.add(homeIndex + 1, samples);
            return newButtons;
        } catch (Exception ex) {
            Logger.printException(() -> "addSamplesTab failure", ex);
            return buttons;
        }
    }

    private static String getLabel() {
        String label = str(SAMPLES_LABEL_STRING_NAME);
        return label.isEmpty() || label.equals(SAMPLES_LABEL_STRING_NAME) ? SAMPLES_LABEL_FALLBACK : label;
    }

    /**
     * @return The button with the seedless reel watch endpoint of the Samples tab in place of its browse endpoint, as a
     *         proto of the app, or null if the proto cannot be made.
     */
    @Nullable
    private static Object withReelEndpoint(MessageLite button) {
        try {
            ByteArrayOutputStream reel = new ByteArrayOutputStream();
            writeString(reel, REEL_PARAMS_FIELD, SAMPLES_REEL_PARAMS);
            writeVarint(reel, REEL_SEQUENCE_PROVIDER_FIELD, SEQUENCE_PROVIDER_RPC);
            writeVarint(reel, REEL_INPUT_TYPE_FIELD, INPUT_TYPE_SEEDLESS);
            writeVarint(reel, REEL_PAGE_UI_TYPE_FIELD, PAGE_UI_TYPE_SAMPLES);
            writeString(reel, REEL_TAB_FIELD, SAMPLES_BROWSE_ID);
            writeVarint(reel, REEL_VIDEO_TYPE_FIELD, VIDEO_TYPE_MUSIC_SAMPLES);
            writeMessage(reel, REEL_PRESENTATION_FIELD, varintMessage(1, PRESENTER_TYPE_SAMPLES));
            writeMessage(reel, REEL_EXPERIENCE_CONFIG_FIELD, varintMessage(2, EXPERIENCE_TYPE_MUSIC_SAMPLES));

            ByteArrayOutputStream command = new ByteArrayOutputStream();
            writeMessage(command, REEL_WATCH_ENDPOINT_EXTENSION, reel.toByteArray());

            // The fields of the button, without its browse endpoint, then the reel endpoint.
            byte[] original = button.toByteArray();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int index = 0;
            while (index < original.length) {
                final int start = index;
                long[] tag = readVarint(original, index);
                index = (int) tag[1];
                final int field = (int) (tag[0] >>> 3);
                switch ((int) (tag[0] & 7)) {
                    case 0 -> index = (int) readVarint(original, index)[1];
                    case 1 -> index += 8;
                    case 2 -> {
                        long[] length = readVarint(original, index);
                        index = (int) length[1] + (int) length[0];
                    }
                    case 5 -> index += 4;
                    default -> throw new IllegalStateException("Unknown wire type at " + start);
                }
                if (field != PIVOT_NAVIGATION_ENDPOINT_FIELD) {
                    out.write(original, start, index - start);
                }
            }
            writeMessage(out, PIVOT_NAVIGATION_ENDPOINT_FIELD, command.toByteArray());

            return parseLike(button, out.toByteArray());
        } catch (Exception ex) {
            Logger.printException(() -> "withReelEndpoint failure", ex);
            return null;
        }
    }

    /**
     * Parses the bytes as a proto of the type of [template], with the extensions of the app (the reel watch endpoint is
     * an extension of the Command proto). The protobuf runtime of the app is obfuscated, except for its extension
     * registry, so its static parseFrom(default instance, bytes, registry) is found by its parameters.
     */
    private static Object parseLike(Object template, byte[] bytes) throws Exception {
        Class<?> type = template.getClass();
        if (parseMethod == null || parseDefaultInstance == null || parseDefaultInstance.getClass() != type) {
            Class<?> registryClass = Class.forName("com.google.protobuf.ExtensionRegistryLite");
            extensionRegistry = registryClass.getMethod("getGeneratedRegistry").invoke(null);

            Object defaultInstance = null;
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) && field.getType() == type) {
                    field.setAccessible(true);
                    defaultInstance = field.get(null);
                    break;
                }
            }
            if (defaultInstance == null) throw new IllegalStateException("No default instance in " + type);

            Method found = null;
            for (Class<?> superclass = type.getSuperclass(); superclass != null && found == null;
                 superclass = superclass.getSuperclass()) {
                for (Method method : superclass.getDeclaredMethods()) {
                    Class<?>[] parameters = method.getParameterTypes();
                    if (Modifier.isStatic(method.getModifiers()) && parameters.length == 3
                            && parameters[0] == superclass && parameters[1] == byte[].class
                            && parameters[2] == registryClass
                            && (found == null || method.getName().equals("parseFrom"))) {
                        found = method;
                    }
                }
            }
            if (found == null) throw new IllegalStateException("No parser for " + type);
            found.setAccessible(true);
            parseMethod = found;
            parseDefaultInstance = defaultInstance;
        }
        return parseMethod.invoke(null, parseDefaultInstance, bytes, extensionRegistry);
    }

    private static byte[] varintMessage(int field, long value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeVarint(out, field, value);
        return out.toByteArray();
    }

    private static void writeVarint(ByteArrayOutputStream out, int field, long value) {
        writeRawVarint(out, ((long) field << 3));
        writeRawVarint(out, value);
    }

    private static void writeString(ByteArrayOutputStream out, int field, String value) {
        writeMessage(out, field, value.getBytes(StandardCharsets.UTF_8));
    }

    private static void writeMessage(ByteArrayOutputStream out, int field, byte[] value) {
        writeRawVarint(out, ((long) field << 3) | 2);
        writeRawVarint(out, value.length);
        out.write(value, 0, value.length);
    }

    private static void writeRawVarint(ByteArrayOutputStream out, long value) {
        while ((value & ~0x7FL) != 0) {
            out.write((int) ((value & 0x7F) | 0x80));
            value >>>= 7;
        }
        out.write((int) value);
    }

    /**
     * @return The value and the index after it.
     */
    private static long[] readVarint(byte[] bytes, int index) {
        long value = 0;
        int shift = 0;
        while (true) {
            final int b = bytes[index++];
            value |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return new long[]{value, index};
            shift += 7;
            if (shift > 63) throw new IllegalStateException("Malformed varint");
        }
    }

    /**
     * @param button PivotBarItemRenderer proto of a navigation button.
     */
    @Nullable
    private static String getPivotIdentifier(Object button) {
        if (!(button instanceof MessageLite message)) return null;

        try {
            return PivotBarItemRendererBytes.parseFrom(message.toByteArray()).getPivotIdentifier();
        } catch (Exception ex) {
            Logger.printException(() -> "getPivotIdentifier failure", ex);
            return null;
        }
    }

    /**
     * Method is modified during patching to call the factory of the navigation buttons of Morphe's
     * {@code NavigationBarPatch.createNavigationButton}, which creates the proto with the factory of the app.
     */
    @SuppressWarnings("SameParameterValue")
    private static Object createNavigationButton(Object buttonFactory, String browseId, String label, int iconType) {
        throw new UnsupportedOperationException();
    }
}
