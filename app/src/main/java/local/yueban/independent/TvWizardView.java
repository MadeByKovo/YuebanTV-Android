package local.yueban.independent;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.view.MotionEvent;
import android.view.TouchDelegate;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.function.IntConsumer;

import static local.yueban.independent.TvWizardArt.icon;

/** Native focus targets share the same 1920 × 1080 coordinate space as the artwork. */
final class TvWizardView extends FrameLayout {
    static final String[] STEPS = {"手机遥控", "默认桌面", "外接显示"};
    private static final String[] SYMBOLS = {"Smartphone", "House", "Monitor"};
    private static final int LIGHT = 0xfff9fbff, MINT = 0xff99ebd8, INK = 0xff0d1b30;
    private static final Typeface REG = Typeface.DEFAULT, BOLD = Typeface.DEFAULT_BOLD;
    private static final Typeface MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Shader.TileMode CLAMP = Shader.TileMode.CLAMP;
    private static final float[] STOPS = {0,.16f,.25f,.37f,.43f,.48f,.52f,.56f,.60f,.64f,.7f,.81f,1};
    // Sunset behind frosted glass, without retaining a full-screen blurred bitmap.
    private final Shader sky = new LinearGradient(0,0,0,1080, new int[]{
            0xff14243a,0xff2a3b50,0xff464f5c,0xff615e65,0xff756868,0xff776761,0xff6f645d,
            0xff5e5c5b,0xff47525a,0xff344755,0xff243949,0xff16293a,0xff081424}, STOPS, CLAMP);
    private final Shader sunset = new LinearGradient(0,0,0,1080, new int[]{
            0xff263d59,0xff425a73,0xff5c6b7c,0xff847d82,0xff9a8782,0xffad9282,0xffa28d7b,
            0xff858177,0xff657074,0xff46606e,0xff324d5e,0xff1e384b,0xff0c1d2f}, STOPS, CLAMP);
    private final Shader shade = new LinearGradient(0,0,1430,0,0x97061122,0x00061122,CLAMP);
    private final Shader dusk = new LinearGradient(0,0,1520,0,
            new int[]{0xf809172c,0xab102238,0x00102238}, new float[]{0,.47f,1}, CLAMP);
    private final Shader glass = new LinearGradient(510,199,1810,845,
            new int[]{0xd620324a,0xba192a40,0xbe14253a}, null, CLAMP);
    private final Shader depth = new LinearGradient(0,199,0,895,0x2207172b,0x6907172b,CLAMP);
    private final Shader glow = new RadialGradient(1540,515,320,0x22aecdf0,0x00aecdf0,CLAMP);
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint type = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private RectF[] bounds = {new RectF(),new RectF(),new RectF()};
    private Button[] targets = new Button[0];
    private final Button backButton;
    private int detailIndex=-1;
    private final IntConsumer clicked;
    private final Typeface mark;
    private TvWizardPage page;
    private Bitmap coast;
    private boolean hero, finish, checking;
    private String[] lines, notes;
    private float scale = 1, dx, dy;
    private int active;
    private String time = "";
    private final Runnable tick = this::updateClock;

    TvWizardView(Context c, IntConsumer clicked) {
        this(c,clicked,null);
    }

    TvWizardView(Context c, IntConsumer clicked, Runnable back) {
        super(c);
        setWillNotDraw(false);
        setBackgroundColor(0xff081424);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        Typeface font;
        try { font = c.getResources().getFont(R.font.yueban_wordmark); }
        catch (RuntimeException unavailable) { font = null; }
        mark = font != null ? font : BOLD;
        this.clicked=clicked;
        ensureButtons(3);
        backButton=new Button(c);
        backButton.setStateListAnimator(null);
        backButton.setBackground(null);
        backButton.setTag("wizard:back");
        if(back!=null)backButton.setOnClickListener(v->back.run());
        else backButton.setVisibility(GONE);
        backButton.setFocusable(false);
        addView(backButton);
    }

