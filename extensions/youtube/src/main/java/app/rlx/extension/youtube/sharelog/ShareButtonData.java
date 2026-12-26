/*
 * Copyright 2026 RLX Patches (https://github.com/RAMiK4/rlx-patches).
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.rlx.extension.youtube.sharelog;

import androidx.annotation.Nullable;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.morphe.extension.youtube.patches.utils.ProtoNode;

/**
 * Describes what the server sends for the share button, as text for the log. Texts that are not a number,
 * a label of an action button or a name of the app (icon, id) are only logged with their length,
 * so no names, titles, comments, tokens or account ids are in the log.
 */
final class ShareButtonData {

    static final String VIDEO_SHARE_ID = "id.video.share.button";
    static final String SHORTS_SHARE_ID = "id.reel_share_button";
    static final String VIDEO_ACTION_BAR = "video_action_bar.e";
    static final String SHORTS_OVERLAY = "reel_player_overlay.e";

    /** Fields of a button of both action bars. */
    private static final int BUTTON_ICON_FIELD = 2;
    private static final int BUTTON_TITLE_FIELD = 3;
    private static final int BUTTON_ACCESSIBILITY_TEXT_FIELD = 5;
    private static final int BUTTON_ID_FIELD = 17;

    /** Buttons whose texts are logged. Others can have a text of the user or of the channel, such as a video title. */
    private static final Pattern LOGGED_BUTTON = Pattern.compile(
            "id\\.(?:video|reel)[._](?:like|dislike|share|comment|remix|save|add_to)[a-z_.]*");

    /** A count alone, such as 12, 1,2 B, 6.6M or 504 тыс. */
    private static final Pattern COUNT =
            Pattern.compile("\\p{Nd}[\\p{Nd}.,'’٫٬\\s\u00A0\u202F]*(?:\\p{L}{1,4}\\.?)?");
    /** A count in words, such as 1.234 shares. Tokens and ids have no spaces. */
    private static final int MAX_WORDS_LENGTH = 60;
    /** Longer numbers are ids and times, which are different in every response. */
    private static final int MAX_COUNT_DIGITS = 12;

    /** The time in microseconds in the tracking data, which is in every response a different one. */
    private static final int TRACKING_EVENT_FIELD = 4;
    private static final long MIN_TRACKING_TIME = 100_000_000_000_000L;

    /** The video id in the key of an entity or in a share command: a field of 11 characters. */
    private static final Pattern VIDEO_ID = Pattern.compile("^[\\x0A\\x12]\\x0B([A-Za-z0-9_-]{11})");

    /** Smaller numbers of entities are states, such as whether the user likes the video, and are not logged. */
    private static final long MIN_ENTITY_NUMBER = 10;

    private ShareButtonData() {
    }

    /**
     * @return The buttons of the action bar, the share button with all its fields, and every count of
     *         the element, or null if the element is not an action bar.
     */
    @Nullable
    static String describeElement(byte[] bytes) {
        List<ProtoNode> root = ProtoNode.parse(bytes);
        if (root == null) {
            return null;
        }
        List<ProtoNode> texts = ProtoNode.textNodes(root);
        StringBuilder log = new StringBuilder();
        boolean hasShareButton = false;
        for (ProtoNode node : texts) {
            String id = node.getText();
            ProtoNode button = node.getParent();
            if (node.getFieldNumber() != BUTTON_ID_FIELD || button == null
                    || !(id.startsWith("id.video.") || id.startsWith("id.reel_"))) {
                continue;
            }
            log.append("  ").append(id);
            if (!LOGGED_BUTTON.matcher(id).matches()) {
                log.append('\n');
                continue;
            }
            log.append(" title=").append(quoteField(button, BUTTON_TITLE_FIELD))
                    .append(" accessibility=").append(quoteField(button, BUTTON_ACCESSIBILITY_TEXT_FIELD))
                    .append('\n');
            if (id.equals(VIDEO_SHARE_ID) || id.equals(SHORTS_SHARE_ID)) {
                hasShareButton = true;
                for (ProtoNode text : ProtoNode.textNodes(button.children)) {
                    String videoId = findVideoId(text.getText());
                    if (videoId != null) {
                        log.append("    video ").append(videoId).append('\n');
                        break;
                    }
                }
                for (ProtoNode field : button.children) {
                    appendFields(log, field, "    " + field.getFieldNumber(), true, 0);
                }
            }
        }
        if (!hasShareButton) {
            log.append("  no share button found\n");
        }
        for (ProtoNode node : texts) {
            if (isCountAlone(node.getText())) {
                log.append("  count ").append(pathOf(node)).append(" = ").append(node.getText()).append('\n');
            }
        }
        return log.toString();
    }

