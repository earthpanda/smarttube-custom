package com.liskovsoft.smartyoutubetv2.common.utils;

import android.content.Intent;
import android.net.Uri;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;

import java.util.regex.Pattern;

public final class FeaturedActions {
    private static final String ACTION_EXTRA = "com.gentv.tv.home.ACTION_ID";
    private static final Pattern CHANNEL_ID = Pattern.compile("UC[a-zA-Z0-9_-]{22}");
    private static final Pattern VIDEO_ID = Pattern.compile("[a-zA-Z0-9_-]{11}");
    private static final Pattern PLAYLIST_ID = Pattern.compile("(?:PL|OLAK5uy_|UU|FL)[a-zA-Z0-9_-]{8,70}");

    private FeaturedActions() {
    }

    public static String video(String id) {
        return id != null && VIDEO_ID.matcher(id).matches() ? "video:" + id : null;
    }

    public static String playlist(String id) {
        return id != null && PLAYLIST_ID.matcher(id).matches() ? "playlist:" + id : null;
    }

    public static Intent withFeaturedLink(Intent intent) {
        String action = action(intent);
        if (action.startsWith("video:") && VIDEO_ID.matcher(action.substring(6)).matches()) {
            Uri link = Uri.parse("https://www.youtube.com/watch").buildUpon()
                    .appendQueryParameter("v", action.substring(6)).build();
            return new Intent(intent).setData(link);
        }
        if (action.startsWith("channel:") && CHANNEL_ID.matcher(action.substring(8)).matches()) {
            Uri link = Uri.parse("https://www.youtube.com/channel").buildUpon()
                    .appendPath(action.substring(8)).build();
            return new Intent(intent).setData(link);
        }
        if (action.startsWith("playlist:") && PLAYLIST_ID.matcher(action.substring(9)).matches()) {
            Uri link = Uri.parse("https://www.youtube.com/playlist").buildUpon()
                    .appendQueryParameter("list", action.substring(9)).build();
            return new Intent(intent).setData(link);
        }
        return intent;
    }

    public static int section(Intent intent) {
        switch (action(intent)) {
            case "section:home":
                return MediaGroup.TYPE_HOME;
            case "section:trending":
                return MediaGroup.TYPE_TRENDING;
            case "section:live":
                return MediaGroup.TYPE_LIVE;
            case "section:shorts":
                return MediaGroup.TYPE_SHORTS;
            case "section:gaming":
                return MediaGroup.TYPE_GAMING;
            case "section:sports":
                return MediaGroup.TYPE_SPORTS;
            case "section:music":
                return MediaGroup.TYPE_MUSIC;
            case "section:subscriptions":
                return MediaGroup.TYPE_SUBSCRIPTIONS;
            case "section:playlists":
                return MediaGroup.TYPE_USER_PLAYLISTS;
            default:
                return MediaGroup.TYPE_UNDEFINED;
        }
    }

    private static String action(Intent intent) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction()) || intent.getData() != null) {
            return "";
        }
        String action = intent.getStringExtra(ACTION_EXTRA);
        return action == null ? "" : action;
    }
}
