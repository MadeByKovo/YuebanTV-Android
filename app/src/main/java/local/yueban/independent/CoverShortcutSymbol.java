package local.yueban.independent;
import android.graphics.*;
import android.graphics.drawable.Drawable;
/** Small outline symbols for the four cover-home destinations. */
final class CoverShortcutSymbol extends Drawable {
 private final String destination;private final Paint p=new Paint(3);
 CoverShortcutSymbol(String destination){this.destination=destination;p.setColor(0xFFDCE8F3);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.6f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
 public void draw(Canvas c){c.save();Rect b=getBounds();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
  if(destination.equals("media")){c.drawRoundRect(2,4,22,20,3,3,p);Path t=new Path();t.moveTo(10,8);t.lineTo(16,12);t.lineTo(10,16);t.close();c.drawPath(t,p);}
  else if(destination.equals("games")){c.drawRoundRect(2,6,22,19,5,5,p);c.drawLine(5,12,11,12,p);c.drawLine(8,9,8,15,p);c.drawCircle(16,10,0.8f,p);c.drawCircle(19,14,0.8f,p);}
  else if(destination.equals("library")){for(int y=3;y<=13;y+=10)for(int x=3;x<=13;x+=10)c.drawRoundRect(x,y,x+7,y+7,1.5f,1.5f,p);}
  else{c.drawCircle(12,12,7,p);c.drawCircle(12,12,2.5f,p);for(int i=0;i<8;i++){c.save();c.rotate(i*45,12,12);c.drawLine(12,2,12,5,p);c.restore();}}
  c.restore();
 }
 public void setAlpha(int alpha){p.setAlpha(alpha);invalidateSelf();}public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);invalidateSelf();}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
