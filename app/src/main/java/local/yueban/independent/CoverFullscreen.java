package local.yueban.independent;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** A one-shot click on the visible player's own control. The cover can hold
 * input focus, so getRootInActiveWindow() is not the playback window. */
final class CoverFullscreen {
    static final String CLICKED="已点击全屏";
    private static final String MISSING="未找到全屏按钮，请先显示播放控件";
    private static final String CHANGED="播放窗口已变化，请重试";
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();

    static void request(Activity owner,PhoneRemoteAccessibility service,int display,int sink,
                        BooleanSupplier current,Consumer<String> reply){
        int panel=ScreenRoute.target(owner);
        boolean mirror=SamsungCoverInput.controller(owner);
        long serial=SamsungCoverInput.lease(owner,sink);
        long connection=DisplaySession.connection(owner);
        long until=SystemClock.elapsedRealtime()+1800;
        Handler main=new Handler(Looper.getMainLooper());
        worker.execute(()->{
            String message;
            try{
                message=click(service,panel,display,()->current.getAsBoolean()
                        && PhoneRemoteAccessibility.connected==service && !CoverExtension.locked(service)
                        && DisplaySession.sameConnection(connection) && CoverExtension.enabled(service)
                        && (mirror ? display==SamsungCoverInput.SOURCE && CoverSession.controlsOutput(sink,serial)
                            : display==sink && DisplayRoute.read(service).local(panel)
                              && CoverHost.independent(DisplayRoute.read(service),sink))
                        && SystemClock.elapsedRealtime()<until);
            }catch(RuntimeException lost){message="无法读取播放控件，请重试";}
            String result=message;
            main.post(()->reply.accept(result));
        });
    }

    // Windows are front to back. Never descend through an app, keyboard or
    // focused overlay to reach a player behind it.
    static AccessibilityNodeInfo top(PhoneRemoteAccessibility service,int display){
        SparseArray<List<AccessibilityWindowInfo>> all=service.getWindowsOnAllDisplays();
        try{
            List<AccessibilityWindowInfo> windows=all.get(display);
            if(windows!=null)for(AccessibilityWindowInfo w:windows){
                if(w.getDisplayId()!=display || w.isInPictureInPictureMode())return null;
                if(w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION){
                    AccessibilityNodeInfo root=w.getRoot();
                    if(root==null)return null;
                    if(w.getId()>=0 && root.getWindowId()==w.getId())return root;
                    root.recycle();
                    return null;
                }
                if(w.isFocused() || w.isActive() || w.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD)return null;
            }
            return null;
        }finally{
            for(int i=0;i<all.size();i++)for(AccessibilityWindowInfo w:all.valueAt(i))w.recycle();
        }
    }

    private static String label(CharSequence value){
        return value==null?"":value.toString().trim().toLowerCase(Locale.ROOT)
                .replaceAll("\\s+","").replaceFirst("[,，]?(按钮|button)$","");
    }
    private static boolean enter(String s){
        return switch(s){
            case "全屏","进入全屏","全屏观看","全屏播放","切换到全屏","横屏观看","横屏播放",
                 "fullscreen","enterfullscreen","watchfullscreen","playfullscreen" -> true;
            default -> false;
        };
    }
    private static boolean exit(String s){
        return s.contains("退出全屏") || s.contains("关闭全屏") || s.contains("取消全屏")
                || s.contains("exitfullscreen") || s.contains("leavefullscreen");
    }
    private static boolean belongs(AccessibilityNodeInfo node,int window,String pkg){
        return node.getWindowId()==window && pkg.contentEquals(String.valueOf(node.getPackageName()));
    }
    // Some players put the label on a child of an icon button. Never climb
    // as far as the player surface, a full-page card or the root.
    private static AccessibilityNodeInfo button(AccessibilityNodeInfo node,int window,String pkg,Rect screen){
        Rect child=new Rect();
        node.getBoundsInScreen(child);
        AccessibilityNodeInfo current=AccessibilityNodeInfo.obtain(node);
        for(int depth=0;current!=null && depth<=2;depth++){
            Rect bounds=new Rect();
            current.getBoundsInScreen(bounds);
            if(!belongs(current,window,pkg) || !HongguoPhoneFocus.reachable(current,screen)
                    || !bounds.contains(child.centerX(),child.centerY())
                    || current.isEditable() || current.isCheckable() || current.isScrollable()
                    || bounds.width()>screen.width()*.8f || bounds.height()>screen.height()*.45f
                    || exit(label(current.getText())) || exit(label(current.getContentDescription())))break;
            if(current.isClickable())return current;
            AccessibilityNodeInfo parent=depth<2?current.getParent():null;
            current.recycle();
            current=parent;
        }
        if(current!=null)current.recycle();
        return null;
    }

    static String click(PhoneRemoteAccessibility service,int panel,int display,BooleanSupplier live){
        if(panel<0 || display<0 || display==panel || !live.getAsBoolean())return CHANGED;
        AccessibilityNodeInfo root=top(service,display);
        if(root==null)return "请在电视上打开视频并收起弹窗";
        AccessibilityNodeInfo target=null;
        try{
            String pkg=String.valueOf(root.getPackageName());
            if(!CoverTarget.application(pkg))return "请先在电视上打开视频";
            int window=root.getWindowId();
            Rect screen=new Rect();
            root.getBoundsInScreen(screen);
            if(screen.isEmpty())return MISSING;
            if(HongguoPhoneFocus.PACKAGE.equals(pkg) && PhoneRemoteAccessibility.episodeGridVisible(root))
                return "请先收起选集";
            for(String query:new String[]{"全屏","横屏","Full"}){
                List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByText(query);
                try{
                    for(AccessibilityNodeInfo node:nodes){
                        if(!belongs(node,window,pkg) || !HongguoPhoneFocus.reachable(node,screen))continue;
                        String text=label(node.getText()), desc=label(node.getContentDescription());
                        if(exit(text) || exit(desc))return "当前视频已是全屏";
                        if(!enter(text) && !enter(desc))continue;
                        AccessibilityNodeInfo candidate=button(node,window,pkg,screen);
                        if(candidate==null)continue;
                        if(target==null)target=candidate;
                        else{
                            boolean same=target.equals(candidate);
                            candidate.recycle();
                            if(!same)return "有多个全屏按钮，请在视频中选择";
                        }
                    }
                }finally{for(AccessibilityNodeInfo node:nodes)node.recycle();}
            }
            if(target==null)return MISSING;
            // A player may reuse a toolbar node for a different action while
            // we are resolving other matches. Never click a repurposed node.
            String text=label(target.getText()), desc=label(target.getContentDescription());
            Rect before=new Rect(), after=new Rect();
            target.getBoundsInScreen(before);
            if(!target.refresh() || !belongs(target,window,pkg) || !target.isClickable()
                    || !HongguoPhoneFocus.reachable(target,screen) || !text.equals(label(target.getText()))
                    || !desc.equals(label(target.getContentDescription())))return CHANGED;
            target.getBoundsInScreen(after);
            if(!before.equals(after))return CHANGED;
            AccessibilityNodeInfo latest=top(service,display);
            if(latest==null)return CHANGED;
            try{
                if(!belongs(latest,window,pkg) || !live.getAsBoolean())return CHANGED;
                return target.performAction(AccessibilityNodeInfo.ACTION_CLICK)?CLICKED:"播放器未响应全屏操作";
            }finally{latest.recycle();}
        }finally{
            if(target!=null)target.recycle();
            root.recycle();
        }
    }
}
