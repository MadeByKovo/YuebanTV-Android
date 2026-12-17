package local.yueban.independent;
/** Stable stored choices; no device identifiers or pairing credentials are persisted. */
final class DefaultAudioPolicy {
 static final String[] LABELS={"自动选择（蓝牙 → HDMI → 手机）","手机扬声器","电视 / 显示器 HDMI","蓝牙音箱 / 耳机"};
 static void validate(int mode){if(mode<0||mode>3)throw new IllegalArgumentException("未知声音输出");}
 static int priority(int type){return matches(3,type)?3:matches(2,type)?2:matches(1,type)?1:0;}
 static boolean matches(int mode,int type){
  return mode==1&&type==2 || mode==2&&(type==9||type==10||type==29)
   || mode==3&&(type==8||type==23||type==26||type==27||type==30);
 }
}
