package local.yueban.independent;

import org.json.JSONException;
import org.json.JSONObject;

/** Public metadata awaiting confirmation on the box. Never contains credentials. */
final class PhoneDavDraft {
    final String id;
    final String name;
    final String url;

    PhoneDavDraft(String id, String name, String url) {
        this.id = id;
        this.name = name;
        this.url = url;
    }

    JSONObject metadata() throws JSONException {
        return new JSONObject().put("id", id).put("name", name).put("url", url);
    }
}
