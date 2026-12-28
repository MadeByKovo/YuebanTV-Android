package local.yueban.independent;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import static android.view.WindowManager.LayoutParams.*;

/**
 * Explicit, short-lived local entry beside Android's pairing dialog. Only the
 * Settings package name is observed. The digits come from this pad's buttons.
 * A non-focusable window leaves the system dialog and its code on screen.
 */
final class LocalPairPad {
    private final PhoneRemoteAccessibility service;
    private final String settings;
    private final WindowManager windows;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable expire=this::close;
    private LinearLayout panel;
    private TextView message,portField,codeField;
    private final TextView[] keys=new TextView[17];
    private boolean visible,expanded,opposite,codeSelected,busy;
    private String port="",code="";
    private int selected=-1;

    static boolean open(Activity host){
        PhoneRemoteAccessibility service=PhoneRemoteAccessibility.connected;
        if(service==null || !SharedHdmiPairing.supported() || host.isInMultiWindowMode()
                || ScreenRoute.target(host)!=Display.DEFAULT_DISPLAY)return false;
        ResolveInfo system=host.getPackageManager().resolveActivity(new Intent(Settings.ACTION_SETTINGS),
                PackageManager.MATCH_DEFAULT_ONLY | PackageManager.MATCH_SYSTEM_ONLY);
        if(system==null || system.activityInfo==null || "android".equals(system.activityInfo.packageName))return false;
        if(service.pairPad!=null)service.pairPad.close();
        LocalPairPad pad=new LocalPairPad(service,system.activityInfo.packageName);
        try{
            // Check that the service can actually host this window before leaving the form.
            service.pairPad=pad;
            pad.layout();
            Intent intent=new Intent("android.settings.WIRELESS_DEBUGGING_SETTINGS").setPackage(pad.settings);
            try{host.startActivity(intent);}
            catch(android.content.ActivityNotFoundException | SecurityException missing){
                host.startActivity(intent.setAction(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
            }
            pad.main.postDelayed(pad.expire,180000);
            pad.main.postDelayed(()->{
                if(pad.active() && !pad.visible){
                    pad.close();
                    Toast.makeText(service,"请用遥控手机填写，或将悦伴与设置分屏。",Toast.LENGTH_LONG).show();
                }
            },8000);
            return true;
        }catch(RuntimeException unavailable){
            pad.close();
            return false;
        }
    }
    LocalPairPad(PhoneRemoteAccessibility service,String settings){
        this.service=service;
        this.settings=settings;
        windows=service.getSystemService(WindowManager.class);
    }
    private boolean active(){return service.pairPad==this && PhoneRemoteAccessibility.connected==service;}
    private boolean unlocked(){
        KeyguardManager lock=service.getSystemService(KeyguardManager.class);
        return lock!=null && !lock.isDeviceLocked();
    }
    void window(CharSequence pkg){
        if(!active() || !unlocked()){close();return;}
        if(pkg==null || !settings.contentEquals(pkg)){
            // Ignore our own overlay events. A resumed Yueban activity closes it.
            if(pkg==null || !service.getPackageName().contentEquals(pkg))close();
            return;
        }
        if(!visible){visible=true;resize();}
    }
    static void returned(){
        PhoneRemoteAccessibility service=PhoneRemoteAccessibility.connected;
        if(service!=null && service.pairPad!=null)service.pairPad.close();
    }
    void close(){
        if(service.pairPad==this)service.pairPad=null;
        main.removeCallbacksAndMessages(null);
        visible=expanded=false;
        port=code="";
        detach();
    }
    private void detach(){
        if(panel!=null){
            if(codeField!=null)codeField.setText("");
            if(portField!=null)portField.setText("");
            try{windows.removeViewImmediate(panel);}catch(RuntimeException gone){ /* already detached */ }
        }
        panel=null;
        java.util.Arrays.fill(keys,null);
        message=portField=codeField=null;
    }
    void resize(){
        if(!active())return;
        try{layout();}
        catch(RuntimeException unavailable){
            close();
            Toast.makeText(service,"本机键盘不可用，请用遥控手机填写或分屏输入。",Toast.LENGTH_LONG).show();
        }
    }
    private int dp(int value){return Math.round(value*service.getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color){
        GradientDrawable result=new GradientDrawable();
        result.setColor(color);
        result.setCornerRadius(dp(9));
        return result;
    }
    private LinearLayout line(int height){
        LinearLayout row=new LinearLayout(service);
        panel.addView(row,-1,height);
        return row;
    }
    private TextView label(LinearLayout row,String text,int size){
        TextView b=new TextView(service);
        b.setText(text);
        b.setGravity(Gravity.CENTER);
        b.setTextSize(TypedValue.COMPLEX_UNIT_DIP,size);
        b.setTextColor(0xfff2f7ff);
        b.setSaveEnabled(false);
        b.setSingleLine();
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
        lp.setMargins(dp(2),dp(2),dp(2),dp(2));
        row.addView(b,lp);
        return b;
    }
    private TextView button(LinearLayout row,int key,String title,int size){
        TextView b=label(row,title,size);
        b.setTag("local-pair:"+key);
        b.setBackground(shape(0xff2b4057));
        b.setOnClickListener(v->press(key));
        keys[key]=b;
        return b;
    }
    private void layout(){
        detach();
        DisplayMetrics m=service.getResources().getDisplayMetrics();
        boolean wide=m.widthPixels>m.heightPixels;
        int maxWidth=Math.min(m.widthPixels-dp(12),wide?Math.max(dp(224),m.widthPixels/3):dp(310));
        int height=Math.min(dp(48),(m.heightPixels-dp(90))/4);
        if(height<dp(32) || maxWidth<dp(220))throw new IllegalStateException();
        panel=new LinearLayout(service);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(4),dp(4),dp(4),dp(4));
        panel.setBackground(shape(0xff101e30));
        panel.setVisibility(visible?View.VISIBLE:View.INVISIBLE);
        if(!expanded){
            LinearLayout row=line(dp(46));
            button(row,0,"悦伴输入",14).setBackground(shape(0xff156760));
            button(row,16,"关闭",13);
        }else{
            message=label(line(dp(26)),"悦伴配对 · 点输入框切换",12);
            LinearLayout fields=line(height);
            portField=button(fields,0,"端口",14);
            codeField=button(fields,1,"六位配对码",14);
            for(int i=0;i<2;i++){
                LinearLayout row=line(height);
                for(int j=0;j<5;j++){
                    int digit=i*5+j+1;
                    button(row,1+digit,String.valueOf(digit%10),19);
                }
            }
            LinearLayout actions=line(height);
            String[] names={"删除","配对","换边","收起","关闭"};
            for(int i=0;i<names.length;i++)button(actions,12+i,names[i],13);
            repaint();
        }
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(expanded?maxWidth:dp(162),-2,
                TYPE_ACCESSIBILITY_OVERLAY,FLAG_SECURE|FLAG_NOT_FOCUSABLE|FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        p.gravity=wide?Gravity.BOTTOM|(opposite?Gravity.LEFT:Gravity.RIGHT)
                :Gravity.CENTER_HORIZONTAL|(opposite?Gravity.TOP:Gravity.BOTTOM);
        p.x=wide?dp(5):0;
        p.y=dp(6);
        p.setTitle("悦伴 · 本机配对输入");
        windows.addView(panel,p);
    }
    private void repaint(){
        if(!expanded || codeField==null)return;
        portField.setText(port.isEmpty()?"配对端口":"端口 "+port);
        codeField.setText(code.isEmpty()?"六位配对码":"码 "+"●●●●●●".substring(0,code.length()));
        for(int i=0;i<keys.length;i++){
            boolean editing=i==(codeSelected?1:0);
            boolean focused=i==selected;
            keys[i].setTextColor(focused?0xff0d1b30:0xfff2f7ff);
            keys[i].setBackground(shape(focused?0xffa0f2de:editing?0xff245a82:i==13?0xff156760:0xff2b4057));
        }
    }
    // Phone D-pad only while the user has explicitly expanded our own keypad.
    boolean navigate(int key){
        if(!visible || !expanded || !active())return false;
        if(key==KeyEvent.KEYCODE_BACK){press(15);return true;}
        if(key==KeyEvent.KEYCODE_DPAD_CENTER){
            if(selected<0)selected=2;else press(selected);
        }else if(key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT){
            int first=selected<2?0:selected<7?2:selected<12?7:12;
            int length=first==0?2:5;
            selected=selected<0?2:first+(selected-first+(key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1)+length)%length;
        }else if(key==KeyEvent.KEYCODE_DPAD_UP){
            selected=selected<2?12:selected<7?(selected<4?0:1):selected-5;
        }else if(key==KeyEvent.KEYCODE_DPAD_DOWN){
            selected=selected<0?2:selected<2?(selected==0?2:5):selected>=12?(selected<14?0:1):selected+5;
        }else return false;
        repaint();
        return true;
    }
    private void press(int key){
        if(!active() || !visible || !unlocked()){close();return;}
        if(key==16){close();return;}
        if(!expanded){expanded=true;selected=-1;resize();return;}
        if(key==14 || key==15){
            if(key==14)opposite=!opposite;
            else expanded=false;
            resize();
            return;
        }
        if(busy)return;
        message.setText("悦伴配对 · 点输入框切换");
        if(key==13){submit();return;}
        if(key<2)codeSelected=key==1;
        else{
            String value=codeSelected?code:port;
            if(key==12){
                if(!value.isEmpty())value=value.substring(0,value.length()-1);
            }else if(value.length()<(codeSelected?6:5))value+=(key-1)%10;
            if(codeSelected)code=value;else port=value;
        }
        repaint();
    }
    private void submit(){
        int number=port.isEmpty()?0:Integer.parseInt(port);
        if(number<1 || number>65535 || code.length()!=6){
            message.setText("请输入弹窗端口和六位配对码");
            return;
        }
        busy=true;
        String secret=code;
        code="";
        repaint();
        message.setText("正在配对，请保持系统弹窗打开");
        Context app=service.getApplicationContext();
        new Thread(()->{
            try{
                HongguoDisplay.pairFromRemote(app,number,secret);
                SharedHdmiPairing.enable(app);
                main.post(()->{
                    close();
                    Toast.makeText(app,"配对成功，请返回悦伴继续向导",Toast.LENGTH_LONG).show();
                });
            }catch(PhoneSetupConfig.InputError | RuntimeException failed){
                main.post(()->{
                    if(!active())return;
                    busy=false;
                    if(message!=null)message.setText("未配对，请核对新端口和六位码");
                });
            }
        },"YuebanLocalPair").start();
    }
}
