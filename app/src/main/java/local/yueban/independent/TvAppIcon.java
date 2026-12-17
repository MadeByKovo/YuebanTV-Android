package local.yueban.independent;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Equal visual containers for square, adaptive and wide app artwork; never crops a logo. */
final class TvAppIcon extends Drawable {
 private final Drawable artwork;
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 private int alpha=255;
 TvAppIcon(Drawable artwork){this.artwork=artwork;}
 @Override public int getIntrinsicWidth(){return 100;}
 @Override public int getIntrinsicHeight(){return 100;}
 @Override public void draw(Canvas canvas){
  Rect b=getBounds();float side=Math.min(b.width(),b.height());
  RectF frame=new RectF(b.exactCenterX()-side/2,b.exactCenterY()-side/2,b.exactCenterX()+side/2,b.exactCenterY()+side/2);
  paint.setColor(0xFF26354B);paint.setAlpha(alpha);canvas.drawRoundRect(frame,side*.22f,side*.22f,paint);
  if(artwork==null||side<=0)return;
  int iw=artwork.getIntrinsicWidth(),ih=artwork.getIntrinsicHeight();if(iw<=0||ih<=0){iw=ih=100;}
  float scale=side*.80f/Math.max(iw,ih);
  int w=Math.max(1,Math.round(iw*scale)),h=Math.max(1,Math.round(ih*scale));
  Rect old=new Rect(artwork.getBounds());int save=canvas.saveLayerAlpha(frame,alpha);
  try{artwork.setBounds(Math.round(frame.centerX()-w/2f),Math.round(frame.centerY()-h/2f),Math.round(frame.centerX()-w/2f)+w,Math.round(frame.centerY()-h/2f)+h);artwork.draw(canvas);}
  finally{artwork.setBounds(old);canvas.restoreToCount(save);}
 }
 @Override public void setAlpha(int value){alpha=value;invalidateSelf();}
 @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
 @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
