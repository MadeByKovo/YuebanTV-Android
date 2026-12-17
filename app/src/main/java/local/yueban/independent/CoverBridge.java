package local.yueban.independent;

import android.app.Service;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import java.util.*;

/** Bound only while the signed panel is visible. Commands are fixed, never arbitrary intents. */
public final class CoverBridge extends Service {
    private final Messenger endpoint=new Messenger(new Handler(Looper.getMainLooper(),this::receive));
    public IBinder onBind(Intent intent){return endpoint.getBinder();}
    static final String[] KEYS={"up","down","left","right","ok","back","home"};
    static String command(int n){return n>=1&&n<=KEYS.length?KEYS[n-1]:null;}
    static boolean accept(int uid,PackageInfo p){
        return p!=null&&p.applicationInfo!=null&&uid==p.applicationInfo.uid;
    }
    private boolean receive(Message m){
        if(m.replyTo==null||!accept(m.sendingUid,CoverExtension.installed(this)))return true;
        Message reply=Message.obtain();reply.what=m.what;
        Bundle out=new Bundle();
        try{
            if(!CoverExtension.enabled(this)||CoverExtension.locked(this)||CoverExtension.panel(this)==null){
                reply.what=-1;
            }else{
                boolean tv=CoverExtension.wired(this);out.putBoolean("tv",tv);
                if(m.what==0){
                    if(!tv){
                        ArrayList<String> apps=new ArrayList<>(),names=new ArrayList<>();
                        PackageManager pm=getPackageManager();
                        for(String id:new HomeStore(this).pins()){
                            ComponentName n=ComponentName.unflattenFromString(id);
                            if(n==null||apps.contains(id)||n.getPackageName().equals(getPackageName()))continue;
                            try{
                                ActivityInfo info=pm.getActivityInfo(n,0);
                                if(info.exported&&info.enabled){
                                    apps.add(id);names.add(info.loadLabel(pm).toString());
                                }
                            }catch(PackageManager.NameNotFoundException ignored){}
                            if(apps.size()>=6)break;
                        }
                        out.putStringArrayList("apps",apps);out.putStringArrayList("names",names);
                    }
                }else{
                    String key=command(m.what);
                    if(!tv||key==null)throw new SecurityException();
                    PhoneRemoteInput.coverKey(this,CoverHost.outputId(this),m.what);
                }
            }
        }catch(PhoneSetupConfig.InputError e){out.putString("error",e.getMessage());}
        catch(Exception denied){out.putString("error","请确认已解锁并连接 HDMI");}
        reply.setData(out);
        try{m.replyTo.send(reply);}catch(RemoteException gone){}
        return true;
    }
}
