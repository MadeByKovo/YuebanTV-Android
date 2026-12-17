package local.yueban.independent;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Original top-down silhouettes drawn in a common 160 × 96 coordinate space. */
final class MaterialHardware extends View {
    private final int system;
    private final int body, detail, edge, accent;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline = new Path();

    MaterialHardware(Context context,int system,MaterialStyle style) {
        super(context);
        this.system=system;
        body=style.hardware(system,0);
        detail=style.hardware(system,1);
        edge=style.hardware(system,2);
        accent=style.hardware(system,3);
    }

    @Override protected void onDraw(Canvas canvas) {
        float scale=Math.min(getWidth()/160f,getHeight()/96f);
        int restore=canvas.save();
        canvas.translate((getWidth()-160*scale)/2,(getHeight()-96*scale)/2);
        canvas.scale(scale,scale);
        if(system==0)famicom(canvas);
        else if(system==1)superFamicom(canvas);
        else megaDrive(canvas);
        canvas.restoreToCount(restore);
    }

    private void rect(Canvas c,int color,float x,float y,float w,float h,float r) {
        paint.setColor(color);
        c.drawRoundRect(x,y,x+w,y+h,r,r,paint);
    }

    private void famicom(Canvas c) {
        rect(c,detail,18,23,124,57,7);
        rect(c,body,29,12,102,66,6);
        rect(c,detail,39,20,82,25,3);
        rect(c,edge,45,25,70,6,2);
        rect(c,body,45,35,70,3,1);
        rect(c,detail,28,63,104,14,2);
        rect(c,accent,41,56,17,7,2);
        rect(c,accent,101,56,14,7,2);
        rect(c,body,67,62,26,8,2);
    }

    private void superFamicom(Canvas c) {
        outline.reset();outline.moveTo(37,11);outline.lineTo(120,11);
        outline.quadTo(128,11,130,22);outline.lineTo(135,62);
        outline.quadTo(136,77,122,80);outline.quadTo(81,88,39,80);
        outline.quadTo(24,77,25,63);outline.lineTo(29,23);outline.quadTo(30,11,37,11);
        outline.close();paint.setColor(body);c.drawPath(outline,paint);
        rect(c,edge,35,16,90,34,7);
        rect(c,detail,44,28,72,7,3);
        rect(c,accent,41,57,19,8,3);
        rect(c,accent,101,57,19,8,3);
        rect(c,edge,71,54,18,14,3);
        rect(c,detail,43,74,22,5,2);
        rect(c,detail,95,74,22,5,2);
    }

    private void megaDrive(Canvas c) {
        outline.reset();outline.moveTo(25,22);outline.lineTo(89,14);
        outline.quadTo(126,7,138,28);outline.quadTo(147,51,132,69);
        outline.lineTo(132,76);outline.quadTo(132,80,125,80);
        outline.lineTo(30,80);outline.quadTo(16,76,16,62);outline.lineTo(16,35);
        outline.quadTo(16,25,25,22);outline.close();paint.setColor(body);c.drawPath(outline,paint);
        paint.setColor(edge);c.drawCircle(94,44,30,paint);
        paint.setColor(body);c.drawCircle(94,44,24,paint);
        rect(c,detail,65,37,61,9,3);
        rect(c,accent,28,50,17,7,3);
        rect(c,edge,28,64,30,4,2);
        rect(c,detail,44,74,19,4,2);
        rect(c,detail,84,74,19,4,2);
    }
}
