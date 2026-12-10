package com.liskovsoft.smartyoutubetv2.tv.homecontent;

import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import com.liskovsoft.googlecommon.common.helpers.RetrofitHelper;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.smartyoutubetv2.common.utils.FeaturedActions;
import com.liskovsoft.youtubeapi.browse.v2.BrowseApi;
import com.liskovsoft.youtubeapi.browse.v2.BrowseApiHelper;
import com.liskovsoft.youtubeapi.browse.v2.BrowseService2;
import com.liskovsoft.youtubeapi.browse.v2.gen.BrowseHelperKt;
import com.liskovsoft.youtubeapi.browse.v2.gen.BrowseResultTV;
import com.liskovsoft.youtubeapi.browse.v2.gen.Shelf;
import com.liskovsoft.youtubeapi.common.helpers.AppClient;
import com.liskovsoft.youtubeapi.common.models.impl.mediagroup.BrowseMediaGroupTV;
import com.liskovsoft.youtubeapi.common.models.impl.mediagroup.MediaGroupOptions;
import com.liskovsoft.youtubeapi.common.models.impl.mediagroup.ShelfSectionMediaGroup;

import java.util.ArrayList;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

final class FeaturedCatalogue {
    private static final int MAX_COVER_BYTES = 512 * 1024;
    private static final long REFRESH_MS = 5 * 60 * 1000L;
    private static final long RETRY_MS = 30 * 1000L;
    private static final ExecutorService LOADER = Executors.newFixedThreadPool(4);
    private static final OkHttpClient IMAGE_CLIENT = new OkHttpClient.Builder()
            .followRedirects(false)
            .callTimeout(6, TimeUnit.SECONDS)
            .build();
    private static final FeaturedCatalogue INSTANCE = new FeaturedCatalogue();
    private final Map<String, List<Card>> feeds = new LinkedHashMap<>();
    private long nextRefresh;
    private int pending;

    static FeaturedCatalogue get() {
        return INSTANCE;
    }

    synchronized List<Card> cards(String category) {
        List<Card> cards = feeds.get(category);
        return cards == null ? Collections.emptyList() : cards;
    }

    synchronized byte[] image(String id) {
        for (List<Card> feed : feeds.values()) {
            for (Card card : feed) {
                if (card.action.equals(id)) {
                    return card.image;
                }
            }
        }
        return null;
    }

    synchronized void refresh() {
        if (pending != 0 || SystemClock.elapsedRealtime() < nextRefresh) {
            return;
        }
        pending = 4;
        load("trending", BrowseService2::getTrending);
        load("live", source -> publicCategory(MediaGroup.TYPE_LIVE, BrowseApiHelper.INSTANCE::getLiveQuery));
        load("shorts", source -> Collections.singletonList(source.getShorts2()));
        load("music", source -> {
            List<MediaGroup> groups = publicCategory(MediaGroup.TYPE_MUSIC, BrowseApiHelper.INSTANCE::getMusicQuery);
            return groups.isEmpty() ? Collections.singletonList(source.getNewMusicVideos()) : groups;
        });
    }

    private void load(String category, Feed feed) {
        LOADER.execute(() -> {
            try {
                List<MediaGroup> groups = feed.read(new BrowseService2());
                if (groups != null) {
                    loadCovers(groups, category);
                }
            } catch (RuntimeException error) {
                Log.w("FeaturedCatalogue", "Unable to refresh " + category, error);
            } finally {
                synchronized (this) {
                    if (--pending == 0) {
                        nextRefresh = SystemClock.elapsedRealtime()
                                + (feeds.size() < 4 ? RETRY_MS : REFRESH_MS);
                    }
                }
            }
        });
    }

