package local.yueban.independent;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.View;
import android.widget.LinearLayout;

/** Draws callouts after layout, in the same coordinate space as the interactive controls. */
final class RemoteMappingBoard extends LinearLayout {
    private final View[] cards=new View[RemoteProfiles.TARGETS.length];
    private final View[] caps=new View[cards.length];
    private final Rect card=new Rect(), cap=new Rect();
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final float density;
    private final int selected;
    private final boolean wide;
    private final AmbientControlGlass.Skin skin;

    RemoteMappingBoard(Context context,int selected,boolean wide){
        super(context);
        this.selected=selected;
        this.wide=wide;
        skin=AmbientControlGlass.from(context);
        density=getResources().getDisplayMetrics().density;
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
    }
    void link(int index,View card,View cap){
        cards[index]=card;
        caps[index]=cap;
        OnFocusChangeListener refresh=(view,focused)->invalidate();
        card.setOnFocusChangeListener(refresh);
        cap.setOnFocusChangeListener(refresh);
    }
    @Override protected void dispatchDraw(Canvas canvas){
        super.dispatchDraw(canvas);
        int active=selected;
        if(active<0)for(int i=0;i<cards.length;i++){
            if(cards[i]!=null&&(cards[i].isFocused()||caps[i].isFocused()||caps[i].isActivated())){active=i;break;}
        }
        for(int i=0;i<cards.length;i++)if(i!=active)drawLink(canvas,i,false,active>=0);
        if(active>=0)drawLink(canvas,active,true,true);
    }
    private void drawLink(Canvas canvas,int i,boolean active,boolean hasFocus){
        if(cards[i]==null)return;
        cards[i].getDrawingRect(card);offsetDescendantRectToMyCoords(cards[i],card);
        caps[i].getDrawingRect(cap);offsetDescendantRectToMyCoords(caps[i],cap);
        boolean left=card.centerX()<cap.centerX();
        int dir=left?1:-1;
        float start=left?card.right:card.left;
        float x=cap.exactCenterX(), y=cap.exactCenterY();
        float startY=card.exactCenterY();
        // Approach middle keys from the gap above the row, keeping icons unobstructed.
        boolean middle=i==4||i==5||i==10;
        float railY=middle?y-26*density:y;
        float endX=x-dir*(middle?12:19)*density;
        float endY=middle?y-15*density:y;
        float railEnd=middle?x-dir*23*density:endX;
        float gap=Math.abs(railEnd-start);
        float shoulder=Math.min(32*density,gap*0.42f);
        path.reset();path.moveTo(start,startY);
        path.lineTo(start+dir*4*density,startY);
        if (middle && wide) {
            // Clear the outer key before crossing to a middle key.
            float bend=x-dir*80*density;
            path.cubicTo(start+dir*12*density,startY,bend-dir*10*density,railY,bend,railY);
            path.lineTo(railEnd,railY);
        } else {
            path.cubicTo(start+dir*shoulder,startY,
                    start+dir*(gap-shoulder),railY,railEnd,railY);
        }
        if(middle)path.quadTo(railEnd+dir*4*density,railY,endX,endY);
        int color=skin==null?active?0xff9cdeea:hasFocus?0x466e8896:0x996e8896
                :active?skin.ring:AmbientTokens.translucent(skin.muted,hasFocus?70:153);
        ink.setColor(color);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth((active?1.65f:0.85f)*density);
        canvas.drawPath(path,ink);
        if(active){
            ink.setStyle(Paint.Style.FILL);
            canvas.drawCircle(endX,endY,2.4f*density,ink);
            canvas.drawCircle(start,startY,2.4f*density,ink);
        }
    }
}
