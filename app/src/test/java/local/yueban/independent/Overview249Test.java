package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w960dp-h540dp-land-xhdpi-notouch-dpad")
@LooperMode(LooperMode.Mode.PAUSED)
public class Overview249Test {
    private Context context;
    private SharedPreferences info;
    private LinearLayout body;
    private TextView details;
    private HomeOverview overview;
    private int calls;

    @Before public void setup() {
        context=RuntimeEnvironment.getApplication();
        AppleTvStyle.choose(context,AppleTvStyle.TELEVISION);
        info=context.getSharedPreferences("overview_info",0);
        info.edit().clear().putBoolean("weather",true).putBoolean("lunar",false).commit();
    }
    private void build() {
        body=new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(60,165,60,40);
        overview=new HomeOverview(body,false,info,size->{
            TextView label=new TextView(context);
            label.setTextSize(size);
            label.setTextColor(0xfff2f7fb);
            return label;
        },()->{
            calls++;
            return info.getString("coords","").isEmpty()?"天气 · 请选择城市":"杭州 · 晴";
        });
        details=(TextView)body.getChildAt(2);
        layout();
    }
    private void layout() {
        body.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));
        body.layout(0,0,1920,1080);
    }
    @Test public void missingCityLeavesNoPromptOrEmptyRow() {
        build();
        assertFalse(overview.detailsVisible());
        assertEquals("",details.getText().toString());
        assertTrue(info.getBoolean("weather",false));
        assertFalse(info.contains("coords"));
    }
    @Test public void missingCityDoesNotSeparateOtherLines() {
        info.edit().putBoolean("memory",true).putBoolean("storage",true).putBoolean("lunar",true).commit();
        build();
        String value=details.getText().toString();
        assertTrue(value,value.startsWith("农历"));
        assertTrue(value,value.contains("\n运存剩余 ")&&value.contains(" · 存储剩余 "));
        assertEquals(value,2,value.split("\n",-1).length);
    }
    @Test public void manualCityIsStillShownAndCanBeDisabled() {
        info.edit().putString("coords","latitude=30&longitude=120").commit();
        build();
        assertEquals("杭州 · 晴",details.getText().toString());
        info.edit().putBoolean("weather",false).commit();
        build();
        assertEquals(1,calls);
        assertFalse(overview.detailsVisible());
        assertTrue(info.contains("coords"));
    }
    @Test @Config(shadows=VisiblePosterDesktop.class) public void otherPosterKeepsExistingBehavior() {
        AppleTvStyle.choose(context,AppleTvStyle.POSTER);
        build();
        assertTrue(details.getText().toString().startsWith("天气 · 请选择城市"));
        assertNull(body.getBackground());
    }
    @Test public void allDisabledLeavesClearWallpaper() {
        info.edit().putBoolean("greeting",false).putBoolean("time",false)
            .putBoolean("date",false).putBoolean("weather",false).commit();
        build();
        assertEquals(0,calls);
        assertFalse(overview.detailsVisible());
        assertEquals(View.GONE,body.getChildAt(0).getVisibility());
        assertEquals(0,body.getChildAt(1).getHeight());
        Bitmap b=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);
        body.draw(new Canvas(b));
        assertTrue(b.sameAs(Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888)));
    }
    @Test public void visibleInformationAddsNoWallpaperOverlay() {
        info.edit().putBoolean("memory",true).putBoolean("storage",true).commit();
        build();
        assertEquals(60,body.getPaddingLeft());
        assertEquals(165,body.getChildAt(0).getTop());
        assertTrue(overview.detailsVisible());
        assertNull(body.getBackground());
        for (int color : new int[]{Color.WHITE,0xff101a28,0xff9fc7f0}) {
            Bitmap b=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);
            b.eraseColor(color);
            body.draw(new Canvas(b));
            // Empty margin next to all text, from above the greeting through the details.
            for(int y=0;y<details.getBottom()+20;y++) {
                assertEquals(color,b.getPixel(24,y));
                assertEquals(color,b.getPixel(1760,y));
            }
            assertEquals(color,b.getPixel(140,950));
            b.recycle();
        }
    }
}
