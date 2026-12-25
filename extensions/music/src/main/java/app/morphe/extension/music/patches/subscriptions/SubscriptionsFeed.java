/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.extension.music.patches.subscriptions;

import androidx.annotation.GuardedBy;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import app.morphe.extension.music.patches.subscriptions.SubscriptionsFeedPatch.BrowseClient;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.requests.FutureUtils;
import app.morphe.extension.shared.utils.AtomicFiles;
import app.morphe.extension.shared.utils.DaemonThreads;
import app.morphe.extension.shared.utils.JsonUtils;
import app.morphe.extension.shared.utils.StreamUtils;

/**
 * What the subscribed artists and channels published, the newest first.
 */
final class SubscriptionsFeed {

    record Entry(SubscribedArtist artist, FeedItem item) {
    }

    /**
     * @param entries  The newest first.
     * @param complete False if some artists are not up to date yet. They are still loading.
     */
    record Feed(List<Entry> entries, boolean complete) {
    }

    private static final int MAX_ENTRIES = 200;

    /**
     * Time to wait for the artists, which are all fetched the first time.
     */
    private static final long LOAD_TIMEOUT_MILLISECONDS = 12_000;

    private static final int THREADS = 16;
    private static final Executor EXECUTOR = createExecutor();

    /**
     * The feed is made again without this file, which is why it is in the cache directory.
     */
    private static final String FILE_NAME = "morphe_subscriptions.json";
    private static final int FILE_VERSION = 1;

    /**
     * The artists of the last feed by id, or null if the file is not read yet.
     */
    @GuardedBy("SubscriptionsFeed.class")
    private static Map<String, SubscribedArtist> savedArtists;

    private SubscriptionsFeed() {
    }

    private static Executor createExecutor() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(THREADS, THREADS, 10, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(), DaemonThreads.factory("morphe-subscriptions"));
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    /**
     * Must not be called from the main thread.
     *
     * @throws IOException If there is no connection, and no feed was loaded before.
     */
    static Feed load(BrowseClient client) throws IOException {
        Utils.verifyOffMainThread();
        final long startTime = System.currentTimeMillis();
        List<SubscribedArtist> artists = getArtists(SubscriptionsList.fetch(client));

        final int year = LocalDate.now().getYear();
        CompletableFuture<Void> updates = runAll(artists.stream()
                .map(artist -> (Runnable) () -> artist.update(year)))
                .thenCompose(ignored -> runAll(FeedRequests.interleave(artists.stream()
                        .map(SubscribedArtist::getReleaseTimeRequests)
                        .collect(Collectors.toList())).stream()));
        CompletableFuture<Void> saved = updates.thenRunAsync(SubscriptionsFeed::save, EXECUTOR);
        FutureUtils.getOrNull(saved, LOAD_TIMEOUT_MILLISECONDS, "Subscriptions feed");

        Feed feed = new Feed(newestEntries(artists, System.currentTimeMillis()), updates.isDone());
        Logger.printDebug(() -> "Subscriptions feed of " + artists.size() + " artists: " + feed.entries.size()
                + " entries, complete: " + feed.complete + ", took: " + (System.currentTimeMillis() - startTime) + "ms");
        return feed;
    }

    private static CompletableFuture<Void> runAll(Stream<Runnable> tasks) {
        return CompletableFuture.allOf(tasks
                .map(task -> CompletableFuture.runAsync(task, EXECUTOR))
                .toArray(CompletableFuture[]::new));
    }

    /**
     * @return The entries of all artists, each only once if it is by more than one of the artists.
     */
    static List<Entry> newestEntries(Collection<SubscribedArtist> artists, long now) {
        List<Entry> entries = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (SubscribedArtist artist : artists) {
            for (FeedItem item : artist.getItems()) {
                // Premieres are listed before they are published.
                if (item.time() <= now && ids.add(item.id())) {
                    entries.add(new Entry(artist, item));
                }
            }
        }
        entries.sort(Comparator.comparingLong((Entry entry) -> entry.item.time()).reversed());
        return entries.size() > MAX_ENTRIES ? new ArrayList<>(entries.subList(0, MAX_ENTRIES)) : entries;
    }

    /**
     * @param ids Ids of the subscribed artists, or null to use the artists of the last feed.
     */
    private static synchronized List<SubscribedArtist> getArtists(Collection<String> ids) throws IOException {
        if (savedArtists == null) {
            savedArtists = read();
        }
        if (ids == null) {
            if (savedArtists.isEmpty()) throw new IOException("Subscriptions could not be loaded");
            return new ArrayList<>(savedArtists.values());
        }

        Map<String, SubscribedArtist> artists = new LinkedHashMap<>();
        for (String id : ids) {
            SubscribedArtist artist = savedArtists.get(id);
            artists.put(id, artist == null ? new SubscribedArtist(id) : artist);
        }
        savedArtists = artists;
        return new ArrayList<>(artists.values());
    }

    private static File getFile() {
        return new File(Utils.getContext().getCacheDir(), FILE_NAME);
    }

    private static Map<String, SubscribedArtist> read() {
        Map<String, SubscribedArtist> artists = new LinkedHashMap<>();
        File file = getFile();
        if (!file.exists()) return artists;

        try {
            JSONObject json = new JSONObject(StreamUtils.readText(file));
            if (json.getInt("version") != FILE_VERSION) return artists;

            for (JSONObject artistJson : JsonUtils.objects(json.getJSONArray("artists"))) {
                SubscribedArtist artist = SubscribedArtist.fromJson(artistJson);
                artists.put(artist.id, artist);
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Could not read the subscriptions feed", ex);
        }
        return artists;
    }

    private static synchronized void save() {
        try {
            JSONArray artists = new JSONArray();
            for (SubscribedArtist artist : savedArtists.values()) {
                artists.put(artist.toJson());
            }
            JSONObject json = new JSONObject()
                    .put("version", FILE_VERSION)
                    .put("artists", artists);
            AtomicFiles.writeText(getFile(), json.toString());
        } catch (Exception ex) {
            Logger.printException(() -> "Could not save the subscriptions feed", ex);
        }
    }
}
