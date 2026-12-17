package local.yueban.independent;

import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.*;
import android.media.*;
import android.net.*;
import android.net.wifi.*;
import android.os.*;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

final class CoverControlCenter {
    private static final int PANEL=0xff24292d, CARD=0xff33393d, ACTIVE=0xff344746;
    private final Activity host;
    private final Runnable network, bluetooth, settings;
    private final AudioManager audio;
    private final Dialog dialog;
    private TextView battery, wifi, bt, percent;
    private ImageButton speaker;
    private SeekBar slider;
    private int remembered;
    private boolean tracking;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable refresh=new Runnable() {
        public void run() {
            if (!dialog.isShowing()) return;
            sync();
            handler.postDelayed(this, 700);
        }
    };

    CoverControlCenter(Activity host,Runnable network,Runnable bluetooth,Runnable settings) {
        this.host=host; this.network=network; this.bluetooth=bluetooth; this.settings=settings;
        audio=host.getSystemService(AudioManager.class);
        dialog=new Dialog(host);
    }
    private int dp(int v){return Math.round(v*host.getResources().getDisplayMetrics().density);}
    private GradientDrawable surface(int color,int radius){
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private RippleDrawable press(int color){
        return new RippleDrawable(ColorStateList.valueOf(0x366faaa3),surface(color,10),null);
    }
    private TextView text(String value,int size){
        TextView t=new TextView(host);t.setText(value);t.setTextColor(0xffeef2f2);t.setTextSize(size);
        t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    private LinearLayout row(LinearLayout parent){
        LinearLayout r=new LinearLayout(host);r.setGravity(Gravity.CENTER_VERTICAL);parent.addView(r,-1,-2);return r;
    }
    private void weight(LinearLayout r,View v,int height){
        r.addView(v,new LinearLayout.LayoutParams(0,height,1));
    }
    void show(View root,boolean animate){
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout body=new LinearLayout(host); body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14),dp(6),dp(14),dp(6));body.setBackground(surface(PANEL,14));
        View grip=new View(host);grip.setBackground(surface(0xff788187,2));
        LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(dp(32),dp(3));gp.gravity=Gravity.CENTER;body.addView(grip,gp);
        LinearLayout head=row(body);weight(head,text("控制中心",18),dp(32));battery=text("",12);head.addView(battery);
        LinearLayout cards=row(body);
        wifi=card(cards,"无线网络",R.drawable.control_wifi,network);
        cards.addView(new View(host),dp(8),1);
        bt=card(cards,"蓝牙",R.drawable.control_bt,bluetooth);
        LinearLayout volume=row(body);
        speaker=new ImageButton(host);speaker.setImageResource(R.drawable.control_speaker);speaker.setBackground(press(PANEL));
        volume.addView(speaker,dp(44),dp(48));
        slider=new SeekBar(host);slider.setContentDescription("媒体音量");weight(volume,slider,dp(48));
        percent=text("",13);percent.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);volume.addView(percent,dp(42),dp(48));
        slider.setMax(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s){tracking=true;}
            public void onStopTrackingTouch(SeekBar s){tracking=false;syncVolume();}
            public void onProgressChanged(SeekBar s,int v,boolean user){
                if(user){audio.setStreamVolume(AudioManager.STREAM_MUSIC,v,0);syncVolume();}
            }
        });
        speaker.setOnClickListener(v->{
            int current=audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            if(current>0) remembered=current;
            if(current>0) audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_MUTE,0);
            else {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_UNMUTE,0);
                if(audio.getStreamVolume(AudioManager.STREAM_MUSIC)==0)
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC,Math.max(1,remembered),0);
            }
            syncVolume();
        });
        LinearLayout footer=row(body);footer.setBackground(press(PANEL));footer.setPadding(dp(8),0,dp(8),0);
        TextView entry=text("悦伴设置",15);entry.setCompoundDrawablesWithIntrinsicBounds(R.drawable.control_settings,0,0,0);
        entry.setCompoundDrawablePadding(dp(10));weight(footer,entry,dp(44));footer.addView(text("›",22));
        footer.setOnClickListener(v->{dialog.dismiss();settings.run();});
        ScrollView scroll=new ScrollView(host){
            float x,y;boolean sliding,dragging;
            @Override public boolean dispatchTouchEvent(MotionEvent e){
                if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
                    x=e.getRawX();y=e.getRawY();dragging=false;
                    android.graphics.Rect bounds=new android.graphics.Rect();
                    slider.getGlobalVisibleRect(bounds);
                    int[] loc=new int[2];slider.getLocationOnScreen(loc);
                    sliding=y>=loc[1]&&y<loc[1]+slider.getHeight();
                }
                float dy=e.getRawY()-y;
                if(!sliding&&!dragging&&e.getActionMasked()==MotionEvent.ACTION_MOVE&&dy>dp(18)
                        &&dy>Math.abs(e.getRawX()-x)*1.4f&&!canScrollVertically(-1)){
                    MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);cancel.recycle();dragging=true;
                }
                if(dragging){
                    if(e.getActionMasked()==MotionEvent.ACTION_UP&&dy>dp(30))dialog.dismiss();
                    return true;
                }
                return super.dispatchTouchEvent(e);
            }
        };
        scroll.setBackground(surface(PANEL,14));scroll.setClipToOutline(true);scroll.addView(body);
        dialog.setContentView(scroll);Window w=dialog.getWindow();
        w.setBackgroundDrawableResource(android.R.color.transparent);w.setGravity(Gravity.BOTTOM);
        w.getDecorView().setSystemUiVisibility(host.getWindow().getDecorView().getSystemUiVisibility());
        w.setDimAmount(.32f);w.setWindowAnimations(animate?R.style.CoverControlMotion:0);
        int width=root.getWidth()-dp(12);
        body.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED);
        w.setLayout(width,Math.min(body.getMeasuredHeight(),root.getHeight()-dp(18)));
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d->handler.removeCallbacks(refresh));dialog.show();refresh.run();
    }
    private TextView card(LinearLayout r,String title,int icon,Runnable action){
        LinearLayout box=new LinearLayout(host);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(10),dp(5),dp(8),dp(5));box.setGravity(Gravity.CENTER_VERTICAL);
        TextView name=text(title,14); name.setCompoundDrawablesWithIntrinsicBounds(icon,0,0,0);
        name.setCompoundDrawablePadding(dp(7));box.addView(name);
        TextView value=text("",13);value.setSingleLine();value.setEllipsize(TextUtils.TruncateAt.END);box.addView(value);
        box.setBackground(press(CARD));weight(r,box,dp(58));box.setOnClickListener(v->action.run());return value;
    }
    private void state(TextView view,String label,int color){
        if(!label.contentEquals(view.getText()))view.setText(label);
        View box=(View)view.getParent();
        if(!Integer.valueOf(color).equals(box.getTag())){box.setBackground(press(color));box.setTag(color);}
    }
    private void sync(){
        Intent b=host.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if(b!=null&&b.getIntExtra("scale",0)>0){
            int pct=Math.round(100f*b.getIntExtra("level",0)/b.getIntExtra("scale",100));
            int status=b.getIntExtra("status",0);
            battery.setText((status==BatteryManager.BATTERY_STATUS_CHARGING?"充电中  ":status==BatteryManager.BATTERY_STATUS_FULL?"已充满  ":"电量  ")+pct+"%");
        }
        WifiManager wm=host.getApplicationContext().getSystemService(WifiManager.class);
        WifiInfo info=wm==null?null:wm.getConnectionInfo();
        ConnectivityManager cm=host.getSystemService(ConnectivityManager.class);
        boolean connected=false;
        for(Network n:cm.getAllNetworks()){
            NetworkCapabilities caps=cm.getNetworkCapabilities(n);
            if(caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)){connected=true;break;}
        }
        String ssid=info==null?null:info.getSSID();
        boolean named=ssid!=null&&!ssid.equals(WifiManager.UNKNOWN_SSID)&&!ssid.isEmpty();
        boolean enabled=wm!=null&&wm.isWifiEnabled();
        state(wifi,connected?(named?ssid.replaceAll("^\"|\"$",""):"已连接"):enabled?"未连接":"已关闭",connected?ACTIVE:enabled?CARD:0xff2c3033);
        boolean on=Settings.Global.getInt(host.getContentResolver(),"bluetooth_on",0)!=0;
        String device=null;
        for(AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)){
            int type=d.getType();
            if(type==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP||type==AudioDeviceInfo.TYPE_BLUETOOTH_SCO||type==AudioDeviceInfo.TYPE_BLE_HEADSET||type==AudioDeviceInfo.TYPE_BLE_SPEAKER){
                device=d.getProductName().toString();break;
            }
        }
        state(bt,device!=null?(device.isEmpty()?"设备已连接":device):on?"已开启":"已关闭",device!=null?ACTIVE:on?CARD:0xff2c3033);
        syncVolume();
    }
    private void syncVolume(){
        int v=audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        if(!tracking)slider.setProgress(v);
        percent.setText(Math.round(v*100f/Math.max(1,slider.getMax()))+"%");
        speaker.setAlpha(v==0?.55f:1f);speaker.setContentDescription(v==0?"恢复媒体音量":"静音");
    }
}
