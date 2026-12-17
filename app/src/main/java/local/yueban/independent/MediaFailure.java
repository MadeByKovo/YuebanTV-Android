package local.yueban.independent;
import java.io.*;
import java.net.*;
import java.util.Locale;
final class MediaFailure {
 static final class LoginRequired extends IOException {LoginRequired(){super("夸克登录已失效，请在影片来源中重新登录媒体源");}}
 static final class Missing extends IOException {Missing(){super("影片已移动或不存在，请重新同步片单或选择其他影片");}}
 static IOException response(int status,String body){String lower=body.toLowerCase(Locale.ROOT);if(status==401||status==403||lower.contains("token")||lower.contains("未登录")||lower.contains("登录失效"))return new LoginRequired();if(status==404)return new Missing();return new IOException("媒体源返回异常，请检查连接后重试（"+status+"）");}
 static String local(Throwable e){for(Throwable c=e;c!=null;c=c.getCause())if(c instanceof SecurityException)return "文件夹读取权限已失效，请在影片来源中重新授权同一文件夹。";for(Throwable c=e;c!=null;c=c.getCause())if(c instanceof FileNotFoundException)return "影片或存储设备不可用，请连接原 U 盘；若文件已移动，请重新扫描。";return "本地影片暂不可读，请检查存储连接和文件格式；原片单与进度已保留。";}
 static String cloud(Throwable e){for(Throwable c=e;c!=null;c=c.getCause()){if(c instanceof LoginRequired||c instanceof Missing)return c.getMessage();if(c instanceof LocalMediaService.Offline||c instanceof ConnectException)return "媒体后台未响应，请恢复影音服务后重试。";if(c instanceof SocketTimeoutException||c instanceof UnknownHostException)return "网络连接超时或不可用，请检查网络后重试。";}return "暂时无法读取影片，请在影片来源中检查夸克连接；片单和进度已保留。";}
}
