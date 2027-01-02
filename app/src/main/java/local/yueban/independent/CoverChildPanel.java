package local.yueban.independent;

import android.graphics.Rect;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Child surfaces reached from the local card desktop. The header stays outside the scroll area. */
final class CoverChildPanel extends LinearLayout {
    private final PosterSettingsActivity host;
    private final boolean dialog;
    private final float unit;
    private WindowInsets insets;

    static boolean eligible(PosterSettingsActivity activity){
        return activity.skin!=null && activity.skin.desktop!=null && Flip5Cards.localCards(activity);
    }

    CoverChildPanel(PosterSettingsActivity activity,boolean dialog){
        super(activity);
        host=activity;
        this.dialog=dialog;
        unit=Flip5Cards.screenPx(host,1000)/1000f;
        setOrientation(VERTICAL);
        setBackgroundColor(dialog?host.skin.desktop.panel:host.skin.desktop.page);
        if(!dialog)setOnApplyWindowInsetsListener((v,next)->{
            if(!next.equals(insets)){insets=next;requestLayout();}
            return next;
        });
    }

    @Override protected void onMeasure(int width,int height){
        // Floating dialogs are already placed inside the safe region by CoverPanelLayout.
        Rect r=dialog?null:CoverPanelLayout.insets(host,insets,MeasureSpec.getSize(width),MeasureSpec.getSize(height));
        int x=px(Flip5Cards.EDGE),y=px(Flip5Cards.GAP);
        int l=x+(r==null?0:r.left),t=y+(r==null?0:r.top),right=x+(r==null?0:r.right),b=y+(r==null?0:r.bottom);
        if(l!=getPaddingLeft() || t!=getPaddingTop() || right!=getPaddingRight() || b!=getPaddingBottom())
            setPadding(l,t,right,b);
        super.onMeasure(width,height);
    }
    int px(int value){return Math.round(unit*value);}
    void type(TextView v,int size){
        CoverPanelLayout.type(host,v,size);
    }
    void action(TextView v){
        CoverPanelLayout.action(host,v,28);
        v.setTextColor(host.skin.desktop.text);
        v.setBackgroundTintList(null);
        v.setBackground(host.skin.states(px(22)));
        v.setDefaultFocusHighlightEnabled(false);
        v.setStateListAnimator(null);
        v.setGravity(Gravity.CENTER);
    }
    void mount(TextView title,TextView close,ScrollView viewport){
        LinearLayout header=new LinearLayout(host);
        header.setGravity(Gravity.CENTER_VERTICAL);
        type(title,34);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(host.skin.desktop.text);
        title.setPadding(px(12),0,px(12),0);
        header.addView(title,new LayoutParams(0,-2,1));
        action(close);
        header.addView(close,new LayoutParams(-2,-2));
        LayoutParams top=new LayoutParams(-1,-2);
        top.bottomMargin=px(Flip5Cards.GAP);
        addView(header,top);
        viewport.setFocusable(false);
        viewport.setVerticalScrollBarEnabled(true);
        viewport.setScrollbarFadingEnabled(false);
        viewport.setFillViewport(true);
        addView(viewport,new LayoutParams(-1,0,1));
    }

    /** Keep the entire QR square and large, stacking only when the description would be squeezed. */
    LinearLayout scanBody(ImageView code,LinearLayout scan,LinearLayout copy){
        LinearLayout body=new LinearLayout(host){
            @Override protected void onMeasure(int ws,int hs){
                int w=MeasureSpec.getSize(ws),gap=px(16);
                boolean visible=code.getDrawable()!=null;
                boolean two=visible && w>=px(620)*Math.max(1f,getResources().getConfiguration().fontScale);
                int side=Math.min(two?(w-gap)*45/100:w,px(two?400:348));
                code.setVisibility(visible?VISIBLE:GONE);
                LayoutParams qr=(LayoutParams)code.getLayoutParams();
                if(qr.width!=side || qr.height!=side){
                    qr.width=qr.height=side;
                    scan.forceLayout();
                }
                setOrientation(two?HORIZONTAL:VERTICAL);
                LayoutParams pane=(LayoutParams)scan.getLayoutParams();
                pane.width=two?side:-1;
                pane.rightMargin=two?gap:0;
                pane.bottomMargin=!two && scan.getVisibility()==VISIBLE && visible?gap:0;
                LayoutParams info=(LayoutParams)copy.getLayoutParams();
                info.width=two?0:-1;
                info.weight=two?1:0;
                super.onMeasure(ws,hs);
            }
        };
        body.setGravity(Gravity.CENTER);
        body.addView(scan,new LayoutParams(-1,-2));
        body.addView(copy,new LayoutParams(-1,-2));
        return body;
    }
}
