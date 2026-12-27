package local.yueban.independent;
import android.app.*;
import android.graphics.Color;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
final class PetInteractionController {
 private final Activity activity;private final FlipPetController pet;private AlertDialog dialog;private View previous;
 private final Button[] buttons=new Button[4];private int selected;
 PetInteractionController(Activity a,FlipPetController pet){activity=a;this.pet=pet;}
 private int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
 void show(){if(dialog!=null)return;previous=activity.getCurrentFocus();selected=0;
  LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(12),dp(8),dp(12),dp(8));
  TextView title=new TextView(activity);title.setText(R.string.flippet_interaction_title);title.setTextColor(0xFFCED9E2);title.setTextSize(13);panel.addView(title);
  LinearLayout row=new LinearLayout(activity);panel.addView(row);String[] labels={"抚摸","投喂","玩耍","返回"};
  for(int i=0;i<4;i++){final int index=i;Button b=new Button(activity);buttons[i]=b;b.setText(labels[i]);b.setTextSize(14);b.setTextColor(Color.WHITE);b.setTag("pet:action:"+i);b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(0,0,0,0);b.setFocusableInTouchMode(true);
   StateListDrawable states=new StateListDrawable();GradientDrawable focused=new GradientDrawable();focused.setColor(0xFF47647A);focused.setCornerRadius(dp(10));focused.setStroke(dp(2),0xFFE5F3FF);states.addState(new int[]{android.R.attr.state_focused},focused);GradientDrawable idle=new GradientDrawable();idle.setColor(0xFF263240);idle.setCornerRadius(dp(10));states.addState(new int[]{},idle);b.setBackground(states);
   b.setOnFocusChangeListener((v,has)->{if(has)selected=index;});b.setOnClickListener(v->{selected=index;if(index==3){if(dialog!=null)dialog.dismiss();}else pet.action(new PetStateMachine.State[]{PetStateMachine.State.HAPPY,PetStateMachine.State.EAT,PetStateMachine.State.PLAY}[index]);});
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);lp.setMargins(dp(3),dp(6),dp(3),0);row.addView(b,lp);
  }
  boolean tv=TvSettingsPopup.enabled(activity);
  dialog=RemoteInput.dialog(activity).setView(panel).create();
  if(tv){
   dialog.create();
   Window w=dialog.getWindow();
   ((ViewGroup)panel.getParent()).removeView(panel);
   ViewGroup parent=dialog.findViewById(android.R.id.content);
   parent.removeAllViews();parent.addView(panel,-1,-2);
   TvSettingsPopup.panel(activity,w,panel);
   w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
   w.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
   w.setDimAmount(0);
   int width=ResponsiveLayout.from(activity).availableWidthPx;
   w.setLayout(Math.min(width-dp(24),dp(480)),WindowManager.LayoutParams.WRAP_CONTENT);
   WindowManager.LayoutParams lp=w.getAttributes();lp.y=dp(24);w.setAttributes(lp);
  }
  dialog.setOnDismissListener(d->{dialog=null;if(previous!=null&&previous.isAttachedToWindow())previous.requestFocus();previous=null;});
  // Local dialog-only mapping. The Activity's ordinary navigation is never intercepted.
  dialog.setOnKeyListener((d,key,event)->{int k=RemoteKeys.normalize(key,false);
   if(k==KeyEvent.KEYCODE_BACK){if(event.getAction()==KeyEvent.ACTION_UP&&!event.isCanceled())d.cancel();return true;}
   if(k==KeyEvent.KEYCODE_DPAD_CENTER){if(event.getAction()==KeyEvent.ACTION_UP&&!event.isCanceled())buttons[selected].performClick();return true;}
   if(k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_UP||k==KeyEvent.KEYCODE_DPAD_RIGHT||k==KeyEvent.KEYCODE_DPAD_DOWN){if(event.getAction()==KeyEvent.ACTION_DOWN){int delta=k==KeyEvent.KEYCODE_DPAD_LEFT||k==KeyEvent.KEYCODE_DPAD_UP?-1:1;selected=Math.max(0,Math.min(3,selected+delta));buttons[selected].requestFocus();}return true;}return false;});
  dialog.show();if(tv){buttons[0].requestFocusFromTouch();return;}Window w=dialog.getWindow();w.setDimAmount(0);w.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
  int width=pet.root==null?activity.getResources().getDisplayMetrics().widthPixels:pet.root.getWidth();w.setLayout(Math.min(width,dp(480)),WindowManager.LayoutParams.WRAP_CONTENT);w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xF018222E));
  buttons[0].requestFocus();
 }
 void close(){if(dialog!=null)dialog.dismiss();}
}
