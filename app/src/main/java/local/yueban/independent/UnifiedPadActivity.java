package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.hardware.input.InputManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Mapping is prepared here, never on the game launch path. */
public final class UnifiedPadActivity extends PosterSettingsActivity implements InputManager.InputDeviceListener {
    private static final AtomicBoolean WRITING=new AtomicBoolean();
    private final TextView[] bindings=new TextView[UnifiedPad.NORMAL.length];
    private int[] keys=UnifiedPad.POSITION.clone();
    private SharedPreferences prefs,backup;
    private InputManager inputs;
    private TextView controller,status,preset,restore,apply;
    private LinearLayout body;
    private int chosen=-1;

    private TextView row(String text,Runnable action){
        TextView t=new TextView(this);
        t.setText(text);
        if(action!=null){
            SettingsUi.button(t);
            t.setFocusable(true);
            t.setOnClickListener(v->{if(!WRITING.get())action.run();});
        }else{
            t.setTextColor(SettingsUi.muted(this));
            t.setTextSize(15);
        }
        SettingsUi.addDialogRow(body,t);
        return t;
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("unified_pad",MODE_PRIVATE);
        backup=getSharedPreferences("unified_pad_original",MODE_PRIVATE);
        inputs=getSystemService(InputManager.class);
        ScrollView scroll=new ScrollView(this);
        SettingsUi.background(scroll,0,AmbientControlGlass.Layer.SETTINGS);
        body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        SettingsUi.padDialogBody(body);
        scroll.addView(body);
        setContentView(scroll);
        row("‹  返回",this::finish);
        TextView title=row("统一手柄  ·  玩家 1",null);
        title.setTextSize(24);title.setTextColor(SettingsUi.ink(this));
        scroll.setFillViewport(true);
        controller=row("",this::choose);
        preset=row("",()->SettingsUi.dialog(this,true).setTitle("选择布局").setItems(
                new String[]{"按位置 · Xbox 下键 A 对应游戏 B","按字母 · 手柄 A 对应游戏 A"},
                (d,i)->{keys=(i==0?UnifiedPad.POSITION:UnifiedPad.NORMAL).clone();saveDraft();}).show());
        status=row("",null);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        apply=row("应用到 Eden 和 RetroArch",()->confirm(false));
        restore=row("恢复原按键",()->confirm(true));
        row("自定义按键  ·  选中下方动作后按手柄键，重复的按键会互换。方向键和标准摇杆自动识别。",null);
        for(int i=0;i<bindings.length;i++){
            int slot=i;
            bindings[i]=row("",()->learn(slot));
            keys[i]=prefs.getInt("key"+i,keys[i]);
        }
        row("只在应用或恢复时使用无线调试。单个游戏自己的设置可能优先于玩家 1。",null);
        showLayout();
        refresh();
    }
    @Override protected void onResume(){
        super.onResume();
        inputs.registerInputDeviceListener(this,null);
        refresh();
    }
    @Override protected void onPause(){
        inputs.unregisterInputDeviceListener(this);
        super.onPause();
    }
    @Override public void onInputDeviceAdded(int id){refresh();}
    @Override public void onInputDeviceChanged(int id){refresh();}
    @Override public void onInputDeviceRemoved(int id){refresh();}
    private List<InputDevice> pads(){
        List<InputDevice> result=new ArrayList<>();
        for(int id:inputs.getInputDeviceIds()){
            InputDevice d=inputs.getInputDevice(id);
            if(d!=null && !d.isVirtual() && (d.getVendorId()!=0 || d.getProductId()!=0)
                    && d.supportsSource(InputDevice.SOURCE_GAMEPAD)
                    && (d.hasKeys(KeyEvent.KEYCODE_BUTTON_A)[0] || d.hasKeys(KeyEvent.KEYCODE_BUTTON_B)[0]))
                result.add(d);
        }
        return result;
    }
    private void refresh(){
        List<InputDevice> list=pads();
        InputDevice selected=null;
        for(InputDevice d:list)if(d.getId()==chosen)selected=d;
        if(selected==null && list.size()==1)selected=list.get(0);
        int id=selected==null?-1:selected.getId();
        if(chosen!=id){chosen=id;status.setText("");}
        controller.setText(selected==null?(list.isEmpty()?"连接蓝牙手柄":"选择手柄"):selected.getName()+"  ·  更换");
        if(WRITING.get())status.setText("正在核对两款模拟器的配置…");
        else if(status.length()==0)status.setText(selected==null?"请先连接并选择一个实体手柄":"先存档并退出两款模拟器，再应用。");
        restore.setVisibility(backup.getAll().isEmpty()?View.GONE:View.VISIBLE);
        apply.setEnabled(selected!=null && list.size()==1 && !WRITING.get());
        if(list.size()>1)status.setText("当前支持单手柄，请断开其他手柄后应用");
    }
    private void choose(){
        List<InputDevice> list=pads();
        if(list.isEmpty()){
            try{startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));}
            catch(ActivityNotFoundException e){status.setText("请在系统蓝牙设置连接手柄");}
            return;
        }
        String[] labels=new String[list.size()];
        for(int i=0;i<list.size();i++)labels[i]=list.get(i).getName()+"  #"+list.get(i).getControllerNumber();
        SettingsUi.dialog(this,true).setTitle("选择手柄").setItems(labels,(d,i)->{chosen=list.get(i).getId();refresh();}).show();
    }
    private void showLayout(){
        preset.setText("按键布局  ·  "+(Arrays.equals(keys,UnifiedPad.POSITION)?"按位置（Xbox）":
                Arrays.equals(keys,UnifiedPad.NORMAL)?"按字母":"自定义"));
        for(int i=0;i<keys.length;i++)
            bindings[i].setText("游戏  "+UnifiedPad.LABELS[i]+"     ←     "+KeyEvent.keyCodeToString(keys[i]).replace("KEYCODE_BUTTON_",""));
    }
    private void saveDraft(){
        SharedPreferences.Editor edit=prefs.edit();
        for(int i=0;i<keys.length;i++)edit.putInt("key"+i,keys[i]);
        edit.apply();showLayout();
        status.setText("布局已保存在悦伴，点「应用」同步到两款模拟器");
    }
    private void learn(int slot){
        if(chosen<0){choose();return;}
        int id=chosen;
        AlertDialog prompt=SettingsUi.dialog(this).setTitle("游戏  "+UnifiedPad.LABELS[slot])
                .setMessage("请按手柄上的面键、肩键、摇杆键、Start 或 Select").setNegativeButton("取消",null).create();
        RemoteInput.raw(prompt.getWindow());
        prompt.getWindow().getDecorView().setOnGenericMotionListener((v,event)->{
            if(event.getDeviceId()!=id || chosen!=id || !event.isFromSource(InputDevice.SOURCE_JOYSTICK))return false;
            float l=Math.max(event.getAxisValue(MotionEvent.AXIS_LTRIGGER),event.getAxisValue(MotionEvent.AXIS_BRAKE));
            float r=Math.max(event.getAxisValue(MotionEvent.AXIS_RTRIGGER),event.getAxisValue(MotionEvent.AXIS_GAS));
            if(Math.max(l,r)<0.7f)return false;
            if(UnifiedPad.assign(keys,slot,l>r?104:105)){saveDraft();prompt.dismiss();}
            return true;
        });
        prompt.setOnKeyListener((dialog,key,event)->{
            if(event.getDeviceId()!=id || UnifiedPad.index(key)<0)return false;
            if(event.getAction()==KeyEvent.ACTION_UP && !event.isCanceled() && chosen==id && UnifiedPad.assign(keys,slot,key)){
                saveDraft();dialog.dismiss();
            }
            return true;
        });
        prompt.show();
    }
    private void confirm(boolean undo){
        String msg=undo?"恢复首次应用前的玩家 1 按键，保留其他设置。":"备份并替换两款模拟器的玩家 1 按键。已存档并退出模拟器后再继续。";
        SettingsUi.dialog(this).setTitle(undo?"恢复原按键？":"应用当前布局？").setMessage(msg)
                .setNegativeButton("取消",null).setPositiveButton(undo?"恢复":"应用",(d,i)->start(undo)).show();
    }
    private void start(boolean undo){
        UnifiedPad plan;
        if(undo){
            // Complete allowlist, including sticks even after device removal.
            plan=new UnifiedPad(1,1,1,"",UnifiedPad.NORMAL,new HashSet<>(Arrays.asList(0,1,11,14)));
        }else{
            List<InputDevice> list=pads();
            if(list.size()!=1 || list.get(0).getId()!=chosen){refresh();return;}
            InputDevice d=list.get(0);
            Set<Integer> axes=new HashSet<>();
            for(InputDevice.MotionRange range:d.getMotionRanges())
                if(range.isFromSource(InputDevice.SOURCE_JOYSTICK))axes.add(range.getAxis());
            plan=new UnifiedPad(d.getVendorId(),d.getProductId(),d.getControllerNumber(),d.getName(),keys,axes);
        }
        if(!WRITING.compareAndSet(false,true))return;
        refresh();
        new Thread(()->{
            String[] result={"连接中断，未确认结果。请检查无线调试和按键备份"};
            try{
                String error=ControlConnection.use(getApplicationContext(),6,()->!isFinishing()&&!isDestroyed(),
                        (client,port)->client.runDisplayOperation(port,shell->{
                            try{result[0]=PadFiles.sync(shell,backup,plan,undo);}
                            catch(PadFiles.Problem expected){result[0]=expected.getMessage();}
                        }));
                if(error!=null)result[0]="请先在悦伴完成无线调试配对并开启无线调试";
            }catch(Exception ignored){
                // Do not retry a write after a dropped acknowledgment.
            }finally{
                WRITING.set(false);
                runOnUiThread(()->finishSync(result[0]));
            }
        },"YuebanPad").start();
    }
    private void finishSync(String message){
        if(isDestroyed() || isFinishing())return;
        status.setText(message);refresh();
        String pkg=message.startsWith("Eden ")? "dev.eden.eden_emulator":
                message.startsWith("RetroArch 仍")?"com.retroarch.aarch64":null;
        AlertDialog.Builder info=SettingsUi.dialog(this).setTitle("统一手柄").setMessage(message).setPositiveButton("知道了",null);
        if(pkg!=null)info.setNeutralButton("应用信息",(d,i)->{
            try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+pkg)));}
            catch(ActivityNotFoundException ignored){}
        });
        info.show();
    }
}
