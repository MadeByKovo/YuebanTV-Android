package local.yueban.independent;
import java.util.Random;
/** Monotonic time only; one action owns the animation at a time. */
final class PetStateMachine {
 enum State { IDLE, LOOK, SLEEP, HAPPY, WALK, EAT, PLAY }
 private final Random random;
 State state=State.IDLE;
 long started,lastInput,next,lockedUntil;
 PetStateMachine(long now,Random random){this.random=random;started=lastInput=now;next=now+9000;}
 void action(State s,long now){lastInput=now;if(state==s&&now<lockedUntil)return;state=s;started=now;next=s==State.SLEEP?Long.MAX_VALUE:now+(s==State.EAT||s==State.PLAY?5000:3500);lockedUntil=s==State.SLEEP?0:next;lastInput=now;}
 void input(long now){lastInput=now;if(state==State.SLEEP){change(State.LOOK,now,4000);}else if(now>=lockedUntil&&now-started>8000&&random.nextInt(5)==0)change(State.LOOK,now,3500);}
 void homeEntered(long now){state=State.IDLE;started=lastInput=now;lockedUntil=0;next=now+9000+random.nextInt(4000);}
 private void change(State s,long now,long duration){state=s;started=now;next=now+duration;}
 void tick(long now,int frequency){
  if(now<lockedUntil)return;
  if(now-lastInput> (frequency==0?45000:120000)){if(state!=State.SLEEP)change(State.SLEEP,now,60000);return;}
  if(now<next)return;
  if(state!=State.IDLE){change(State.IDLE,now,(frequency==0?18000:frequency==1?10000:6000)+random.nextInt(4000));return;}
  if(now-lastInput>30000){change(State.IDLE,now,10000);return;}
  int choice=random.nextInt(frequency==0?6:3);
  change(choice==0?State.WALK:choice==1?State.LOOK:State.IDLE,now,choice==0?5000:4000);
 }
 long interval(){return state==State.IDLE||state==State.SLEEP?200:40;}
}
