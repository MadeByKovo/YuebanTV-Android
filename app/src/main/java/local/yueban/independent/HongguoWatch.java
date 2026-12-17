package local.yueban.independent;

import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import local.yueban.independent.HongguoWatchStore.Entry;

/** Only operates on the active Red Fruit window. All state is confined to the service main thread. */
final class HongguoWatch {
    static final String PKG="com.phoenix.read";
    private static final Pattern SERIES=Pattern.compile("^(.+?)\\s+第\\s*(\\d{1,4})\\s*集$");
    private static final Pattern EPISODE=Pattern.compile("^第\\s*(\\d{1,4})\\s*集(?:\\s*[|｜].*)?$");
    private final PhoneRemoteAccessibility service;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable poll=this::sample;
    private final Dwell dwell=new Dwell();
    private final Resume resume=new Resume();
    private int player=-1,land=-1,search=-1,home=-1,display=-1;
    private boolean active;
    private long deadline;
    private int staleReads;
    private final Runnable timeout=()->{if(resume.target!=null)fail();};
    private final Runnable progress=this::showProgress;
    private void showProgress(){
        if(resume.target!=null && resume.target.valid() && awake() && active && !resume.searchOnly)
            Toast.makeText(service,"正在红果历史中查找，按返回可取消",Toast.LENGTH_SHORT).show();
    }
    private void finishAttempt(){
        main.removeCallbacks(timeout);main.removeCallbacks(progress);
        resume.clear();staleReads=0;
    }
    private int misses;
    private long switchingUntil;
    private final Landscape landscape=new Landscape();
    private long probeUntil;
    private final Runnable probe=this::probePlayer;

