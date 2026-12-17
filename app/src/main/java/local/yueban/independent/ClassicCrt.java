package local.yueban.independent;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;
import java.io.*;

final class ClassicCrt extends ImageView {
    private final Bitmap room;
    private final Matrix screen=new Matrix();
    ClassicCrt(Context context){
        super(context);
        Bitmap crop=null;
        try(InputStream in=context.getAssets().open("classic-crt.webp")){
            crop=BitmapFactory.decodeStream(in);
        }catch(IOException ignored){}
        room=crop;
        // Coordinates within the cropped room, in clockwise order.
        screen.setPolyToPoly(new float[]{0,0,320,0,320,240,0,240},0,
                new float[]{246,56,479,30,479,228,246,237},0,4);
    }
    @Override protected void onDraw(Canvas canvas){
        if(room==null){super.onDraw(canvas);return;}
        float scale=Math.max(getWidth()/(float)room.getWidth(),getHeight()/(float)room.getHeight());
        canvas.save();canvas.translate((getWidth()-612*scale)/2,Math.min(0,Math.max(getHeight()-363*scale,-24*scale)));
        canvas.scale(scale,scale);canvas.drawBitmap(room,null,new Rect(0,0,612,363),null);
        canvas.concat(screen);canvas.clipRect(0,0,320,240);canvas.drawColor(0xff090f1d);
        Drawable art=getDrawable();
        if(art!=null){
            float fit=Math.min(320f/Math.max(1,art.getIntrinsicWidth()),240f/Math.max(1,art.getIntrinsicHeight()));
            int w=Math.round(art.getIntrinsicWidth()*fit),h=Math.round(art.getIntrinsicHeight()*fit);
            art.setFilterBitmap(false);art.setBounds((320-w)/2,(240-h)/2,(320+w)/2,(240+h)/2);art.draw(canvas);
        }
        canvas.restore();
    }
}
