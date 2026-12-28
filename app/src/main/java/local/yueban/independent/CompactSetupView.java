package local.yueban.independent;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.function.IntConsumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Narrow screens use native, wrapping rows. Only the illustration uses the TV art coordinates. */
final class CompactSetupView extends ScrollView {
    private static final int LIGHT=0xfff9fbff, MINT=0xff99ebd8, INK=0xff0d1b30;
    private static final int PALE=0xffc8d7e9, AMBER=0xffffd19b;
    private static final Typeface MED=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private static final Typeface BOLD=Typeface.DEFAULT_BOLD;
    private final Typeface mark;
    private final LinearLayout content;
    private final ArrayList<View> targets=new ArrayList<>();
    private final IntConsumer clicked;
    private final Runnable back;
    private TvDiagnostics report;
    private Runnable refresh, more;
    private int active;
    private boolean targeted, newPage;
    boolean firstRun;

    CompactSetupView(Context c, IntConsumer clicked, Runnable back) {
        super(c);
        this.clicked=clicked;
        this.back=back;
        Typeface font;
        try { font=c.getResources().getFont(R.font.yueban_wordmark); }
        catch(RuntimeException unavailable) { font=null; }
        mark=font!=null?font:BOLD;
        setFillViewport(true);
        setSmoothScrollingEnabled(false);
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff14243a,0xff2a3b50,0xff55545b,0xff344755,0xff16293a,0xff081424}));
        content=new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16),dp(12),dp(16),dp(28));
        addView(content,new LayoutParams(MATCH_PARENT,WRAP_CONTENT));
    }

    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private static boolean present(String s){return s!=null&&!s.isEmpty();}

    private GradientDrawable pill(int color,int border,int radius){
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(1),border);
        return shape;
    }

    private LinearLayout line(){
        LinearLayout row=new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout panel(int inset){
        LinearLayout panel=new LinearLayout(getContext());
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(inset),dp(inset),dp(inset),dp(inset));
        GradientDrawable glass=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xeb20324a,0xdc192a40,0xe514253a});
        glass.setCornerRadius(dp(22));
        glass.setStroke(dp(1),0x35d7ecff);
        panel.setBackground(glass);
        add(content,panel,16);
        return panel;
    }

    private void add(LinearLayout parent,View child,int gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT);
        lp.topMargin=dp(gap);
        parent.addView(child,lp);
    }

    private TextView text(String value,int size,Typeface face,int color){
        TextView label=new TextView(getContext());
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setTypeface(face);
        label.setIncludeFontPadding(false);
        label.setLineSpacing(dp(2),1.08f);
        return label;
    }

    private void icon(LinearLayout row,String name,int color,int size,int gap){
        View symbol=new View(getContext()){
            @Override protected void onDraw(Canvas canvas){
                TvWizardArt.icon(canvas,name,getWidth()/2f,getHeight()/2f,getWidth(),color);
            }
        };
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(size),dp(size));
        lp.setMarginEnd(dp(gap));
        row.addView(symbol,lp);
    }

    private void header(String title,boolean online,boolean checking){
        newPage=true;
        content.removeAllViews();
        targets.clear();
        active=0;
        scrollTo(0,0);
        LinearLayout row=line();
        LinearLayout up=line();
        up.setMinimumHeight(dp(48));
        up.setTag("wizard:back");
        up.setContentDescription(checking?"取消检测":"返回");
        icon(up,"ChevronLeft",LIGHT,22,1);
        up.addView(text(checking?"取消":"返回",15,MED,LIGHT));
        up.setPadding(0,0,dp(12),0);
        up.setOnClickListener(v->back.run());
        up.setFocusable(false);
        row.addView(up);
        TextView brand=text("悦伴",24,mark,LIGHT);
        brand.setGravity(Gravity.CENTER);
        row.addView(brand,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        if(!checking)icon(row,online?"Wifi":"WifiOff",LIGHT,20,7);
        TextClock clock=new TextClock(getContext());
        clock.setFormat12Hour("HH:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextSize(15);
        clock.setTextColor(LIGHT);
        clock.setTypeface(MED);
        row.addView(clock);
        add(content,row,0);
        add(content,text(title,23,BOLD,LIGHT),12);
    }

    private void progress(TvWizardPage p,boolean hero){
        String[] steps=TvWizardView.STEPS;
        if(!hero)add(content,text("设置进度   "+(p.step+1)+" / "+steps.length,14,MED,PALE),10);
        LinearLayout row=line();
        for(int i=0;i<steps.length;i++){
            boolean current=!hero&&i==p.step;
            boolean past=!hero&&i<p.step;
            boolean done=past&&(p.completed&(1<<i))!=0;
            LinearLayout part=line();
            part.setGravity(Gravity.CENTER);
            part.setPadding(dp(3),dp(9),dp(3),dp(9));
            part.setBackground(pill(current?MINT:0x30101d30,done?0x8899ebd8:0x32ffffff,12));
            int tint=current?INK:done?MINT:LIGHT;
            if(done||past)icon(part,done?"Check":"Minus",tint,16,3);
            else part.addView(text((i+1)+" ",13,BOLD,tint));
            part.addView(text(steps[i],14,current?BOLD:MED,tint));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,WRAP_CONTENT,1);
            if(i>0)lp.setMarginStart(dp(6));
            row.addView(part,lp);
        }
        add(content,row,12);
    }

    private void illustration(String kind,Bitmap coast,boolean hero,boolean summary){
        boolean tv="play".equals(kind)||"guard".equals(kind)||"apps".equals(kind);
        boolean shortScreen=getResources().getConfiguration().screenHeightDp<=680;
        int height=hero?(shortScreen?124:202):summary?(shortScreen?75:120):
                shortScreen?84:targeted?128:150;
        View art=new View(getContext()){
            @Override protected void onDraw(Canvas c){
                float w=hero?960:summary?890:540;
                float h=hero?680:summary?570:tv?390:610;
                float scale=Math.min(getWidth()/w,getHeight()/h);
                int save=c.save();
                c.translate(getWidth()/2f,getHeight()/2f);
                c.scale(scale,scale);
                c.translate(hero?-452:summary?-404:-265,hero?-390:summary?-350:tv?-363:-345);
                TvWizardArt.draw(c,kind,coast,mark);
                c.restoreToCount(save);
            }
        };
        content.addView(art,new LinearLayout.LayoutParams(MATCH_PARENT,dp(height)));
    }

    private LinearLayout fact(String symbol,String label,String value,int color){
        LinearLayout row=line();
        if(present(symbol))icon(row,symbol,PALE,20,7);
        row.addView(text(label,15,MED,LIGHT),new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        TextView result=text(value,14,MED,color);
        result.setGravity(Gravity.END);
        row.addView(result,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        return row;
    }

    void targeted(boolean value){targeted=value;}

    void show(TvWizardPage p,Bitmap coast,int index){
        report=null;
        refresh=more=null;
        boolean hero="hero".equals(p.kind), summary=p.rows!=null;
        boolean checking=!present(p.first)&&!present(p.second);
        header(targeted?"系统检测与故障排查":firstRun?"首次设置":"设置向导",p.lan,checking);
        if(!targeted&&!summary&&!checking)progress(p,hero);
        illustration(p.kind,coast,hero,summary);
        LinearLayout card=panel(16);
        LinearLayout status=line();
        int tint=p.warn?AMBER:p.minor?PALE:MINT;
        icon(status,p.icon,tint,20,7);
        status.addView(text(p.status,15,MED,tint));
        add(card,status,0);
        add(card,text(p.title,hero?26:23,BOLD,LIGHT),10);
        if(present(p.body))add(card,text(p.body,16,Typeface.DEFAULT,0xffe3ebf4),12);
        if(summary)for(String[] entry:p.rows){
            int color="yes".equals(entry[3])?MINT:"pending".equals(entry[3])?AMBER:PALE;
            add(card,fact(entry[0],entry[1],entry[2],color),12);
        }
        if(present(p.note))add(card,text(p.note,14,Typeface.DEFAULT,PALE),12);
        if(checking)return;
        add(content,action(p.first,"wizard:0"),16);
        add(content,action(p.second,"wizard:1"),10);
        if(present(p.shortcut))add(content,action(p.shortcut,"wizard:2"),10);
        select(index);
    }

    private static int tone(TvDiagnostics.Item item){
        return item.tone==TvDiagnostics.Tone.OK?MINT:item.tone==TvDiagnostics.Tone.ISSUE?AMBER:PALE;
    }

    void report(TvDiagnostics data,Runnable rescan,Runnable extras){
        int wanted=data.index();
        report=data;
        refresh=rescan;
        more=extras;
        header("系统检测与故障排查",data.online,false);
        add(content,fact("Monitor",data.model,data.issues>0?data.issues+" 项需处理":
                data.reviewed?"已自动复查":"检测完成",data.issues>0?AMBER:MINT),12);
        add(content,text("点选项目或按确定键，查看处理方法",14,MED,PALE),9);
        LinearLayout card=panel(8);
        for(TvDiagnostics.Item item:data.items){
            LinearLayout entry=new LinearLayout(getContext());
            entry.setOrientation(LinearLayout.VERTICAL);
            entry.setPadding(dp(9),0,dp(9),0);
            LinearLayout title=fact(item.icon,item.title,item.value,tone(item));
            icon(title,"ChevronRight",PALE,18,0);
            title.setMinimumHeight(dp(50));
            add(entry,title,0);
            String description=item.title+"，"+item.value+"。"+item.headline+"。"+item.body+"。"+item.action;
            if(data.reviewed&&data.origin==item.id){
                String review=item.tone==TvDiagnostics.Tone.ISSUE?"复查仍需处理":
                        item.tone==TvDiagnostics.Tone.OK?"复查通过":"已复查";
                add(entry,text(review+" · "+item.headline,15,MED,tone(item)),0);
                if(data.before!=null&&data.before.id==item.id){
                    add(entry,fact("Clock","设置前",data.before.value,tone(data.before)),9);
                    description+="。设置前，"+data.before.value;
                }
                add(entry,fact("CircleCheck","本次复查",item.value,tone(item)),8);
                entry.setPadding(dp(9),0,dp(9),dp(13));
                description+="。"+review+"，本次复查，"+item.value;
            }
            bind(entry,"diagnosis:"+item.id,description,true);
            add(card,entry,2);
        }
        LinearLayout buttons=line();
        buttons.addView(action("重新检测","diagnosis:refresh"),new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,WRAP_CONTENT,1);
        lp.setMarginStart(dp(10));
        buttons.addView(action("更多检测","diagnosis:more"),lp);
        add(content,buttons,16);
        select(wanted);
    }

    private View action(String label,String tag){
        TextView button=text(label,16,BOLD,LIGHT);
        button.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_selected},{}},new int[]{INK,LIGHT}));
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(dp(50));
        button.setPadding(dp(10),dp(10),dp(10),dp(10));
        bind(button,tag,label,false);
        return button;
    }

    private void bind(View button,String tag,String description,boolean row){
        int index=targets.size();
        targets.add(button);
        button.setTag(tag);
        button.setContentDescription(description);
        StateListDrawable background=new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_pressed,android.R.attr.state_selected},
                pill(row?0x4699ebd8:MINT,MINT,13));
        background.addState(new int[]{android.R.attr.state_pressed},pill(0x4699ebd8,MINT,13));
        background.addState(new int[]{android.R.attr.state_selected},pill(row?0x2399ebd8:LIGHT,row?MINT:LIGHT,13));
        background.addState(new int[]{},pill(row?0:0x20ffffff,row?0:0x35d7ecff,13));
        button.setBackground(background);
        button.setFocusable(true);
        button.setFocusableInTouchMode(true);
        button.setOnFocusChangeListener((v,focused)->{if(focused&&!newPage)highlight(index);});
        button.setOnTouchListener((v,event)->{
            // A touch-mode focusable otherwise needs a second tap to activate it.
            // Wait for UP so a drag through the report does not select a different row.
            if(event.getActionMasked()==MotionEvent.ACTION_UP && event.getX()>=0 && event.getX()<v.getWidth()
                    && event.getY()>=0 && event.getY()<v.getHeight())v.requestFocus();
            return false;
        });
        button.setOnClickListener(v->{
            select(index);
            if(report!=null)pressReport();
            else clicked.accept(index);
        });
    }

    private void highlight(int index){
        active=index;
        if(report!=null&&index<report.items.size())report.selected=report.items.get(index).id;
        for(int i=0;i<targets.size();i++)targets.get(i).setSelected(i==index);
    }

    int selected(){return active;}
    int lastChoice(){return targets.size()-1;}

    void select(int index){
        if(targets.isEmpty())return;
        highlight(Math.max(0,Math.min(index,lastChoice())));
        if(!newPage)revealSelection();
    }

    private void revealSelection(){
        View target=targets.get(active);
        target.requestFocus();
        target.requestRectangleOnScreen(new Rect(0,-dp(6),target.getWidth(),target.getHeight()+dp(6)),true);
    }

    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        super.onLayout(changed,l,t,r,b);
        if(!newPage)return;
        newPage=false;
        // The host handles D-pad events even when the system stays in touch mode.
        // Never scroll the active action back off screen after restoring its focus.
        if(!targets.isEmpty())revealSelection();
    }

    void pressReport(){
        if(report==null)return;
        if(active==report.items.size())refresh.run();
        else if(active>report.items.size())more.run();
        else clicked.accept(active);
    }

    void navigateReport(int code){
        if(report==null)return;
        int count=report.items.size();
        switch(code){
            case KeyEvent.KEYCODE_DPAD_RIGHT:select(active<count?count:count+1);break;
            case KeyEvent.KEYCODE_DPAD_LEFT:select(active>count?count:report.index());break;
            case KeyEvent.KEYCODE_DPAD_UP:select(active>=count?report.index():active-1);break;
            case KeyEvent.KEYCODE_DPAD_DOWN:select(active<count?active+1:active);break;
        }
    }
}
