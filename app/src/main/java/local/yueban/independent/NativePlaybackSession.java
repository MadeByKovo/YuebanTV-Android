package local.yueban.independent;

import android.content.Context;
import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import androidx.media3.common.Player;

/** Standard media controls for the existing player; owns neither playback nor audio focus. */
final class NativePlaybackSession implements AutoCloseable {
 final MediaSession session;
 final Player player;
 final Runnable beforeControl;
 final String title;
 boolean closed,prepared;
 final Player.Listener listener=new Player.Listener(){
  @Override public void onEvents(Player p,Player.Events events){refresh();}
 };
 final MediaSession.Callback callback=new MediaSession.Callback(){
  @Override public void onPlay(){play();}
  @Override public void onPause(){pause();}
  @Override public boolean onMediaButtonEvent(Intent intent){
   if(intent==null||!Intent.ACTION_MEDIA_BUTTON.equals(intent.getAction()))return false;
   KeyEvent event=intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
   if(event==null)return false;
   int key=event.getKeyCode();
   if(key!=KeyEvent.KEYCODE_MEDIA_PLAY&&key!=KeyEvent.KEYCODE_MEDIA_PAUSE&&key!=KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE&&key!=KeyEvent.KEYCODE_HEADSETHOOK)return false;
   // One action per press, never a second toggle on UP or an auto-repeat.
   if(available()&&event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0&&!event.isCanceled()){
    if(key==KeyEvent.KEYCODE_MEDIA_PLAY)play();
    else if(key==KeyEvent.KEYCODE_MEDIA_PAUSE)pause();
    else if(player.getPlayWhenReady()&&player.getPlaybackState()!=Player.STATE_ENDED)pause();else play();
   }
   return true;
  }
 };
 NativePlaybackSession(Context context,Player player,String title,Runnable beforeControl){
  this.player=player;this.title=title;this.beforeControl=beforeControl;
  session=new MediaSession(context,"YuebanPlayback");
  try{
   session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS|MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
   session.setCallback(callback,new Handler(Looper.getMainLooper()));
   player.addListener(listener);refresh();
  }catch(RuntimeException failure){close();throw failure;}
 }
 boolean available(){return !closed&&prepared&&player.getPlaybackState()!=Player.STATE_IDLE&&player.getPlayerError()==null;}
 void play(){if(!available())return;beforeControl.run();if(player.getPlaybackState()==Player.STATE_ENDED)player.seekTo(0);player.play();refresh();}
 void pause(){if(!available())return;beforeControl.run();player.pause();refresh();}
 void refresh(){
  if(closed)return;
  int state=player.getPlaybackState();if(state==Player.STATE_READY)prepared=true;
  if(state==Player.STATE_IDLE||player.getPlayerError()!=null)prepared=false;
  boolean available=available();
  int published=!available?PlaybackState.STATE_NONE:state==Player.STATE_ENDED?PlaybackState.STATE_STOPPED:state==Player.STATE_BUFFERING?PlaybackState.STATE_BUFFERING:player.isPlaying()?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED;
  long actions=available?PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE:0;
  session.setPlaybackState(new PlaybackState.Builder().setActions(actions)
   .setState(published,Math.max(0,player.getCurrentPosition()),player.isPlaying()?player.getPlaybackParameters().speed:0f,SystemClock.elapsedRealtime()).build());
  MediaMetadata.Builder metadata=new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title);
  if(player.getDuration()>0)metadata.putLong(MediaMetadata.METADATA_KEY_DURATION,player.getDuration());
  session.setMetadata(metadata.build());session.setActive(available);
 }
 @Override public void close(){
  if(closed)return;closed=true;
  // Attempt every cleanup step even if a partly initialized player/session rejects one.
  try{player.removeListener(listener);}catch(RuntimeException ignored){}
  try{session.setActive(false);}catch(RuntimeException ignored){}
  try{session.setCallback(null);}catch(RuntimeException ignored){}
  try{session.release();}catch(RuntimeException ignored){}
 }
}
