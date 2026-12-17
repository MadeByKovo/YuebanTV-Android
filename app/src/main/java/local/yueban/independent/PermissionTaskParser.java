package local.yueban.independent;
import java.util.regex.*;
/** Fail-closed parser for am stack list; no caller-supplied task or command. */
final class PermissionTaskParser {
 static final String COMPONENT="moe.shizuku.privileged.api/moe.shizuku.manager.authorization.RequestPermissionActivity";
 private static final String BOUNDS="\\[-?[0-9]+,-?[0-9]+\\]\\[-?[0-9]+,-?[0-9]+\\]";
 private static final Pattern HEADER=Pattern.compile("RootTask id=([0-9]+) bounds="+BOUNDS+" displayId=([0-9]+) userId=([0-9]+)");
 private static final Pattern TASK=Pattern.compile("taskId=([0-9]+): "+Pattern.quote(COMPONENT)+" bounds="+BOUNDS+" userId=0 visible=true topActivity=ComponentInfo\\{"+Pattern.quote(COMPONENT)+"\\}");
 private static final String REQUESTER="local.coverpanel/local.coverpanel.SetupPermissionActivity";
 private static final Pattern REQUESTER_TASK=Pattern.compile("taskId=([0-9]+): (?:"+Pattern.quote(REQUESTER)+"|"+Pattern.quote("local.coverpanel/local.coverpanel.MainActivity")+"|"+Pattern.quote("local.yueban.independent/local.yueban.independent.HomeActivity")+") bounds="+BOUNDS+" userId=0 visible=true topActivity=ComponentInfo\\{"+Pattern.quote(REQUESTER)+"\\}");
 static int requesterRoot(String output,int display){return display==1?findRoot(output,display,REQUESTER_TASK):-1;}
 static boolean requesterVisible(String output,int display){return requesterRoot(output,display)>=0;}
 static int existingPromptRoot(String output,int display){return findRoot(output,display,Pattern.compile(TASK.pattern().replace("visible=true","visible=(?:true|false)")));}
 static int findRoot(String output,int display){return findRoot(output,display,TASK);}
 private static int findRoot(String output,int display,Pattern taskPattern){
  if(output==null||output.length()>65536||(display!=0&&display!=1))return -1;
  int result=-1;String[] blocks=output.split("(?m)(?=^RootTask )");
  for(String block:blocks){if(block.trim().isEmpty())continue;String[] lines=block.split("\\r?\\n");Matcher header=HEADER.matcher(lines[0]);if(!header.matches())return -1;
   int root=number(header.group(1)),screen=number(header.group(2)),user=number(header.group(3));if(root<0||screen<0||user<0)return -1;
   int tasks=0;String task=null;boolean unknown=false;
   for(int i=1;i<lines.length;i++){String line=lines[i].trim();if(line.isEmpty()||line.startsWith("configuration={")&&line.endsWith("}"))continue;if(line.startsWith("taskId=")){tasks++;task=line;}else unknown=true;}
   if(screen!=display||user!=0||tasks!=1||unknown)continue;
   Matcher match=taskPattern.matcher(task);if(!match.matches()||number(match.group(1))<0)continue;
   if(result!=-1)return -1; // Ambiguous multiple consent roots: never choose one arbitrarily.
   result=root;
  }
  return result;
 }
 private static int number(String value){try{int number=Integer.parseInt(value);return number>=0&&Integer.toString(number).equals(value)?number:-1;}catch(NumberFormatException e){return -1;}}
}
