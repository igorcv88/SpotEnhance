package io.github.igorcv88.spotenhance.features.library;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import io.github.igorcv88.spotenhance.features.mix.WireFormat;

/** A track of the catalog that may be the same music as a local file. */
public record TrackMatch(String uri, String name, String artists, String album, String image) {
    private static final Pattern NOISE = Pattern.compile("(?i)\\([^)]*\\)|\\[[^]]*]|\\b44k\\b|[_|]");
    private static final Pattern IMAGE_ID = Pattern.compile("[0-9a-f]{40}");
    private static final Pattern IMAGE_HOST = Pattern.compile("https://[a-z0-9.-]+\\.(scdn\\.co|spotifycdn\\.com)/.+");
    /** Covers exist in several sizes; these are 300 and 640 pixels wide. */
    private static final String SMALL = "ab67616d00001e02";
    private static final String LARGE = "ab67616d0000b273";

    /** What to search for; file names often carry remarks that no track has. */
    public static String query(String title) {
        String plain = NOISE.matcher(title).replaceAll(" ").replaceAll("\\s+", " ").strip();
        return plain.isEmpty() ? title.strip() : plain;
    }

    /** The parameters Spotify's own search page sends. */
    static Map<String, String> parameters(String query, String requestId, String locale, long now) {
        Map<String, String> all = new LinkedHashMap<>();
        all.put("request_id", requestId);
        all.put("query", query);
        all.put("locale", locale);
        all.put("entity_types", "track");
        all.put("timestamp", String.valueOf(now));
        all.put("limit", "20");
        all.put("page_token", "");
        return all;
    }

    /** Reads the tracks from an encoded {@code MainViewResponse}. */
    static List<TrackMatch> read(byte[] answer) {
        List<TrackMatch> found = new ArrayList<>();
        WireFormat.rewrite(answer, (field, entity) -> {
            if (field == 1) {
                byte[][] track = new byte[1][];
                WireFormat.rewrite(entity, (part, value) -> {
                    if (part == 5) track[0] = value;
                    return value;
                });
                String uri = WireFormat.text(entity, 1);
                String name = WireFormat.text(entity, 2);
                if (track[0] != null && uri != null && uri.startsWith("spotify:track:") && name != null) {
                    found.add(track(uri, name, WireFormat.text(entity, 3), track[0]));
                }
            }
            return entity;
        });
        return found;
    }

    private static TrackMatch track(String uri, String name, String image, byte[] track) {
        List<String> artists = new ArrayList<>();
        String[] album = {""};
        WireFormat.rewrite(track, (field, value) -> {
            if (field != 3 && field != 4) return value;
            String related = new String(value, StandardCharsets.ISO_8859_1).isEmpty() ? null : WireFormat.text(value, 2);
            if (related != null && field == 3) album[0] = related;
            if (related != null && field == 4) artists.add(related);
            return value;
        });
        return new TrackMatch(uri, name, String.join(", ", artists), album[0], image == null ? "" : image);
    }

    /** Address of the cover, or null when it is not one of Spotify's. */
    String imageUrl() {
        String id = image.substring(image.lastIndexOf(image.startsWith("spotify:") ? ':' : '/') + 1);
        if (IMAGE_ID.matcher(id).matches()) return "https://i.scdn.co/image/" + id.replace(SMALL, LARGE);
        return IMAGE_HOST.matcher(image).matches() ? image : null;
    }

    public String label() {
        return name + "\n" + artists + (album.isEmpty() ? "" : " \u2022 " + album);
    }

    static String toJson(List<TrackMatch> matches) throws JSONException {
        JSONArray all = new JSONArray();
        for (TrackMatch match : matches) {
            all.put(new JSONObject().put("uri", match.uri).put("name", match.name).put("artists", match.artists)
                    .put("album", match.album).put("image", match.image));
        }
        return all.toString();
    }

    static List<TrackMatch> fromJson(String json) throws JSONException {
        JSONArray all = new JSONArray(json);
        List<TrackMatch> matches = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) {
            JSONObject one = all.getJSONObject(i);
            matches.add(new TrackMatch(one.getString("uri"), one.getString("name"), one.getString("artists"),
                    one.getString("album"), one.getString("image")));
        }
        return matches;
    }
}
