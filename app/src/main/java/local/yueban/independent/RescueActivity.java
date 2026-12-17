package local.yueban.independent;
import android.app.*;import android.content.*;import android.os.*;import android.view.*;import android.widget.*;
/** Minimal escape surface in :rescue, never calls the controller or app providers. */
public final class RescueActivity extends Activity {
 static void launch(Context c,int screen,boolean rescue){
  Intent i=new Intent(c,rescue?RescueActivity.class:HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
  if(!rescue)i.putExtra("remote_action","home");
  try{ActivityOptions o=ActivityOptions.makeBasic();o.setLaunchDisplayId(screen);c.startActivity(i,o.toBundle());}
  catch(Exception e){try{c.startActivity(i);}catch(Exception ignored){}}
 }
 int dp(int value){return (int)(getResources().getDisplayMetrics().density*value+.5f);}
 android.graphics.drawable.GradientDrawable card(int fill,int stroke,int width){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(18));d.setStroke(dp(width),stroke);return d;}
 void button(LinearLayout root,String text,Runnable action){
  TextView b=new TextView(this);b.setText(text);b.setTextSize(20);b.setTextColor(0xffeef5fc);b.setGravity(Gravity.CENTER_VERTICAL);b.setPadding(dp(20),dp(16),dp(20),dp(16));b.setMinHeight(dp(64));b.setFocusable(true);b.setFocusableInTouchMode(true);
  android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
  states.addState(new int[]{android.R.attr.state_focused},card(0xff355667,0xffaae8df,3));states.addState(new int[]{android.R.attr.state_pressed},card(0xff355667,0xffaae8df,3));states.addState(new int[]{},card(0xff1a2a3a,0xff32495c,1));b.setBackground(states);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(12);root.addView(b,lp);b.setOnClickListener(v->action.run());
 }
 public void onCreate(Bundle state){super.onCreate(state);getWindow().addFlags(128);LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(28),dp(28),dp(28),dp(28));root.setBackgroundColor(0xff111d2d);ScrollView scroll=new ScrollView(this);scroll.addView(root);setContentView(scroll);TextView title=new TextView(this);title.setText("返回与救援");title.setTextSize(26);title.setTextColor(-1);root.addView(title);
 button(root,"返回悦伴",()->{launch(this,getWindowManager().getDefaultDisplay().getDisplayId(),false);finish();});
 button(root,"重启悦伴桌面",()->{for(ActivityManager.RunningAppProcessInfo p:getSystemService(ActivityManager.class).getRunningAppProcesses())if(p.uid==android.os.Process.myUid()&&p.processName.equals(getPackageName())&&p.pid!=android.os.Process.myPid())android.os.Process.killProcess(p.pid);new Handler().postDelayed(()->{launch(this,getWindowManager().getDefaultDisplay().getDisplayId(),false);finish();},300);});
 button(root,"恢复副屏控制",()->RecoveryEntry.open(this));
 button(root,"系统应用管理",()->startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_SETTINGS)));
 TextView tip=new TextView(this);tip.setText("遥控器长按返回约 1.5 秒可打开此页。\n重启桌面只重新打开悦伴，不关闭正在播放的应用。");tip.setTextColor(0xffc4d4e4);tip.setTextSize(16);tip.setPadding(0,dp(18),0,0);root.addView(tip);root.getChildAt(1).requestFocus();}
}
