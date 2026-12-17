package local.yueban.independent;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AmbientMotionTest {
    Activity a; AmbientMotion m;AmbientComponents c;AmbientScene scene;AmbientNavigation nav;
    int clicks,longs;
    void setup(boolean reduced){
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        a=Robolectric.buildActivity(Activity.class).setup().get();
        org.robolectric.util.ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class,"setDurationScale",org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class,1f));
        AmbientTokens t=new AmbientTokens(a,AmbientTokens.Palette.MIST,1920,1080);
        m=new AmbientMotion(t,reduced);c=new AmbientComponents(a,t,reduced,m);
        ImageView wall=new ImageView(a);wall.setImageResource(R.drawable.coast_dawn);
        wall.setScaleType(ImageView.ScaleType.CENTER_CROP);
        scene=new AmbientScene(a,t,wall,new Rect());a.setContentView(scene);
        nav=new AmbientNavigation(scene,m,null);
    }
    @After public void dispose(){if(nav!=null)nav.close();}
    void layout(){
        scene.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));
        scene.layout(0,0,1920,1080);
    }
    void tick(long ms){while(ms>0){long step=Math.min(16,ms);Shadows.shadowOf(Looper.getMainLooper()).idleFor(step,TimeUnit.MILLISECONDS);ms-=step;}}
    void shot(String label)throws Exception{AmbientFoundationTest.capture(AmbientFoundationTest.draw(scene,1920,1080),label);}
    AmbientComponents.Item item(String id,AmbientComponents.Kind kind){
        String label=id;
        if(id.matches(".*:[0-9]+")){
            int n=Integer.parseInt(id.substring(id.lastIndexOf(':')+1));
            label=id.startsWith("apps:pin:")?"常用应用  "+(n+1):
                    id.startsWith("game:")?"本地内容  "+(n+1):"应用  "+(n+1);
        }
        AmbientComponents.Item v=c.item(kind,id,label,null,null,w->clicks++);
        v.setFocusableInTouchMode(true);v.setOnLongClickListener(w->{longs++;return true;});return v;
    }
    List<AmbientComponents.Item> cards(String prefix,int n){
        List<AmbientComponents.Item> result=new ArrayList<>();
        for(int i=0;i<n;i++)result.add(item(prefix+i,AmbientComponents.Kind.APP));return result;
    }
    LinearLayout page(String title){
        LinearLayout p=new LinearLayout(a);p.setOrientation(LinearLayout.VERTICAL);
        p.addView(c.message(title,false));return p;
    }
    void press(View scope,int key,int repeat){long now=SystemClock.uptimeMillis();
        scope.dispatchKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_DOWN,key,repeat));
        scope.dispatchKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_UP,key,0));
    }
    @Test public void dockPressAndReverseDoNotReflow()throws Exception{
        setup(false);LinearLayout p=page("总览   /   六应用 Dock");
        List<AmbientComponents.Item> items=cards("apps:pin:",6);
        HorizontalScrollView shelf=c.shelf(items,240,true);
        p.addView(new View(a),new LinearLayout.LayoutParams(1,0,1));p.addView(shelf,-1,210);nav.page("home",p,"apps:pin:0");layout();
        items.get(0).requestFocus();tick(200);int left=items.get(1).getLeft(),width=items.get(1).getWidth();
        for(int i=0;i<5;i++)press(shelf,KeyEvent.KEYCODE_DPAD_RIGHT,i);
        assertTrue(items.get(5).hasFocus());press(shelf,KeyEvent.KEYCODE_DPAD_RIGHT,1);
        assertTrue(items.get(5).hasFocus());tick(50);
        for(int i=0;i<4;i++)press(shelf,KeyEvent.KEYCODE_DPAD_LEFT,i);
        tick(350);assertTrue(items.get(1).isFocused());assertEquals(width,items.get(1).getWidth());assertEquals(left,items.get(1).getLeft());
        assertEquals(AmbientTokens.SCALE,items.get(1).getScaleX(),.001);assertTrue(items.get(1).getTranslationZ()>0);
        assertEquals(1,items.get(5).getScaleX(),.001);
        shot("C2-01-Dock");
        View target=items.get(1);long time=SystemClock.uptimeMillis();
        target.dispatchKeyEvent(new KeyEvent(time,time,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0));
        tick(ViewConfiguration.getLongPressTimeout()+100);
        target.dispatchKeyEvent(new KeyEvent(time,SystemClock.uptimeMillis(),KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0));
        assertEquals(1,longs);assertEquals(0,clicks);press(target,KeyEvent.KEYCODE_DPAD_CENTER,0);tick(100);assertEquals(1,clicks);
    }
    @Test public void shelfKeepsBothEndsVisibleAfterFastReversals()throws Exception{
        setup(false);LinearLayout p=page("内容展柜   /   首尾可见");
        List<AmbientComponents.Item> items=cards("game:",24);HorizontalScrollView shelf=c.shelf(items,320,false);p.addView(shelf,-1,260);
        nav.page("games",p,"game:0");layout();items.get(0).requestFocus();
        for(int i=0;i<23;i++)press(shelf,KeyEvent.KEYCODE_DPAD_RIGHT,i);
        tick(350);assertTrue(items.get(23).isFocused());
        assertTrue(items.get(23).getRight()+12<=shelf.getScrollX()+shelf.getWidth());
        shot("C2-02-展柜");for(int i=0;i<23;i++)press(shelf,KeyEvent.KEYCODE_DPAD_LEFT,i);
        tick(350);assertEquals(0,shelf.getScrollX(),20);assertTrue(items.get(0).isFocused());
    }
    @Test public void virtualGridReachesLastStableIdAndSurvivesDeletion()throws Exception{
        setup(false);ArrayList<String> ids=new ArrayList<>();for(int i=0;i<10000;i++)ids.add("app:"+i);
        AmbientWindowGrid grid=new AmbientWindowGrid(c,m,new AmbientWindowGrid.Items(){
            public int count(){return ids.size();}public int indexOf(String id){return ids.indexOf(id);}
            public AmbientComponents.Item create(int i){return item(ids.get(i),AmbientComponents.Kind.CONTENT);}
        });
        nav.page("library",grid,"app:0");layout();assertTrue(grid.focusId("app:0"));
        press(grid.findFocus(),KeyEvent.KEYCODE_DPAD_DOWN,0);assertEquals("app:6",grid.findFocus().getTag());
        assertTrue(grid.focusId("app:9999"));tick(400);layout();
        assertTrue(grid.attachedCells()<100);assertTrue(grid.getScrollY()>0);View last=grid.findFocus();
        assertEquals("app:9999",last.getTag());assertTrue(last.getBottom()+12<=grid.getScrollY()+grid.getHeight());
        shot("C2-03-网格");ids.remove("app:9999");grid.refresh("app:9999","app:9998");tick(400);
        assertEquals("app:9998",grid.findFocus().getTag());assertTrue(grid.focusId("app:0"));tick(400);
        assertTrue(grid.findFocus().getTop()>=grid.getScrollY());
    }
    @Test public void heroFollowsFocusAndRejectsObsoleteCompletions()throws Exception{
        setup(false);LinearLayout p=page("游戏   /   主视觉联动");TextView name=c.message("",false),info=c.message("",false);
        ImageView art=new ImageView(a);p.addView(name);p.addView(info);p.addView(art,320,180);
        AmbientMotion.Hero hero=m.new Hero(name,info,art);
        List<AmbientMotion.Result> jobs=new ArrayList<>();int[] cancels={0};
        List<AmbientComponents.Item> items=cards("game:",4);
        for(View v:items)v.setOnFocusChangeListener((w,focus)->{if(focus){String id=(String)w.getTag();
            hero.bind(id,"游戏 "+id,"本地内容信息 "+id,null,(key,done)->{jobs.add(done);return ()->cancels[0]++;});}});
        HorizontalScrollView shelf=c.shelf(items,250,false);p.addView(shelf,-1,200);
        nav.page("games",p,"game:0");layout();items.get(0).requestFocus();press(shelf,KeyEvent.KEYCODE_DPAD_RIGHT,0);
        assertTrue(jobs.size()>=2);assertTrue(cancels[0]>0);Drawable latest=a.getDrawable(R.drawable.banner);
        jobs.get(jobs.size()-1).accept(latest);jobs.get(0).accept(new ColorDrawable(Color.MAGENTA));tick(320);
        assertEquals(255,art.getImageAlpha());
        assertSame(latest,art.getDrawable());assertEquals("游戏 game:1",name.getText());assertTrue(info.getText().toString().endsWith("game:1"));shot("C2-04-主视觉");
        hero.close();jobs.get(jobs.size()-1).accept(new ColorDrawable(Color.RED));assertSame(latest,art.getDrawable());
    }
    @Test public void navigationSelectionIndependentAndPageInterruptible()throws Exception{
        setup(false);LinearLayout first=page("导航   /   当前栏目独立");
        List<AmbientComponents.Item> tabs=new ArrayList<>();for(String id:new String[]{"home","games","apps"})tabs.add(item("nav:"+id,AmbientComponents.Kind.NAV));
        first.addView(c.navigation(tabs,260),-1,150);tabs.get(0).setSelected(true);
        nav.page("home",first,"nav:home");layout();tabs.get(1).requestFocus();assertTrue(tabs.get(0).isSelected());assertFalse(tabs.get(1).isSelected());
        LinearLayout games=page("游戏   /   切换中可继续输入");AmbientComponents.Item next=item("game:next",AmbientComponents.Kind.BUTTON);games.addView(next);
        nav.page("games",games,"game:next");layout();assertTrue(next.isFocused());press(next,KeyEvent.KEYCODE_DPAD_CENTER,0);assertEquals(1,clicks);
        tick(40);shot("C2-05-切页");nav.page("home",first,"nav:home");layout();tick(320);
        assertEquals("home",nav.pageId());assertTrue(tabs.get(1).isFocused());assertTrue(tabs.get(0).isSelected());
    }
    @Test public void drawerReversesWithoutLeakingDesktopOrStealingFocus()throws Exception{
        setup(false);LinearLayout home=page("总览");home.setBackgroundColor(Color.MAGENTA);
        List<AmbientComponents.Item> dock=cards("apps:pin:",6);home.addView(c.shelf(dock,220,true),-1,230);
        nav.page("home",home,"apps:pin:0");layout();assertTrue(dock.get(4).requestFocus());assertTrue(dock.get(4).isFocused());
        LinearLayout drawer=page("全部应用   /   应用抽屉");drawer.addView(c.grid(cards("apps:all:",12),1700));
        nav.open("drawer",AmbientNavigation.Layer.DRAWER,drawer,"apps:all:0");layout();tick(75);
        shot("C2-09-抽屉进入75ms");
        assertTrue(drawer.getTranslationY()>0 && drawer.getTranslationY()<AmbientTokens.DRAWER_SHIFT);
        assertTrue(nav.back("apps:pin:0"));tick(55);float y=drawer.getTranslationY();
        nav.open("drawer",AmbientNavigation.Layer.DRAWER,drawer,"apps:all:0");assertEquals(y,drawer.getTranslationY(),1);
        tick(360);assertEquals(View.INVISIBLE,scene.content.getVisibility());assertEquals(0,drawer.getTranslationY(),.01);
        Bitmap b=AmbientFoundationTest.draw(scene,1920,1080);assertEquals(c.t.palette.surfaceRaised,b.getPixel(5,5));
        assertEquals(255,Color.alpha(b.getPixel(5,5)));shot("C2-06-抽屉");
        nav.back("apps:pin:0");tick(130);shot("C2-10-抽屉退出130ms");assertEquals(View.INVISIBLE,scene.content.getVisibility());tick(350);layout();
        assertEquals("remembered dock", "apps:pin:4",nav.context("home").getString("item"));
        assertEquals("restored dock", "apps:pin:4",scene.findFocus()==null?null:scene.findFocus().getTag());assertTrue(dock.get(4).isFocused());assertEquals(View.GONE,scene.operations.getVisibility());
    }
    @Test public void nestedSideAndQuickRestoreCallerAndContext()throws Exception{
        setup(true);LinearLayout page=page("应用   /   恢复");List<AmbientComponents.Item> apps=cards("app:",24);
        HorizontalScrollView shelf=c.shelf(apps,270,false);page.addView(shelf,-1,220);
        nav.page("library",page,"app:0");layout();apps.get(19).requestFocus();int x=shelf.getScrollX();assertTrue(x>0);
        nav.context("all","sfc","关键词");
        LinearLayout side=page("侧边整理   /   候选样板");AmbientComponents.Item source=item("side:manage",AmbientComponents.Kind.SYSTEM_ROW);side.addView(source);
        nav.open("side",AmbientNavigation.Layer.SIDE,side,"side:manage");layout();assertTrue(source.isFocused());shot("C2-07-侧层");
        LinearLayout quick=c.systemList("快捷控制",Arrays.asList(item("quick:screen",AmbientComponents.Kind.SYSTEM_ROW)));
        nav.open("quick",AmbientNavigation.Layer.QUICK,quick,"quick:screen");layout();assertEquals("quick:screen",scene.findFocus().getTag());
        Bundle saved=nav.save();assertEquals(Arrays.asList("side","quick"),saved.getStringArrayList("layers"));
        nav.back("side:manage");layout();assertTrue(source.isFocused());nav.back("app:0");layout();
        assertTrue(apps.get(19).isFocused());assertEquals(x,shelf.getScrollX());assertEquals(1,apps.get(19).getScaleX(),0);
        assertEquals(0,apps.get(19).getTranslationZ(),0);assertEquals("sfc",nav.context("library").getString("filter"));
        assertEquals("关键词",nav.context("library").getString("search"));assertEquals("all",nav.context("library").getString("section"));
        shot("C2-08-返回");saved=nav.save();nav.close();m=new AmbientMotion(c.t,true);nav=new AmbientNavigation(scene,m,saved);
        // Reordered and uninstalled app:19. Rebuild with the stable neighbour app:20.
        c=new AmbientComponents(a,c.t,true,m);LinearLayout rebuilt=page("刷新后的应用");
        List<AmbientComponents.Item> fresh=cards("app:",24);fresh.remove(19);Collections.reverse(fresh);
        rebuilt.addView(c.shelf(fresh,270,false),-1,220);nav.page("library",rebuilt,"app:0");layout();
        assertEquals("app:20",scene.findFocus().getTag());
    }
    @Test public void interruptedLayerReturnsToRestingGeometry(){
        setup(false);LinearLayout home=page("总览");home.addView(item("dock",AmbientComponents.Kind.APP));
        nav.page("home",home,"dock");layout();tick(30);
        LinearLayout side=page("整理");side.addView(item("sort",AmbientComponents.Kind.BUTTON));
        nav.open("side",AmbientNavigation.Layer.SIDE,side,"sort");layout();tick(32);
        assertTrue(side.getTranslationX()>0);
        nav.open("quick",AmbientNavigation.Layer.QUICK,item("quick",AmbientComponents.Kind.BUTTON),"quick");
        layout();tick(24);nav.back("sort");tick(320);layout();
        assertEquals(0,side.getTranslationX(),0);assertEquals("sort",scene.findFocus().getTag());
        nav.back("dock");tick(320);layout();assertEquals(0,home.getTranslationY(),0);
        assertEquals("dock",scene.findFocus().getTag());
    }
    @Test public void systemAnimationOffAndScopeExitInvalidatePendingHero(){
        setup(false);
        org.robolectric.util.ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class,"setDurationScale",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class,0f));
        LinearLayout page=page("游戏");TextView title=c.message("",false),detail=c.message("",false);
        ImageView art=new ImageView(a);page.addView(title);page.addView(detail);page.addView(art);
        AmbientComponents.Item card=item("game:1",AmbientComponents.Kind.CONTENT);page.addView(card);
        nav.page("games",page,"game:1");layout();assertTrue(card.isFocused());
        assertEquals(1,card.getScaleX(),0);assertEquals(0,card.getTranslationY(),0);
        AmbientMotion.Result[] job={null};int[] cancelled={0};
        AmbientMotion.Hero hero=m.new Hero(title,detail,art);
        hero.bind("game:1","标题","平台",null,(id,r)->{job[0]=r;return ()->cancelled[0]++;});
        assertEquals(1,title.getAlpha(),0);assertEquals(0,title.getTranslationY(),0);
        nav.open("quick",AmbientNavigation.Layer.QUICK,item("sound",AmbientComponents.Kind.BUTTON),"sound");
        assertEquals(1,cancelled[0]);job[0].accept(new ColorDrawable(Color.MAGENTA));assertNull(art.getDrawable());
        assertTrue(nav.back("game:1"));layout();assertTrue(card.isFocused());
    }
    @Test public void recreationOfNestedLayersPreservesEveryReturnTarget(){
        setup(true);LinearLayout home=page("总览");home.addView(item("pin",AmbientComponents.Kind.APP));
        nav.page("home",home,"pin");layout();
        for(String id:new String[]{"side","quick"}){
            LinearLayout panel=page(id);panel.addView(item(id+"1",AmbientComponents.Kind.SYSTEM_ROW));
            nav.open(id,id.equals("side")?AmbientNavigation.Layer.SIDE:AmbientNavigation.Layer.QUICK,panel,id+"1");layout();
        }
        Bundle saved=nav.save();nav.close();
        scene=new AmbientScene(a,c.t,new View(a),new Rect());a.setContentView(scene);
        m=new AmbientMotion(c.t,true);c=new AmbientComponents(a,c.t,true,m);
        nav=new AmbientNavigation(scene,m,saved);
        assertTrue(nav.resume(new AmbientNavigation.Factory(){
            public View make(String key,AmbientNavigation.Layer layer,Bundle state){
                LinearLayout p=page(key);p.addView(item(first(key),AmbientComponents.Kind.BUTTON));return p;
            }
            public String first(String key){return key.equals("home")?"pin":key+"1";}
        }));layout();
        assertEquals("quick1",scene.findFocus().getTag());nav.back(null);layout();
        assertEquals("side1",scene.findFocus().getTag());nav.back(null);layout();
        assertEquals("pin",scene.findFocus().getTag());
    }

}
