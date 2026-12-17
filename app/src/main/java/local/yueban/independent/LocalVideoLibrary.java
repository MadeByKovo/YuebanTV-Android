package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.FileNotFoundException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/** User-owned media catalog backed by the existing local and WebDAV stores. */
final class LocalVideoLibrary {
    static final String PLAYBACK = "quark_playback";
    private static final String HISTORY = "quark_media";
    private final Context context;
    private final SharedPreferences history;
    private final SharedPreferences progress;

    LocalVideoLibrary(Context context) {
        this.context = context;
        history = context.getSharedPreferences(HISTORY, Context.MODE_PRIVATE);
        progress = context.getSharedPreferences(PLAYBACK, Context.MODE_PRIVATE);
    }

    static final class Item {
        final String id, kind, title, overview;
        final int number;
        final List<Item> episodes;
        final long position, updated;
        final boolean completed;

        Item(JSONObject record, SharedPreferences progress, String prefix) {
            id = record.optString("id");
            kind = record.optString("kind");
            title = record.optString("title", "未命名视频");
            overview = record.optString("overview");
            number = record.optInt("number");
            position = progress.getLong(id + ":position", 0);
            updated = progress.getLong(id + ":updated", 0);
            completed = progress.getBoolean(id + ":completed", false);
            episodes = Collections.unmodifiableList(read(record.optJSONArray("episodes"), progress, prefix));
        }

        String key() { return kind + ":" + id; }
    }

    private static List<Item> read(JSONArray records, SharedPreferences progress, String prefix) {
        if (records == null) return Collections.emptyList();
        List<Item> result = new ArrayList<>();
        for (int i = 0; i < records.length(); i++) {
            JSONObject record = records.optJSONObject(i);
            if (record != null && record.optString("id").startsWith(prefix)) {
                result.add(new Item(record, progress, prefix));
            }
        }
        return result;
    }

    static final class Catalog {
        final List<Item> items;
        final String warning;
        final boolean localFailed, remoteFailed;
        Catalog(List<Item> items, boolean localFailed, boolean remoteFailed) {
            this.items = Collections.unmodifiableList(items);
            this.localFailed = localFailed;
            this.remoteFailed = remoteFailed;
            warning = localFailed && remoteFailed ? "本地和 WebDAV 片单暂不可读，原资料已保留"
                    : localFailed ? "本地片单暂不可读，原资料已保留"
                    : remoteFailed ? "WebDAV 片单暂不可读，原资料已保留" : "";
        }
    }

    // One immutable membership index for the last read. No views, contexts, URIs or credentials.
    // A new marker on every write prevents a reader that started earlier from republishing stale data.
    private static final AtomicReference<Map<String, Item>> parents =
            new AtomicReference<>(new HashMap<>());

    static void invalidateSeries() { parents.set(new HashMap<>()); }
    static Item cachedSeries(String id) { return parents.get().get(id); }

    Catalog readCatalog() {
        Map<String, Item> previous = parents.get();
        List<Item> items = new ArrayList<>();
        boolean localFailed = false, remoteFailed = false;
        try {
            items.addAll(read(new LocalMediaStore(context).catalog(), progress, "local:"));
        } catch (RuntimeException unreadable) {
            localFailed = true;
        }
        try {
            items.addAll(read(new WebDavStore(context).visibleCatalog(), progress, "webdav:"));
        } catch (Exception unreadable) {
            remoteFailed = true;
        }
        Map<String, Item> index = new HashMap<>();
        for (Item item : items) {
            if (!"series".equals(item.kind)) continue;
            for (Item episode : item.episodes) index.putIfAbsent(episode.id, item);
        }
        parents.compareAndSet(previous, index);
        return new Catalog(items, localFailed, remoteFailed);
    }

    List<Item> all() { return readCatalog().items; }

    List<Item> favorites(List<Item> catalog) {
        Map<String, Item> saved = new LinkedHashMap<>();
        for (Item item : catalog) {
            if (favorite(item)) saved.putIfAbsent(item.key(), item);
            for (Item episode : item.episodes) {
                if (favorite(episode)) saved.putIfAbsent(episode.key(), episode);
            }
        }
        return new ArrayList<>(saved.values());
    }

    static boolean supports(String id) {
        return id.startsWith("local:") || id.startsWith("webdav:");
    }

    List<Item> series() {
        List<Item> result = new ArrayList<>(all());
        result.removeIf(item -> !item.kind.equals("series"));
        return result;
    }

    List<Item> episodes(Item series) { return series.episodes; }

    static Item nextEpisode(Item series, String id) {
        if (series == null) return null;
        int number = 0;
        for (Item item : series.episodes) if (id.equals(item.id)) number = item.number;
        if (number <= 0) return null;
        Item next = null;
        int currentCount = 0;
        for (Item item : series.episodes) {
            if (item.number == number) currentCount++;
            if (item.number != number + 1) continue;
            if (next != null) return null;
            next = item;
        }
        return currentCount == 1 ? next : null;
    }

    static List<Item> recent(List<Item> catalog) {
        List<Item> result = new ArrayList<>();
        for (Item item : catalog) {
            if (item.updated > 0) result.add(item);
            for (Item episode : item.episodes) if (episode.updated > 0) result.add(episode);
        }
        result.sort((a, b) -> Long.compare(b.updated, a.updated));
        return result;
    }

    static List<Item> continuing(List<Item> recent) {
        List<Item> result = new ArrayList<>();
        for (Item item : recent) if (!item.completed && item.position > 0) result.add(item);
        return result;
    }

    void opened(String id) {
        String key = progressKey(id);
        if (key == null) return;
        try {
            JSONArray old = new JSONArray(history.getString("recent", "[]"));
            JSONArray next = new JSONArray().put(key);
            for (int i = 0; i < old.length() && next.length() < 12; i++) {
                String previous = old.optString(i);
                if (!previous.equals(key)) next.put(previous);
            }
            history.edit().putString("recent", next.toString()).apply();
        } catch (org.json.JSONException invalid) {
            android.util.Log.w("YuebanLocalVideo", "Existing playback history left intact");
        }
    }

    private String progressKey(String id) {
        Catalog catalog = readCatalog();
        // A failed read cannot tell a movie from an episode. Keep the existing history intact.
        if (id.startsWith("local:") ? catalog.localFailed : catalog.remoteFailed) return null;
        for (Item item : catalog.items) {
            for (Item episode : item.episodes) if (episode.id.equals(id)) return episode.key();
        }
        return "movie:" + id;
    }

    boolean favorite(Item item) { return history.getBoolean("local-favorite:" + item.key(), false); }

    void toggleFavorite(Item item) {
        history.edit().putBoolean("local-favorite:" + item.key(), !favorite(item)).apply();
    }

    Uri authorizedUri(String id) throws Exception {
        JSONObject ref = new LocalMediaStore(context).reference(id);
        if (ref == null) throw new FileNotFoundException();
        Uri grant = Uri.parse(ref.getString("tree"));
        Uri uri = Uri.parse(ref.getString("uri"));
        if (!"content".equals(uri.getScheme()) || !LocalMediaStore.hasGrant(context, grant)) {
            throw new SecurityException();
        }
        return uri;
    }

    Uri readableUri(String id) throws Exception {
        Uri uri = authorizedUri(id);
        try (ParcelFileDescriptor fd = context.getContentResolver().openFileDescriptor(uri, "r")) {
            if (fd == null) throw new FileNotFoundException();
        }
        return uri;
    }
}
