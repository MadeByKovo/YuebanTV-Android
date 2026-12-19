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
    private final FeatureRuntime runtime;
    private FeatureRuntime.Use forecastUse;
    private ExecutorService forecastWorker, searchWorker;
    private OverviewWeather.Request forecastRequest, searchRequest;
    private volatile int searchGeneration;
    private volatile City pending;
    private City last;
    private long nextTry;
    private boolean closed;

    HomeWeatherController(FeatureRuntime runtime, SharedPreferences info, Handler main, Runnable refresh) {
        this.runtime = runtime;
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

    String text() { return text(true); }

    // The home can read its existing manual forecast while it is being built.
    // Visibility controls network refresh; the caller separately controls display.
    String text(boolean allowRefresh) {
        if (closed || (allowRefresh && runtime.mode(FeatureRuntime.Feature.WEATHER) == FeatureRuntime.Mode.OFF)) {
            stopForecast();
            return "";
        }
        long now = SystemClock.elapsedRealtime();
        String cached;
        long age;
        City snapshot;
        synchronized (CITY_LOCK) {
            // Take one consistent snapshot, even when the remote changes the city.
            snapshot = last != null && last.matches(info) ? last : new City(info);
            cached = info.getString("forecast", "");
            age = System.currentTimeMillis() - info.getLong("fetched", 0);
        }
        if (snapshot != last) {
            stopForecast(); // cancellation must run outside CITY_LOCK
            last = snapshot;
            nextTry = 0;
        }
        if (last.coords.isEmpty()) return "天气 · 请选择城市";
        if (allowRefresh && (age < 0 || age >= REFRESH) && pending == null && now >= nextTry) {
            City request = last;
            forecastUse = runtime.acquire(FeatureRuntime.Feature.WEATHER, this::releaseForecast);
            if (forecastUse == null) return "";
            pending = request;
            nextTry = now + RETRY;
            OverviewWeather.Request network = new OverviewWeather.Request();
            forecastRequest = network;
            forecastWorker = Executors.newSingleThreadExecutor();
            forecastWorker.execute(() -> fetch(request, network));
            forecastWorker.shutdown();
        }
        if (!cached.isEmpty() && age >= 0 && age < EXPIRE) {
            return cached + (age >= REFRESH ? "（上次更新）" : "");
        }
        return last.name + (pending == null ? " · 天气暂不可用" : " · 正在获取天气");
    }

    void stopForecast() {
        if (forecastUse != null) forecastUse.close();
    }

    private void releaseForecast() {
        forecastUse = null;
        if (pending != null) {
            nextTry = 0;
            last = null; // an interrupted request must never match a later visit
        }
        pending = null;
        if (forecastWorker != null) forecastWorker.shutdownNow();
        forecastWorker = null;
        if (forecastRequest != null) forecastRequest.cancel();
        forecastRequest = null;
    }

    private void fetch(City request, OverviewWeather.Request network) {
        if (request != pending) return;
        String value;
        try {
            value = OverviewWeather.forecast(request.coords, request.name, network);
        } catch (Exception offline) {
            value = null;
        }
        String result = value;
        main.post(() -> {
            if (request != pending || network != forecastRequest) return;
            pending = null;
            stopForecast();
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
            stopForecast();
            last = pending = null;
            nextTry = 0;
        }
    }

    // A slow automatic refresh must never block a manual city search.
    void search(String query, Consumer<Matches> ready, Runnable failed) {
        if (closed) return;
        cancelSearch();
        int token = searchGeneration;
        OverviewWeather.Request network = new OverviewWeather.Request();
        searchRequest = network;
        searchWorker = Executors.newSingleThreadExecutor();
        searchWorker.execute(() -> {
            if (token != searchGeneration) return;
            try {
                Matches results = new Matches(OverviewWeather.cities(query, network));
                main.post(() -> {
                    if (token == searchGeneration) ready.accept(results);
                });
            } catch (Exception unavailable) {
                main.post(() -> {
                    if (token == searchGeneration) failed.run();
                });
            }
        });
        searchWorker.shutdown();
    }

    void cancelSearch() {
        searchGeneration++;
        if (searchWorker != null) searchWorker.shutdownNow();
        searchWorker = null;
        if (searchRequest != null) searchRequest.cancel();
        searchRequest = null;
    }

    void close() {
        closed = true;
        cancelSearch();
        stopForecast();
    }
}
