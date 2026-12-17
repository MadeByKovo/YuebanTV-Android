package local.yueban.independent;

import android.content.SharedPreferences;
import java.lang.reflect.Method;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class ManualWeatherTest {
    @Test public void oldAutomaticLocationCannotOverrideManualCityOrTriggerLocationRequest() throws Exception {
        ActivityController<HomeActivity> controller = Robolectric.buildActivity(HomeActivity.class).create();
        HomeActivity activity = controller.get();
        try {
            SharedPreferences info = activity.getSharedPreferences("overview_info", 0);
            info.edit().putBoolean("autoLocation", true)
                    .putString("autoCoords", "latitude=35&longitude=139")
                    .putString("autoForecast", "旧定位天气")
                    .putString("city", "杭州").putString("coords", "latitude=30&longitude=120")
                    .putString("forecast", "杭州 · 晴").putLong("fetched", System.currentTimeMillis()).commit();
            Method weather = HomeActivity.class.getDeclaredMethod("overviewWeather");
            weather.setAccessible(true);
            assertEquals("杭州 · 晴", weather.invoke(activity));
            info.edit().remove("coords").commit();
            assertEquals("天气 · 请选择城市", weather.invoke(activity));
            assertEquals("旧定位天气", info.getString("autoForecast", ""));
        } finally {
            controller.destroy();
        }
    }
}
