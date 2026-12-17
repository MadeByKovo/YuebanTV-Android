package local.yueban.independent;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.List;

/** Stateless factories. Item identity, order, actions, artwork and selection belong to the host. */
final class AmbientComponents {
    enum Kind { NAV, APP, CONTENT, BUTTON, FILTER, SYSTEM_ROW }
    interface Feedback {
        void target(Item view, float scale, float translationY, int durationMs);
    }
    static final Feedback IMMEDIATE=(view,scale,dy,ms)->{
        view.setScaleX(scale); view.setScaleY(scale); view.setTranslationY(dy);
    };
    final Context context;
    final AmbientTokens t;
    final Feedback feedback;
    final boolean reduced;
    AmbientComponents(Context c, AmbientTokens t, boolean reduced, Feedback feedback){
        context=c; this.t=t; this.reduced=reduced; this.feedback=feedback==null ? IMMEDIATE : feedback;
    }
    GradientDrawable surface(int color,int radius){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color); bg.setCornerRadius(t.px(radius)); return bg;
    }
    TextView text(String label,int size,int weight,int color){
        TextView v=new TextView(context);
        v.setText(label); v.setTextSize(TypedValue.COMPLEX_UNIT_PX,t.font(size));
        v.setTypeface(android.os.Build.VERSION.SDK_INT>=28 ? Typeface.create(Typeface.DEFAULT,weight,false)
                : weight>=AmbientTokens.TITLE_WEIGHT ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        v.setTextColor(color); v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    private int toolHeight() {
        return Math.max(Math.round(t.density*32), t.px(AmbientTokens.GALLERY_TOOL));
    }

    TextView channelTitle(String name) {
        TextView title = text(name, AmbientTokens.SECTION, AmbientTokens.TITLE_WEIGHT, t.palette.textPrimary);
        title.setTag("poster:channel-title");
        title.setMinHeight(toolHeight());
        return title;
    }

    // Shared by the toolbar and primary actions on poster content pages.
    void browseButton(TextView button, boolean mainAction) {
        button.setGravity(Gravity.CENTER);
        button.setSingleLine();
        button.setTextSize(TypedValue.COMPLEX_UNIT_PX,t.font(mainAction ? AmbientTokens.LABEL : AmbientTokens.CAPTION));
        button.setMinHeight(mainAction ? Math.max(Math.round(t.density*40),
                t.px(AmbientTokens.GALLERY_ACTION)) : toolHeight());
        int pad=t.px(mainAction ? AmbientTokens.GAP : AmbientTokens.PAD);
        button.setPadding(pad,0,pad,0);
    }
    LinearLayout.LayoutParams heroActions() {
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.topMargin=t.px(AmbientTokens.PAD);
        return params;
    }
    void heroCopy(TextView facts, TextView title, TextView summary) {
        facts.setSingleLine();
        facts.setEllipsize(TextUtils.TruncateAt.END);
        title.setIncludeFontPadding(false);
        GameCenterUi.fitTitle(title,false);
        summary.setPadding(0,t.px(AmbientTokens.PAD/2),0,0);
        summary.setLineSpacing(0,1f);
        summary.setMaxLines(2);
        summary.setEllipsize(TextUtils.TruncateAt.END);
    }
    void addHeroActions(LinearLayout info, LinearLayout row, boolean compact) {
        if (!compact) {
            info.addView(row,heroActions());
            return;
        }
        addScrollableRow(info,row,heroActions());
    }
    void addScrollableRow(LinearLayout page, LinearLayout row, LinearLayout.LayoutParams params) {
        HorizontalScrollView port=new HorizontalScrollView(context);
        port.setFillViewport(true);
        port.setFocusable(false);
        port.setHorizontalScrollBarEnabled(false);
        port.addView(row);
        page.addView(port,params);
    }
    int coverWidth() { return t.px(AmbientTokens.GALLERY_CARD_WIDTH); }
    int coverHeight() { return coverWidth()*9/16+t.px(AmbientTokens.GALLERY_CAPTION); }
    int shelfInset() {
        return Math.max(t.px(AmbientTokens.PAD),
                (int)Math.ceil(coverWidth()*(AmbientTokens.SCALE-1)/2)+t.px(AmbientTokens.LIFT));
    }
    private GradientDrawable shelfRing(int color, int width) {
        GradientDrawable ring=surface(android.graphics.Color.TRANSPARENT,AmbientTokens.CARD_RADIUS);
        ring.setStroke(t.px(width),color);
        return ring;
    }
    Drawable shelfFocus() {
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},shelfRing(t.palette.focusRing,AmbientTokens.RING+AmbientTokens.EDGE));
        states.addState(new int[]{android.R.attr.state_pressed},shelfRing(t.palette.focusRing,AmbientTokens.RING));
        states.addState(new int[]{android.R.attr.state_selected},shelfRing(t.palette.selectedIndicator,AmbientTokens.EDGE));
        return states;
    }
    void galleryCaption(TextView label) {
        label.setSingleLine();
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        int pad=t.px(AmbientTokens.PAD);
        label.setPadding(pad,0,pad,0);
    }
    final class Item extends FrameLayout {
        final Kind kind;
        final TextView label;
        final boolean card;
        final ImageView artwork;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bounds=new RectF();
        Item(Kind kind,String id,String name,Drawable art,OnClickListener click){
            super(context);
            this.kind=kind; card=kind==Kind.APP || kind==Kind.CONTENT;
            setTag(id); setContentDescription(name);
            setFocusable(true); setOnClickListener(click);
            setMinimumHeight(t.px(AmbientTokens.ROW));
            setBackground(surface(t.palette.surface,AmbientTokens.CARD_RADIUS));
            setClipToOutline(true);
            LinearLayout body=new LinearLayout(context); body.setOrientation(LinearLayout.VERTICAL);
            addView(body,-1,-1);
            if(card && art!=null){
                ImageView image=new ImageView(context); image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setImageDrawable(art); image.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                body.addView(image,new LinearLayout.LayoutParams(-1,0,1));
                artwork=image;
            } else artwork=null;
            label=text(name,AmbientTokens.LABEL,AmbientTokens.NORMAL_WEIGHT,t.palette.textPrimary);
            label.setMaxLines(1); label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(kind==Kind.SYSTEM_ROW ? Gravity.CENTER_VERTICAL : Gravity.CENTER);
            int pad=t.px(AmbientTokens.PAD); label.setPadding(pad,pad/2,pad,pad/2);
            label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            body.addView(label,-1,card && art!=null ? -2 : -1);
            refreshDrawableState();
        }
        @Override protected void onMeasure(int w,int h){
            if(card && MeasureSpec.getMode(w)==MeasureSpec.EXACTLY && MeasureSpec.getMode(h)!=MeasureSpec.EXACTLY)
                h=MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w)*9/16,MeasureSpec.EXACTLY);
            super.onMeasure(w,h);
        }
        private boolean immersive;
        void immersive() {
            immersive = true;
            setForeground(shelfFocus());
            galleryCaption(label);
            LinearLayout.LayoutParams labelParams=(LinearLayout.LayoutParams)label.getLayoutParams();
            labelParams.height=t.px(AmbientTokens.GALLERY_CAPTION);
            label.setLayoutParams(labelParams);
            drawableStateChanged();
        }
        private boolean lastFocus,lastPress,lastEnable;
        @Override protected void drawableStateChanged(){
            super.drawableStateChanged();
            if(label==null)return;
            boolean enabled=isEnabled(), focus=enabled && isFocused(), press=enabled && isPressed();
            int ink = t.palette.textPrimary;
            label.setTextColor(enabled ? ink : t.palette.textSecondary);
            int fill = press ? t.palette.canvas : focus ? t.palette.surfaceRaised : t.palette.surface;
            if (immersive) fill = AmbientTokens.galleryCard(t.palette, focus || isSelected());
            ((GradientDrawable)getBackground()).setColor(fill);
            if(lastFocus!=focus || lastPress!=press || lastEnable!=enabled){
                AmbientTokens.Motion m=lastPress!=press ? AmbientTokens.Motion.PRESS :
                        focus ? AmbientTokens.Motion.FOCUS_IN : AmbientTokens.Motion.FOCUS_OUT;
                boolean immediate=reduced || !android.animation.ValueAnimator.areAnimatorsEnabled();
                feedback.target(this,immediate ? 1 : press ? AmbientTokens.PRESS_SCALE : focus&&card ? AmbientTokens.SCALE : 1,
                    !immediate && focus&&card ? -t.px(AmbientTokens.LIFT) : 0,m.duration(immediate));
                lastFocus=focus; lastPress=press; lastEnable=enabled;
            }
            invalidate();
        }
        @Override public void onDrawForeground(Canvas c){
            super.onDrawForeground(c);
            if (immersive) return;
            float edge=t.px(AmbientTokens.EDGE),ring=t.px(AmbientTokens.RING),r=t.px(AmbientTokens.CARD_RADIUS);
            if(isFocused() && isEnabled()){
                paint.setStyle(Paint.Style.STROKE);
                for(int i=0;i<2;i++){
                    float pen=i==0 ? edge : ring, d=i==0 ? edge/2 : edge+ring/2;
                    paint.setStrokeWidth(pen); paint.setColor(i==0 ? t.palette.focusEdge : t.palette.focusRing);
                    bounds.set(d,d,getWidth()-d,getHeight()-d); c.drawRoundRect(bounds,r-d,r-d,paint);
                }
            }
            if(isSelected()){
                paint.setStyle(Paint.Style.FILL); paint.setColor(t.palette.selectedIndicator);
                float y=getHeight()-t.px(AmbientTokens.PAD)/2f;
                c.drawRoundRect(getWidth()*AmbientTokens.SELECT_START,y-ring,getWidth()*(1-AmbientTokens.SELECT_START),y,ring,ring,paint);
            }
            if(!isEnabled()){
                paint.setColor(t.palette.textSecondary); paint.setStrokeWidth(edge*2);
                float x=getWidth()-t.px(AmbientTokens.PAD), y=getHeight()/2f;
                c.drawLine(x-ring,y,x+ring,y,paint);
            }
        }
    }
    Item item(Kind kind,String id,String name,Drawable banner,Drawable icon,View.OnClickListener action){
        return new Item(kind,id,name,banner!=null ? banner : icon,action);
    }
    HorizontalScrollView shelf(List<Item> items,int itemWidth,boolean dock){
        HorizontalScrollView scroll=feedback instanceof AmbientMotion ? new HorizontalScrollView(context){
            @Override public boolean dispatchKeyEvent(android.view.KeyEvent e){
                int key=e.getKeyCode();
                if(e.getAction()==android.view.KeyEvent.ACTION_DOWN &&
                        (key==android.view.KeyEvent.KEYCODE_DPAD_LEFT || key==android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
                        && findFocus() instanceof Item && getChildAt(0) instanceof LinearLayout){
                    LinearLayout row=(LinearLayout)getChildAt(0);int direction=key==android.view.KeyEvent.KEYCODE_DPAD_RIGHT?1:-1;
                    for(int i=row.indexOfChild(findFocus())+direction;i>=0 && i<row.getChildCount();i+=direction){
                        View next=row.getChildAt(i);if(next.isEnabled() && next.getVisibility()==View.VISIBLE && next.requestFocus())break;
                    }
                    return true;
                }
                return super.dispatchKeyEvent(e);
            }
            @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect rect){return 0;}
        } : new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row=new LinearLayout(context);
        int pad=t.px(AmbientTokens.PAD),gap=t.px(AmbientTokens.GAP);
        row.setClipToPadding(false); row.setClipChildren(false);
        int over=feedback instanceof AmbientMotion ? (int)Math.ceil(itemWidth*(AmbientTokens.SCALE-1)/2)+t.px(AmbientTokens.LIFT) : 0;
        pad=Math.max(pad,over);row.setPadding(pad,pad,pad,pad);
        if(dock)row.setBackground(surface(AmbientTokens.translucent(t.palette.glass,t.palette.opacity),AmbientTokens.DOCK_RADIUS));
        for(Item item:items){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(itemWidth,item.immersive ? coverHeight() : item.card ? itemWidth*9/16 : -2);
            if(row.getChildCount()>0)lp.setMarginStart(gap);
            row.addView(item,lp);
        }
        scroll.addView(row); return scroll;
    }
    HorizontalScrollView navigation(List<Item> visibleItems,int itemWidth){
        HorizontalScrollView bar=shelf(visibleItems,itemWidth,false);
        bar.setBackground(surface(t.palette.surface,AmbientTokens.DOCK_RADIUS));
        return bar;
    }
    /** Width is the safe content width after host padding. Wrap cells on narrow displays. */
    LinearLayout grid(List<Item> items,int availableWidth){
        LinearLayout grid=new LinearLayout(context); grid.setOrientation(LinearLayout.VERTICAL);
        int gap=t.px(AmbientTokens.GAP);
        int columns=Math.min(AmbientTokens.COLUMNS,Math.max(1,(availableWidth+gap)/(t.px(AmbientTokens.MIN_CELL)+gap)));
        int width=Math.max(1,(availableWidth-(columns-1)*gap)/columns);
        LinearLayout row=null;
        for(int i=0;i<items.size();i++){
            if(i%columns==0){
                row=new LinearLayout(context); row.setClipChildren(false);
                LinearLayout.LayoutParams line=new LinearLayout.LayoutParams(-1,-2);
                if(i>0)line.topMargin=gap;
                grid.addView(row,line);
            }
            LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(width,-2);
            if(i%columns!=0)cell.setMarginStart(gap);
            row.addView(items.get(i),cell);
        }
        grid.setClipChildren(false);return grid;
    }
    LinearLayout systemList(String title,List<Item> rows){
        LinearLayout list=new LinearLayout(context);list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(surface(t.palette.surfaceRaised,AmbientTokens.CARD_RADIUS));
        int pad=t.px(AmbientTokens.PAD); list.setPadding(pad,pad,pad,pad);
        list.addView(text(title,AmbientTokens.SECTION,AmbientTokens.TITLE_WEIGHT,t.palette.textPrimary));
        for(Item row:rows)list.addView(row,-1,-2);
        return list;
    }
    TextView message(String text,boolean empty){
        TextView v=text(text,empty ? AmbientTokens.LABEL : AmbientTokens.CAPTION,
            AmbientTokens.NORMAL_WEIGHT,t.palette.textSecondary);
        int pad=t.px(AmbientTokens.PAD); v.setPadding(pad,pad/2,pad,pad/2);
        v.setBackground(surface(t.palette.surface,AmbientTokens.CARD_RADIUS));return v;
    }
}
