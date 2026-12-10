package com.liskovsoft.smartyoutubetv2.tv.homecontent;

import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.util.Log;

import com.liskovsoft.sharedutils.prefs.GlobalPreferences;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.UUID;

public final class FeaturedContentService extends Service {
    private static final String TAG = "FeaturedContent";
    private static final int REQUEST = 1;
    private static final int SNAPSHOT = 2;
    private static final int PROTOCOL = 1;
    private final Messenger messenger = new Messenger(new Handler(Looper.getMainLooper(), this::reply));

    @Override
    public void onCreate() {
        super.onCreate();
        GlobalPreferences.instance(this);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return messenger.getBinder();
    }

    private boolean reply(Message request) {
        Bundle data = request.getData();
        ComponentName component = ComponentName.unflattenFromString(data.getString("component", ""));
        if (request.what != REQUEST || request.replyTo == null || data.getInt("protocolMajor") != PROTOCOL
                || component == null || !getPackageName().equals(component.getPackageName())
                || !(SplashActivity.class.getName().equals(component.getClassName())
                || (SplashActivity.class.getName() + "Alt").equals(component.getClassName()))) {
            return true;
        }

        FeaturedCatalogue catalogue = FeaturedCatalogue.get();
        try {
            JSONObject snapshot = snapshot(data.getBoolean("mediaGrid"), catalogue);
            Message response = Message.obtain(null, SNAPSHOT);
            response.arg1 = request.arg1;
            Bundle payload = new Bundle();
            payload.putString("snapshot", snapshot.toString());
            response.setData(payload);
            request.replyTo.send(response);
        } catch (JSONException | RemoteException | SecurityException error) {
            Log.w(TAG, "Unable to send featured content", error);
        }
        catalogue.refresh();
        return true;
    }

    private JSONObject snapshot(boolean gridAllowed, FeaturedCatalogue catalogue) throws JSONException {
        List<FeaturedCatalogue.Card> trending = catalogue.cards("trending");
        List<FeaturedCatalogue.Card> music = catalogue.cards("music");
        JSONArray items = new JSONArray();

        FeaturedCatalogue.Card lead = cardAt(trending, 0);
        items.put(item("featured", lead, "channel:UCpVm7bg6pXKo1Pr6k5kxG9A", R.string.featured_home, R.drawable.featured_art_discover, ""));
        items.put(item("live", cardAt(catalogue.cards("live"), 0), "section:live", R.string.featured_live, R.drawable.featured_art_live, ""));
        items.put(item("shorts", cardAt(catalogue.cards("shorts"), 0), "channel:UC3DkFux8Iv-aYnTRWzwaiBA", R.string.featured_shorts, R.drawable.featured_art_shorts, ""));

        String trendingGroup = gridAllowed ? getString(R.string.featured_trending) : "";
        String musicGroup = gridAllowed ? getString(R.string.featured_music) : "";
        items.put(item("trending-1", cardAt(trending, 1), "channel:UCX6OQ3DkcsbYNE6H8uQQuVA", R.string.featured_trending_entry, R.drawable.featured_art_trending, trendingGroup));
        if (gridAllowed) {
            items.put(item("trending-2", cardAt(trending, 2), "section:gaming", R.string.featured_gaming, R.drawable.featured_art_gaming, trendingGroup));
            items.put(item("trending-3", cardAt(trending, 3), "section:sports", R.string.featured_sports, R.drawable.featured_art_sports, trendingGroup));
        }
        items.put(item("music-1", cardAt(music, 0), "channel:UC-9-kyTW8ZkZNDHQJ6FgpwQ", R.string.featured_music_channel, R.drawable.featured_art_music, musicGroup));
        if (gridAllowed) {
            items.put(item("music-2", cardAt(music, 1), "channel:UCSJ4gkVC6NrvII8umztf0Ow", R.string.featured_lofi, R.drawable.featured_art_lofi, musicGroup));
            items.put(item("music-3", cardAt(music, 2), "channel:UC4eYXhJI4-7wSWc8UNRwD4A", R.string.featured_music_live, R.drawable.featured_art_concert, musicGroup));
        }

        return new JSONObject()
                .put("protocolMajor", PROTOCOL)
                .put("snapshotId", UUID.randomUUID().toString())
                .put("title", getString(R.string.featured_title))
                .put("template", gridAllowed ? "media_grid" : "media_row")
                .put("privacy", "public")
                .put("ttlSeconds", trending.isEmpty() && music.isEmpty()
                        && catalogue.cards("live").isEmpty() && catalogue.cards("shorts").isEmpty() ? 6 : 20)
                .put("items", items);
    }

    private static FeaturedCatalogue.Card cardAt(List<FeaturedCatalogue.Card> source, int index) {
        return index < source.size() ? source.get(index) : null;
    }

    private JSONObject item(String slot, FeaturedCatalogue.Card card, String fallbackAction, int title, int defaultArt, String group)
            throws JSONException {
        ComponentName target = new ComponentName(this, SplashActivity.class);
        String cardTitle = card == null ? getString(title) : label(card.title, 80);
        JSONObject item = new JSONObject()
                .put("id", slot)
                .put("title", cardTitle.isEmpty() ? getString(title) : cardTitle)
                .put("subtitle", card == null ? "" : label(card.subtitle, 100))
                .put("activity", target.flattenToShortString())
                .put("actionId", card == null ? fallbackAction : card.action)
                .put("showCaption", true);
        if (!group.isEmpty()) {
            item.put("group", label(group, 24));
            item.put("imageAsBackground", true);
        }
        if (card != null) {
            Uri image = new Uri.Builder().scheme("content").authority(getPackageName() + ".featured-covers")
                    .appendPath("v1").appendPath(card.action).build();
            item.put("image", image.toString());
        } else {
            item.put("image", "android.resource://" + getPackageName() + "/" + defaultArt);
        }
        return item;
    }

    private static String label(String value, int limit) {
        if (value == null) {
            return "";
        }
        String clean = value.replaceAll("[\\p{Cc}\\u202a-\\u202e\\u2066-\\u2069]", "").trim();
        int end = Math.min(clean.length(), limit);
        if (end > 0 && Character.isHighSurrogate(clean.charAt(end - 1))) {
            end--;
        }
        return clean.substring(0, end);
    }
}
