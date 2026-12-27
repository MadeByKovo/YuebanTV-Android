package local.yueban.independent;
import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Outline navigation glyphs, independent of font glyphs. */
final class PosterTvSymbol extends Drawable {
    private final boolean home;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean quick;

    PosterTvSymbol(boolean home){
        this.home=home;
        p.setColor(Color.WHITE);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.7f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    void setQuick(boolean value){
        if(quick==value)return;
        quick=value;
        invalidateSelf();
    }

    @Override public void draw(Canvas canvas){
        Rect r=getBounds();
        float scale=Math.min(r.width(),r.height())/24f;
        canvas.save();
        canvas.translate(r.exactCenterX(),r.exactCenterY());
        canvas.scale(scale,scale);
        canvas.translate(-12,-12);
        if(quick){
            slider(canvas,7,5.5f);
            slider(canvas,17,18.5f);
        }else if(home){
            Path path=new Path();
            path.moveTo(3,11);path.lineTo(12,3);path.lineTo(21,11);
            path.moveTo(5,10);path.lineTo(5,21);path.lineTo(10,21);
            path.lineTo(10,14);path.lineTo(14,14);path.lineTo(14,21);
            path.lineTo(19,21);path.lineTo(19,10);
            canvas.drawPath(path,p);
        }else{
            canvas.drawCircle(12,12,7,p);
            canvas.drawCircle(12,12,2.5f,p);
            for(int i=0;i<8;i++){
                canvas.drawLine(12,2,12,5,p);
                canvas.rotate(45,12,12);
            }
        }
        canvas.restore();
    }

    private void slider(Canvas c,float y,float knob){
        c.drawRoundRect(1.5f,y-3.5f,22.5f,y+3.5f,3.5f,3.5f,p);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(knob,y,1.8f,p);
        p.setStyle(Paint.Style.STROKE);
    }
    public void setAlpha(int a){p.setAlpha(a);invalidateSelf();}
    public void setColorFilter(ColorFilter f){p.setColorFilter(f);invalidateSelf();}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
