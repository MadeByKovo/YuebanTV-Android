package local.yueban.independent;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Immutable, validated art/timeline data. No Android dependencies or bitmap ownership. */
final class PetDefinition {
 static final class Frame {
  final float anchorX,anchorY,groundY,bodyCenterX,bodyCenterY;
  final boolean bakedProp;
  Frame(String text) {
   String[] v=text.split(",");if(v.length!=6)throw new IllegalArgumentException("Frame requires 6 fields");
   anchorX=unit(v[0]);anchorY=unit(v[1]);groundY=unit(v[2]);bodyCenterX=unit(v[3]);bodyCenterY=unit(v[4]);
   bakedProp=Boolean.parseBoolean(v[5]);
  }
 }
 static final class Clip {
  final int[] enter,loop,exit;
  final int keyMs,priority;
  final boolean interruptible;
  Clip(Properties p,String name,int count) {
   enter=indices(p.getProperty(name+".enter",""),count);
   loop=indices(required(p,name+".loop"),count);
   exit=indices(p.getProperty(name+".exit",""),count);
   keyMs=Integer.parseInt(required(p,name+".keyMs"));
   priority=Integer.parseInt(required(p,name+".priority"));
   interruptible=Boolean.parseBoolean(required(p,name+".interruptible"));
   if(loop.length==0||keyMs<40||keyMs>2000||priority<0||priority>10)throw new IllegalArgumentException("Invalid clip "+name);
  }
 }
 final Frame[] frames;
 final Clip[] clips=new Clip[PetStateMachine.State.values().length];
 final float stride;
 final int blinkOpen,blinkClosed;
 PetDefinition(InputStream input) throws IOException {
  if(input==null)throw new IOException("Pet definition missing");
  Properties p=new Properties();try(InputStream stream=input){p.load(stream);}
  if(!"1".equals(p.getProperty("schema")))throw new IllegalArgumentException("Unsupported pet schema");
  int count=Integer.parseInt(required(p,"frameCount"));if(count!=32)throw new IllegalArgumentException("Current renderer requires two 4x4 atlases");
  frames=new Frame[count];for(int i=0;i<count;i++)frames[i]=new Frame(required(p,"frame."+i));
  for(PetStateMachine.State state:PetStateMachine.State.values())clips[state.ordinal()]=new Clip(p,state.name(),count);
  stride=unit(required(p,"walk.stride"));if(stride<.05f)throw new IllegalArgumentException("Invalid stride");
  blinkOpen=Integer.parseInt(required(p,"blink.open"));blinkClosed=Integer.parseInt(required(p,"blink.closed"));
  if(blinkOpen<0||blinkClosed<0||blinkOpen>=count||blinkClosed>=count)throw new IllegalArgumentException("Invalid blink");
 }
 static PetDefinition loadDefault(){
  try{return new PetDefinition(PetDefinition.class.getResourceAsStream("/flippet/fawn-v4.properties"));}
  catch(IOException error){throw new IllegalStateException("Pet definition unavailable",error);}
 }
 Clip clip(PetStateMachine.State state){return clips[state.ordinal()];}
 private static String required(Properties p,String key){String value=p.getProperty(key);if(value==null)throw new IllegalArgumentException("Missing "+key);return value;}
 private static float unit(String text){float value=Float.parseFloat(text);if(!Float.isFinite(value)||value<0||value>1)throw new IllegalArgumentException("Invalid coordinate "+text);return value;}
 private static int[] indices(String text,int count){
  if(text.trim().isEmpty())return new int[0];String[] values=text.split(",");int[] result=new int[values.length];
  if(result.length>64)throw new IllegalArgumentException("Clip too long");
  for(int i=0;i<result.length;i++){result[i]=Integer.parseInt(values[i].trim());if(result[i]<0||result[i]>=count)throw new IllegalArgumentException("Frame out of range");}return result;
 }
}
