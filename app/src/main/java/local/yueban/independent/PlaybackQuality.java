package local.yueban.independent;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import java.util.Locale;

/** Reports selected stream metadata, never filename guesses or display capability as source HDR. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class PlaybackQuality {
 static String describe(Format f) {
  if(f==null)return "视频参数读取中，开始播放后再查看。";
  String dimensions=f.width>0&&f.height>0?f.width+" × "+f.height:"未提供";
  String fps=f.frameRate>0?String.format(Locale.ROOT,"%.3f",f.frameRate).replaceAll("0+$", "").replaceAll("\\.$", "")+" 帧/秒":"未提供";
  String dynamic="未提供";
  if(f.colorInfo!=null){int t=f.colorInfo.colorTransfer;if(t==C.COLOR_TRANSFER_ST2084)dynamic="HDR · PQ";else if(t==C.COLOR_TRANSFER_HLG)dynamic="HDR · HLG";else if(t==C.COLOR_TRANSFER_SDR)dynamic="SDR";}
  if("video/dolby-vision".equals(f.sampleMimeType))dynamic="杜比视界视频流";
  String codec=f.sampleMimeType==null?"未提供":f.sampleMimeType.replace("video/", "");
  String rate=f.averageBitrate>0?String.format(Locale.ROOT,"%.2f Mbps（视频流标称）",f.averageBitrate/1000000.0):"未提供";
  return "分辨率："+dimensions+"\n帧率："+fps+"\n动态范围："+dynamic+"\n编码："+codec+"\n平均码率："+rate;
 }
}