    /**
     * @return The fields of the entity. The values only if it is an entity of a video, and only the numbers.
     */
    static String describeEntity(byte[] payload) {
        List<ProtoNode> root = ProtoNode.parse(payload);
        if (root == null) {
            return "  empty\n";
        }
        String videoId = null;
        for (ProtoNode node : root) {
            if (videoId == null && node.isText()) {
                videoId = findVideoId(node.getText());
            }
        }
        StringBuilder log = new StringBuilder();
        if (videoId == null) {
            List<String> fields = new ArrayList<>();
            for (ProtoNode node : root) {
                fields.add(String.valueOf(node.getFieldNumber()));
            }
            return log.append("  not of a video, fields ").append(String.join(",", fields)).append('\n').toString();
        }
        log.append("  video ").append(videoId).append('\n');
        for (ProtoNode node : root) {
            appendFields(log, node, "    " + node.getFieldNumber(), false, MIN_ENTITY_NUMBER);
        }
        return log.toString();
    }

    private static void appendFields(StringBuilder log, ProtoNode node, String path, boolean isButton, long minNumber) {
        if (node.children != null && isTracking(node)) {
            log.append(path).append(" = [tracking]\n");
            return;
        }
        if (node.children != null) {
            for (ProtoNode child : node.children) {
                appendFields(log, child, path + '.' + child.getFieldNumber(), false, minNumber);
            }
            return;
        }
        log.append(path).append(" = ");
        Long number = node.getVarint();
        if (number != null) {
            log.append(number >= 0 && number < minNumber ? "<" + minNumber : number.toString());
        } else if (!node.isText()) {
            log.append("[data]");
        } else {
            final int field = node.getFieldNumber();
            String text = node.getText();
            final boolean isLabel = isButton && (field == BUTTON_ICON_FIELD || field == BUTTON_TITLE_FIELD
                    || field == BUTTON_ACCESSIBILITY_TEXT_FIELD || field == BUTTON_ID_FIELD);
            log.append(isLabel || isCount(text) ? '"' + text + '"' : "[text " + text.length() + "]");
        }
        log.append('\n');
    }

    static boolean isCount(String text) {
        if (isCountAlone(text)) {
            return true;
        }
        return text.length() <= MAX_WORDS_LENGTH && text.indexOf(' ') >= 0
                && text.chars().anyMatch(Character::isDigit);
    }

    private static boolean isCountAlone(String text) {
        return COUNT.matcher(text).matches() && text.chars().filter(Character::isDigit).count() <= MAX_COUNT_DIGITS;
    }

    private static boolean isTracking(ProtoNode node) {
        ProtoNode event = ProtoNode.field(node.children, TRACKING_EVENT_FIELD);
        ProtoNode time = event == null ? null : ProtoNode.field(event.children, 1);
        Long value = time == null ? null : time.getVarint();
        return value != null && value >= MIN_TRACKING_TIME;
    }

    private static String quoteField(ProtoNode message, int field) {
        ProtoNode node = ProtoNode.field(message.children, field);
        return node == null || !node.isText() ? "none" : '"' + node.getText() + '"';
    }

    private static String pathOf(ProtoNode node) {
        StringBuilder path = new StringBuilder();
        for (ProtoNode part = node; part != null; part = part.getParent()) {
            path.insert(0, path.length() == 0 ? "" : ".").insert(0, part.getFieldNumber());
        }
        return path.toString();
    }

    /**
     * @param key A Base64 key, also with URL encoded padding.
     */
    @Nullable
    static String findVideoId(String key) {
        if (key.length() < 16 || key.length() > 400) {
            return null;
        }
        try {
            String base64 = URLDecoder.decode(key.replace("+", "%2B"), "UTF-8")
                    .replace('+', '-').replace('/', '_').replace("=", "");
            Matcher matcher = VIDEO_ID.matcher(
                    new String(Base64.getUrlDecoder().decode(base64), StandardCharsets.ISO_8859_1));
            return matcher.find() ? matcher.group(1) : null;
        } catch (Exception ex) {
            return null; // Not a key.
        }
    }
}
