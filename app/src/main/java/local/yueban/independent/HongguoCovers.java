package local.yueban.independent;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.ImageView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Executor;
import local.yueban.independent.HongguoWatchStore.Entry;
import static local.yueban.independent.HongguoWatch.*;

/** One optional window request per explicit history visit. No display capture fallback. */
final class HongguoCovers {
    private static final Executor IO=Executors.newSingleThreadExecutor();
    private static volatile long generation;
    private final PhoneRemoteAccessibility service;
    private final int display;
    private final long startGeneration=generation;
    private boolean done;
    private volatile boolean cancelled;
    private long deadline;
    private Map<String,Rect> pending;
    private int window=-1;
    HongguoCovers(PhoneRemoteAccessibility service,int display){this.service=service;this.display=display;}
    static boolean allowed(Context c){
        return Build.VERSION.SDK_INT>=34 && HongguoWatchStore.enabled(c) && HongguoWatchStore.covers(c);
    }
    private static File directory(Context c){return new File(c.getCacheDir(),"hongguo-art");}
    private static File file(Context c,String name){
        return new File(directory(c),java.util.UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8))+".jpg");
    }
    static synchronized void forget(Context c,String title){
        generation++;
        if(title!=null){file(c,title).delete();return;}
        File[] files=directory(c).listFiles();
        if(files!=null)for(File f:files)f.delete();
    }
    static void load(HomeActivity home,String title,ImageView view){
        long requested=generation;
        home.loadMaterialArtwork(()->{
            Bitmap image=BitmapFactory.decodeFile(file(home,title).getPath());
            if(image==null)return;
            view.post(()->{
                if(requested!=generation || !allowed(home) || !view.isAttachedToWindow())return;
                view.clearColorFilter();
                view.setPadding(0,0,0,0);
                view.setScaleType(ImageView.ScaleType.CENTER_CROP);
                view.setImageBitmap(image);
            });
        });
    }
    static boolean validRect(Rect parent,Rect box){
        return parent.contains(box) && box.width()>=45 && box.height()>=65 &&
            box.width()*100>=box.height()*55 && box.width()*100<=box.height()*85;
    }
    static boolean selectedHistory(AccessibilityNodeInfo root){
        if(!PKG.equals(String.valueOf(root.getPackageName())))return false;
        AccessibilityNodeInfo mine=unique(root,"gg_","我的"),strip=unique(root,"gbi",null),all=unique(root,"ao5","全部");
        if(mine==null || !mine.isSelected() || strip==null || all==null || !all.isSelected())return false;
        List<AccessibilityNodeInfo> tabs=strip.findAccessibilityNodeInfosByText("历史");
        int count=0;
        for(AccessibilityNodeInfo n:tabs)if(n.isVisibleToUser() && "历史".equals(text(n))){
            if(!n.isSelected())return false;
            count++;
        }
        return count==1;
    }
    private static boolean owned(AccessibilityNodeInfo n,int id){
        return n!=null && n.getWindowId()==id && PKG.equals(String.valueOf(n.getPackageName())) && n.isVisibleToUser();
    }
    // API 34+ nodes are not pooled. Never store a node or a full window image in the cache.
    static Map<String,Rect> locate(AccessibilityNodeInfo root,List<Entry> entries,Entry target){
        Map<String,Rect> result=new LinkedHashMap<>();
        if(!selectedHistory(root))return result;
        AccessibilityNodeInfo list=unique(root,"l0",null);
        int id=root.getWindowId();
        if(!owned(list,id))return result;
        Rect viewport=new Rect();list.getBoundsInWindow(viewport);
        List<AccessibilityNodeInfo> titles=list.findAccessibilityNodeInfosByViewId(PKG+":id/kia");
        for(Entry e:entries){
            if(target!=Resume.LIST_ONLY && !target.title.equals(e.title))continue;
            AccessibilityNodeInfo match=null;
            for(AccessibilityNodeInfo n:titles){
                if(!owned(n,id) || !e.title.equals(text(n)))continue;
                if(match!=null){match=null;break;}
                match=n;
            }
            if(match==null)continue;
            AccessibilityNodeInfo card=match.getParent();
            if(!owned(card,id) || !card.isClickable() || !card.isEnabled())continue;
            AccessibilityNodeInfo progress=unique(card,"kic",null),art=unique(card,"iz",null);
            if(!owned(progress,id) || text(progress).isEmpty() || !owned(art,id))continue;
            Rect box=new Rect(),holder=new Rect();art.getBoundsInWindow(box);card.getBoundsInWindow(holder);
            if(validRect(viewport,box) && holder.contains(box))result.put(e.title,box);
        }
        return result;
    }
    void cancel(){cancelled=true;}
    // Validate the same selected tab, owner, title and rectangle on either side of the request.
    boolean await(AccessibilityNodeInfo root,Entry target,long now){
        if(done || cancelled || !allowed(service) || generation!=startGeneration)return false;
        if(deadline==0)deadline=now+2400;
        if(now>=deadline){cancel();return false;}
        if(window>=0){
            if(root.getWindowId()!=window){cancel();return false;}
            return true;
        }
        try{
            List<Entry> entries=HongguoWatchStore.read(service);
            entries.removeIf(e->file(service,e.title).isFile());
            if(entries.isEmpty() || (target!=Resume.LIST_ONLY && file(service,target.title).isFile()))return false;
            Map<String,Rect> boxes=locate(root,entries,target);
            if(boxes.isEmpty()){
                if(target==Resume.LIST_ONLY && pending==null){pending=boxes;return true;}
                return false;
            }
            if(!boxes.equals(pending)){pending=boxes;return true;}
            if(!owned(root,root.getWindowId()) || root.getWindowId()<0)return false;
            window=root.getWindowId();
            Capture.request(this,target);
            return !done;
        }catch(RuntimeException unavailable){done=true;return false;}
    }
    private Rect confirm(Entry target){
        if(cancelled || startGeneration!=generation || PhoneRemoteAccessibility.connected!=service ||
           !allowed(service) || !AppleTvStyle.classic(service) || !supported(service) ||
           service.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked() ||
           !service.getSystemService(android.os.PowerManager.class).isInteractive())return null;
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if(!owned(root,window))return null;
        AccessibilityWindowInfo w=root.getWindow();
        if(w==null || !w.isActive() || w.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION || w.getDisplayId()!=display)return null;
        if(!locate(root,HongguoWatchStore.read(service),target).entrySet().containsAll(pending.entrySet()))return null;
        Rect bounds=new Rect();root.getBoundsInWindow(bounds);
        return bounds;
    }
    private static final class Capture {
        static void request(HongguoCovers visit,Entry target){
            PhoneRemoteAccessibility s=visit.service;
            s.takeScreenshotOfWindow(visit.window,s.getMainExecutor(),new AccessibilityService.TakeScreenshotCallback(){
                @Override public void onFailure(int reason){visit.done=true;}
                @Override public void onSuccess(AccessibilityService.ScreenshotResult frame){
                    HardwareBuffer buffer=frame.getHardwareBuffer();
                    try{
                        Rect bounds=visit.confirm(target);
                        if(bounds==null || bounds.left!=0 || bounds.top!=0 ||
                            bounds.width()!=buffer.getWidth() || bounds.height()!=buffer.getHeight())return;
                        Bitmap image=Bitmap.wrapHardwareBuffer(buffer,frame.getColorSpace());
                        if(image==null)return;
                        IO.execute(()->{
                            try{
                                for(Map.Entry<String,Rect> box:visit.pending.entrySet()){
                                    if(visit.startGeneration!=generation)break;
                                    save(s,box.getKey(),image,box.getValue(),visit.startGeneration);
                                }
                            }catch(RuntimeException | OutOfMemoryError unavailable){/* Keep the app icon. */}
                            finally{image.recycle();}
                        });
                    }catch(RuntimeException | OutOfMemoryError unavailable){/* Protected or stale window. */}
                    finally{buffer.close();visit.done=true;}
                }
            });
        }
    }
    static void save(Context c,String name,Bitmap image,Rect r,long token){
        if(!validRect(new Rect(0,0,image.getWidth(),image.getHeight()),r) || r.width()>=image.getWidth() || r.height()>=image.getHeight())return;
        Bitmap region=Bitmap.createBitmap(image,r.left,r.top,r.width(),r.height());
        int width=Math.min(240,r.width());
        Bitmap small=Bitmap.createScaledBitmap(region,width,r.height()*width/r.width(),true);
        Bitmap thumb=small.copy(Bitmap.Config.ARGB_8888,false);
        if(small!=region)small.recycle();
        if(region!=image)region.recycle();
        if(thumb==null)return;
        try{
            int min=765,max=0;
            for(int x=width/8;x<width*7/8;x+=4)for(int y=thumb.getHeight()/8;y<thumb.getHeight()*7/8;y+=4){
                int p=thumb.getPixel(x,y);
                int value=((p>>16)&255)+((p>>8)&255)+(p&255);
                min=Math.min(min,value);max=Math.max(max,value);
            }
            if(max-min<65)return;
            java.io.ByteArrayOutputStream jpeg=new java.io.ByteArrayOutputStream();
            if(!thumb.compress(Bitmap.CompressFormat.JPEG,88,jpeg))return;
            synchronized(HongguoCovers.class){
                if(generation!=token || !allowed(c))return;
                boolean recorded=false;
                for(Entry e:HongguoWatchStore.read(c))if(e.title.equals(name))recorded=true;
                if(!recorded)return;
                File dir=directory(c);
                if(!dir.isDirectory() && !dir.mkdirs())return;
                File output=file(c,name);
                try(FileOutputStream out=new FileOutputStream(output)){jpeg.writeTo(out);}
                catch(java.io.IOException failure){output.delete();}
            }
        }finally{thumb.recycle();}
    }
}