    private void ensureButtons(int count){
        if(targets.length>=count)return;
        int start=targets.length;
        targets=java.util.Arrays.copyOf(targets,count);
        bounds=java.util.Arrays.copyOf(bounds,count);
        for(int i=start;i<count;i++){
            bounds[i]=new RectF();
            final int choice = i;
            Button button = new Button(getContext());
            button.setStateListAnimator(null);
            button.setBackground(null);
            button.setTag("wizard:" + i);
            button.setFocusable(true);
            button.setFocusableInTouchMode(true);
            button.setOnFocusChangeListener((v, focused) -> {
                if (focused) highlight(choice);
            });
            button.setOnTouchListener((v, event) -> {
                if (event.getAction() == MotionEvent.ACTION_DOWN) v.requestFocus();
                return false;
            });
            button.setOnClickListener(v -> {
                select(choice);
                if(report!=null)pressReport();else clicked.accept(choice);
            });
            targets[i] = button;
            addView(button);
        }
    }

    private TvDiagnostics report;
    private boolean targeted;
    boolean firstRun;
    private Runnable more, refresh;
    private float rowPitch(){return Math.min(85f,601f/report.items.size());}
    private float rowY(int i){return 304+(i+.5f)*rowPitch();}
    void targeted(boolean value){targeted=value;}
    void report(TvDiagnostics data,Runnable rescan,Runnable extras){
        int wanted=data.index();
        report=data;
        refresh=rescan;
        more=extras;
        checking=false;
        hero=finish=false;
        backButton.setContentDescription("返回");
        detailIndex=-1;
        int count=data.items.size();
        ensureButtons(count+2);
        for(int i=0;i<targets.length;i++){
            Button b=targets[i];
            if(i>=count+2){b.setVisibility(INVISIBLE);continue;}
            if(i<count){
                TvDiagnostics.Item item=data.items.get(i);
                float y=rowY(i),h=rowPitch()/2-2;
                bounds[i].set(144,y-h,882,y+h);
                b.setTag("diagnosis:"+item.id);
                b.setContentDescription(item.title+"，"+item.value+"。"+item.headline+"。"+item.body+"。"+item.action);
            }else{
                float x=i==count?1330:1580;
                bounds[i].set(x,953,x+226,1036);
                b.setTag(i==count?"diagnosis:refresh":"diagnosis:more");
                b.setContentDescription(i==count?"重新检测":"更多检测");
            }
            b.setVisibility(VISIBLE);
        }
        setContentDescription("系统检测与故障排查。"+data.model+"。"+data.issues+" 项需处理");
        select(wanted);
        requestLayout();
        invalidate();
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
            case android.view.KeyEvent.KEYCODE_DPAD_RIGHT:select(active<count?count:count+1);break;
            case android.view.KeyEvent.KEYCODE_DPAD_LEFT:select(active>count?count:report.index());break;
            case android.view.KeyEvent.KEYCODE_DPAD_UP:select(active>=count?report.index():active-1);break;
            case android.view.KeyEvent.KEYCODE_DPAD_DOWN:select(active<count?active+1:active);break;
        }
    }
    // The right-hand prompt performs the selected row's action, without creating a
    // duplicate D-pad stop or a second implementation of the command.
    private void detailTouchTarget(){
        if(report==null || getWidth()==0)return;
        int index=report.index();
        if(detailIndex==index)return;
        detailIndex=index;
        Rect hit=new Rect(Math.round(dx+1000*scale),Math.round(dy+784*scale),
                Math.round(dx+1768*scale),Math.round(dy+898*scale));
        setTouchDelegate(new TouchDelegate(hit,targets[index]));
    }
    private static final int PALE=0xffc8d7e9, AMBER=0xffffd19b;
    private void reportBox(Canvas c,float x,float right){
        c.drawRoundRect(x,183,right,930,44,44,gradient(glass));
        c.drawRoundRect(x,183,right,930,44,44,gradient(depth));
        c.drawRoundRect(x,183,right,930,44,44,stroke(0x35d7ecff,2));
    }
    private void drawReport(Canvas c){
        reportBox(c,112,914);
        reportBox(c,960,1808);
        int count=report.items.size();
        icon(c,"Monitor",185,250,36,PALE);
        label(c,report.model,220,250,33,BOLD,LIGHT,415);
        boolean error=report.issues>0;
        int statusColor=error?AMBER:report.reviewed?MINT:PALE;
        icon(c,error?"CircleAlert":report.reviewed?"CircleCheck":"Info",700,250,30,statusColor);
        label(c,error?report.issues+" 项需处理":report.reviewed?"已自动复查":"检测完成",728,250,27,MED,statusColor,150);
        c.drawLine(170,288,854,288,stroke(0x37d8edff,1.6f));
        for(int i=0;i<count;i++){
            TvDiagnostics.Item row=report.items.get(i);
            float y=rowY(i);
            boolean focus=active==i;
            if(focus)c.drawRoundRect(bounds[i],22,22,color(LIGHT));
            int tint=focus?INK:PALE;
            icon(c,row.icon,184,y,36,tint);
            label(c,row.title,220,y,32,focus?BOLD:MED,focus?INK:LIGHT,302);
            boolean good=row.tone==TvDiagnostics.Tone.OK,bad=row.tone==TvDiagnostics.Tone.ISSUE;
            int value=focus?(good?0xff107565:bad?0xffa14912:0xff415774):good?MINT:bad?AMBER:PALE;
            String glyph=good?"CircleCheck":bad?"CircleAlert":"Clock";
            float size=fit(row.value,28,MED,246);
            type.setTextSize(size);
            icon(c,glyph,788-type.measureText(row.value),y,29,value);
            text(c,row.value,813,y,size,MED,value,246,Paint.Align.RIGHT);
            icon(c,"ChevronRight",848,y,28,tint);
        }
        TvDiagnostics.Item item=report.find(report.selected);
        boolean review=report.reviewed&&report.origin==item.id;
        boolean issue=item.tone==TvDiagnostics.Tone.ISSUE;
        boolean good=item.tone==TvDiagnostics.Tone.OK;
        int tone=issue?AMBER:good?MINT:PALE;
        String state=review?(issue?"复查仍需处理":good?"复查通过":"已复查"):(issue?"故障定位":"检测详情");
        icon(c,issue?"CircleAlert":good?"CircleCheck":"Info",1040,264,36,tone);
        label(c,state+" · "+item.title,1069,264,29,MED,tone,670);
        label(c,item.headline,1022,344,55,BOLD,LIGHT,724);
        float pitch=Math.min(54,148f/Math.max(1,lines.length));
        for(int i=0;i<lines.length;i++)
            label(c,lines[i],1022,459+(i-(lines.length-1)*.5f)*pitch,Math.min(33,pitch*.8f),REG,0xffe3ebf4,724);
        c.drawLine(1022,541,1746,541,stroke(0x37d8edff,1.6f));
        c.drawLine(1022,722,1746,722,stroke(0x37d8edff,1.6f));
        boolean prior=review&&report.before!=null&&report.before.id==item.id;
        TvDiagnostics.Item fact=prior?report.before:report.related(item.id);
        reportFact(c,594,prior?"Clock":fact.icon,prior?"设置前":fact.title,fact);
        reportFact(c,671,review?"CircleCheck":item.icon,review?"本次复查":item.title,item);
        c.drawRoundRect(1022,819,1084,862,10,10,stroke(0xb099ebd8,2));
        text(c,"OK",1053,841,23,BOLD,MINT,56,Paint.Align.CENTER);
        label(c,item.action,1102,841,32,MED,MINT,572);
        icon(c,"ArrowRight",1126+Math.min(566,type.measureText(item.action)),841,34,MINT);
        for(int k=count;k<count+2;k++){
            RectF rect=bounds[k];
            c.drawRoundRect(rect,21,21,color(active==k?LIGHT:0x20ffffff));
            text(c,k==count?"重新检测":"更多检测",rect.centerX(),994,28,MED,active==k?INK:LIGHT,206,Paint.Align.CENTER);
        }
    }
    private void reportFact(Canvas c,int y,String glyph,String label,TvDiagnostics.Item value){
        icon(c,glyph,1040,y,32,PALE);
        label(c,label,1070,y,30,REG,0xffe1ebf7,350);
        text(c,value.value,1746,y,30,MED,value.tone==TvDiagnostics.Tone.OK?MINT:
                value.tone==TvDiagnostics.Tone.ISSUE?AMBER:PALE,310,Paint.Align.RIGHT);
    }

    void show(TvWizardPage p, Bitmap coast, int index) {
        if(report!=null){
            report=null;
            for(int i=0;i<3;i++)targets[i].setTag("wizard:"+i);
        }
        page = p;
        this.coast = coast;
        hero = "hero".equals(p.kind);
        finish = p.rows != null;
        checking = !present(p.first) && !present(p.second);
        setTouchDelegate(null);
        detailIndex=-1;
        lines=wrap(p.body,706,31);
        notes=wrap(p.note,660,26);
        backButton.setContentDescription(backLabel());
        StringBuilder description = new StringBuilder(title()).append('。');
        if (!targeted && !hero && !finish) description.append(stepLabel(p.step)).append('。');
        description.append(p.status).append('。').append(p.title).append('。');
        if (p.body != null) description.append(p.body);
        if (hero&&!checking) for (String step : STEPS) description.append('。').append(step);
        if (finish && p.rows != null) for (String[] row : p.rows)
            description.append(row[1]).append('，').append(row[2]).append('。');
        if (p.note != null) description.append(p.note);
        setContentDescription(description);
        targets[0].setContentDescription(p.first);
        targets[1].setContentDescription(p.second);
        targets[2].setContentDescription(p.shortcut);
        for (int i=0; i<targets.length; i++){
            targets[i].setVisibility(checking || i>lastChoice() ? INVISIBLE : VISIBLE);
            if(checking)targets[i].setSelected(false);
        }
        positionButtons();
        requestLayout();
        if (!checking) select(index);
        invalidate();
    }

    private void highlight(int index) {
        active = index;
        if(report!=null&&index<report.items.size()){
            TvDiagnostics.Item item=report.items.get(index);
            report.selected=item.id;
            lines=wrap(item.body,724,31);
            detailTouchTarget();
        }
        for(int i=0;i<targets.length;i++)targets[i].setSelected(index==i);
        invalidate();
    }

    void select(int index) {
        if(report==null && (page==null || checking))return;
        highlight(Math.max(0,Math.min(index,lastChoice())));
        targets[active].requestFocus();
    }

    int lastChoice() { return report!=null?report.items.size()+1:present(page.shortcut) ? 2 : 1; }
    int selected() { return active; }

    private void updateClock() {
        removeCallbacks(tick);
        if (!isAttachedToWindow() || getWindowVisibility() != VISIBLE) return;
        long now = System.currentTimeMillis();
        time = DateFormat.format("HH:mm", now).toString();
        invalidate();
        postDelayed(tick, 60000 - now % 60000);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateClock();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        updateClock();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    private static boolean present(String s) { return s != null && !s.isEmpty(); }

    private String[] wrap(String value,int width,int size){
        if(!present(value))return new String[0];
        type.setTypeface(REG);
        type.setTextSize(size);
        ArrayList<String> result=new ArrayList<>();
        for(String paragraph:value.split("\\n")){
            while(type.measureText(paragraph)>width){
                int end=Math.max(1,type.breakText(paragraph,true,width,null));
                // Avoid a line containing just the closing words or punctuation.
                if(paragraph.length()-end<5)end=Math.min(end,(paragraph.length()+1)/2);
                while(end>1&&end<paragraph.length()&&"，。；、！？）」".indexOf(paragraph.charAt(end))>=0)end--;
                result.add(paragraph.substring(0,end));
                paragraph=paragraph.substring(end);
            }
            result.add(paragraph);
        }
        return result.toArray(new String[0]);
    }

    private float buttonWidth(String text, String symbol) {
        type.setTypeface(BOLD);
        type.setTextSize(hero || finish ? 33 : 32);
        return Math.max(228, type.measureText(text) + (hero || finish ? 94 : 80)
                + (present(symbol) ? 51 : 0));
    }

    private void positionButtons() {
        if(checking)return;
        float x = hero || finish ? 117 : 590;
        float y = hero ? 751 : finish ? 797 : 739;
        float h = hero || finish ? 94 : 88;
        // Keep the optional action in the same column as the two regular actions.
        if (present(page.shortcut)) {
            float first=buttonWidth(page.first,page.firstIcon);
            float second=buttonWidth(page.second,page.secondIcon);
            float third=buttonWidth(page.shortcut,"");
            float factor=686/(first+second+third);
            bounds[0].set(x,y,x+first*factor,y+h);
            bounds[1].set(bounds[0].right+21,y,bounds[0].right+21+second*factor,y+h);
            bounds[2].set(bounds[1].right+21,y,x+728,y+h);
            return;
        }
        bounds[2].setEmpty();
        float first = buttonWidth(page.first, page.firstIcon);
        float second = buttonWidth(page.second, page.secondIcon);
        float factor = Math.min(1f, (hero || finish ? 740 : 680) / (first + second));
        bounds[0].set(x,y,x + first * factor,y + h);
        x = bounds[0].right + 30;
        bounds[1].set(x,y,x + second * factor,y + h);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = resolveSize(1920,widthSpec), h = resolveSize(1080,heightSpec);
        setMeasuredDimension(w,h);
        scale = Math.min(w / 1920f, h / 1080f);
        dx = (w - scale * 1920) / 2;
        dy = (h - scale * 1080) / 2;
        backButton.measure(MeasureSpec.makeMeasureSpec(Math.round(226*scale),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.round(84*scale),MeasureSpec.EXACTLY));
        for (int i = 0; i < targets.length; i++) {
            targets[i].measure(MeasureSpec.makeMeasureSpec(Math.round(bounds[i].width() * scale),MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.round(bounds[i].height() * scale),MeasureSpec.EXACTLY));
        }
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int left=Math.round(dx+(checking?98:442)*scale),top=Math.round(dy+952*scale);
        backButton.layout(left,top,left+backButton.getMeasuredWidth(),top+backButton.getMeasuredHeight());
        for (int i = 0; i < targets.length; i++) {
            View button = targets[i];
            int x = Math.round(dx + bounds[i].left * scale);
            int y = Math.round(dy + bounds[i].top * scale);
            button.layout(x,y,x + button.getMeasuredWidth(),y + button.getMeasuredHeight());
        }
        // A newly visible shortcut may still have zero width when show() requests focus.
        if (!checking && (page!=null || report!=null) && !targets[active].hasFocus()) targets[active].requestFocus();
        if(changed)detailIndex=-1;
        detailTouchTarget();
    }

    private Paint color(int color) {
        brush.setShader(null);
        brush.setStyle(Paint.Style.FILL);
        brush.setColor(color);
        return brush;
    }

    private Paint gradient(Shader shader) {
        color(0xffffffff).setShader(shader);
        return brush;
    }

    private Paint stroke(int color, float width) {
        color(color).setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(width);
        return brush;
    }

    private float fit(String text, float size, Typeface face, float width) {
        type.setTypeface(face);
        type.setTextSize(size);
        float measured = type.measureText(text);
        return measured > width ? size * width / measured : size;
    }

    private void text(Canvas c, String text, float x, float cy, float size, Typeface face, int color,
                      float width, Paint.Align align) {
        if (!present(text)) return;
        type.setTextSize(fit(text,size,face,width));
        type.setColor(color);
        type.setTextAlign(align);
        c.drawText(text,x,cy - (type.ascent() + type.descent()) / 2,type);
    }

    private void label(Canvas c, String text, float x, float cy, float size, Typeface face, int color, float width) {
        text(c,text,x,cy,size,face,color,width,Paint.Align.LEFT);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (page == null && report==null) return;
        int save = c.save();
        c.translate(dx,dy);
        c.scale(scale,scale);
        boolean full = hero || finish;
        c.drawRect(0,0,1920,1080,gradient(full ? sunset : sky));
        c.drawRect(0,0,1920,1080,gradient(full ? dusk : shade));
        chrome(c);
        if(report!=null){drawReport(c);c.restoreToCount(save);return;}
        if (hero) welcome(c);
        else if (finish) summary(c);
        else panel(c);
        int art = c.save();
        c.translate(full ? 930 : 1278,full ? 202 : 201);
        TvWizardArt.draw(c,page.kind,coast,mark);
        c.restoreToCount(art);
        if (present(page.first)) button(c,0,page.first,page.firstIcon);
        if (present(page.second)) button(c,1,page.second,page.secondIcon);
        if (present(page.shortcut)) button(c,2,page.shortcut,"");
        c.restoreToCount(save);
    }

    private void chrome(Canvas c) {
        label(c,"悦伴",112,97,49,mark,LIGHT,112);
        c.drawLine(236,81,236,113,stroke(0x46ffffff,2));
        label(c,title(),266,97,32,MED,0xffe7edf5,540);
        if (!checking) icon(c,(report!=null?report.online:page.lan) ? "Wifi" : "WifiOff",1670,97,36,LIGHT);
        text(c,time,1808,97,34,MED,LIGHT,106,Paint.Align.RIGHT);
        int muted = 0xffdae2ee;
        if (checking) {
            c.drawRoundRect(112,975,158,1013,10,10,stroke(0xa0d5e2f5,2));
            icon(c,"CornerUpLeft",135,994,23,muted);
            label(c,backLabel(),172,994,26,REG,muted,180);
            return;
        }
        c.drawRoundRect(112,975,186,1013,10,10,stroke(0xa0d5e2f5,2));
        c.drawRoundRect(296,975,348,1013,10,10,brush);
        c.drawRoundRect(458,975,504,1013,10,10,brush);
        icon(c,report!=null?"ArrowUp":"ArrowLeft",134,994,23,muted);
        icon(c,report!=null?"ArrowDown":"ArrowRight",163,994,23,muted);
        label(c,"选择",200,994,26,REG,muted,90);
        text(c,"OK",322,994,21,BOLD,muted,44,Paint.Align.CENTER);
        label(c,"确定",362,994,26,REG,muted,90);
        icon(c,"CornerUpLeft",481,994,23,muted);
        label(c,backLabel(),518,994,26,REG,muted,180);
        if(report!=null){
            icon(c,"ArrowRight",675,994,28,muted);
            label(c,"检测选项",703,994,26,REG,muted,180);
        }
    }

    private String title(){
        return report!=null||targeted?"系统检测与故障排查":firstRun?"首次设置":"设置向导";
    }

    private String backLabel(){
        if(report!=null)return "返回";
        if(checking)return "取消检测";
        if(hero)return "跳过设置";
        if("CircleHelp".equals(page.icon))return "返回上一步";
        if(page.first.startsWith("返回"))return page.first;
        if(page.second.startsWith("返回"))return page.second;
        return "返回";
    }

    private void status(Canvas c, float x, float y) {
        int tint = page.warn ? 0xffffd39a : page.minor ? 0xffc8ddf5 : MINT;
        icon(c,page.icon,x + 17,y,35,tint);
        label(c,page.status,x + 47,y,29,MED,tint,655);
    }

    private void welcome(Canvas c) {
        status(c,118,285);
        label(c,page.title,118,383,90,BOLD,LIGHT,768);
        label(c,page.body,118,490,34,REG,0xffe3ebf4,790);
        if(checking)return;
        for (int i = 0; i < 3; i++) {
            float x = 136 + i * 244;
            icon(c,SYMBOLS[i],x,602,37,0xffc6e2f3);
            label(c,STEPS[i],x + 33,602,32,MED,LIGHT,150);
            if (i < 2) c.drawLine(x + 193,588,x + 193,616,stroke(0x44ffffff,2));
        }
    }

    private void summary(Canvas c) {
        status(c,118,190);
        label(c,page.title,118,266,76,BOLD,LIGHT,770);
        if (page.rows != null) for (int i = 0; i < page.rows.length; i++) {
            String[] row = page.rows[i];
            float spacing = page.rows.length>6 ? 51 : 61;
            float y = 375 + i * spacing;
            icon(c,row[0],133,y,30,0xffd5e4f2);
            label(c,row[1],168,y,29,MED,LIGHT,262);
            int color = "yes".equals(row[3]) ? MINT : "pending".equals(row[3]) ? 0xffefdbb9 : 0xffcddcec;
            text(c,row[2],822,y,29,MED,color,374,Paint.Align.RIGHT);
            if (i + 1 < page.rows.length) c.drawLine(118,y + spacing/2,822,y + spacing/2,stroke(0x2affffff,1.5f));
        }
        label(c,page.note,118,727,26,REG,0xffd4deea,766);
    }

    private String stepLabel(int i){
        return STEPS[i];
    }

    private void progress(Canvas c) {
        label(c,"设置进度",116,276,28,MED,0xffced8e4,125);
        label(c,(page.step + 1) + " / 3",253,276,31,MED,LIGHT,100);
        for (int i = 0; i < 3; i++) {
            float y = 382 + 140 * i;
            boolean current = page.step == i;
            boolean past = i < page.step;
            boolean done = past && (page.completed & (1 << i)) != 0;
            if (i < 2) c.drawLine(145,y + 42,145,y + 98,stroke(done ? 0x8099ebd8 : 0x40ffffff,2));
            if (current) {
                c.drawCircle(145,y,41,color(0x1aa6ead9));
                c.drawCircle(145,y,33,color(MINT));
            } else {
                if (done) c.drawCircle(145,y,33,color(0x88356465));
                c.drawCircle(145,y,33,stroke(done ? 0x9690e3cf : 0x65d6e3ee,2));
            }
            if (past || done) icon(c,done ? "Check" : "Minus",145,y,33,done ? MINT : 0xffc1cddc);
            else text(c,String.valueOf(i + 1),145,y,32,BOLD,current ? INK : 0xffc1cddc,48,Paint.Align.CENTER);
            label(c,stepLabel(i),206,y,33,current ? BOLD : MED,current ? LIGHT : 0xffc1cddc,260);
        }
    }

    private void diagnosisPath(Canvas c){
        // A diagnostic item can be opened directly, independently of the three tour steps.
        String name="单项排查",symbol=page.icon;
        for(TvDiagnostics.Id item:TvDiagnostics.Id.values()){
            if(page.status.contains(item.title)){
                name=item.title;
                symbol=item.icon;
                break;
            }
        }
        label(c,"排查路径",116,276,28,MED,0xffced8e4,180);
        c.drawCircle(145,382,33,stroke(0x65d6e3ee,2));
        icon(c,"Menu",145,382,33,PALE);
        label(c,"检测结果",206,382,33,MED,PALE,260);
        c.drawLine(145,424,145,480,stroke(0x8099ebd8,2));
        c.drawCircle(145,522,41,color(0x1aa6ead9));
        c.drawCircle(145,522,33,color(MINT));
        icon(c,symbol,145,522,33,INK);
        label(c,name,206,522,33,BOLD,LIGHT,260);
    }

    private void panel(Canvas c) {
        if(targeted)diagnosisPath(c);else progress(c);
        c.drawRoundRect(510,199,1810,895,48,48,gradient(glass));
        c.drawRoundRect(510,199,1810,895,48,48,gradient(depth));
        c.drawRoundRect(510,199,1810,895,48,48,gradient(glow));
        c.drawRoundRect(510,199,1810,895,48,48,stroke(0x28d7ecff,2));
        status(c,587,289);
        label(c,page.title,587,378,63,BOLD,LIGHT,708);
        float lastNote=Math.min(690,565+56*Math.max(0,lines.length-1)+36*Math.max(0,notes.length-1));
        float noteTop=lastNote-36*Math.max(0,notes.length-1);
        float leading = Math.min(56,(noteTop-52-465)/Math.max(1,lines.length-1));
        float size = Math.min(34,leading * .75f);
        for (int i = 0; i < lines.length; i++) {
            label(c,lines[i],587,465 + i * leading,size,REG,0xffe3ebf4,706);
        }
        if (notes.length>0) {
            icon(c,"Info",602,noteTop,29,0xffc3d1e3);
            for(int i=0;i<notes.length;i++)
                label(c,notes[i],628,noteTop+36*i,27,REG,0xffc3d1e3,660);
        }
    }

    private void button(Canvas c, int i, String title, String symbol) {
        boolean on = active == i;
        RectF b = bounds[i];
        int save = c.save();
        if (on) c.scale(1.035f,1.035f,b.centerX(),b.centerY());
        c.drawRoundRect(b,24,24,color(on ? LIGHT : 0x26ffffff));
        if (!on) c.drawRoundRect(b,24,24,stroke(0x18ffffff,2));
        float extra = present(symbol) ? 51 : 0;
        int tint = on ? INK : LIGHT;
        float width = b.width() - extra - 40;
        Typeface face = on ? BOLD : MED;
        float size = fit(title,hero || finish ? 33 : 32,face,width);
        text(c,title,b.centerX() - extra / 2,b.centerY(),size,face,tint,width,Paint.Align.CENTER);
        if (extra > 0) icon(c,symbol,b.centerX() + type.measureText(title) / 2 + 9,b.centerY(),33,tint);
        c.restoreToCount(save);
    }
}
