/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.youtube.queue;

import app.morphe.extension.youtube.patches.LocalQueuePatch;
import app.morphe.extension.youtube.patches.VideoInformation;

/**
 * The client side queue is the default queue of RLX. Morphe takes over Previous and Next of the player and of the
 * notification while it is the chosen queue, and they do nothing if the queue has no video for them. So most users,
 * who never put a video in the queue, had two dead buttons. They work like in YouTube until the queue is used.
 */
public final class UnusedLocalQueue {

    private UnusedLocalQueue() {
    }

    /**
     * @return If YouTube handles the button: the queue has no video for it, no video waits in the queue
     *         and the current video is not of the queue (its end stays the end, as in Morphe).
     */
    public static boolean leavesToYouTube(boolean next) {
        return LocalQueuePatch.size() == 0 && !LocalQueuePatch.canNavigate(next) && !isPlayingFromQueue();
    }

    private static boolean isPlayingFromQueue() {
        String videoId = VideoInformation.getVideoId();
        for (LocalQueuePatch.Item item : LocalQueuePatch.getPlayed()) {
            if (item.videoId.equals(videoId)) return true;
        }
        return false;
    }
}
