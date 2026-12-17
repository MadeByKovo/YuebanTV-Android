package local.yueban.independent;
import android.media.AudioManager;
import android.os.SystemClock;
import android.view.KeyEvent;
/** Device-wide native media controls. Never enqueue shell commands or recover permissions. */
final class LocalMediaButtons {
 static String execute(AudioManager audio,String command){
  if(!"UP".equals(command)&&!"DOWN".equals(command)&&!"PLAY".equals(command))throw new IllegalArgumentException("Unknown media action");
  if(audio==null)return "系统媒体服务暂不可用，请稍后重试";
  try{
   if("PLAY".equals(command)){long now=SystemClock.uptimeMillis();audio.dispatchMediaKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,0));audio.dispatchMediaKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,0));return "已发送播放／暂停，请核对当前播放器；没有媒体会话时可能无响应。";}
   if(audio.isVolumeFixed())return "当前输出使用固定音量，请在输出设备上调节";
   audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,"UP".equals(command)?AudioManager.ADJUST_RAISE:AudioManager.ADJUST_LOWER,0);
   return "媒体音量："+audio.getStreamVolume(AudioManager.STREAM_MUSIC)+" / "+audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
  }catch(RuntimeException e){return "系统未能完成媒体操作，请核对状态后重试";}
 }
}
