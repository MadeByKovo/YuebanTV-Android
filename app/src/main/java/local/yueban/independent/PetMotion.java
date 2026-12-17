package local.yueban.independent;

import java.util.Random;

/** Allocation-free timeline. Sparse incompatible art is NEVER dissolved into ghost anatomy. */
final class PetMotion {
 enum Phase { ENTER, LOOP, EXIT }
 final PetDefinition definition;
 final int[] frames=new int[8];
 final float[] weights=new float[8];
 final boolean[] flips=new boolean[8];
 int count;
 float position,bounce,breath;
 boolean mirrored;
 Phase phase=Phase.LOOP;
 PetStateMachine.State active=PetStateMachine.State.IDLE;
 private PetStateMachine.State observed,pending;
 private long observedStarted,phaseStart,lastNow,deadline,pendingEnd,pendingDuration,phaseDuration,blinkAt,blinkUntil;
 private float walkFrom,walkTo;
 private int walkCycles,exitStartFrame,happyVariant;
 private boolean initialized,turnPending;
 private final Random random;
 PetMotion(){this(PetDefinition.loadDefault(),new Random());}
 PetMotion(PetDefinition definition,Random random){this.definition=definition;this.random=random;}

 void sample(PetStateMachine.State requested,long started,long duration,long now,float lane) {
  if(!initialized){initialized=true;phaseStart=lastNow=now;setSingle(definition.clip(active).loop[0]);scheduleBlink(now);}
  now=Math.max(lastNow,now);lastNow=now;
  // Latest request is bounded to one slot. Repeated OK cannot restart an in-flight pose.
  if(requested!=observed||started!=observedStarted){
   observed=requested;observedStarted=started;
   if(requested!=active){
    if(pending==null||definition.clip(requested).priority>=definition.clip(pending).priority){pending=requested;pendingDuration=duration;pendingEnd=now+Math.max(800,duration-Math.max(0,now-started));}
   } else if(phase==Phase.EXIT){pending=requested;pendingDuration=duration;pendingEnd=now+Math.max(800,duration);}
   else if(pending!=null&&definition.clip(pending).priority<=definition.clip(requested).priority)pending=null;
  }
  PetDefinition.Clip clip=definition.clip(active);
  if(phase==Phase.ENTER&&now-phaseStart>=phaseDuration){
   phase=Phase.LOOP;phaseStart+=phaseDuration;
   if(turnPending){mirrored=!mirrored;turnPending=false;}
   if(active==PetStateMachine.State.WALK)setupWalk(lane);
  }
  if(phase==Phase.EXIT&&now-phaseStart>=phaseDuration){
   PetStateMachine.State next=pending==null?PetStateMachine.State.IDLE:pending;
   // A manual interaction owns its playback budget only once it actually begins.
   // Waiting for a planted walk exit must not eat the touch/eat/play loop.
   long durationNext=pending==null?5000:isInteraction(pending)?Math.max(800,pendingDuration):Math.max(800,pendingEnd-now);pending=null;
   begin(next,now,durationNext,lane);clip=definition.clip(active);
  }
  // A low-priority rest target may have arrived behind a manual request. Reconcile
  // it after consuming that request, without replaying completed manual actions.
  if(phase==Phase.LOOP&&pending==null&&observed!=active&&(observed==PetStateMachine.State.IDLE||observed==PetStateMachine.State.SLEEP)){pending=observed;pendingEnd=now+5000;}
  // Complete timed actions even if a lower-priority IDLE request arrived while queued.
  if(phase==Phase.LOOP&&pending==null&&active!=PetStateMachine.State.IDLE&&active!=PetStateMachine.State.SLEEP&&now>=deadline){pending=PetStateMachine.State.IDLE;pendingEnd=now+5000;}
  if(phase==Phase.LOOP&&pending!=null){
   // Walking completes its deceleration; interactions can yield at a key boundary.
   boolean ready=active==PetStateMachine.State.WALK?now>=deadline:
     (clip.interruptible&&definition.clip(pending).priority>=clip.priority)||now>=deadline;
   if(ready){if(active==PetStateMachine.State.WALK){position=walkTo;setSingle(clip.loop[0]);}phase=Phase.EXIT;phaseStart=now;exitStartFrame=frames[0];phaseDuration=(clip.exit.length+1L)*clip.keyMs;}
  }
  breath=(float)Math.sin(now/1700.0)*.003f;bounce=0;
  if(phase==Phase.ENTER){
   int index=Math.min(clip.enter.length-1,(int)((now-phaseStart)/clip.keyMs));
   setSingle(index<0?clip.loop[0]:clip.enter[index]);return;
  }
  if(phase==Phase.EXIT){
   int index=(int)((now-phaseStart)/clip.keyMs)-1;
   setSingle(index<0?exitStartFrame:clip.exit[Math.min(index,clip.exit.length-1)]);return;
  }
  long elapsed=now-phaseStart;
  if(active==PetStateMachine.State.WALK){
   float u=clamp((now-phaseStart)/(float)Math.max(1,deadline-phaseStart));
   float progress=ease(u);position=walkFrom+(walkTo-walkFrom)*progress;
   // Whole cycles end on the same planted pose. No free-running feet at zero travel.
   int index=(int)Math.floor(progress*walkCycles*clip.loop.length);
   setSingle(clip.loop[index%clip.loop.length]);
   // A whole-sprite bounce would lift planted paws: keep ground fixed with this art.
  } else if(active==PetStateMachine.State.IDLE){
   if(blinkUntil>0&&now>=blinkUntil){blinkUntil=0;scheduleBlink(now);}
   if(now>=blinkAt&&blinkUntil==0)blinkUntil=now+160;
   setSingle(blinkUntil>0?definition.blinkClosed:definition.blinkOpen);
  } else if(active==PetStateMachine.State.SLEEP){setSingle(clip.loop[0]);}
  else if(active==PetStateMachine.State.HAPPY){
   // Variation changes timing/order only, never face geometry or identity.
   int index=(int)(elapsed/(clip.keyMs+happyVariant*80))%clip.loop.length;
   setSingle(clip.loop[(index+happyVariant)%clip.loop.length]);
  } else setSingle(clip.loop[(int)(elapsed/clip.keyMs)%clip.loop.length]);
 }
 private void begin(PetStateMachine.State next,long now,long duration,float lane){
  active=next;phaseStart=now;PetDefinition.Clip clip=definition.clip(active);
  phase=clip.enter.length==0?Phase.LOOP:Phase.ENTER;phaseDuration=(long)clip.enter.length*clip.keyMs;
  happyVariant=active==PetStateMachine.State.HAPPY?random.nextInt(2):0;
  long loopMinimum=isInteraction(active)?(long)clip.loop.length*(clip.keyMs+happyVariant*80):800;
  deadline=now+phaseDuration+Math.max(loopMinimum,duration-phaseDuration);
  // A real turn clip is still missing. Change facing only while stationary, never in gait.
  turnPending=active==PetStateMachine.State.WALK&&lane>.01f&&((position<=-.65f)!=mirrored);
  if(active==PetStateMachine.State.WALK&&phase==Phase.LOOP){if(turnPending){mirrored=!mirrored;turnPending=false;}setupWalk(lane);}
  if(active==PetStateMachine.State.IDLE)scheduleBlink(now);
 }
 private void setupWalk(float lane){
  walkFrom=position;walkTo=position<=-.65f?.85f:-.85f;
  if(lane<=.01f)walkTo=position;
  float distance=Math.abs(walkTo-walkFrom)*Math.max(0,lane)/2;
  walkCycles=distance<.0001f?0:Math.max(1,Math.round(distance/definition.stride));
 }
 private void scheduleBlink(long now){blinkUntil=0;blinkAt=now+3600+random.nextInt(3600);}
 boolean needsFastUpdates(PetStateMachine.State next,long started,long now){
  return next!=observed||started!=observedStarted||pending!=null||phase!=Phase.LOOP
    ||active!=PetStateMachine.State.IDLE&&active!=PetStateMachine.State.SLEEP&&!(active==PetStateMachine.State.WALK&&now>=deadline)
    ||active==PetStateMachine.State.IDLE&&now>=blinkAt-200;
 }
 boolean hasBakedProp(){return definition.frames[frames[0]].bakedProp;}
 private static boolean isInteraction(PetStateMachine.State state){return state==PetStateMachine.State.HAPPY||state==PetStateMachine.State.EAT||state==PetStateMachine.State.PLAY;}
 private void setSingle(int frame){count=1;frames[0]=frame;weights[0]=1;flips[0]=mirrored;}
 private static float clamp(float t){return Math.max(0,Math.min(1,t));}
 private static float ease(float t){t=clamp(t);return t*t*t*(t*(t*6-15)+10);}
}
