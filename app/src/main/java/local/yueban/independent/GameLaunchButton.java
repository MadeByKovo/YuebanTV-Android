package local.yueban.independent;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.widget.TextView;

/** One selection, one existing action. This view never decides whether a launch is safe. */
final class GameLaunchButton {
    private static final int BUSY=0xffc7e5ff, RETRY=0xffffe4b6, INK=0xff122941, RETRY_INK=0xff512f12;
    private static final int TURN_MS=850;
    final String id;
    private final TextView action,hint;
    private final AmbientStyle style;
    private final CharSequence original,help;
    private final Drawable background;
    private final ColorStateList colors;
    private boolean active;

    GameLaunchButton(String id,TextView action,TextView hint,AmbientStyle style){
        this.id=id;
        this.action=action;
        this.hint=hint;
        this.style=style;
        original=action.getText();
        help=hint.getText();
        background=action.getBackground();
        colors=action.getTextColors();
    }

    private void paint(boolean retry){
        active=true;
        int fill=retry?RETRY:BUSY,ink=retry?RETRY_INK:INK;
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},style.surface(fill,ink));
        states.addState(new int[0],style.surface(fill,0));
        action.setBackground(states);
        action.setTextColor(ink);
    }

    void loading(boolean checking){
        paint(false);
        SpannableString label=new SpannableString(checking?"◌ 正在检查上一局…":"◌ 正在启动…");
        label.setSpan(new Ring(),0,1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        action.setText(label);
        hint.setText(checking?"确认上一局安全退出后会自动启动，请稍候。":"正在打开模拟器，请稍候。");
    }

    void retry(String reason){
        paint(true);
        action.setText("↻ 重新检查");
        hint.setText(reason);
    }

    void reset(){
        if(!active)return;
        active=false;
        action.setBackground(background);
        action.setTextColor(colors);
        action.setText(original);
        hint.setText(help);
    }

    // Draw inside the label, so the group stays centered and follows text auto-sizing.
    // No animator or queued Runnable survives a label change or detached page.
    private final class Ring extends ReplacementSpan {
        private final Paint arc=new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public int getSize(Paint p,CharSequence s,int start,int end,Paint.FontMetricsInt metrics){
            return Math.round(p.getTextSize());
        }
        @Override public void draw(Canvas c,CharSequence s,int start,int end,float x,int top,int y,int bottom,Paint p){
            float size=p.getTextSize(),cx=x+size/2,cy=y+(p.ascent()+p.descent())/2,r=size*.42f;
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeWidth(size*.13f);
            arc.setStrokeCap(Paint.Cap.ROUND);
            arc.setColor(p.getColor());
            arc.setAlpha(50);
            c.drawCircle(cx,cy,r,arc);
            arc.setAlpha(255);
            boolean animate=!style.motion.instant();
            float angle=animate?(SystemClock.uptimeMillis()%TURN_MS)*360f/TURN_MS:0;
            c.drawArc(cx-r,cy-r,cx+r,cy+r,angle,240,false,arc);
            if(animate)action.postInvalidateOnAnimation();
        }
    }
}