    private static List<MediaGroup> publicCategory(int type, CategoryQuery query) {
        MediaGroupOptions options = MediaGroupOptions.Companion.create(type, null);
        BrowseApi api = RetrofitHelper.create(BrowseApi.class);
        BrowseResultTV response = RetrofitHelper.get(api.getBrowseResultTV(query.forClient(options.getClientTV())), false);
        if (response == null) {
            return Collections.emptyList();
        }
        List<MediaGroup> groups = new ArrayList<>();
        List<Shelf> shelves = BrowseHelperKt.getShelves(response);
        if (shelves != null) {
            for (Shelf shelf : shelves) {
                if (shelf != null) {
                    groups.add(new ShelfSectionMediaGroup(shelf, options));
                }
            }
        }
        if (groups.isEmpty()) {
            groups.add(new BrowseMediaGroupTV(response, options, null, null));
        }
        return groups;
    }

    private void loadCovers(List<MediaGroup> groups, String category) {
        Map<String, Card> result = new LinkedHashMap<>();
        int attempted = 0;
        for (MediaGroup group : groups) {
            List<MediaItem> items = group == null ? null : group.getMediaItems();
            if (items == null) {
                continue;
            }
            for (MediaItem item : items) {
                Card card = fromItem(item, category);
                if (card == null || result.containsKey(card.action)) {
                    continue;
                }
                if (card.image != null) {
                    result.put(card.action, card);
                    publish(category, result);
                }
                if (++attempted == 7 || result.size() == 4) {
                    return;
                }
            }
        }
    }

    private synchronized void publish(String category, Map<String, Card> result) {
        List<Card> combined = new ArrayList<>(result.values());
        for (Card previous : cards(category)) {
            if (combined.size() == 4) {
                break;
            }
            if (!result.containsKey(previous.action)) {
                combined.add(previous);
            }
        }
        feeds.put(category, combined);
    }

    private static Card fromItem(MediaItem item, String category) {
        if (item == null || item.isUpcoming() || ("live".equals(category) && !item.isLive())) {
            return null;
        }
        String action = "music".equals(category) && item.getType() == MediaItem.TYPE_PLAYLIST
                ? FeaturedActions.playlist(item.getPlaylistId())
                : FeaturedActions.video(item.getVideoId());
        if (action == null) {
            return null;
        }

        String title = item.getTitle();
        String image = item.getCardImageUrl();
        if (title == null || title.trim().isEmpty() || !isCoverUrl(image)) {
            return null;
        }
        byte[] cover = download(image);
        if (cover == null && action.startsWith("video:")) {
            cover = download("https://i.ytimg.com/vi/" + item.getVideoId() + "/mqdefault.jpg");
        }
        return new Card(action, title, item.getAuthor(), cover);
    }

    private static byte[] download(String url) {
        try (Response response = IMAGE_CLIENT.newCall(new Request.Builder().url(url).build()).execute()) {
            ResponseBody body = response.body();
            if (!response.isSuccessful() || body == null || body.contentLength() > MAX_COVER_BYTES
                    || body.contentType() == null || !"image".equals(body.contentType().type())) {
                return null;
            }
            try (InputStream input = body.byteStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > MAX_COVER_BYTES) {
                        return null;
                    }
                    output.write(buffer, 0, count);
                }
                return output.size() == 0 ? null : output.toByteArray();
            }
        } catch (IOException | IllegalArgumentException error) {
            return null;
        }
    }

    static boolean isCoverUrl(String value) {
        if (value == null) {
            return false;
        }
        Uri uri = Uri.parse(value);
        String host = uri.getHost();
        return "https".equals(uri.getScheme()) && uri.getUserInfo() == null
                && (uri.getPort() == -1 || uri.getPort() == 443) && host != null
                && (host.endsWith(".ytimg.com") || host.endsWith(".ggpht.com")
                || host.endsWith(".googleusercontent.com"));
    }

    private interface Feed {
        List<MediaGroup> read(BrowseService2 source);
    }

    private interface CategoryQuery {
        String forClient(AppClient client);
    }

    static final class Card {
        final String action;
        final String title;
        final String subtitle;
        final byte[] image;

        Card(String action, String title, String subtitle, byte[] image) {
            this.action = action;
            this.title = title;
            this.subtitle = subtitle;
            this.image = image;
        }
    }
}
