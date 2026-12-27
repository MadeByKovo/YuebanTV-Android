package local.yueban.independent;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.util.List;

/** Folder cover made from the first three visible members. */
final class DrawerArtwork extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final AmbientTokens.Palette palette;
    private final Drawable[] icons;
    private int alpha=255;

    DrawerArtwork(AmbientTokens.Palette palette,List<AppCatalog.Entry> entries){
        this.palette=palette;
        icons=new Drawable[Math.min(3,entries.size())];
        for(int i=0;i<icons.length;i++){
            AppCatalog.Entry app=entries.get(i);
            Drawable image=app.icon!=null?app.icon:app.cardIcon!=null?app.cardIcon:app.banner;
            icons[i]=new PosterTvIcon(image);
        }
    }
    @Override public int getIntrinsicWidth(){return AmbientTokens.WIDTH/10;}
    @Override public int getIntrinsicHeight(){return AmbientTokens.HEIGHT/10;}
    @Override public void setAlpha(int value){alpha=value;invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    @Override public void draw(Canvas canvas){
        Rect box=getBounds();
        if(box.isEmpty())return;
        int width=getIntrinsicWidth(),height=getIntrinsicHeight();
        int save=canvas.save();
        canvas.translate(box.left,box.top);
        canvas.scale(box.width()/(float)width,box.height()/(float)height);
        int radius=AmbientTokens.APP_X;
        paint.setColor(palette.surfaceRaised);paint.setAlpha(alpha);
        canvas.drawRoundRect(0,0,width,height,radius,radius,paint);
        paint.setColor(palette.accent);paint.setAlpha(alpha);
        int pad=AmbientTokens.CAPTION;
        canvas.drawRoundRect(pad,pad,width/2,height/2,pad,pad,paint);
        canvas.drawRoundRect(pad,AmbientTokens.LABEL,width-pad,height-pad,pad,pad,paint);
        int side=AmbientTokens.APP_TITLE;
        int gap=AmbientTokens.LIFT;
        int x=(width-icons.length*(side+gap)+gap)/2;
        int y=(height-side)/2+gap;
        for(Drawable icon:icons){
            icon.setAlpha(alpha);icon.setBounds(x,y,x+side,y+side);icon.draw(canvas);
            x+=side+gap;
        }
        canvas.restoreToCount(save);
    }
}
