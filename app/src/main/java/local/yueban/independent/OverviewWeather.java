package local.yueban.independent;

import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

final class OverviewWeather {
    // One request per owner. Never wait for a response while holding the cancellation lock.
    static final class Request {
        private HttpURLConnection connection;
        private boolean cancelled;
        synchronized void start(HttpURLConnection c) throws java.io.InterruptedIOException {
            if (cancelled) throw new java.io.InterruptedIOException();
            connection = c;
        }
        synchronized void finish() { connection = null; }
        void cancel() {
            HttpURLConnection active;
            synchronized (this) { cancelled = true; active = connection; connection = null; }
            if (active != null) {
                try { active.disconnect(); } catch (RuntimeException ignored) {}
            }
        }
    }

    private static JSONObject fetch(String endpoint, Request request) throws Exception {
        HttpURLConnection c = (HttpURLConnection)new URL(endpoint).openConnection();
        request.start(c);
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
            StringBuilder json = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) json.append(line);
            return new JSONObject(json.toString());
        } finally { request.finish(); c.disconnect(); }
    }

    static JSONArray cities(String query) throws Exception {
        return cities(query, new Request());
    }

    static JSONArray cities(String query, Request request) throws Exception {
        String name = query.trim();
        // The geocoder omits these Henan cities under their Chinese names.
        String henan = name.replaceFirst("^河南省?", "").replaceFirst("市$", "");
        if (henan.equals("许昌") || henan.equals("长葛") || henan.equals("许昌市长葛")) {
            boolean xuchang = henan.equals("许昌");
            JSONObject city = new JSONObject()
                    .put("name", xuchang ? "许昌" : "长葛")
                    .put("admin1", "河南省").put("country", "中国")
                    .put("latitude", xuchang ? 34.0230 : 34.2193)
                    .put("longitude", xuchang ? 113.8261 : 113.7689);
            return new JSONArray().put(city);
        }
        JSONArray results = search(name, request);
        if ((results == null || results.length() == 0) && name.endsWith("市") && name.length() > 2) {
            return search(name.substring(0, name.length() - 1), request);
        }
        return results;
    }

    private static JSONArray search(String query, Request request) throws Exception {
        return fetch("https://geocoding-api.open-meteo.com/v1/search?language=zh&count=8&name=" + Uri.encode(query), request).optJSONArray("results");
    }

    static String forecast(String coordinates, String city, Request request) throws Exception {
        JSONObject data = fetch("https://api.open-meteo.com/v1/forecast?" + coordinates
                + "&timezone=auto&forecast_days=1&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min", request);
        JSONObject now = data.getJSONObject("current"), daily = data.getJSONObject("daily");
        int code = now.getInt("weather_code");
        String sky;
        if (code == 0) sky = now.getInt("is_day")==1 ? "☀ 晴" : "☾ 晴";
        else if (code <= 3) sky = "☁ 多云";
        else if (code <= 48) sky = "雾";
        else if ((code >= 71 && code <= 77) || code == 85 || code == 86) sky = "❄ 雪";
        else if (code >= 95) sky = "雷雨";
        else sky = "☂ 雨";
        return String.format(Locale.CHINA,"%s  %s %.0f°C · 最高 %.0f° / 最低 %.0f°",sky,city,
                now.getDouble("temperature_2m"),daily.getJSONArray("temperature_2m_max").getDouble(0),
                daily.getJSONArray("temperature_2m_min").getDouble(0));
    }
}