    // A package upgrade or service rebind can happen while playback is already on screen.
    void reconnect(){
        if(player>=0 || resume.target!=null || !allowed() || !supported(service))return;
        probeUntil=SystemClock.elapsedRealtime()+12000;
        main.removeCallbacks(probe);
        main.postDelayed(probe,250);
    }
    private boolean awake(){
        return PhoneRemoteAccessibility.connected==service &&
            service.getSystemService(PowerManager.class).isInteractive() &&
            !service.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    private void probePlayer(){
        if(!awake() || !allowed() || player>=0 || resume.target!=null)return;
        AccessibilityNodeInfo root=null;AccessibilityWindowInfo w=null;
        try{
            root=service.getRootInActiveWindow();
            if(root!=null){
                if(!PKG.contentEquals(String.valueOf(root.getPackageName())))return;
                w=root.getWindow();
                if(w!=null && w.isActive() && w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION &&
                        root.getWindowId()>=0 && !PhoneRemoteAccessibility.episodeGridVisible(root)){
                    // Only accept a verified player surface, never a home-feed preview or search result.
                    if(has(root,"gg_") || has(root,"hwk"))return;
                    boolean wide=has(root,"i3q") || has(root,"i0y");
                    if((wide || has(root,"f7q")) && readPlayer(root,wide)!=null){
                        active=true;player=root.getWindowId();land=wide?player:-1;
                        display=Build.VERSION.SDK_INT>=30?w.getDisplayId():0;
                        home=search=-1;misses=0;dwell.clear();
                        main.removeCallbacks(poll);main.post(poll);return;
                    }
                }
            }
        }catch(RuntimeException stale){/* Retry only inside the short reconnection window. */}
        finally{if(w!=null)w.recycle();if(root!=null)root.recycle();}
        if(SystemClock.elapsedRealtime()<probeUntil)main.postDelayed(probe,750);
    }
    private void unavailable(){
        if(SystemClock.elapsedRealtime()>switchingUntil) { dwell.clear();landscape.clear(); }
        // A transient null root or overlay must not silently end the whole viewing session.
        if(resume.target==null && ++misses>=8)stop();
    }
    HongguoWatch(PhoneRemoteAccessibility service){this.service=service;}

    static int version(Context c){
        try{return c.getPackageManager().getPackageInfo(PKG,0).versionCode;}
        catch(Exception absent){return -1;}
    }
    static boolean supported(Context c){return version(c)==74364;}
    private boolean allowed(){
        return HongguoWatchStore.enabled(service) && AppleTvStyle.classic(service);
    }
    void event(AccessibilityEvent event){
        if(event.getEventType()==AccessibilityEvent.TYPE_VIEW_SCROLLED &&
                PKG.contentEquals(String.valueOf(event.getPackageName())) && !active &&
                resume.target==null && SystemClock.elapsedRealtime()>=probeUntil){
            reconnect();return;
        }
        if(event.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)return;
        String name=String.valueOf(event.getClassName());
        if(!PKG.contentEquals(String.valueOf(event.getPackageName()))){
            if(name.endsWith("Activity") && (active || resume.target!=null)){
                if(active || !service.getPackageName().contentEquals(String.valueOf(event.getPackageName())))stop();
            }
            return;
        }
        if(!allowed()){if(active || resume.target!=null)stop();return;}
        if(!name.endsWith("Activity"))return;
        int window=event.getWindowId();
        if(window<0)return;
        if(!supported(service)){stop();return;}
        main.removeCallbacks(probe);
        active=true;
        int next=name.endsWith(".ShortSeriesActivity") || name.endsWith(".ShortSeriesLandActivity") ? window : -1;
        boolean nextWide=name.endsWith(".ShortSeriesLandActivity");
        boolean handoff=player>=0 && next>=0 && (land>=0)!=nextWide && resume.target==null;
        boolean continuing=player>=0 && player==next && !handoff;
        if(!continuing){
            long now=SystemClock.elapsedRealtime();
            misses=0;
            switchingUntil=handoff?now+1250:0;
            if(handoff && nextWide){
                // Red Fruit may enter full screen with its title already hidden.
                // Carry only a recently read episode from the immediately preceding player.
                Entry from=dwell.recent(now);
                landscape.enter(from);
                if(from==null)dwell.clear();
            }else{
                if(handoff)landscape.exit(now);else landscape.clear();
                dwell.clear();
            }
        }
        player=next;
        land=name.endsWith(".ShortSeriesLandActivity")?window:-1;
        home=name.endsWith(".MainFragmentActivity")?window:-1;
        search=name.endsWith(".HongguoSearchActivity")?window:-1;
        if(!continuing){
            // Repeated window notifications must never keep postponing an in-flight lookup.
            if(resume.target!=null)return;
            main.removeCallbacks(poll);
            if(player>=0 || resume.target!=null)main.postDelayed(poll,handoff?85:220);
        }
    }
    void stop(){
        main.removeCallbacks(poll);
        main.removeCallbacks(probe);misses=0;probeUntil=0;
        finishAttempt();dwell.clear();landscape.clear();switchingUntil=0;active=false;
        player=land=search=home=display=-1;
    }
    void manual(){
        if(resume.target!=null){
            finishAttempt();dwell.clear();display=-1;
            if(player<0)main.removeCallbacks(poll);
        }
    }
    void begin(Entry target,int screen){begin(target,screen,false);}
    private void begin(Entry target,int screen,boolean searchOnly){
        stop();
        if(!allowed() || !supported(service))return;
        clearOffer();
        resume.target=target;
        resume.searchOnly=searchOnly;
        if(searchOnly)resume.keyboard=service;
        if(!searchOnly && target!=Resume.SYNC && HongguoCovers.allowed(service))resume.covers=new HongguoCovers(service,screen);
        display=screen;
        long limit=searchOnly?9000:target.valid()?20000:12000;
        deadline=SystemClock.elapsedRealtime()+limit;
        main.postDelayed(timeout,limit);
        if(!searchOnly && target.valid())main.postDelayed(progress,1800);
        main.postDelayed(poll,450);
    }
    // The keyboard may temporarily own the active window. Do not inspect its text.
    // Only recover the focused Red Fruit search window from this same display.
    private AccessibilityNodeInfo behindKeyboard(int expected){
        if(expected<0)return null;
        List<AccessibilityWindowInfo> windows=Build.VERSION.SDK_INT>=30?
                service.getWindowsOnAllDisplays().get(display):service.getWindows();
        if(windows==null)return null;
        try{
            for(AccessibilityWindowInfo w:windows){
                if(w.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION || !w.isFocused() ||
                        w.getId()!=expected || (Build.VERSION.SDK_INT>=30 && w.getDisplayId()!=display))continue;
                AccessibilityNodeInfo n=w.getRoot();
                if(n==null)continue;
                if(n.getWindowId()==expected && PKG.contentEquals(String.valueOf(n.getPackageName())) && has(n,"hwk"))return n;
                n.recycle();
            }
            return null;
        }finally{for(AccessibilityWindowInfo w:windows)w.recycle();}
    }
    private void sample(){
        main.removeCallbacks(poll);
        if(!allowed() || !awake()){
            stop();return;
        }
        long now=SystemClock.elapsedRealtime();
        if(resume.target!=null && now>=deadline){fail();return;}
        AccessibilityNodeInfo root=null;
        AccessibilityWindowInfo window=null;
        try{
            root=service.getRootInActiveWindow();
            if(root==null){unavailable();return;}
            boolean fromKeyboard=false;
            if(resume.searchOnly){
                window=root.getWindow();
                if(window!=null && window.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD){
                    if(Build.VERSION.SDK_INT>=30 && window.getDisplayId()!=display){stop();return;}
                    window.recycle();window=null;
                    root.recycle();root=null;
                    root=behindKeyboard(resume.fieldWindow>=0?resume.fieldWindow:search);
                    if(root==null){unavailable();return;}
                    fromKeyboard=true;
                }
            }
            if(!PKG.contentEquals(String.valueOf(root.getPackageName()))){
                if("com.android.systemui".contentEquals(String.valueOf(root.getPackageName()))){unavailable();return;}
                dwell.clear();
                if(active)stop();
                return;
            }
            if(window==null)window=root.getWindow();
            if(window==null || !(window.isActive() || fromKeyboard && window.isFocused()) ||
                    window.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION){
                unavailable();return;
            }
            int actual=Build.VERSION.SDK_INT>=30?window.getDisplayId():0;
            if(display>=0 && actual!=display){stop();return;}
            display=actual;
            int id=root.getWindowId();
            if(id<0){unavailable();return;}
            boolean playing=id==player,wide=id==land;
            if(resume.target!=null){
                // Launch callbacks can arrive after the window event. Recover only from
                // Red Fruit's own controls on the requested active display.
                active=true;
                AccessibilityNodeInfo mine=unique(root,"gg_","我的");
                boolean profile=mine!=null;
                if(mine!=null)mine.recycle();
                boolean query=has(root,"hwk");
                if(profile || query)playing=false;
                if(!playing && !profile && !query && !PhoneRemoteAccessibility.episodeGridVisible(root)){
                    boolean horizontal=has(root,"i3q") || has(root,"i0y");
                    if((horizontal || has(root,"f7q")) && readPlayer(root,horizontal)!=null){
                        playing=true;wide=horizontal;player=id;land=wide?id:-1;
                    }
                }
                int result=resume.advance(root,playing,wide,profile || id==home,query || id==search,now);
                staleReads=0;
                if(result==Resume.STOP && resume.incomplete && ++resume.incompleteReads<=2)return;
                if(result==Resume.BACK){
                    // Leave an existing player or old search stack only while it still owns the screen.
                    if(!backInWindow(id,actual))fail();
                }else if(result==Resume.SEARCHED){
                    finishAttempt();
                    Toast.makeText(service,"已提交剧名，请在红果选择短剧",Toast.LENGTH_SHORT).show();
                }else if(result<0)fail();
                else if(result==Resume.PLAYING || result==Resume.LIST){
                    if(result==Resume.PLAYING)
                        Toast.makeText(service,"红果已续播至第 "+resume.confirmed+" 集",Toast.LENGTH_SHORT).show();
                    if(result==Resume.PLAYING && playing){
                        Entry observed=readPlayer(root,wide);
                        if(observed!=null)dwell.accept(observed,now,false);
                    }
                    if(result==Resume.LIST && resume.target==Resume.SYNC && resume.latest!=null){
                        Entry latest=resume.latest;
                        HongguoWatchStore.save(service,new Entry(latest.title,latest.episode,System.currentTimeMillis()));
                        Toast.makeText(service,"已同步最新一条，返回悦伴即可查看",Toast.LENGTH_SHORT).show();
                    }
                    finishAttempt();
                }
                return;
            }
            if(!playing){unavailable();return;}
            if(PhoneRemoteAccessibility.episodeGridVisible(root)){dwell.clear();landscape.clear();switchingUntil=0;return;}
            Entry entry=readPlayer(root,wide);
            if(entry==null && (wide?has(root,"f7q"):has(root,"i3q") || has(root,"i0y"))){
                Entry rotated=readPlayer(root,!wide);
                if(rotated!=null){wide=!wide;land=wide?id:-1;entry=rotated;}
            }
            misses=0;
            // The active full-screen page can have no title at all. Never use off-screen
            // neighbours. A newly visible title supersedes any portrait handoff.
            if(wide)landscape.observe(entry,now);
            boolean hidden=wide && entry==null && (landscape.known() || has(root,"i3q") || has(root,"i0y")) && !has(root,"k8");
            Entry due=dwell.accept(entry,now,hidden);
            if(!wide && landscape.confirm(entry,now))due=entry;
            if(due!=null)HongguoWatchStore.save(service,new Entry(due.title,due.episode,System.currentTimeMillis()));
        }catch(RuntimeException stale){
            if(resume.target!=null){
                if(++staleReads>=3)fail();
            }else unavailable();
        }
        finally{
            if(window!=null)window.recycle();
            if(root!=null)root.recycle();
            if(resume.target!=null || player>=0)main.postDelayed(poll,resume.target!=null?420:SystemClock.elapsedRealtime()<switchingUntil?145:land>=0?750:1000);
        }
    }
    private boolean backInWindow(int id,int displayId){
        if(displayId!=0 || (id!=player && id!=search))return false;
        AccessibilityNodeInfo current=service.getRootInActiveWindow();
        if(current==null)return false;
        try{
            if(current.getWindowId()!=id || !PKG.contentEquals(String.valueOf(current.getPackageName())))return false;
            AccessibilityWindowInfo w=current.getWindow();
            if(w==null)return false;
            try{
                return w.isActive() && w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION &&
                    (Build.VERSION.SDK_INT<30 || w.getDisplayId()==displayId) &&
                    service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            }finally{w.recycle();}
        }finally{current.recycle();}
    }

    // A failed lookup may return only to our own home on the same display.
    // The exported home intent carries no title and cannot initiate a search.
    private static final String OFFER="local.yueban.android.RESUME_OFFER";
    private String ticket,explanation;
    private Entry pending;
    private int pendingDisplay;
    private long expires;
    private final Runnable expiry=this::expireOffer;
    private void expireOffer(){
        if(pending!=null && stillHere(pendingDisplay))
            Toast.makeText(service,"未能返回悦伴，请在红果中手动搜索《"+pending.title+"》",Toast.LENGTH_LONG).show();
        clearOffer();
    }
    private void clearOffer(){
        main.removeCallbacks(expiry);
        ticket=explanation=null;pending=null;
    }
    private boolean stillHere(int screen){
        AccessibilityNodeInfo root=null;AccessibilityWindowInfo w=null;
        try{
            if(!awake() || !allowed())return false;
            root=service.getRootInActiveWindow();
            if(root==null || !PKG.contentEquals(String.valueOf(root.getPackageName())))return false;
            w=root.getWindow();
            return w!=null && w.isActive() && w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION &&
                (Build.VERSION.SDK_INT<30 || screen==w.getDisplayId());
        }catch(RuntimeException stale){return false;}
        finally{if(w!=null)w.recycle();if(root!=null)root.recycle();}
    }
    private void fail(){
        Entry entry=resume.target;
        boolean history=resume.history, searching=resume.searchOnly;
        String reason=searching?resume.searchIssue:resume.reason;
        int screen=display;
        stop();
        if(entry==null)return;
        if(entry==Resume.SYNC){Toast.makeText(service,"无法确认最新一条，原记录已保留",Toast.LENGTH_LONG).show();return;}
        if(searching){
            String message=reason==null?"未能完成搜索，请在红果中手动搜索《"+entry.title+"》":reason;
            Toast.makeText(service,message,Toast.LENGTH_LONG).show();return;
        }
        if(entry.valid() && stillHere(screen)){
            pending=entry;pendingDisplay=screen;
            explanation=reason!=null?reason:history?"未能在红果历史中确认这条记录":"未能打开红果历史";
            ticket=java.util.UUID.randomUUID().toString();
            expires=SystemClock.elapsedRealtime()+6000;
            main.postDelayed(expiry,6000);
            try{
                android.content.Intent intent=new android.content.Intent(service,HomeActivity.class)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK|android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(OFFER,ticket);
                service.startActivity(intent,android.app.ActivityOptions.makeBasic().setLaunchDisplayId(screen).toBundle());
                return;
            }catch(RuntimeException unavailable){clearOffer();}
        }
        Toast.makeText(service,history?"未找到唯一匹配的记录，请在红果历史中选择":"未能打开记录，请在红果的「我的 → 历史」中选择",Toast.LENGTH_LONG).show();
    }
    static void offer(HomeActivity activity,android.content.Intent intent){
        if(!intent.hasExtra(OFFER))return;
        String token=intent.getStringExtra(OFFER);intent.removeExtra(OFFER);
        PhoneRemoteAccessibility service=PhoneRemoteAccessibility.connected;
        if(service==null)return;
        HongguoWatch watch=service.watch;
        if(token==null || !token.equals(watch.ticket) || watch.pending==null)return;
        Entry entry=watch.pending;
        String message=watch.explanation;
        watch.clearOffer();
        if(!watch.allowed() || !watch.awake() || SystemClock.elapsedRealtime()>watch.expires ||
                ScreenRoute.target(activity)!=watch.pendingDisplay)return;
        SettingsUi.dialog(activity,true).setTitle("未能继续观看")
            .setMessage(message+"。\n《"+entry.title+"》 · 第 "+entry.episode+" 集\n可按剧名搜索，再手动选择短剧。")
            .setNegativeButton("返回悦伴",null)
            .setPositiveButton("按剧名搜索",(dialog,which)->watch.launchSearch(activity,entry))
            .show();
    }
    private void launchSearch(HomeActivity activity,Entry entry){
        android.content.Intent start=activity.getPackageManager().getLaunchIntentForPackage(PKG);
        if(!allowed() || !supported(service) || !awake() || start==null || start.getComponent()==null){
            Toast.makeText(activity,"请检查红果和悦伴遥控辅助服务",Toast.LENGTH_LONG).show();return;
        }
        int screen=ScreenRoute.target(activity);
        UnifiedAppLaunch.open(activity,start.getComponent(),ok->{
            if(ok && awake() && allowed())begin(entry,screen,true);
            else Toast.makeText(activity,"暂时无法打开红果搜索",Toast.LENGTH_SHORT).show();
        });
    }

    // Return to the vertical player can last less than a second. Accept a refreshed
    // episode only for the same series, after continuous full-screen playback and
    // two matching reads. Never guess an episode from elapsed time or a page index.
    static final class Landscape {
        private String title;
        private long first=-1,last=-1,until;
        private Entry pending;
        void clear(){title=null;first=last=-1;until=0;pending=null;}
        boolean known(){return title!=null;}
        void enter(Entry from){clear();if(from!=null)title=from.title;}
        void observe(Entry e,long now){
            if(first<0 || now-last>2200 || (e!=null && !e.title.equals(title))){
                if(first>=0)clear();
                first=now;
            }
            if(e!=null)title=e.title;
            last=now;
        }
        void exit(long now){
            if(!known() || first<0 || now-first<10000 || now-last>2200){clear();return;}
            until=now+1250;
        }
        boolean confirm(Entry e,long now){
            if(until==0 || now>until){clear();return false;}
            if(e==null){pending=null;return false;}
            if(!e.title.equals(title)){clear();return false;}
            if(!e.same(pending)){pending=e;return false;}
            clear();return true;
        }
    }

    static final class Dwell {
        Entry recent(long now){return candidate!=null && now-lastSeen<=1800?candidate:null;}
        private Entry candidate;
        private long start,lastSeen,written;
        void clear(){candidate=null;written=-1;}
        Entry accept(Entry e,long now,boolean hiddenToolbar){
            if(e==null){
                if(!hiddenToolbar || candidate==null || now-lastSeen>11000){clear();return null;}
            }else{
                if(!e.same(candidate)){candidate=e;start=now;written=-1;}
                lastSeen=now;
            }
            if(now-start<10000 || (written>=0 && now-written<30000))return null;
            written=now;return candidate;
        }
    }

    static Entry readPlayer(AccessibilityNodeInfo root,boolean wide){
        String title,number;
        if(wide){
            Matcher m=SERIES.matcher(value(root,"k8"));
            if(!m.matches())return null;
            title=m.group(1).trim();number=m.group(2);
        }else{
            title=value(root,"d4");
            String label=value(root,"kfs");
            Matcher m=EPISODE.matcher(label.isEmpty()?value(root,"h68"):label);
            if(!m.matches())return null;
            number=m.group(1);
        }
        Entry e=new Entry(title,Integer.parseInt(number),0);
        return e.valid()?e:null;
    }
    static String text(AccessibilityNodeInfo n){return n.getText()==null?"":n.getText().toString().trim();}
    static AccessibilityNodeInfo unique(AccessibilityNodeInfo root,String id,String expected){
        Rect screen=new Rect();root.getBoundsInScreen(screen);
        List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByViewId(PKG+":id/"+id);
        AccessibilityNodeInfo match=null;
        try{
            for(AccessibilityNodeInfo n:nodes){
                if(!HongguoPhoneFocus.reachable(n,screen) || (expected!=null && !expected.equals(text(n))))continue;
                if(match!=null)return null;
                match=n;
            }
            return match==null?null:AccessibilityNodeInfo.obtain(match);
        }finally{for(AccessibilityNodeInfo n:nodes)n.recycle();}
    }
    static String value(AccessibilityNodeInfo root,String id){
        AccessibilityNodeInfo n=unique(root,id,null);
        if(n==null)return "";
        try{return text(n);}finally{n.recycle();}
    }
    private static boolean has(AccessibilityNodeInfo root,String id){
        AccessibilityNodeInfo node=unique(root,id,null);
        if(node==null)return false;
        node.recycle();return true;
    }
    /** Only an explicit user choice permits one title search. Never click a search result. */
    static final class Resume {
        static final int WAIT=0,PLAYING=1,LIST=2,BACK=3,STOP=-1;
        static final Entry LIST_ONLY=new Entry("",0,0);
        static final Entry SYNC=new Entry("",-1,0);
        Entry target,latest;
        HongguoCovers covers;
        int confirmed;
        static final int SEARCHED=4;
        private boolean opened,history,searchOnly,entered,typed,submitted,feed;
        private String reason,clicked;
        private PhoneRemoteAccessibility keyboard;
        private int fieldWindow=-1;
        private boolean replaced,rejected,imeSent;
        private String searchIssue;
        private int clicks,filterAttempts,missing,incompleteReads,mineAttempts,tabAttempts;
        private boolean incomplete;
        private long clickedAt,transition;
        private int direction;
        private final java.util.Set<String> visited=new java.util.HashSet<>();
        private int backs,scrolls,stalled,waits;
        private long next;
        private String lastPage="";
        void clear(){
            if(covers!=null){covers.cancel();covers=null;}
            keyboard=null;fieldWindow=-1;replaced=rejected=imeSent=false;searchIssue=null;
            target=latest=null;confirmed=backs=scrolls=stalled=waits=0;
            history=opened=searchOnly=entered=typed=submitted=feed=false;
            reason=clicked=null;incomplete=false;incompleteReads=clicks=filterAttempts=mineAttempts=tabAttempts=missing=direction=0;
            next=clickedAt=transition=0;lastPage="";visited.clear();
        }
        private int back(){return ++backs<=6?BACK:STOP;}
        int advance(AccessibilityNodeInfo root,boolean player,boolean wide,boolean home,boolean search,long now){
            if(target==null || !PKG.contentEquals(String.valueOf(root.getPackageName())))return STOP;
            if(now<next)return WAIT;
            next=now+650;
            incomplete=false;
            if(searchOnly)return searchTitle(root,player,wide,home,search,now);
            if(opened && !player && now-clickedAt>=4200)return stopWith("红果没有进入对应的播放页");
            if(player){
                if(PhoneRemoteAccessibility.episodeGridVisible(root))return opened?WAIT:back();
                Entry current=readPlayer(root,wide);
                if(current!=null && sameTitle(target.title,current.title)){
                    confirmed=current.episode;
                    return PLAYING;
                }
                if(opened){
                    if(current==null && now-clickedAt<4200)return WAIT;
                    return stopWith(current==null?"无法确认播放页的剧名":"播放页与所选剧名不一致");
                }
                if(current==null && !wide)return ++missing>5?stopWith("无法辨认当前播放页"):WAIT;
                AccessibilityNodeInfo exit=unique(root,wide?"aat":"f7q",null);
                if(exit==null)return wide?back():++missing>5?STOP:WAIT;
                try{
                    if(++backs>6)return STOP;
                    return HongguoPhoneFocus.click(exit)?WAIT:STOP;
                }finally{exit.recycle();}
            }
            if(opened && (!home || now-clickedAt<1800))return WAIT;
            if(search)return opened?STOP:back();
            if(!home)return ++missing>6?STOP:WAIT;
            AccessibilityNodeInfo mine=unique(root,"gg_","我的");
            if(mine==null)return ++missing>6?STOP:WAIT;
            try{
                if(!selected(mine)){
                    if(history || ++mineAttempts>2)return STOP;
                    return HongguoPhoneFocus.click(mine)?WAIT:STOP;
                }
            }finally{mine.recycle();}
            // The history label has no view ID. Only accept the exact label in the profile tab strip.
            AccessibilityNodeInfo strip=unique(root,"gbi",null);
            if(strip==null)return ++missing>5?STOP:WAIT;
            int state;
            try{state=historyTab(strip);}finally{strip.recycle();}
            if(state!=LIST)return state;
            history=true;
            AccessibilityNodeInfo all=unique(root,"ao5","全部");
            // A selected history category may already contain the exact card.
            // Look there before switching filters. Never scroll an unverified list.
            if(all==null && target.valid()){
                int current=card(root,now,true);
                if(current!=ABSENT)return current;
            }
            if(all!=null)try{
                if(!selected(all)){
                    if(target.valid()){
                        int current=card(root,now,true);
                        if(current!=ABSENT)return current;
                    }
                    if(opened || ++filterAttempts>2)return STOP;
                    return HongguoPhoneFocus.click(all)?WAIT:STOP;
                }
            }finally{all.recycle();}
            if(target==SYNC){
                if(all==null)return WAIT;
                Entry seen=firstHistory(root);
                boolean stable=seen!=null && seen.same(latest);
                latest=seen;
                return stable?LIST:++waits>10?STOP:WAIT;
            }
            if(covers!=null && covers.await(root,target,now))return WAIT;
            if(target==LIST_ONLY)return LIST;
            if(all==null)return ++missing>5?stopWith("红果历史未显示完整列表"):WAIT;
            return card(root,now,false);
        }

        private static final Pattern PROGRESS=Pattern.compile("^第? *([0-9]{1,4}) *集 *[/／] *([0-9]{1,4}) *集$");
        // Explicit sync only. Never click a drama or take a screenshot to read progress.
        static Entry firstHistory(AccessibilityNodeInfo root){
            AccessibilityNodeInfo list=unique(root,"l0",null);
            if(list==null)return null;
            try{
                if(list.getWindowId()!=root.getWindowId() || !PKG.contentEquals(String.valueOf(list.getPackageName())) ||
                        list.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD))return null;
                Rect area=new Rect();list.getBoundsInScreen(area);
                List<AccessibilityNodeInfo> labels=list.findAccessibilityNodeInfosByViewId(PKG+":id/kia");
                AccessibilityNodeInfo first=null;
                Rect best=new Rect();
                try{
                    for(AccessibilityNodeInfo label:labels){
                        if(!label.isVisibleToUser() || label.getWindowId()!=root.getWindowId() ||
                                !PKG.contentEquals(String.valueOf(label.getPackageName())))continue;
                        Rect bounds=new Rect();label.getBoundsInScreen(bounds);
                        if(!Rect.intersects(area,bounds))continue;
                        if(first==null || bounds.top<best.top || bounds.top==best.top && bounds.left<best.left){
                            first=label;best.set(bounds);
                        }
                    }
                    if(first==null || !area.contains(best))return null;
                    String name=text(first);
                    for(AccessibilityNodeInfo other:labels)
                        if(other!=first && other.isVisibleToUser() && name.equals(text(other)))return null;
                    AccessibilityNodeInfo card=first.getParent();
                    if(card==null)return null;
                    try{
                        Rect frame=new Rect();card.getBoundsInScreen(frame);
                        if(!card.isVisibleToUser() || !card.isEnabled() || !card.isClickable() ||
                                !area.contains(frame) || !frame.contains(best) || card.getWindowId()!=root.getWindowId() ||
                                !PKG.contentEquals(String.valueOf(card.getPackageName())))return null;
                        AccessibilityNodeInfo.CollectionItemInfo position=card.getCollectionItemInfo();
                        if(position!=null && (position.getRowIndex()>0 || position.getColumnIndex()>0))return null;
                        AccessibilityNodeInfo number=unique(card,"kic",null);
                        if(number==null)return null;
                        try{
                            if(number.getWindowId()!=root.getWindowId() || !PKG.contentEquals(String.valueOf(number.getPackageName())))return null;
                            Matcher m=PROGRESS.matcher(text(number));
                            if(!m.matches())return null;
                            Entry e=new Entry(name,Integer.parseInt(m.group(1)),0);
                            return e.valid() && e.episode<=Integer.parseInt(m.group(2))?e:null;
                        }finally{number.recycle();}
                    }finally{card.recycle();}
                }finally{for(AccessibilityNodeInfo label:labels)label.recycle();}
            }finally{list.recycle();}
        }

        private static boolean selected(AccessibilityNodeInfo n){
            return n.isSelected() || (n.isCheckable() && n.isChecked());
        }
        private int historyTab(AccessibilityNodeInfo strip){
            Rect bounds=new Rect();strip.getBoundsInScreen(bounds);
            List<AccessibilityNodeInfo> nodes=strip.findAccessibilityNodeInfosByText("历史");
            AccessibilityNodeInfo found=null;
            try{
                for(AccessibilityNodeInfo node:nodes){
                    if(!"历史".equals(text(node)) || !HongguoPhoneFocus.reachable(node,bounds))continue;
                    if(found!=null)return STOP;
                    found=node;
                }
                if(found==null)return ++missing>5?STOP:WAIT;
                if(selected(found))return LIST;
                if(history || ++tabAttempts>2)return STOP;
                return HongguoPhoneFocus.click(found)?WAIT:STOP;
            }finally{for(AccessibilityNodeInfo n:nodes)n.recycle();}
        }

        private int stopWith(String message){reason=message;return STOP;}
        private static boolean own(AccessibilityNodeInfo n,int window){
            return n!=null && n.getWindowId()==window && PKG.contentEquals(String.valueOf(n.getPackageName()))
                    && n.isVisibleToUser() && n.isEnabled();
        }
        private static final int ABSENT=5;
        // Strip layout artifacts only. Keep words, numbers, seasons and punctuation.
        private static String titleKey(String raw){
            String normalized=java.text.Normalizer.normalize(raw,java.text.Normalizer.Form.NFC);
            StringBuilder out=new StringBuilder();
            boolean space=false;
            for(int i=0;i<normalized.length();){
                int c=normalized.codePointAt(i);i+=Character.charCount(c);
                if(c==0x200b || c==0xfeff || c==0x2060 || c==0x200e || c==0x200f)continue;
                if(Character.isWhitespace(c) || Character.isSpaceChar(c)){space=true;continue;}
                if(space && out.length()>0 && !(Character.isIdeographic(out.codePointBefore(out.length())) && Character.isIdeographic(c)))
                    out.append(' ');
                out.appendCodePoint(c);space=false;
            }
            return out.toString();
        }
        private static boolean sameTitle(String a,String b){
            String key=titleKey(a);
            return !key.isEmpty() && key.equals(titleKey(b));
        }
        private static String label(AccessibilityNodeInfo n){
            String shown=text(n);
            return shown.isEmpty() && n.getContentDescription()!=null?n.getContentDescription().toString().trim():shown;
        }
        private static String historyName(AccessibilityNodeInfo n){
            String shown=label(n);
            int trim=shown.endsWith("…")?1:shown.endsWith("...")?3:0;
            if(trim==0 || n.getContentDescription()==null)return shown;
            String full=n.getContentDescription().toString().trim();
            String prefix=titleKey(shown.substring(0,shown.length()-trim));
            return !prefix.isEmpty() && titleKey(full).startsWith(prefix)?full:shown;
        }
        private static boolean inside(AccessibilityNodeInfo child,Rect frame){
            Rect r=new Rect();child.getBoundsInScreen(r);
            return !r.isEmpty() && frame.contains(r.centerX(),r.centerY());
        }
        private int pendingCard(String why){incomplete=true;return stopWith(why);}
        // Only climb local wrappers. Never click a list, an unrelated sibling or a
        // container that owns several titles. Never guess a coordinate.
        private int select(AccessibilityNodeInfo title,Rect viewport,int window,long now){
            AccessibilityNodeInfo card=title.getParent();
            try{
                for(int depth=0;card!=null && depth<4;depth++){
                    if(!own(card,window) || card.isScrollable() || (PKG+":id/l0").equals(card.getViewIdResourceName()))
                        return stopWith("未能确认当前剧集的播放入口");
                    Rect frame=new Rect();card.getBoundsInScreen(frame);
                    if(!Rect.intersects(viewport,frame) || !inside(title,frame))return stopWith("历史卡片的位置正在变化");
                    {
                        AccessibilityNodeInfo progress=unique(card,"kic",null);
                        if(progress!=null)try{
                            if(!own(progress,window) || label(progress).isEmpty())
                                return pendingCard("无法确认这条记录的观看进度");
                            boolean continueToParent=!inside(progress,frame);
                            if(!continueToParent && (depth>0 || !card.isClickable())){
                                AccessibilityNodeInfo single=unique(card,"kia",null);
                                if(single==null)return stopWith("无法定位单独的历史卡片");
                                try{
                                    if(!own(single,window) || !sameTitle(target.title,historyName(single)))
                                        return stopWith("历史卡片的剧名已变化");
                                }finally{single.recycle();}
                            }
                            if(!continueToParent){
                                int result=openCard(card,title,progress,frame,viewport,window,now);
                                if(result!=ABSENT)return result;
                            }
                        }finally{progress.recycle();}
                    }
                    AccessibilityNodeInfo parent=card.getParent();card.recycle();card=parent;
                }
                return pendingCard("已找到剧名，但卡片或进度尚未加载");
            }finally{if(card!=null)card.recycle();}
        }
        private int openCard(AccessibilityNodeInfo card,AccessibilityNodeInfo title,AccessibilityNodeInfo progress,
                Rect frame,Rect viewport,int window,long now){
            String key=window+"|"+titleKey(historyName(title))+"|"+label(progress)+"|"+frame.flattenToString();
            if(clicks>0 && !key.equals(clicked))return stopWith("历史列表已变化，已停止自动打开");
            if(clicks>=2)return stopWith("红果没有打开所选剧集");
            // When the outer card ignored the first click, prefer a clickable cover
            // inside the same freshly checked card for the one permitted retry.
            AccessibilityNodeInfo art=clicks==1 || !card.isClickable()?unique(card,"iz",null):null;
            try{
                boolean useCover=own(art,window) && art.isClickable() && inside(art,frame) && inside(art,viewport);
                AccessibilityNodeInfo button=useCover?art:card.isClickable()?card:title.isClickable()?title:null;
                if(button==null)return ABSENT;
                reason=null;clicked=key;clickedAt=now;clicks++;opened=true;
                boolean accepted=button.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                if(!accepted && clicks>=2)return stopWith("红果未响应打开请求");
                return WAIT;
            }finally{if(art!=null)art.recycle();}
        }
        private int card(AccessibilityNodeInfo root,long now,boolean visibleOnly){
            AccessibilityNodeInfo list=unique(root,"l0",null);
            if(list==null)return visibleOnly?ABSENT:++missing>=5?stopWith("红果历史列表未加载"):WAIT;
            try{
                int window=root.getWindowId();
                if(!own(list,window))return STOP;
                Rect bounds=new Rect();list.getBoundsInScreen(bounds);
                List<AccessibilityNodeInfo> titles=list.findAccessibilityNodeInfosByViewId(PKG+":id/kia");
                try{
                    StringBuilder page=new StringBuilder();
                    AccessibilityNodeInfo match=null;
                    for(AccessibilityNodeInfo title:titles){
                        if(!own(title,window) || !HongguoPhoneFocus.reachable(title,bounds))continue;
                        String name=historyName(title);
                        if(name.isEmpty())continue;
                        page.append(name.length()).append(':').append(name);
                        if(!sameTitle(target.title,name))continue;
                        if(match!=null)return stopWith("红果历史中有多条同名记录");
                        match=title;
                    }
                    if(match!=null)return select(match,bounds,window,now);
                    if(opened)return stopWith("红果未打开所选剧集");
                    if(visibleOnly)return ABSENT;
                    if(page.length()==0)return ++missing>=5?stopWith("红果历史中未找到这部剧"):WAIT;
                    missing=0;
                    String key=page.toString();
                    if(lastPage.equals(key)){
                        if(++stalled<3)return WAIT;
                        if(direction>=0)return stopWith("列表没有更新，未找到这部剧");
                        direction=1;visited.clear();
                    }
                    boolean up=list.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
                    boolean down=list.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
                    // Red Fruit can reopen history partway down the list. Check the
                    // visible page first, rewind to the top once, then scan forward.
                    if(direction==0)direction=up?-1:1;
                    if(direction<0 && !up){direction=1;visited.clear();}
                    if(!visited.add(key))return stopWith("红果历史重复显示同一批记录");
                    stalled=0;lastPage=key;
                    if(!list.isScrollable() || (direction>0 && up && !down))
                        return stopWith("红果历史中未找到这部剧");
                    if(scrolls>=16)return stopWith("已达到查找上限，未找到这部剧");
                    scrolls++;
                    int action=direction<0?AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD:AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
                    return list.performAction(action)?WAIT:stopWith("红果历史无法继续翻页");
                }finally{for(AccessibilityNodeInfo n:titles)n.recycle();}
            }finally{list.recycle();}
        }

        private static boolean tap(AccessibilityNodeInfo root,String id,String label){
            AccessibilityNodeInfo n=unique(root,id,label);
            if(n==null)return false;
            try{return own(n,root.getWindowId()) && n.isClickable() && n.performAction(AccessibilityNodeInfo.ACTION_CLICK);}
            finally{n.recycle();}
        }
        private static boolean openFeed(AccessibilityNodeInfo root){
            AccessibilityNodeInfo mine=unique(root,"gg_","我的");
            if(mine==null)return false;
            try{
                Rect bar=new Rect();mine.getBoundsInScreen(bar);
                List<AccessibilityNodeInfo> labels=root.findAccessibilityNodeInfosByText("首页");
                AccessibilityNodeInfo match=null;
                try{
                    for(AccessibilityNodeInfo n:labels){
                        if(!own(n,root.getWindowId()) || !"首页".equals(text(n)))continue;
                        Rect box=new Rect();n.getBoundsInScreen(box);
                        if(box.isEmpty() || box.centerY()<bar.top || box.centerY()>=bar.bottom || box.centerX()>=bar.centerX())continue;
                        if(match!=null)return false;
                        match=n;
                    }
                    return match!=null && !match.isSelected() && HongguoPhoneFocus.click(match);
                }finally{for(AccessibilityNodeInfo n:labels)n.recycle();}
            }finally{mine.recycle();}
        }
        // Some Android editors expose their grey suggestion as getText(). Never
        // submit that suggestion, even if it happens to equal the saved title.
        private static String query(AccessibilityNodeInfo edit){
            if(edit.isShowingHintText())return "";
            CharSequence value=edit.getText();
            return value==null?"":value.toString();
        }
        private boolean insertThroughKeyboard(AccessibilityNodeInfo edit){
            if(Build.VERSION.SDK_INT<33 || keyboard==null || !edit.isFocused() ||
                    keyboard!=PhoneRemoteAccessibility.connected || !query(edit).isEmpty())return false;
            android.accessibilityservice.InputMethod ime=keyboard.getInputMethod();
            if(ime==null || !ime.getCurrentInputStarted())return false;
            android.view.inputmethod.EditorInfo info=ime.getCurrentInputEditorInfo();
            if(info==null || !PKG.equals(info.packageName) || info.inputType==0 ||
                    PhoneRemoteInput.passwordType(info.inputType) || edit.getTextSelectionStart()>0 ||
                    edit.getTextSelectionEnd()>0)return false;
            android.accessibilityservice.InputMethod.AccessibilityInputConnection connection=ime.getCurrentInputConnection();
            if(connection==null)return false;
            imeSent=true;
            connection.commitText(target.title,1,null);
            return true;
        }
        private int replaceEmpty(AccessibilityNodeInfo edit,long now){
            // ACTION_SET_TEXT replaces the value rather than appending another title.
            // At most one replacement per request, including a lost IME write.
            replaced=true;transition=now;
            android.os.Bundle value=new android.os.Bundle();
            value.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,target.title);
            if(edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,value))return WAIT;
            searchIssue="无法填入剧名，请手动输入《"+target.title+"》";
            rejected=true;
            // An editor can reject replacement during the IME's opening animation.
            return imeSent || keyboard==null || Build.VERSION.SDK_INT<33?STOP:WAIT;
        }
        private int fillAndSubmit(AccessibilityNodeInfo root,long now){
            int window=root.getWindowId();
            if(window<0 || fieldWindow>=0 && window!=fieldWindow)return STOP;
            AccessibilityNodeInfo edit=unique(root,"hwk",null);
            if(edit==null)return WAIT;
            try{
                if(!own(edit,window) || edit.isPassword() || PhoneRemoteInput.passwordType(edit.getInputType()))return STOP;
                if(!edit.isEditable())return WAIT;
                fieldWindow=window;
                String current=query(edit);
                if(current.isEmpty()){
                    searchIssue="未能填入剧名，请手动输入《"+target.title+"》";
                    if(!typed){
                        typed=true;transition=now;
                        if(insertThroughKeyboard(edit))return WAIT;
                        return replaceEmpty(edit,now);
                    }
                    if(rejected && !imeSent){
                        if(now-transition>=2200)return STOP;
                        if(insertThroughKeyboard(edit))transition=now;
                        return WAIT;
                    }
                    if(now-transition<1500)return WAIT;
                    return replaced?STOP:replaceEmpty(edit,now);
                }
                if(!target.title.equals(current)){
                    searchIssue="已保留当前输入，请手动搜索《"+target.title+"》";
                    return STOP;
                }
                searchIssue="剧名已填入，请按红果的搜索键";
                AccessibilityNodeInfo submit=unique(root,"hxx","搜索");
                if(submit==null)return WAIT;
                try{
                    if(!own(submit,window))return STOP;
                    if(!submit.isClickable())return WAIT;
                    submitted=true;
                    return submit.performAction(AccessibilityNodeInfo.ACTION_CLICK)?SEARCHED:STOP;
                }finally{submit.recycle();}
            }finally{edit.recycle();}
        }
        private int searchTitle(AccessibilityNodeInfo root,boolean player,boolean wide,boolean home,boolean search,long now){
            if(!target.valid() || submitted)return STOP;
            if(search)return fillAndSubmit(root,now);
            if(typed || fieldWindow>=0)return WAIT;
            if(entered)return now-transition<3200?WAIT:STOP;
            if(player){
                if(++backs>2)return STOP;
                return tap(root,wide?"aat":"f7q",null)?WAIT:STOP;
            }
            if(!home)return WAIT;
            if(has(root,"hww")){
                if(!tap(root,"hww",null))return STOP;
                entered=true;transition=now;return WAIT;
            }
            if(!feed && openFeed(root)){feed=true;transition=now;return WAIT;}
            return WAIT;
        }
    }
}
