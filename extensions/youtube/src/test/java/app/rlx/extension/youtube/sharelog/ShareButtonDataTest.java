/*
 * Copyright 2026 RLX Patches (https://github.com/RAMiK4/rlx-patches).
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.rlx.extension.youtube.sharelog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;

import app.morphe.extension.youtube.patches.utils.ProtoNode;

public class ShareButtonDataTest {

    private static byte[] shareButton(String title) throws IOException {
        return ProtoNode.encodeMessage(1, ProtoNode.concat(
                ProtoNode.encodeString(2, "yt_outline_share_black_24"),
                ProtoNode.encodeString(3, title),
                ProtoNode.encodeMessage(4, ProtoNode.encodeString(9, "secret-token-0123456789")),
                ProtoNode.encodeString(5, title),
                ProtoNode.encodeString(17, ShareButtonData.VIDEO_SHARE_ID)));
    }

    @Test
    public void logsTheShareButtonWithoutTokens() throws IOException {
        String log = ShareButtonData.describeElement(shareButton("Paylaş"));
        assertTrue(log, log.contains("id.video.share.button title=\"Paylaş\""));
        assertTrue(log, log.contains("[text 23]"));
        assertFalse(log, log.contains("secret"));
        assertFalse(log, log.contains("  count "));
    }

    @Test
    public void logsAShareCount() throws IOException {
        String log = ShareButtonData.describeElement(shareButton("1,2 B"));
        assertTrue(log, log.contains("  count 1.3 = 1,2 B"));
    }

    @Test
    public void doesNotLogTheTextsOfOtherButtons() throws IOException {
        String log = ShareButtonData.describeElement(ProtoNode.encodeMessage(1, ProtoNode.concat(
                ProtoNode.encodeString(5, "Title of a video"),
                ProtoNode.encodeString(17, "id.reel_multi_format_link"))));
        assertTrue(log, log.contains("id.reel_multi_format_link\n"));
        assertFalse(log, log.contains("Title"));
    }

    @Test
    public void logsTheNumbersOfVideoEntitiesOnly() throws IOException {
        byte[] count = ProtoNode.encodeString(2, "1.234 paylaşım");
        String video = ShareButtonData.describeEntity(ProtoNode.concat(
                ProtoNode.encodeString(1, "EgtkUXc0dzlXZ1hjUSC9AygB"), count));
        assertTrue(video, video.contains("video dQw4w9WgXcQ") && video.contains("1.234 paylaşım"));
        String other = ShareButtonData.describeEntity(ProtoNode.concat(
                ProtoNode.encodeString(1, "account-key-of-the-user"), count));
        assertEquals("  not of a video, fields 1,2\n", other);
    }

    @Test
    public void findsCountsAndVideoIds() {
        for (String count : new String[]{"12", "6.6M", "504 тыс.", "43 B", "1.234", "この動画の共有 12 件"}) {
            assertTrue(count, ShareButtonData.isCount(count));
        }
        assertFalse(ShareButtonData.isCount("CgtkUXc0dzlXZ1hjUaABAQ"));
        assertFalse(ShareButtonData.isCount("Paylaş"));
        assertEquals("dQw4w9WgXcQ", ShareButtonData.findVideoId("CgtkUXc0dzlXZ1hjUaABAQ%3D%3D"));
        assertNull(ShareButtonData.findVideoId("yt_outline_share_black_24"));
    }
}
