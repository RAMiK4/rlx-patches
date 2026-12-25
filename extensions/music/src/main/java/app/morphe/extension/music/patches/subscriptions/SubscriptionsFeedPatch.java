/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.extension.music.patches.subscriptions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.protobuf.MessageLite;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.music.patches.subscriptions.SubscriptionsFeed.Feed;
import app.morphe.extension.music.settings.Settings;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Page with everything the subscribed artists and channels published, the newest first.
 * The app opens the page like any other page, and the extension answers the request of it.
 */
@SuppressWarnings("unused")
public final class SubscriptionsFeedPatch {

    /**
     * Added to the client that sends the requests of the pages of the app.
     */
    public interface BrowseClient {
        ListenableFuture<ClientResponse> patch_requestPage(String browseId, Executor executor);
        ListenableFuture<ClientResponse> patch_requestNextPage(String continuation, Executor executor);
    }

    /**
     * Added to the response of the client.
     */
    public interface ClientResponse {
        MessageLite patch_getMessage();
    }

    private static final class PageFuture extends CompletableFuture<ClientResponse>
            implements ListenableFuture<ClientResponse> {
        @Override
        public void addListener(@NonNull Runnable listener, @NonNull Executor executor) {
            whenComplete((response, ex) -> executor.execute(listener));
        }
    }

    /**
     * Browse id of the page, which the server does not have.
     */
    public static final String BROWSE_ID = "FEmusic_morphe_subscriptions";

    /**
     * Name of the string with the title of the page.
     */
    public static final String TITLE_STRING_NAME = "morphe_change_start_page_entry_subscriptions";

    /**
     * If the feed was prepared after the start of the app, which the first page of the app does.
     */
    private static final AtomicBoolean prepared = new AtomicBoolean();

    private SubscriptionsFeedPatch() {
    }

    /**
     * Injection point.
     *
     * @return The response of the page, or null if the app must send the request.
     */
    @Nullable
    public static ListenableFuture<ClientResponse> getPage(BrowseClient client, @Nullable String browseId) {
        if (!BROWSE_ID.equals(browseId)) {
            if (Settings.SHOW_NAVIGATION_BAR_SUBSCRIPTIONS_BUTTON.get() && !prepared.getAndSet(true)) {
                SubscriptionsFeed.prepare(client);
            }
            return null;
        }

        PageFuture future = new PageFuture();
        Utils.runOnBackgroundThread(() -> {
            try {
                Feed feed = SubscriptionsFeed.load(client);
                future.complete(createResponse(SubscriptionsPage.create(feed).toByteArray()));
            } catch (Exception ex) {
                Logger.printInfo(() -> "Could not load the subscriptions page", ex);
                // The app shows that the page could not be loaded, with a button to try again.
                future.completeExceptionally(ex);
            }
        });
        return future;
    }

    /**
     * @param page Browse response.
     */
    private static ClientResponse createResponse(byte[] page) {
        throw new UnsupportedOperationException(); // Modified during patching.
    }
}
