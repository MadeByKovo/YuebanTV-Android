package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Stores the result of a complete authorized tree scan, aside from legacy history. */
final class ClassicUserCatalog {
    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("classic_user_catalog", 0);
    }

    static JSONObject entry(String platform, String name, Uri file) throws JSONException {
        String title = name.substring(0, name.lastIndexOf('.'));
        String id = UUID.nameUUIDFromBytes((platform + "\n" + file).getBytes(StandardCharsets.UTF_8)).toString();
        return new JSONObject().put("platform", platform).put("name", title).put("title", title)
                .put("image", "local:" + id).put("uri", file.toString());
    }

    static Set<String> trees(Context context) {
        return prefs(context).getAll().keySet();
    }

    static synchronized void save(Context context, Uri tree, List<JSONObject> games) throws IOException {
        JSONArray entries = new JSONArray();
        for (JSONObject game : games) entries.put(game);
        if (!prefs(context).edit().putString(tree.toString(), entries.toString()).commit())
            throw new IOException("Unable to save classic catalog");
    }

    static List<JSONObject> all(Context context) throws JSONException {
        Map<String,JSONObject> entries = new LinkedHashMap<>();
        List<String> trees = new ArrayList<>(trees(context));
        Collections.sort(trees);
        for (String tree : trees) {
            JSONArray saved = new JSONArray(prefs(context).getString(tree, "[]"));
            for (int index = 0; index < saved.length(); index++) {
                JSONObject game = saved.getJSONObject(index);
                entries.put(game.getString("image"), game);
            }
        }
        return new ArrayList<>(entries.values());
    }
}
