package local.yueban.independent;
import android.graphics.*;
import android.graphics.drawable.Drawable;
/** Consistent outline home/settings icons, independent of font glyphs. */
final class NavigationSymbol extends Drawable {
 private final boolean home;private final Paint p=new Paint(3);
 NavigationSymbol(boolean home){this.home=home;p.setColor(Color.WHITE);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
 public void draw(Canvas canvas){canvas.save();Rect r=getBounds();canvas.translate(r.left,r.top);canvas.scale(r.width()/24f,r.height()/24f);if(home){Path path=new Path();path.moveTo(3,11);path.lineTo(12,3);path.lineTo(21,11);path.moveTo(5,10);path.lineTo(5,21);path.lineTo(10,21);path.lineTo(10,14);path.lineTo(14,14);path.lineTo(14,21);path.lineTo(19,21);path.lineTo(19,10);canvas.drawPath(path,p);}else{canvas.drawCircle(12,12,7,p);canvas.drawCircle(12,12,2.5f,p);for(int i=0;i<8;i++){canvas.save();canvas.rotate(i*45,12,12);canvas.drawLine(12,2,12,5,p);canvas.restore();}}canvas.restore();}
 public void setAlpha(int a){p.setAlpha(a);invalidateSelf();}public void setColorFilter(ColorFilter f){p.setColorFilter(f);invalidateSelf();}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
