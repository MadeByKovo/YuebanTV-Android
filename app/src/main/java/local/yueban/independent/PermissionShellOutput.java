package local.yueban.independent;
import java.io.IOException;
import java.util.regex.*;
/** A fixed command must supply its completion footer; EOF alone never means success. */
final class PermissionShellOutput {
 static final String FOOTER="YUEBAN_PERMISSION_EXIT:";
 static String command(String command){return command+"; echo "+FOOTER+"$?";}
 static String completed(String output)throws IOException{
  Matcher m=Pattern.compile("(?s)^(.*?)(?:^|\\r?\\n)"+FOOTER+"([0-9]+)\\r?\\n$").matcher(output);
  if(!m.matches())return null;
  if(!"0".equals(m.group(2)))throw new IOException("授权窗口指令未完成");
  return m.group(1);
 }
}
