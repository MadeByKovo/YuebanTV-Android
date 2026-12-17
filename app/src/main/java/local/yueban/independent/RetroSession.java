package local.yueban.independent;

import android.app.ActivityOptions;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;

/** Main thread. Only the explicit, direct RetroArch launch opts in to quit on focus loss. */
final class RetroSession {
    private static final long WINDOW_MS=2000, BOUNCE_MS=120;
    private static final int PHONE=Integer.MIN_VALUE;
    private static long launched=-1, first=-1;
    private static int screen, device, generation;
    private static boolean requested, gameWindow;
    private static Toast prompt;

    static void begin(long now,int display){
        finish();
        launched=now;
        screen=display;
    }
    static void finish(){
        cancelPress();
        launched=-1;
        requested=false;
        gameWindow=false;
        generation++;
    }
    static void cancelPress(){
        first=-1;
        if(prompt!=null){prompt.cancel();prompt=null;}
    }
    static void disconnected(){
        gameWindow=false;
        cancelPress();
    }
    static boolean exitRequested(){return requested;}
    static boolean matches(long now,String foreground,int display){
        return launched>=0 && now>=launched && now-launched<12*60*60*1000L
                && RetroGames.PACKAGE.equals(foreground) && screen==display;
    }
    // Some native games expose an activity window but no accessibility node tree.
    static void window(AccessibilityEvent event){
        if(launched<0 || event.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)return;
        if(Build.VERSION.SDK_INT>=33 && event.getDisplayId()>=0 && event.getDisplayId()!=screen)return;
        gameWindow=RetroGames.PACKAGE.equals(String.valueOf(event.getPackageName()))
                && RetroGames.ACTIVITY.equals(String.valueOf(event.getClassName()));
        if(!gameWindow)cancelPress();
    }
    private static boolean active(PhoneRemoteAccessibility service){
        if(launched<0)return false;
        AccessibilityNodeInfo root=null;
        AccessibilityWindowInfo window=null;
        try{
            root=service.getRootInActiveWindow();
            long now=SystemClock.elapsedRealtime();
            if(root==null)return gameWindow && matches(now,RetroGames.PACKAGE,screen);
            if(!RetroGames.PACKAGE.equals(String.valueOf(root.getPackageName()))){
                disconnected();
                return false;
            }
            if(Build.VERSION.SDK_INT>=30)window=root.getWindow();
            return matches(now,RetroGames.PACKAGE,window==null?screen:window.getDisplayId());
        }catch(RuntimeException unavailable){return false;}
        finally{
            if(window!=null)window.recycle();
            if(root!=null)root.recycle();
        }
    }
    static int capture(PhoneRemoteAccessibility service,KeyEvent key,int mapped){
        if(launched<0 || key.isCanceled() || key.isFromSource(android.view.InputDevice.SOURCE_GAMEPAD)
                || key.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK))return -1;
        if(mapped!=KeyEvent.KEYCODE_BACK && mapped!=KeyEvent.KEYCODE_ESCAPE)return -1;
        return active(service)?generation:-1;
    }
    static void release(PhoneRemoteAccessibility service,KeyEvent key,int ticket){
        if(ticket!=generation)return;
        if(key.isCanceled() || key.getEventTime()-key.getDownTime()>=android.view.ViewConfiguration.getLongPressTimeout()
                || !active(service)){cancelPress();return;}
        press(service,key.getDeviceId(),key.getEventTime());
    }
    static boolean phone(PhoneRemoteAccessibility service,int display){
        if(screen!=display || !active(service))return false;
        press(service,PHONE,SystemClock.uptimeMillis());
        return true;
    }
    private static void press(PhoneRemoteAccessibility service,int source,long now){
        if(requested)return;
        long age=now-first;
        if(first>=0 && source==device && age>=0 && age<BOUNCE_MS)return;
        if(first<0 || source!=device || age<0 || age>WINDOW_MS){
            cancelPress();
            first=now;
            device=source;
            prompt=Toast.makeText(service,"再按一次返回退出游戏",Toast.LENGTH_SHORT);
            prompt.show();
            return;
        }
        cancelPress();
        requested=true;
        final int ticket=generation;
        try{
            Intent intent=new Intent(service,HomeActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            ActivityOptions options=ActivityOptions.makeBasic().setLaunchDisplayId(screen);
            service.startActivity(intent,options.toBundle());
            // Background launches may be rejected without throwing. Do not leave Back locked.
            new Handler(Looper.getMainLooper()).postDelayed(()->{
                if(ticket!=generation || !requested)return;
                if(active(service))failed(service);
                else requested=false;
            },2000);
        }catch(RuntimeException refused){failed(service);}
    }
    private static void failed(PhoneRemoteAccessibility service){
        requested=false;
        Toast.makeText(service,"未能返回悦伴，请按主页键退出游戏",Toast.LENGTH_SHORT).show();
    }
}
