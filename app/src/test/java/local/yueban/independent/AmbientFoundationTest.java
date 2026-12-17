package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
import static local.yueban.independent.AmbientComponents.Kind.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
public class AmbientFoundationTest {
    static Bitmap draw(View view,int w,int h){
        view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        view.layout(0,0,w,h);
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(b));return b;
    }
    static void capture(Bitmap b,String name)throws Exception{
        String path=System.getenv("YUEBAN_C1_CAPTURES");
        if(path==null)return;
        File file=new File(path,name+".png");
        try(OutputStream out=new FileOutputStream(file)){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));}
    }
    @Test public void palettesAndStatesOnBothWalls()throws Exception{
        Activity a=Robolectric.buildActivity(Activity.class).setup().get();
        for(AmbientTokens.Palette p:AmbientTokens.Palette.values()){
            AmbientTokens t=new AmbientTokens(a,p,1920,1080);
            AmbientComponents c=new AmbientComponents(a,t,false,null);
            ImageView wall=new ImageView(a); wall.setImageResource(R.drawable.coast_dawn);
            wall.setScaleType(ImageView.ScaleType.CENTER_CROP);
            AmbientScene scene=new AmbientScene(a,t,wall,new Rect()); a.setContentView(scene);
            LinearLayout sheet=new LinearLayout(a); sheet.setOrientation(LinearLayout.VERTICAL);
            scene.content.addView(sheet,-1,-2);
            sheet.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
            android.graphics.drawable.GradientDrawable gap=new android.graphics.drawable.GradientDrawable();
            gap.setColor(Color.TRANSPARENT);gap.setSize(1,18);sheet.setDividerDrawable(gap);
            sheet.addView(c.message("YUEBAN   /   AMBIENT      •      "+p.name()+"      /      C.1 原生组件",false));
            AmbientComponents.Item current=c.item(NAV,"nav:home","总览",null,null,v->{});
            current.setSelected(true);
            sheet.addView(c.navigation(Arrays.asList(current,c.item(NAV,"nav:games","游戏",null,null,v->{}),
                c.item(NAV,"nav:classic","经典游戏",null,null,v->{}),c.item(NAV,"nav:apps","应用",null,null,v->{})),230),-1,124);
            Drawable banner=a.getDrawable(R.drawable.banner),icon=a.getDrawable(R.drawable.mark);
            AmbientComponents.Item card=c.item(APP,"sample:banner","应用横幅",banner,icon,v->{});
            AmbientComponents.Item second=c.item(APP,"sample:icon","图标回退",null,icon,v->{});
            AmbientComponents.Item noArt=c.item(CONTENT,"sample:name","名称回退",null,null,v->{});
            sheet.addView(c.shelf(Arrays.asList(card,second,noArt),300,true),-1,226);
            AmbientComponents.Item filter=c.item(FILTER,"sample:filter","已选平台",null,null,v->{});filter.setSelected(true);
            AmbientComponents.Item pressed=c.item(BUTTON,"sample:press","按压中",null,null,v->{});
            AmbientComponents.Item disabled=c.item(BUTTON,"sample:disable","不可用",null,null,v->{});disabled.setEnabled(false);
            sheet.addView(c.grid(Arrays.asList(filter,pressed,disabled),1800),-1,-2);
            sheet.addView(c.systemList("系统控制",Collections.singletonList(c.item(SYSTEM_ROW,"sample:list","显示设置",null,null,v->{}))),-1,-2);
            sheet.addView(c.message("没有符合条件的项目",true));
            sheet.addView(c.message("状态   /   本地素材可用",false));
            card.setFocusableInTouchMode(true);assertTrue(card.requestFocus());pressed.setPressed(true);
            assertTrue(current.isSelected());assertTrue(card.isFocused());assertFalse(disabled.isEnabled());
            for(boolean dark:new boolean[]{false,true}){
                wall.setColorFilter(dark ? 0x99000000 : 0x88ffffff,PorterDuff.Mode.SRC_ATOP);
                Bitmap b=draw(scene,1920,1080);
                assertEquals(300,card.getWidth());assertEquals(168,card.getHeight());
                assertTrue(sheet.getBottom()<=1080);
                // Centered short text must paint inside the card, even without artwork.
                Bitmap title=draw(noArt,300,168);
                int ink=0;
                for(int y=32;y<136;y++)for(int x=20;x<280;x++)if(title.getPixel(x,y)==p.textPrimary)ink++;
                assertTrue("No visible title glyphs",ink>10);
                capture(b,p.name()+(dark?"-dark":"-light"));b.recycle();
                for(int surface:new int[]{p.surface,p.surfaceRaised,p.canvas}){
                    assertTrue(contrast(p.textPrimary,surface)>=4.5);
                    assertTrue(contrast(p.textSecondary,surface)>=4.5);
                    assertTrue(contrast(p.focusRing,surface)>=3);
                    assertTrue(contrast(p.selectedIndicator,surface)>=3);
                }
            }
        }
    }
    @Test public void videoLayerRetainsImageFallbackAndOriginalPlayer(){
        Context c=RuntimeEnvironment.getApplication(); ImageView still=new ImageView(c);
        still.setImageResource(R.drawable.coast_dawn);
        AerialWallpaper video=new AerialWallpaper(c,0);
        FrameLayout wall=AmbientScene.wallpaper(c,new AmbientScene.Preferences(c),still,video);
        assertSame(still,wall.getChildAt(0));assertNotNull(still.getDrawable());
        assertSame(video,wall.getChildAt(1));assertEquals(0f,video.getAlpha(),0);
        assertEquals(ImageView.ScaleType.CENTER_CROP,still.getScaleType());
    }
    @Test public void eachControlRendersIndependentAndroidStates()throws Exception{
        Activity a=Robolectric.buildActivity(Activity.class).setup().get();
        AmbientTokens t=new AmbientTokens(a,AmbientTokens.Palette.PEARL,1920,1080);
        AmbientComponents c=new AmbientComponents(a,t,true,null);
        Bitmap board=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(board);canvas.drawColor(t.palette.canvas);
        Paint caption=new Paint(Paint.ANTI_ALIAS_FLAG);caption.setColor(t.palette.textPrimary);caption.setTextSize(27);
        canvas.drawText("YUEBAN AMBIENT   /   C.1    原生控件状态",48,58,caption);
        String[] states={"普通","焦点","选中","焦点 ＋ 选中","按压","禁用"};
        String[] names={"导航","应用卡","内容卡","按钮","平台筛选","系统行"};
        for(int j=0;j<states.length;j++)canvas.drawText(states[j],230+j*277,126,caption);
        int i=0;
        for(AmbientComponents.Kind kind:AmbientComponents.Kind.values()){
            canvas.drawText(names[i],48,225+i*150,caption);
            Bitmap normal=null, focused=null;
            for(int j=0;j<states.length;j++){
                FrameLayout host=new FrameLayout(a);host.setFocusableInTouchMode(true);
                AmbientComponents.Item item=c.item(kind,"sample:stable","示例项目",null,null,v->{});
                host.addView(item,240,120);a.setContentView(host);host.requestFocus();
                item.setFocusableInTouchMode(true);
                if(j==1 || j==3)assertTrue(item.requestFocus());
                item.setSelected(j==2 || j==3);item.setPressed(j==4);item.setEnabled(j!=5);
                Bitmap snap=draw(item,240,120);
                assertEquals("sample:stable",item.getTag());
                if(j==0)normal=snap;else assertFalse(states[j],normal.sameAs(snap));
                if(j==1)focused=snap;
                if(j==3)assertFalse(focused.sameAs(snap));
                canvas.drawBitmap(snap,230+j*277,158+i*150,null);
            }
            i++;
        }
        capture(board,"states");
    }
    static double contrast(int a,int b){
        float x=Color.luminance(a),y=Color.luminance(b);
        return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);
    }
    @Test public void changingFramesCannotLeakThroughOperation()throws Exception{
        Activity a=Robolectric.buildActivity(Activity.class).setup().get();
        AmbientTokens t=new AmbientTokens(a,AmbientTokens.Palette.MIST,1920,1080);
        View frames=new View(a);
        AmbientScene s=new AmbientScene(a,t,frames,new Rect(8,6,12,10)); a.setContentView(s);
        AmbientComponents c=new AmbientComponents(a,t,true,null);
        View probe=new View(a);probe.setBackgroundColor(Color.MAGENTA);s.content.addView(probe,-1,-1);
        s.overview(false);
        s.operation(c.systemList("快捷控制",Arrays.asList(c.item(SYSTEM_ROW,"display","显示",null,null,v->{}),c.item(SYSTEM_ROW,"audio","声音",null,null,v->{}))));
        frames.setBackgroundColor(Color.WHITE);Bitmap first=draw(s,1920,1080);
        frames.setBackgroundColor(Color.BLACK);Bitmap second=draw(s,1920,1080);
        assertTrue(first.sameAs(second));assertEquals(View.INVISIBLE,s.content.getVisibility());
        assertEquals(t.palette.surfaceRaised,first.getPixel(0,0));capture(first,"operation");
        s.operation(null);assertEquals(Color.MAGENTA,draw(s,1920,1080).getPixel(960,540));
        s.content.removeView(probe);s.overview(true);
        assertEquals(Color.BLACK,draw(s,1920,1080).getPixel(960,540));
        assertSame(frames,s.getChildAt(0));
    }
    @Test @Config(qualifiers="w640dp-h360dp-land-xhdpi") public void readsReleasePreferencesWithoutWritingAndWrapsGrid(){
        Context a=RuntimeEnvironment.getApplication();
        a.getSharedPreferences("home",0).edit().putInt("theme",2).putString("background","wall").putString("picture_fit:wall","contain").putBoolean("reduce_motion",true).commit();
        a.getSharedPreferences("screen_adaptation",0).edit().putInt("safe_area",8).commit();
        Map<String,?> before=a.getSharedPreferences("home",0).getAll();
        for(AmbientTokens.Palette p:AmbientTokens.Palette.values()){
            AmbientScene.Preferences prefs=new AmbientScene.Preferences(a);
            assertEquals(2,prefs.legacyTheme);assertEquals("wall",prefs.image);assertTrue(prefs.aerialRequested);
            assertEquals(ImageView.ScaleType.FIT_CENTER,prefs.fit);assertTrue(prefs.reduceMotion);
            AmbientTokens t=new AmbientTokens(a,p,1280,720);assertEquals(1f,t.unit,0);
            assertEquals(new Rect(105,60,111,66),t.margins(prefs.safeArea,new Rect(3,4,9,10)));
            AmbientComponents c=new AmbientComponents(a,t,true,null);
            List<AmbientComponents.Item> items=new ArrayList<>();
            for(int i=0;i<7;i++)items.add(c.item(APP,"app:"+i,"Item "+i,null,null,v->{}));
            LinearLayout grid=c.grid(items,600);assertTrue(grid.getChildCount()>1);
            draw(grid,600,720);assertTrue(items.get(0).getWidth()<=600);
            assertEquals(0,AmbientTokens.Motion.FOCUS_IN.duration(prefs.reduceMotion));
        }
        assertEquals(before,a.getSharedPreferences("home",0).getAll());
        a.getSharedPreferences("home",0).edit().remove("picture_fit:wall").commit();
        assertEquals(ImageView.ScaleType.CENTER_CROP,new AmbientScene.Preferences(a).fit);
    }
}
