package local.yueban.independent;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Single opaque character sprite; no saveLayer, no per-frame bitmap allocation. */
@android.annotation.SuppressLint("ViewConstructor")
final class PetRenderer extends View {
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
 private final Paint contactShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Rect source=new Rect();
 private final RectF destination=new RectF();
 private Bitmap atlas,motionAtlas;
 final PetMotion motion;
 private final PetPlacement placement;
 final PetStateMachine machine;
 long now,drawFrames;
 boolean failed;
 PetRenderer(Context context,PetStateMachine machine){
  this(context,machine,null);
 }
 PetRenderer(Context context,PetStateMachine machine,PetMotion previous){
  super(context);contactShadow.setColor(0x27070B10);this.machine=machine;setFocusable(false);setClickable(false);
  motion=previous==null?new PetMotion():previous;placement=new PetPlacement(motion.definition);
  setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
  BitmapFactory.Options options=new BitmapFactory.Options();options.inScaled=false;options.inPreferredConfig=Bitmap.Config.ARGB_8888;
  try {
   atlas=BitmapFactory.decodeResource(getResources(),R.drawable.flippet_fawn_atlas,options);
   motionAtlas=BitmapFactory.decodeResource(getResources(),R.drawable.flippet_motion_atlas,options);
  } catch(OutOfMemoryError error){release();throw new IllegalStateException("FlipPet atlas memory unavailable",error);}
  if(atlas==null||motionAtlas==null){release();throw new IllegalStateException("FlipPet atlas unavailable");}
 }
 long bitmapBytes(){return (atlas==null?0:atlas.getAllocationByteCount())+(motionAtlas==null?0:motionAtlas.getAllocationByteCount());}
 void release(){atlas=null;motionAtlas=null;}
 long interval(){return motion.needsFastUpdates(machine.state,machine.started,now)?40:200;}
 @Override protected void onDraw(Canvas canvas){
  super.onDraw(canvas);drawFrames++;if(failed||atlas==null||motionAtlas==null)return;
  int save=canvas.save();
  try{drawPet(canvas);}catch(RuntimeException error){failed=true;release();android.util.Log.e("FlipPet","Renderer disabled",error);}
  finally{canvas.restoreToCount(save);}
 }
 private void drawPet(Canvas canvas){
  placement.update(getWidth(),getHeight(),motion.position,motion.breath);if(placement.side<=0)return;
  motion.sample(machine.state,machine.started,Math.max(1,machine.next-machine.started),now,placement.lane);
  placement.update(getWidth(),getHeight(),motion.position,motion.breath);
  int frame=motion.frames[0],cell=frame%16;Bitmap bitmap=frame<16?atlas:motionAtlas;
  int column=cell%4,row=cell/4;
  source.set(column*bitmap.getWidth()/4,row*bitmap.getHeight()/4,(column+1)*bitmap.getWidth()/4,(row+1)*bitmap.getHeight()/4);
  PetDefinition.Frame metadata=motion.definition.frames[frame];
  float left=placement.left(metadata,motion.mirrored),top=placement.top(metadata);
  destination.set(left,top,left+placement.side,top+placement.height);
  float ground = placement.worldGround(metadata);
  float radius = placement.side * .18f;
  contactShadow.setAlpha(14);
  canvas.drawOval(placement.center-radius*1.4f, ground-radius*.14f, placement.center+radius*1.4f, ground+radius*.14f, contactShadow);
  contactShadow.setAlpha(34);
  canvas.drawOval(placement.center-radius, ground-radius*.10f, placement.center+radius, ground+radius*.10f, contactShadow);
  if(motion.mirrored)canvas.scale(-1,1,left+placement.side/2,0);
  canvas.drawBitmap(bitmap,source,destination,paint);
 }
}
