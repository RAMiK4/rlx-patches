/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.extension.music.patches.subscriptions;

import static app.morphe.extension.shared.StringRef.str;

import androidx.annotation.GuardedBy;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import app.morphe.extension.music.patches.subscriptions.FeedItem.Release;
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

    /**
     * Time to wait for the artists, which are all fetched the first time.
     */
    private static final long LOAD_TIMEOUT_MILLISECONDS = 12_000;

    /**
     * The server leaves out the releases in about half of the responses.
     */
    private static final int MAX_UPDATE_ATTEMPTS = 8;

    /**
     * Releases of an artist that are requested at the same time. Most artists have none in the time of the feed.
     */
    private static final int RELEASES_PER_REQUEST = 4;

    private static final int THREADS = 24;
    private static final Executor EXECUTOR = createExecutor();

    /**
     * The feed is made again without this file, which is why it is in the cache directory.
     */
    private static final String FILE_NAME = "morphe_subscriptions.json";
    private static final int FILE_VERSION = 1;

    /**
     * The feed is not prepared again before it is opened if it was updated within this time.
     */
    private static final long PREPARE_INTERVAL_MILLISECONDS = 60 * 60 * 1000L;

    /**
     * The artists of the last feed by id, or null if there was none yet.
     */
    @GuardedBy("SubscriptionsFeed.class")
    @Nullable
    private static Map<String, SubscribedArtist> savedArtists;
    @GuardedBy("SubscriptionsFeed.class")
    private static boolean fileRead;

    /**
     * The running or the last update. Only one runs at a time.
     */
    @GuardedBy("SubscriptionsFeed.class")
    @Nullable
    private static CompletableFuture<Void> lastUpdate;

    private SubscriptionsFeed() {
    }

    private static Executor createExecutor() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(THREADS, THREADS, 10, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(), DaemonThreads.factory("morphe-subscriptions"));
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    /**
     * Updates the feed before the page is opened, as the first update of many subscriptions takes some time.
     */
    static void prepare(BrowseClient client) {
        Utils.runOnBackgroundThread(() -> {
            if (System.currentTimeMillis() - getFile().lastModified() > PREPARE_INTERVAL_MILLISECONDS) {
                startUpdate(client);
            }
        });
    }

    /**
     * Must not be called from the main thread.
     *
     * @throws IOException If there is no connection, and no feed was loaded before.
     */
    static Feed load(BrowseClient client, FeedFilter filter) throws IOException {
        Utils.verifyOffMainThread();
        CompletableFuture<Void> update = startUpdate(client);
        FutureUtils.getOrNull(update, LOAD_TIMEOUT_MILLISECONDS, "Subscriptions feed");
        final boolean complete = update.isDone();
        Collection<SubscribedArtist> artists = getArtists();
        if (artists == null) throw new IOException("Subscriptions could not be loaded");

        if (!complete) {
            Utils.showToastLong(str("morphe_music_subscriptions_loading"));
            update.thenRun(() -> Utils.showToastLong(str("morphe_music_subscriptions_loaded")));
        }
        return new Feed(newestEntries(artists, filter, System.currentTimeMillis()), complete);
    }

    /**
     * @return The entries that are loaded, without an update.
     */
    static List<Entry> getLoadedEntries(FeedFilter filter) {
        Collection<SubscribedArtist> artists = getArtists();
        return artists == null
                ? Collections.emptyList()
                : newestEntries(artists, filter, System.currentTimeMillis());
    }

    private static synchronized CompletableFuture<Void> startUpdate(BrowseClient client) {
        if (lastUpdate == null || lastUpdate.isDone()) {
            lastUpdate = CompletableFuture.runAsync(() -> update(client), Utils::runOnBackgroundThread);
        }
        return lastUpdate;
    }

    private static void update(BrowseClient client) {
        final long startTime = System.currentTimeMillis();
        Collection<String> ids = SubscriptionsList.fetch(client);
        if (ids != null) setArtists(ids);
        Collection<SubscribedArtist> artists = getArtists();
        if (artists == null) return;

        update(artists);
        Logger.printDebug(() -> "Updated the subscriptions feed of " + artists.size() + " artists in "
                + (System.currentTimeMillis() - startTime) + "ms");
    }

    static void update(Collection<SubscribedArtist> artists) {
        final int year = LocalDate.now().getYear();
        Set<String> requestedReleases = ConcurrentHashMap.newKeySet();
        waitForAll(artists.stream().map(artist -> updateArtist(artist, year, 1, requestedReleases)));
        save();

        // Now it is known how far back the feed goes.
        while (true) {
            final long now = System.currentTimeMillis();
            final long oldestTime = Math.min(getOldestTime(artists, FeedFilter.ALL, now),
                    getOldestTime(artists, FeedFilter.RELEASES, now));
            List<CompletableFuture<Void>> requests = new ArrayList<>();
            for (SubscribedArtist artist : artists) {
                for (Release release : artist.getReleasesWithoutTime(oldestTime, RELEASES_PER_REQUEST,
                        requestedReleases)) {
                    requests.add(CompletableFuture.runAsync(() -> artist.updateReleaseTime(release), EXECUTOR));
                }
            }
            if (requests.isEmpty()) break;
            waitForAll(requests.stream());
        }
        save();
    }

    /**
     * Another attempt waits until the first attempt of all artists is done.
     */
    private static CompletableFuture<Void> updateArtist(SubscribedArtist artist, int year, int attempt,
                                                        Set<String> requestedReleases) {
        return CompletableFuture.supplyAsync(() -> {
            final boolean incomplete = artist.update(year, attempt == MAX_UPDATE_ATTEMPTS);
            // The newest releases first, so an incomplete feed has them too.
            for (Release release : artist.getReleasesWithoutTime(0, 1, requestedReleases)) {
                artist.updateReleaseTime(release);
            }
            return incomplete;
        }, EXECUTOR).thenCompose(incomplete -> incomplete
                ? updateArtist(artist, year, attempt + 1, requestedReleases)
                : CompletableFuture.completedFuture(null));
    }

    private static void waitForAll(Stream<CompletableFuture<Void>> futures) {
        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
    }

    /**
     * @return Time of the oldest entry shown with the filter, or zero if more entries can be shown.
     */
    private static long getOldestTime(Collection<SubscribedArtist> artists, FeedFilter filter, long now) {
        List<Entry> entries = newestEntries(artists, filter, now);
        return entries.size() < filter.maxEntries ? 0 : entries.get(entries.size() - 1).item.time();
    }

    /**
     * @return The entries of all artists, each only once if it is by more than one of the artists.
     */
    static List<Entry> newestEntries(Collection<SubscribedArtist> artists, FeedFilter filter, long now) {
        List<Entry> entries = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (SubscribedArtist artist : artists) {
            for (FeedItem item : artist.getItems()) {
                // Premieres are listed before they are published.
                if (item.time() <= now && filter.includes(item) && ids.add(item.id())) {
                    entries.add(new Entry(artist, item));
                }
            }
        }
        entries.sort(Comparator.comparingLong((Entry entry) -> entry.item.time()).reversed());
        return entries.size() > filter.maxEntries
                ? new ArrayList<>(entries.subList(0, filter.maxEntries))
                : entries;
    }

    /**
     * @return The artists of the last feed, or null if there was none yet.
     */
    @Nullable
    private static synchronized Collection<SubscribedArtist> getArtists() {
        if (!fileRead) {
            fileRead = true;
            savedArtists = read();
        }
        return savedArtists == null ? null : new ArrayList<>(savedArtists.values());
    }

    private static synchronized void setArtists(Collection<String> ids) {
        Map<String, SubscribedArtist> known = new HashMap<>();
        Collection<SubscribedArtist> artists = getArtists();
        if (artists != null) {
            for (SubscribedArtist artist : artists) known.put(artist.id, artist);
        }
        savedArtists = new LinkedHashMap<>();
        for (String id : ids) {
            SubscribedArtist artist = known.get(id);
            savedArtists.put(id, artist == null ? new SubscribedArtist(id) : artist);
        }
    }

    private static File getFile() {
        return new File(Utils.getContext().getCacheDir(), FILE_NAME);
    }

    @Nullable
    private static Map<String, SubscribedArtist> read() {
        File file = getFile();
        if (!file.exists()) return null;

        try {
            JSONObject json = new JSONObject(StreamUtils.readText(file));
            if (json.getInt("version") != FILE_VERSION) return null;

            Map<String, SubscribedArtist> artists = new LinkedHashMap<>();
            for (JSONObject artistJson : JsonUtils.objects(json.getJSONArray("artists"))) {
                SubscribedArtist artist = SubscribedArtist.fromJson(artistJson);
                artists.put(artist.id, artist);
            }
            return artists;
        } catch (Exception ex) {
            Logger.printException(() -> "Could not read the subscriptions feed", ex);
            return null;
        }
    }

    private static void save() {
        Collection<SubscribedArtist> savedArtists = getArtists();
        if (savedArtists == null) return;

        try {
            JSONArray artists = new JSONArray();
            for (SubscribedArtist artist : savedArtists) {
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
