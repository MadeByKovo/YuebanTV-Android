package local.yueban.independent;

import android.view.KeyEvent;

/** Playback shortcuts only; callers leave dialog navigation to the dialog window. */
final class PlayerRemoteKeys {
 enum Action { PASS, CONSUME, TOGGLE, PLAY, PAUSE, SEEK_BACK, SEEK_FORWARD, EPISODES, MORE, BACK }
 private long lastSeekTime=Long.MIN_VALUE;private int lastSeekKey;private boolean backHeld,backLong;
 Action action(KeyEvent event){
  int key=RemoteKeys.normalize(event.getKeyCode(),false);Action action;
  if(key==KeyEvent.KEYCODE_BACK){
   if(event.getAction()==KeyEvent.ACTION_DOWN){if(event.getRepeatCount()==0){backHeld=true;backLong=false;}else backLong=true;return Action.CONSUME;}
   if(event.getAction()==KeyEvent.ACTION_UP){boolean activate=backHeld&&!backLong&&!event.isCanceled()&&event.getEventTime()-event.getDownTime()<1400;backHeld=false;backLong=false;return activate?Action.BACK:Action.CONSUME;}
   return Action.CONSUME;
  }
  switch(key){
   case KeyEvent.KEYCODE_DPAD_CENTER:case KeyEvent.KEYCODE_ENTER:case KeyEvent.KEYCODE_NUMPAD_ENTER:case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:action=Action.TOGGLE;break;
   case KeyEvent.KEYCODE_MEDIA_PLAY:action=Action.PLAY;break;
   case KeyEvent.KEYCODE_MEDIA_PAUSE:action=Action.PAUSE;break;
   case KeyEvent.KEYCODE_DPAD_LEFT:case KeyEvent.KEYCODE_MEDIA_REWIND:action=Action.SEEK_BACK;break;
   case KeyEvent.KEYCODE_DPAD_RIGHT:case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:action=Action.SEEK_FORWARD;break;
   case KeyEvent.KEYCODE_DPAD_DOWN:action=Action.EPISODES;break;
   case KeyEvent.KEYCODE_DPAD_UP:case KeyEvent.KEYCODE_MENU:action=Action.MORE;break;
   case KeyEvent.KEYCODE_BACK:case KeyEvent.KEYCODE_ESCAPE:action=Action.BACK;break;
   default:return Action.PASS;
  }
  if(event.getAction()!=KeyEvent.ACTION_DOWN)return Action.CONSUME;
  boolean seek=action==Action.SEEK_BACK||action==Action.SEEK_FORWARD;
  if(event.getRepeatCount()>0){
   if(!seek)return Action.CONSUME;
   if(lastSeekKey==key&&lastSeekTime!=Long.MIN_VALUE&&event.getEventTime()-lastSeekTime<250)return Action.CONSUME;
  }
  if(seek){lastSeekKey=key;lastSeekTime=event.getEventTime();}
  return action;
 }
 static long seekPosition(long position,long delta,long duration){
  long target=Math.max(0,position)+delta;target=Math.max(0,target);
  return duration>0?Math.min(duration,target):target;
 }
 static float validSpeed(float speed){for(float value:new float[]{.5f,.75f,1f,1.25f,1.5f,2f})if(value==speed)return speed;return 1f;}
}
