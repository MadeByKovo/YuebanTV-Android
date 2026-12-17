package local.yueban.independent;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.SystemClock;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Per-home weather requests. Dialogs and view updates stay on the main thread. */
final class HomeWeatherController {
    private static final long REFRESH = TimeUnit.MINUTES.toMillis(30);
    private static final long EXPIRE = TimeUnit.HOURS.toMillis(3);
    private static final long RETRY = TimeUnit.MINUTES.toMillis(5);
    // Both the paired remote and the TV write overview_info. Never hold this lock over I/O.
    private static final Object CITY_LOCK = new Object();

    private final SharedPreferences info;
    private final Handler main;
    private final Runnable refresh;
    private final ExecutorService forecastWorker = Executors.newSingleThreadExecutor();
    private final ExecutorService searchWorker = Executors.newSingleThreadExecutor();
    private volatile int searchGeneration;
    private volatile City pending;
    private City last;
    private long nextTry;
    private boolean closed;

    HomeWeatherController(SharedPreferences info, Handler main, Runnable refresh) {
        this.info = info;
        this.main = main;
        this.refresh = refresh;
    }

    private static final class City {
        final String name, coords;

        City(SharedPreferences info) {
            this(info.getString("city", ""), info.getString("coords", ""));
        }

        City(String name, String coords) {
            this.name = name;
            this.coords = coords;
        }

        boolean matches(SharedPreferences info) {
            return name.equals(info.getString("city", "")) && coords.equals(info.getString("coords", ""));
        }
    }

    // Report a change of forecast identity separately from changes to display settings.
    static boolean saveCity(SharedPreferences info, String name, double latitude, double longitude, boolean enable) {
        City city = new City(name, "latitude=" + latitude + "&longitude=" + longitude);
        synchronized (CITY_LOCK) {
            boolean changed = !city.matches(info);
            SharedPreferences.Editor edit = info.edit().putBoolean("autoLocation", false)
                    .putString("city", city.name).putString("coords", city.coords);
            if (changed) edit.remove("forecast").remove("fetched");
            if (enable) edit.putBoolean("weather", true);
            edit.apply();
            return changed;
        }
    }

    String text() {
        long now = SystemClock.elapsedRealtime();
        String cached;
        long age;
        synchronized (CITY_LOCK) {
            if (last == null || !last.matches(info)) {
                last = new City(info);
                pending = null;
                nextTry = 0;
            }
            if (last.coords.isEmpty()) return "天气 · 请选择城市";
            cached = info.getString("forecast", "");
            age = System.currentTimeMillis() - info.getLong("fetched", 0);
        }
        if (!closed && (age < 0 || age >= REFRESH) && pending == null && now >= nextTry) {
            City request = last;
            pending = request;
            nextTry = now + RETRY;
            forecastWorker.execute(() -> fetch(request));
        }
        if (!cached.isEmpty() && age >= 0 && age < EXPIRE) {
            return cached + (age >= REFRESH ? "（上次更新）" : "");
        }
        return last.name + (pending == null ? " · 天气暂不可用" : " · 正在获取天气");
    }

    private void fetch(City request) {
        if (request != pending) return;
        String value;
        try {
            value = OverviewWeather.forecast(request.coords, request.name);
        } catch (Exception offline) {
            value = null;
        }
        String result = value;
        main.post(() -> {
            if (request != pending) return;
            pending = null;
            synchronized (CITY_LOCK) {
                if (result != null && request.matches(info)) {
                    info.edit().putString("forecast", result).putLong("fetched", System.currentTimeMillis()).apply();
                }
            }
            refresh.run();
        });
    }

    static final class Matches {
        private final JSONArray hits;
        final String[] labels;

        Matches(JSONArray hits) throws JSONException {
            this.hits = hits;
            labels = new String[hits == null ? 0 : hits.length()];
            for (int i = 0; i < labels.length; i++) {
                JSONObject hit = hits.getJSONObject(i);
                labels[i] = hit.getString("name") + " · " + hit.optString("admin1") + " " + hit.optString("country");
            }
        }
    }

    void choose(Matches results, int index) {
        if (closed) return;
        JSONObject hit = results.hits.optJSONObject(index);
        if (saveCity(info, hit.optString("name"), hit.optDouble("latitude"), hit.optDouble("longitude"), false)) {
            last = pending = null;
            nextTry = 0;
        }
    }

    // A slow automatic refresh must never block a manual city search.
    void search(String query, Consumer<Matches> ready, Runnable failed) {
        if (closed) return;
        int token = ++searchGeneration;
        searchWorker.execute(() -> {
            if (token != searchGeneration) return;
            try {
                Matches results = new Matches(OverviewWeather.cities(query));
                main.post(() -> {
                    if (token == searchGeneration) ready.accept(results);
                });
            } catch (Exception unavailable) {
                main.post(() -> {
                    if (token == searchGeneration) failed.run();
                });
            }
        });
    }

    void cancelSearch() {
        searchGeneration++;
    }

    void close() {
        closed = true;
        cancelSearch();
        pending = null;
        searchWorker.shutdownNow();
        forecastWorker.shutdownNow();
    }
}
