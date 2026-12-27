package local.yueban.independent;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Physical layout of the fifteen-key handset. Coordinates are in dp. */
final class RemoteHandset extends FrameLayout {
    static final int WIDTH = 188, HEIGHT = 420;
    private static final int[][] CENTERS = {
        {94,134},{94,230},{46,182},{142,182},{94,182},{94,275},{152,275},
        {36,36},{152,36},{36,85},{94,85},{152,85},{36,275},{42,327},{146,327}
    };

    private final AmbientControlGlass.Skin skin;

    RemoteHandset(RemoteMappingEditor editor) {
        super(editor.ui);
        skin = editor.skin;
        setBackground(skin==null?surface(0xff35383b,0xff17191c,26):skin.panel(dp(26),AmbientControlGlass.Layer.CONTROL));
        setElevation(dp(4));
        plate(94,182,144,144,72);
        plate(94,327,154,39,20);
        TextView vol = new TextView(getContext());
        vol.setText("VOL"); vol.setTextSize(12); vol.setTextColor(skin==null?0xffd5d8db:skin.muted);
        vol.setGravity(Gravity.CENTER); place(vol,94,327,46,38);
        for (int i=0;i<CENTERS.length;i++) {
            final int index=i;
            String binding=editor.detecting?null:editor.source(RemoteProfiles.TARGETS[i]);
            Cap cap=new Cap(getContext(),i,binding!=null,editor.selected==i,skin);
            cap.setContentDescription(RemoteProfiles.LABELS[i]+"，"+(editor.detecting?editor.detectionLabel(i):binding==null?"沿用默认":editor.display(binding)));
            cap.setTag("map-key:"+i);
            cap.setOnClickListener(v->editor.capture(index));
            place(cap,CENTERS[i][0],CENTERS[i][1],48,48);
            editor.keys.put(i,cap);
        }
    }
    private int dp(int n){return SettingsUi.dp(getContext(),n);}
    private GradientDrawable surface(int top,int bottom,int radius){
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{top,bottom});
        bg.setCornerRadius(dp(radius)); bg.setStroke(dp(1),0xff505458); return bg;
    }
    private void plate(int x,int y,int w,int h,int radius){
        View v=new View(getContext()); v.setBackground(skin==null?surface(0xff41454a,0xff24272b,radius):skin.inset(dp(radius)));place(v,x,y,w,h);
    }
    private void place(View v,int x,int y,int w,int h){
        LayoutParams lp=new LayoutParams(dp(w),dp(h));lp.leftMargin=dp(x-w/2);lp.topMargin=dp(y-h/2);addView(v,lp);
    }
    private static final class Cap extends Button {
        final int key; final boolean bound, learning;
        final AmbientControlGlass.Skin skin;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Cap(Context c,int k,boolean b,boolean l,AmbientControlGlass.Skin skin){
            super(c);key=k;bound=b;learning=l;this.skin=skin;setBackground(null);setStateListAnimator(null);
            setFocusable(true);setClickable(true);setPadding(0,0,0,0);
        }
        private void line(Canvas c,float... xy){
            Path path=new Path();path.moveTo(xy[0],xy[1]);
            for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);c.drawPath(path,p);
        }
        @Override protected void onDraw(Canvas c){
            c.save();c.scale(getWidth()/48f,getHeight()/48f);c.translate(24,24);
            p.setStyle(Paint.Style.FILL);
            if(key>=4 && key<=12){
                p.setColor(skin==null?0xff141619:AmbientTokens.translucent(skin.ink,32));c.drawCircle(0,1,20,p);
                p.setColor(skin==null?key==7?0xffcf4841:0xff41454a:AmbientTokens.translucent(skin.ink,36));c.drawCircle(0,0,19,p);
            }
            if(learning||isActivated()||isFocused()||isPressed()){
                p.setColor(skin==null?0xff71cbe4:skin.ring);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);
                c.drawCircle(0,0,22,p);
            }
            p.setStyle(Paint.Style.STROKE);p.setColor(skin==null?Color.WHITE:skin.ink);p.setStrokeWidth(1.8f);
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            switch(key){
                case 0:case 1:case 2:case 3:
                    c.save();c.rotate(new int[]{0,180,-90,90}[key]);p.setStyle(Paint.Style.FILL);line(c,-5,3,0,-4,5,3,-5,3);c.restore();break;
                case 4:p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.create("sans-serif-medium",0));p.setTextSize(13);p.setTextAlign(Paint.Align.CENTER);c.drawText("OK",0,5,p);break;
                case 5:line(c,-3,-7,-8,-2,-3,3);line(c,-7,-2,3,-2);c.drawArc(-2,-2,9,8,-90,180,false,p);line(c,3,8,-2,8);break;
                case 6:for(int y=-5;y<=5;y+=5)line(c,-7,y,7,y);break;
                case 7:c.drawArc(-8,-8,8,8,-55,290,false,p);line(c,0,-10,0,-1);break;
                case 8:case 13:case 14:line(c,-9,-3,-5,-3,0,-7,0,7,-5,3,-9,3,-9,-3);
                    if(key==8){line(c,4,-3,9,3);line(c,9,-3,4,3);}else{c.drawArc(-2,-5,7,5,-55,110,false,p);if(key==14)c.drawArc(-3,-9,12,9,-55,110,false,p);}break;
                case 9:c.drawRoundRect(-6,-9,6,9,6,6,p);line(c,0,-8,0,-3);break;
                case 10:c.drawCircle(0,0,6,p);for(int j=0;j<8;j++){line(c,0,-7,0,-9);c.rotate(45);}break;
                case 11:c.drawRoundRect(-4,-8,9,8,3,3,p);line(c,-10,0,3,0);line(c,-1,-4,3,0,-1,4);break;
                case 12:line(c,-9,0,0,-8,9,0);line(c,-6,-1,-6,7,6,7,6,-1);break;
            }
            if(bound){p.setStyle(Paint.Style.FILL);p.setColor(skin==null?0xff92ddc2:skin.ring);c.drawCircle(13,13,2.5f,p);}
            c.restore();
        }
    }
}
