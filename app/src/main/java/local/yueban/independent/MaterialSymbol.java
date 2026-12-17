package local.yueban.independent;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Scalable flat pictograms drawn on a 64-unit grid. */
final class MaterialSymbol extends Drawable {
    private final String id;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean illustration;
    private final int ink,fill,paper;
    MaterialSymbol(String id,int ink,int fill,int paper,boolean illustration){
        this.id=id;this.ink=ink;this.fill=fill;this.paper=paper;this.illustration=illustration;
        pen.setStrokeJoin(Paint.Join.ROUND);pen.setStrokeCap(Paint.Cap.ROUND);
    }
    private void stroke(){pen.setColor(ink);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(illustration?2.3f:4);}
    private void shape(Canvas c,Path path){
        if(illustration){pen.setStyle(Paint.Style.FILL);pen.setColor(fill);c.drawPath(path,pen);}
        stroke();c.drawPath(path,pen);
    }
    private void rect(Canvas c,int x,int y,int w,int h,int radius){
        Path p=new Path();p.addRoundRect(x,y,x+w,y+h,radius,radius,Path.Direction.CW);shape(c,p);
    }
    private void line(Canvas c,int x,int y,int x2,int y2){stroke();c.drawLine(x,y,x2,y2,pen);}
    @Override public void draw(Canvas c){
        Rect b=getBounds();int save=c.save();float size=Math.min(b.width(),b.height());
        c.translate(b.exactCenterX()-size/2,b.exactCenterY()-size/2);c.scale(size/64,size/64);stroke();
        if(illustration && (id.equals("games")||id.equals("classic"))){
            drawSolidHero(c);c.restoreToCount(save);return;
        }
        switch(id){
            case "FC":case "SFC":case "MD":{
                pen.setStyle(Paint.Style.FILL);pen.setColor(ink);
                c.drawRoundRect(1,14,63,51,6,6,pen);
                pen.setColor(paper);
                if(id.equals("MD"))c.drawCircle(32,32,13,pen);
                else c.drawRoundRect(14,21,50,30,3,3,pen);
                c.drawRoundRect(7,39,20,43,2,2,pen);c.drawRoundRect(43,39,56,43,2,2,pen);
                break;
            }
            case "games":{
                Path pad=new Path();pad.moveTo(19,17);pad.cubicTo(9,17,7,29,4,44);
                pad.cubicTo(2,57,13,55,22,43);pad.lineTo(42,43);pad.cubicTo(52,55,62,57,60,44);
                pad.cubicTo(57,25,55,17,45,17);pad.cubicTo(33,19,31,19,19,17);pad.close();shape(c,pad);
                line(c,13,30,25,30);line(c,19,24,19,36);
                pen.setColor(ink);pen.setStyle(Paint.Style.FILL);c.drawCircle(43,32,2.6f,pen);c.drawCircle(50,26,2.6f,pen);
                break;
            }
            case "classic":{
                if(illustration){c.rotate(-7,32,32);}
                rect(c,11,7,42,51,4);rect(c,17,13,30,24,2);
                if(illustration){pen.setStyle(Paint.Style.FILL);pen.setColor(paper);c.drawRoundRect(19,15,45,35,2,2,pen);}
                line(c,19,31,26,24);line(c,26,24,31,29);line(c,31,29,38,21);line(c,38,21,44,27);
                for(int x=21;x<=43;x+=5)line(c,x,46,x,53);break;
            }
            case "quick":{
                for(int i=0;i<3;i++){
                    int x=14+18*i,y=i==1?22:40;
                    line(c,x,9,x,y-5);line(c,x,y+5,x,55);
                    c.drawCircle(x,y,5,pen);
                }
                break;
            }
            case "network":{
                c.drawArc(-2,12,66,75,225,90,false,pen);
                c.drawArc(8,25,56,70,225,90,false,pen);
                c.drawArc(20,38,44,60,225,90,false,pen);
                pen.setStyle(Paint.Style.FILL);c.drawCircle(32,52,3,pen);
                break;
            }
            case "streaming":case "display":{
                rect(c,6,10,52,35,5);
                line(c,32,46,32,53);line(c,23,54,41,54);
                break;
            }
            case "appearance":{
                Path palette=new Path();
                palette.moveTo(32,8);palette.cubicTo(19,8,8,18,8,32);
                palette.cubicTo(8,46,19,55,33,55);palette.cubicTo(39,55,42,49,38,45);
                palette.cubicTo(35,41,39,37,44,37);palette.lineTo(48,37);
                palette.cubicTo(63,37,57,8,32,8);palette.close();
                c.drawPath(palette,pen);pen.setStyle(Paint.Style.FILL);
                c.drawCircle(19,31,3.2f,pen);c.drawCircle(27,20,3.2f,pen);c.drawCircle(41,20,3.2f,pen);
                break;
            }
            case "remote":{
                rect(c,18,5,28,54,6);c.drawCircle(32,24,7,pen);
                line(c,27,44,37,44);break;
            }
            case "pet":{
                c.drawOval(7,23,16,36,pen);c.drawOval(19,11,29,26,pen);
                c.drawOval(35,11,45,26,pen);c.drawOval(48,23,57,36,pen);
                Path paw=new Path();paw.moveTo(32,32);
                paw.cubicTo(24,32,23,39,17,44);paw.cubicTo(9,53,19,59,27,54);
                paw.quadTo(32,51,37,54);paw.cubicTo(45,59,55,53,47,44);
                paw.cubicTo(41,39,40,32,32,32);paw.close();c.drawPath(paw,pen);break;
            }
            case "audio":{
                Path cone=new Path();cone.moveTo(8,24);cone.lineTo(18,24);cone.lineTo(32,12);
                cone.lineTo(32,52);cone.lineTo(18,40);cone.lineTo(8,40);cone.close();c.drawPath(cone,pen);
                c.drawArc(26,18,47,46,-62,124,false,pen);c.drawArc(21,8,57,56,-58,116,false,pen);break;
            }
            case "orientation":{
                rect(c,22,14,22,36,4);c.drawArc(6,8,58,56,12,81,false,pen);
                c.drawArc(6,8,58,56,192,81,false,pen);line(c,32,8,27,4);line(c,32,56,37,60);break;
            }
            case "bluetooth":{
                Path rune=new Path();rune.moveTo(17,19);rune.lineTo(44,44);rune.lineTo(29,56);
                rune.lineTo(29,8);rune.lineTo(44,20);rune.lineTo(17,45);c.drawPath(rune,pen);break;
            }
            case "qr":{
                rect(c,8,8,18,18,2);rect(c,38,8,18,18,2);rect(c,8,38,18,18,2);
                pen.setStyle(Paint.Style.FILL);
                for(int[] dot:new int[][]{{14,14},{44,14},{14,44},{34,34},{48,34},{41,41},{34,49},{50,50}})
                    c.drawRect(dot[0],dot[1],dot[0]+6,dot[1]+6,pen);
                break;
            }
            case "storage":{
                rect(c,9,13,46,39,5);line(c,10,35,54,35);
                line(c,17,44,25,44);break;
            }
            case "wallpaper":{
                rect(c,7,10,50,43,5);c.drawCircle(22,23,4,pen);
                Path hills=new Path();hills.moveTo(8,44);hills.lineTo(24,33);hills.lineTo(32,39);
                hills.lineTo(44,26);hills.lineTo(56,36);c.drawPath(hills,pen);break;
            }
            case "support":{
                Path heart=new Path();heart.moveTo(32,53);heart.cubicTo(28,48,7,34,7,23);
                heart.cubicTo(7,9,22,6,32,19);heart.cubicTo(42,6,57,9,57,23);
                heart.cubicTo(57,34,36,48,32,53);heart.close();c.drawPath(heart,pen);break;
            }
            case "system":{
                Path gear=new Path();
                for(int i=0;i<8;i++){
                    for(int j=0;j<4;j++){
                        double angle=Math.toRadians(i*45+j*9-90);
                        int radius=j==1||j==2?24:19;
                        float x=32+(float)Math.cos(angle)*radius,y=32+(float)Math.sin(angle)*radius;
                        if(i==0 && j==0)gear.moveTo(x,y);else gear.lineTo(x,y);
                    }
                }
                gear.close();c.drawPath(gear,pen);c.drawCircle(32,32,8,pen);break;
            }
            case "info":{
                c.drawCircle(32,32,24,pen);line(c,32,30,32,44);
                pen.setStyle(Paint.Style.FILL);c.drawCircle(32,21,2.7f,pen);break;
            }
            case "settings":{
                for(int i=0;i<3;i++){int y=14+18*i,x=i==1?39:23;line(c,9,y,54,y);
                    pen.setColor(paper);pen.setStyle(Paint.Style.FILL);c.drawCircle(x,y,5,pen);stroke();c.drawCircle(x,y,5,pen);}
                break;
            }
            case "home":rect(c,9,10,46,43,4);line(c,23,12,23,50);line(c,25,30,53,30);break;
            default:for(int y:new int[]{10,35})for(int x:new int[]{10,35})rect(c,x,y,18,18,3);
        }
        c.restoreToCount(save);
    }
    private void drawSolidHero(Canvas c){
        pen.setStyle(Paint.Style.FILL);pen.setColor(ink);
        if(id.equals("games")){
            Path body=new Path();body.moveTo(18,17);body.lineTo(46,17);
            body.cubicTo(54,17,56,25,60,43);body.cubicTo(63,56,52,58,42,44);
            body.lineTo(22,44);body.cubicTo(12,58,1,56,4,43);body.cubicTo(8,25,10,17,18,17);body.close();
            c.drawPath(body,pen);pen.setColor(paper);
            c.drawRoundRect(12,28,26,32,1,1,pen);c.drawRoundRect(17,23,21,37,1,1,pen);
            c.drawCircle(43,32,3,pen);c.drawCircle(50,26,3,pen);
        }else{
            c.rotate(-6,32,32);c.drawRoundRect(10,5,54,59,4,4,pen);
            pen.setColor(paper);c.drawRoundRect(16,12,48,37,2,2,pen);
            pen.setColor(fill);Path hills=new Path();hills.moveTo(16,34);hills.lineTo(26,23);
            hills.lineTo(32,29);hills.lineTo(40,20);hills.lineTo(48,29);hills.lineTo(48,36);
            hills.lineTo(16,36);hills.close();c.drawPath(hills,pen);
            pen.setColor(paper);for(int x=19;x<=44;x+=6)c.drawRect(x,48,x+3,59,pen);
        }
    }
    @Override public void setAlpha(int alpha){}
    @Override public void setColorFilter(ColorFilter filter){}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
