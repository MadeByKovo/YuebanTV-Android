package local.yueban.independent;
import android.app.*;
import android.graphics.Rect;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.Random;
final class FlipPetController {
 final Activity activity;final PetSettingsRepository settings;final PetStateMachine machine;
 final Handler handler=new Handler(Looper.getMainLooper());PetRenderer renderer;FrameLayout root;View area;boolean running;
 private final ViewTreeObserver.OnGlobalLayoutListener layout=this::place;
 private final ViewTreeObserver.OnScrollChangedListener scroll=this::place;
 private PetInteractionController interaction;
 private PetMotion rebuildingMotion;
 private FeatureRuntime.Use use;
 // Same-page data refresh is not user activity and must not wake a sleeping pet.
 void beforeRender(boolean home){PetMotion previous=home&&running&&renderer!=null?renderer.motion:null;detach();rebuildingMotion=previous;}
 FlipPetController(Activity a){activity=a;settings=new PetSettingsRepository(a);machine=new PetStateMachine(SystemClock.uptimeMillis(),new Random());}
 private final Runnable tick=new Runnable(){public void run(){if(!running||renderer==null)return;try{if(!settings.enabled()||renderer.failed){detach();return;}long now=SystemClock.uptimeMillis();machine.tick(now,settings.frequency());renderer.now=now;if(renderer.getVisibility()==View.VISIBLE)renderer.invalidate();handler.postDelayed(this,renderer.getVisibility()==View.VISIBLE?renderer.interval():1000);}catch(RuntimeException e){android.util.Log.e("FlipPet","Pet stopped",e);detach();}}};
 void attach(FrameLayout host,boolean active){PetMotion previous=rebuildingMotion;detach();try{if(!active || !settings.enabled())return;root=host;area=host.findViewWithTag("flippet:safe-area");if(area==null){root=null;return;}use=FeatureRuntime.get(activity).acquire(FeatureRuntime.Feature.PET,this::release);
 if(use==null){release();return;}
 if(previous==null)machine.homeEntered(SystemClock.uptimeMillis());renderer=new PetRenderer(activity,machine,previous);host.addView(renderer,new FrameLayout.LayoutParams(1,1));host.getViewTreeObserver().addOnGlobalLayoutListener(layout);host.getViewTreeObserver().addOnScrollChangedListener(scroll);running=active;place();if(running)handler.post(tick);}catch(RuntimeException e){android.util.Log.e("FlipPet","Attach failed",e);detach();}}
 void place(){if(root==null||renderer==null)return;try{Rect r=PetSafeAreaManager.find(root,area,settings.position());renderer.setVisibility(r.isEmpty()?View.INVISIBLE:View.VISIBLE);if(r.isEmpty())return;FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)renderer.getLayoutParams();if(lp.width!=r.width()||lp.height!=r.height()||lp.leftMargin!=r.left||lp.topMargin!=r.top){lp.width=r.width();lp.height=r.height();lp.leftMargin=r.left;lp.topMargin=r.top;renderer.setLayoutParams(lp);}}catch(RuntimeException e){android.util.Log.e("FlipPet","Safe area failed",e);detach();}}
 void input(){if(running)machine.input(SystemClock.uptimeMillis());}
 void interact(){try{if(renderer==null||renderer.getVisibility()!=View.VISIBLE||!settings.enabled()){Toast.makeText(activity,"请开启宠物并回到首页顶部；当前空间不足时会隐藏",Toast.LENGTH_SHORT).show();return;}if(interaction==null)interaction=new PetInteractionController(activity,this);interaction.show();}catch(RuntimeException e){android.util.Log.e("FlipPet","Interaction stopped",e);detach();}}
 void action(PetStateMachine.State s){try{machine.action(s,SystemClock.uptimeMillis());if(settings.sound()&&renderer!=null)renderer.playSoundEffect(SoundEffectConstants.CLICK);}catch(RuntimeException e){android.util.Log.e("FlipPet","Action stopped",e);detach();}}
 void detach(){if(use!=null)use.close();else release();}
 private void release(){use=null;rebuildingMotion=null;running=false;handler.removeCallbacksAndMessages(null);if(interaction!=null){interaction.close();interaction=null;}if(root!=null){ViewTreeObserver o=root.getViewTreeObserver();if(o.isAlive()){o.removeOnGlobalLayoutListener(layout);o.removeOnScrollChangedListener(scroll);}if(renderer!=null){root.removeView(renderer);renderer.release();}}renderer=null;root=null;area=null;}
}
