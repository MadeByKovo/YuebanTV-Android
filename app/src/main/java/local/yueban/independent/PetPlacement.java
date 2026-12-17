package local.yueban.independent;

/** Shared renderer/preview placement, all coordinates in view pixels. Reused per draw. */
final class PetPlacement {
 float side,height,center,bottom,lane;
 private final float extent;
 PetPlacement(PetDefinition definition){
  float max=.5f;for(PetDefinition.Frame frame:definition.frames)max=Math.max(max,Math.max(frame.anchorX,1-frame.anchorX));extent=max;
 }
 void update(float width,float viewHeight,float position,float breath){
  side=Math.min(viewHeight,width/1.3f);height=side*(.95f+breath);
  float travel=Math.max(0,width-2*extent*side);lane=side<=0?0:travel/side;
  center=width/2+position*travel/2;bottom=viewHeight-side*.05f;
 }
 float left(PetDefinition.Frame frame,boolean mirrored){return center-side*(mirrored?1-frame.anchorX:frame.anchorX);}
 float top(PetDefinition.Frame frame){return bottom-height*frame.anchorY;}
 float worldGround(PetDefinition.Frame frame){return top(frame)+height*frame.groundY;}
}
