package local.yueban.independent;

import android.app.ActivityManager;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.icu.text.SimpleDateFormat;
import android.icu.util.ULocale;
import android.os.StatFs;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import java.util.Calendar;
import java.util.Locale;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/** The greeting, clock and detail lines belong to one rendered overview.
 * The host owns the minute timer and the weather request lifecycle. */
final class HomeOverview {
    private final SharedPreferences info;
    private final Supplier<String> weather;
    private final boolean television;
    boolean detailsVisible(){ return details.getParent()!=null && details.getVisibility()==View.VISIBLE; }
    private boolean enabled(SharedPreferences prefs,String key,boolean tv){
        return tv ? tvEnabled(prefs,key) : enabled(prefs,key);
    }
    static boolean tvEnabled(SharedPreferences prefs,String key){
        return prefs.getBoolean(key, !TrafficIndicator.KEY.equals(key) && !"weather".equals(key) && !"memory".equals(key) && !"storage".equals(key));
    }
    private final TextView greeting;
    private final TextView details;

    HomeOverview(LinearLayout body, boolean compact, SharedPreferences info,
                 IntFunction<TextView> label, Supplier<String> weather) {
        television=AppleTvStyle.television(body.getContext());
        this.info = info;
        this.weather = weather;
        greeting = label.apply(compact ? 15 : 18);
        greeting.setVisibility(enabled(info, "greeting", television) ? View.VISIBLE : View.GONE);
        body.addView(greeting);

        LinearLayout line = new LinearLayout(body.getContext());
        boolean time = enabled(info, "time", television);
        if (time) addClock(line, "HH:mm", compact ? 40 : 56, false);
        if (enabled(info, "date", television)) addClock(line, "M月d日 EEEE", compact ? 14 : 19, time);
        body.addView(line);

        details = label.apply(compact ? 13 : 15);
        body.addView(details);
        if(body instanceof MinimalCover)((MinimalCover)body).info(greeting,line,details,time);
        update();
    }

    static boolean enabled(SharedPreferences info, String key) {
        return info.getBoolean(key, !"weather".equals(key));
    }

    // On short landscape phones an invisible hint otherwise occupies a full
    // extra row above the shortcuts. Reserve its width alongside the details
    // instead, so the first Down press never moves the selected card.
    boolean shareDetailsRow(LinearLayout body,TextView hint,int hintHeight){
        int index=body.indexOfChild(details);
        if(index<0 || details.getVisibility()!=View.VISIBLE)return false;
        LinearLayout row=new LinearLayout(body.getContext());
        row.setBaselineAligned(false);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        body.removeViewAt(index);
        row.addView(details,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(hint,new LinearLayout.LayoutParams(-2,hintHeight));
        body.addView(row,index,new LinearLayout.LayoutParams(-1,-2));
        return true;
    }

    private static void addClock(LinearLayout line, String pattern, int size, boolean inset) {
        float density = line.getResources().getDisplayMetrics().density;
        TextClock clock = new TextClock(line.getContext());
        clock.setTextLocale(Locale.CHINA);
        clock.setFormat12Hour(pattern);
        clock.setFormat24Hour(pattern);
        clock.setTextColor(Color.WHITE);
        clock.setShadowLayer(Math.round(3 * density), 0, Math.round(density), 0xBB000000);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setTextSize(size);
        if (inset) clock.setPadding(Math.round(12 * density), 0, 0, 0);
        line.addView(clock);
    }

    void refreshIfAttached() {
        if (details.isAttachedToWindow()) update();
    }

    private void update() {
        if (greeting.getVisibility() == View.VISIBLE) {
            int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            setTextIfChanged(greeting, hour < 6 ? "凌晨好" : hour < 12 ? "上午好" : hour < 18 ? "下午好" : "晚上好");
        }
        StringBuilder text = new StringBuilder();
        if (enabled(info, "lunar", television)) text.append(lunarDate());
        if (enabled(info, "weather", television)) {
            // Let the controller cancel stale requests even when the city was cleared.
            String forecast = weather.get();
            if (!television || !info.getString("coords", "").isEmpty()) appendLine(text, forecast);
        }
        boolean memory = enabled(info, "memory", television);
        if (memory) {
            ActivityManager.MemoryInfo ram = new ActivityManager.MemoryInfo();
            details.getContext().getSystemService(ActivityManager.class).getMemoryInfo(ram);
            appendLine(text, String.format(Locale.CHINA, "运存剩余 %.1f GB", ram.availMem / 1e9));
        }
        if (enabled(info, "storage", television)) {
            StatFs disk = new StatFs(details.getContext().getFilesDir().getPath());
            String storage = String.format(Locale.CHINA, "存储剩余 %.0f GB", disk.getAvailableBytes() / 1e9);
            if (memory) text.append(" · ").append(storage);
            else appendLine(text, storage);
        }
        setTextIfChanged(details, text.toString());
        details.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private static void setTextIfChanged(TextView view, String value) {
        if (!TextUtils.equals(view.getText(), value)) view.setText(value);
    }

    private static void appendLine(StringBuilder text, String value) {
        if (value.isEmpty()) return;
        if (text.length() > 0) text.append('\n');
        text.append(value);
    }

    private static String lunarDate() {
        SimpleDateFormat lunar = new SimpleDateFormat("MMMM", new ULocale("zh_CN@calendar=chinese"));
        String month = lunar.format(new java.util.Date());
        int day = lunar.getCalendar().get(android.icu.util.Calendar.DATE);
        String digits = "一二三四五六七八九十";
        String lunarDay = day == 20 ? "二十" : day == 30 ? "三十" :
                (day <= 10 ? "初" : day < 20 ? "十" : "廿") + digits.charAt((day - 1) % 10);
        return "农历" + month + lunarDay;
    }
}
