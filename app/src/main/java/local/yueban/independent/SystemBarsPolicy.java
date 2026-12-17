package local.yueban.independent;

import java.util.Objects;

/** Fixed-key policy operations shared by the shell and recovery tests. */
final class SystemBarsPolicy {
 static final String HIDDEN="immersive.full=*";
 interface Store {String read() throws Exception;void write(String value) throws Exception;}
 static boolean enabled(String value){return HIDDEN.equals(value);}
 static void validate(String value){
  if(value==null)return;
  if(value.length()>4096)throw new IllegalArgumentException("系统栏设置过长");
  for(int i=0;i<value.length();i++)if(value.charAt(i)<32||value.charAt(i)==127)throw new IllegalArgumentException("系统栏设置格式异常");
 }
 static String change(Store store,String expected,String desired)throws Exception{
  validate(expected);validate(desired);
  if(!Objects.equals(expected,store.read()))throw new IllegalStateException("系统栏设置已在其他地方更改，请刷新后重试");
  store.write(desired);
  String actual=store.read();
  if(!Objects.equals(desired,actual))throw new IllegalStateException("系统未保留此次设置，原设置备份已保留");
  return actual;
 }
 static boolean needsBackup(boolean saved,String current){return !saved;}
 static boolean canRestore(String current,String original){return enabled(current)||Objects.equals(current,original);}
 // The paired localhost channel accepts only this setting. Refuse opaque or
 // multiline values before saving anything that could not be restored safely.
 static Store wireless(WirelessAdbClient.DisplayCommand shell){
  return new Store(){
   public String read()throws Exception{
    String value=shell.run("settings get global policy_control");
    if("null".equals(value))return null;
    checkPolicy(value);
    return value;
   }
   public void write(String value)throws Exception{
    checkPolicy(value);
    shell.run(value==null?"settings delete global policy_control"
        :"settings put global policy_control '"+value+"'");
   }
  };
 }
 private static void checkPolicy(String value){
  validate(value);
  if(value!=null&&!value.matches("[a-zA-Z0-9_.*=,:+@/-]*"))
   throw new IllegalStateException("无法识别原有系统栏设置，已保留原值");
 }
 private SystemBarsPolicy(){}
}
