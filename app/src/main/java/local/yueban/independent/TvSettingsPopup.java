package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;

/** Wide poster desktop and child activities. Keep Android's actual list, buttons, input fields and callbacks. */
final class TvSettingsPopup {
    private final Activity host;
    private final float unit;
    private final int maxHeight;
    private static final int WHITE=TvSettingsScene.WHITE, INK=TvSettingsScene.DARK;
    private static final int[] ACTIVE={android.R.attr.state_focused}, SELECTED={android.R.attr.state_selected};
    private static final int[] PRESS={android.R.attr.state_pressed}, REST={};
    private int px(int n){return Math.max(1,Math.round(unit*n));}

    static boolean enabled(Activity a){
        return AppleTvStyle.television(a) && !ScreenRoute.cover(a) && ResponsiveLayout.from(a).twoPane();
    }

    // Match the owner before WindowManager sees the first frame. Do not let a
    // child dialog briefly reveal system bars and resize the activity below.
    static void prepare(Activity a,Window w){
        w.setWindowAnimations(0);
        w.getDecorView().setSystemUiVisibility(a.getWindow().getDecorView().getSystemUiVisibility());
    }
    static void fullscreen(Activity a,Window w){
        prepare(a,w);
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT);
    }
    TvSettingsPopup(Activity a){
        host=a;
        ResponsiveLayout r=ResponsiveLayout.from(a);
        unit=Math.min(r.availableWidthPx/1920f,r.availableHeightPx/1080f);
        maxHeight=px(900);
    }
    TvSettingsPopup(Activity a,Window w){
        this(a);
        prepare(a,w);
        w.setGravity(Gravity.CENTER);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(.61f);
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.getDecorView().setPadding(0,0,0,0);
        w.setLayout(px(936),ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    // Attach can reset an early focus request in touch mode. Set the initial
    // target once, without overriding a later key or pointer selection.
    static void initial(android.app.Dialog dialog,View target){
        target.setFocusedByDefault(true);
        boolean touch=target.isFocusableInTouchMode();
        target.setFocusableInTouchMode(true);
        target.requestFocus();
        dialog.getWindow().getDecorView().post(()->{
            if(dialog.isShowing() && target.isShown()){
                View current=dialog.getCurrentFocus();
                if(current==null || current==target)target.requestFocusFromTouch();
            }
            if(!touch)target.setFocusableInTouchMode(false);
        });
    }
    static void feature(Activity a,TextView row){
        TvSettingsPopup ui=new TvSettingsPopup(a);
        ui.control(row,false);
        row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        row.setPadding(ui.px(24),ui.px(8),ui.px(24),ui.px(8));
    }
    // The TV panel already pads its heading and footer. Do not stack the
    // phone form's density-based insets on top of the TV spacing.
    static void fitRows(Activity a,LinearLayout body){
        if(!enabled(a))return;
        TvSettingsPopup ui=new TvSettingsPopup(a);
        body.setPadding(ui.px(18),0,ui.px(18),0);
        for(int i=1;i<body.getChildCount();i++){
            View child=body.getChildAt(i);
            ((LinearLayout.LayoutParams)child.getLayoutParams()).topMargin=ui.px(12);
        }
    }
    // Specialised panels retain their geometry, scroll handlers, artwork and input.
    static void panel(Activity a,Window w,View root){
        prepare(a,w);
        TvSettingsPopup ui=new TvSettingsPopup(a);
        root.setTag("tv:popup");
        root.setBackground(ui.surface());
        ui.tint(root);
    }
    static void floating(Activity a,Window w,View root){
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(.61f);
        panel(a,w,root);
    }
    // Preserve platform progress bars, PIN prompts and custom browser layouts.
    static void browser(Activity a,Window w){
        prepare(a,w);
        TvSettingsPopup ui=new TvSettingsPopup(a);
        w.setBackgroundDrawable(ui.surface());
        w.setDimAmount(.61f);
        ui.tint(w.getDecorView());
    }
    private void tint(View v){
        if(v instanceof EditText){styleCustom(v,null);return;}
        if(v instanceof TextView){
            TextView text=(TextView)v;
            if(v.isFocusable()){
                int left=v.getPaddingLeft(),top=v.getPaddingTop(),right=v.getPaddingRight(),bottom=v.getPaddingBottom();
                int radius=Math.min(px(23),v.getLayoutParams()!=null && v.getLayoutParams().height>0?
                        v.getLayoutParams().height/3:px(23));
                colors(text,false,radius);
                v.setPadding(left,top,right,bottom);
            }else text.setTextColor(TvSettingsScene.SECONDARY);
        }else if(v instanceof ViewGroup && !(v instanceof AdapterView)){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)tint(group.getChildAt(i));
        }
    }
    private GradientDrawable surface(){
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff384252,0xff242c3b,0xff1c2330});
        bg.setCornerRadius(px(44));bg.setStroke(px(2),0x22ffffff);return bg;
    }
    private void type(TextView t,int size,boolean bold){
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(size));
        t.setTypeface(Typeface.create("sans-serif-medium",bold?Typeface.BOLD:Typeface.NORMAL));
        t.setIncludeFontPadding(false);t.setTextColor(WHITE);
    }
    private void colors(TextView t,boolean option,int radius){
        t.setBackgroundTintList(null);t.setStateListAnimator(null);t.setDefaultFocusHighlightEnabled(false);
        StateListDrawable bg=new StateListDrawable();
        int[] focus=option?SELECTED:ACTIVE;
        bg.addState(focus,TvSettingsScene.round(WHITE,radius));
        bg.addState(PRESS,TvSettingsScene.round(0xffe3ecfd,radius));
        bg.addState(REST,TvSettingsScene.round(option?0x12ffffff:0x25ffffff,radius));
        t.setBackground(bg);
        t.setTextColor(new ColorStateList(new int[][]{focus,PRESS,REST},new int[]{INK,INK,WHITE}));
        if(android.os.Build.VERSION.SDK_INT>=23)t.setCompoundDrawableTintList(t.getTextColors());
    }
    void result(TextView row){
        int side=row.getPaddingLeft(),top=row.getPaddingTop();
        colors(row,true,px(21));
        row.setPadding(side,top,side,top);
    }
    void gameTile(LinearLayout tile){
        StateListDrawable bg=new StateListDrawable();
        bg.addState(SELECTED,TvSettingsScene.round(WHITE,px(24)));
        bg.addState(PRESS,TvSettingsScene.round(WHITE,px(24)));
        bg.addState(REST,TvSettingsScene.round(0x21ffffff,px(24)));
        tile.setBackground(bg);
        ColorStateList ink=new ColorStateList(new int[][]{SELECTED,PRESS,REST},new int[]{INK,INK,WHITE});
        for(int i=0;i<tile.getChildCount();i++){
            View child=tile.getChildAt(i);
            if(child instanceof TextView){
                child.setDuplicateParentStateEnabled(true);
                ((TextView)child).setTextColor(ink);
            }
        }
    }
    private void control(TextView t,boolean option){
        type(t,option?35:32,false);t.setAllCaps(false);
        colors(t,option,px(23));
        t.setMinHeight(px(option?100:88));t.setMinimumWidth(0);t.setMinWidth(0);
        t.setGravity(option?Gravity.CENTER_VERTICAL|Gravity.START:Gravity.CENTER);
        t.setPadding(px(option?30:14),px(12),px(option?30:14),px(12));
    }
    private static void detach(View v){
        if(v.getParent() instanceof ViewGroup)((ViewGroup)v.getParent()).removeView(v);
    }
    static void ratioNote(Activity owner,AlertDialog dialog,ListView list,TextView note){
        TvSettingsPopup ui=new TvSettingsPopup(owner);
        ui.type(note,28,false);
        note.setPadding(ui.px(18),0,ui.px(18),ui.px(10));
        LinearLayout panel=(LinearLayout)list.getParent();
        int at=panel.indexOfChild(list);
        panel.addView(note,at,new LinearLayout.LayoutParams(-1,-2));
        // Preserve the original adapter, check state and exact dialog index.
        // Two columns leave room for the note without shrinking touch targets.
        dialog.getWindow().setLayout(ui.px(1600),ViewGroup.LayoutParams.WRAP_CONTENT);
        int checked=list.getCheckedItemPosition();
        GridView modes=new GridView(owner);
        modes.setNumColumns(2);
        modes.setHorizontalSpacing(ui.px(12));
        modes.setVerticalSpacing(ui.px(5));
        modes.setSelector(new ColorDrawable(Color.TRANSPARENT));
        modes.setChoiceMode(list.getChoiceMode());
        modes.setAdapter(list.getAdapter());
        if(checked>=0)modes.setItemChecked(checked,true);
        modes.setOnItemClickListener((parent,row,index,id)->list.performItemClick(row,index,id));
        panel.removeView(list);
        panel.addView(modes,at+1,new LinearLayout.LayoutParams(-1,-2,1));
        int selected=Math.max(0,checked);
        modes.setSelection(selected);
        dialog.setOnShowListener(d->{
            modes.requestFocusFromTouch();
            modes.setSelection(selected);
        });
    }
    private void choices(ListView list,boolean[] initialChecks){
        ListAdapter source=list.getAdapter();
        int count=source.getCount();
        boolean[] checked=new boolean[count];
        for(int i=0;i<count;i++)checked[i]=initialChecks!=null && i<initialChecks.length?initialChecks[i]:list.isItemChecked(i);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));list.setDividerHeight(px(5));
        list.setVerticalScrollBarEnabled(false);list.setPadding(0,0,0,0);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.setAdapter(new BaseAdapter(){
            public int getCount(){return source.getCount();}
            public Object getItem(int p){return source.getItem(p);}
            public long getItemId(int p){return source.getItemId(p);}
            public boolean areAllItemsEnabled(){return source.areAllItemsEnabled();}
            public boolean isEnabled(int p){return source.isEnabled(p);}
            public View getView(int p,View convert,ViewGroup parent){
                CheckedTextView row=(CheckedTextView)convert;
                if(row==null){
                    row=new CheckedTextView(host);
                    control(row,true);
                    row.setMaxLines(3);row.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    row.setCheckMarkDrawable(null);
                    if(list.getChoiceMode()!=ListView.CHOICE_MODE_NONE)row.setCheckMarkDrawable(new Check());
                }
                row.setText(String.valueOf(getItem(p)));row.setEnabled(isEnabled(p));
                row.setAlpha(isEnabled(p)?1f:.52f);row.setChecked(list.isItemChecked(p));
                return row;
            }
        });
        for(int i=0;i<count;i++)if(checked[i])list.setItemChecked(i,true);
    }
    private final class Check extends Drawable {
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        public boolean isStateful(){return true;}
        protected boolean onStateChange(int[] states){invalidateSelf();return true;}
        public int getIntrinsicWidth(){return px(55);}
        public int getIntrinsicHeight(){return px(40);}
        public void draw(Canvas c){
            boolean checked=false,active=false;
            for(int state:getState()){
                if(state==android.R.attr.state_checked)checked=true;
                if(state==android.R.attr.state_selected||state==android.R.attr.state_pressed)active=true;
            }
            if(!checked)return;
            Rect b=getBounds();pen.setColor(active?0xff1659ac:0xffa5d3ff);
            pen.setStrokeWidth(px(5));pen.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(b.left+px(8),b.top+px(21),b.left+px(18),b.top+px(31),pen);
            c.drawLine(b.left+px(18),b.top+px(31),b.left+px(40),b.top+px(9),pen);
        }
        public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        public void setAlpha(int a){pen.setAlpha(a);}
        public void setColorFilter(ColorFilter f){pen.setColorFilter(f);}
    }
    static void apply(Activity a,AlertDialog dialog,CharSequence title,View custom,boolean[] initialChecks){
        TvSettingsPopup ui=new TvSettingsPopup(a,dialog.getWindow());
        ui.arrange(dialog,title,custom,initialChecks);
    }
    private void arrange(AlertDialog dialog,CharSequence title,View custom,boolean[] initialChecks){
        LinearLayout panel=new LinearLayout(host){
            @Override protected void onMeasure(int width,int height){
                int limit=Math.min(maxHeight,MeasureSpec.getSize(height));
                super.onMeasure(width,MeasureSpec.makeMeasureSpec(limit>0?limit:maxHeight,MeasureSpec.AT_MOST));
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);panel.setTag("tv:popup");
        panel.setBackground(surface());panel.setPadding(px(36),px(34),px(36),px(34));
        if(title!=null){
            TextView heading=new TextView(host);type(heading,44,true);
            // Keep the action row reachable for long app or device names.
            heading.setMaxLines(2);heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
            heading.setContentDescription(title);
            heading.setText(title);heading.setPadding(px(18),px(5),px(18),px(31));panel.addView(heading,-1,-2);
        }
        TextView message=dialog.findViewById(android.R.id.message);
        ListView list=dialog.getListView();
        if(list!=null && list.getAdapter()!=null && list.getAdapter().getCount()>0){
            detach(list);choices(list,initialChecks);panel.addView(list,new LinearLayout.LayoutParams(-1,-2,1));
        }else{
            ScrollView scroller=new ScrollView(host);scroller.setFocusable(false);
            LinearLayout content=new LinearLayout(host);content.setOrientation(LinearLayout.VERTICAL);
            scroller.addView(content);
            if(message!=null && message.getVisibility()==View.VISIBLE){
                detach(message);type(message,32,false);message.setTextColor(TvSettingsScene.SECONDARY);
                message.setPadding(px(18),0,px(18),px(12));content.addView(message,-1,-2);
            }
            if(custom!=null){
                detach(custom);styleCustom(custom,dialog.getWindow());
                if(custom instanceof ScrollView && content.getChildCount()==0)scroller=(ScrollView)custom;
                else content.addView(custom,-1,-2);
            }else if(list!=null && content.getChildCount()==0){
                TextView empty=new TextView(host);type(empty,32,false);empty.setText("暂无可选项目");
                empty.setPadding(px(18),0,px(18),px(12));content.addView(empty);
            }
            panel.addView(scroller,new LinearLayout.LayoutParams(-1,-2,1));
        }
        LinearLayout actions=new LinearLayout(host);
        for(int id:new int[]{AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL,AlertDialog.BUTTON_POSITIVE}){
            Button b=dialog.getButton(id);if(b==null||b.getVisibility()!=View.VISIBLE)continue;
            detach(b);control(b,false);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);
            if(actions.getChildCount()>0)p.leftMargin=px(18);
            actions.addView(b,p);
        }
        if(actions.getChildCount()>0){actions.setPadding(0,px(26),0,0);panel.addView(actions,-1,-2);}
        ViewGroup parent=dialog.findViewById(android.R.id.content);
        parent.removeAllViews();parent.addView(panel,-1,-2);
        // Set the initial selection before the first traversal, including a
        // checked item below the fold. Some dialogs supply their own onShow.
        if(list!=null && list.getAdapter()!=null && list.getCount()>0)
            SettingsUi.focusContent(dialog,true);
        dialog.setOnShowListener(d->SettingsUi.focusContent(dialog,true));
    }
    private void styleCustom(View v,Window window){
        if(v instanceof EditText){
            // Initial DPAD focus is for navigation. Let EditText open the IME
            // on an explicit click/OK, so floating keyboards do not cover the form.
            if(window!=null)window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            EditText t=(EditText)v;type(t,35,false);t.setHintTextColor(TvSettingsScene.SECONDARY);
            t.setMinHeight(px(104));t.setPadding(px(24),px(12),px(24),px(12));
            StateListDrawable fields=new StateListDrawable();
            GradientDrawable active=TvSettingsScene.round(0x36ffffff,px(20));
            active.setStroke(px(3),WHITE);
            fields.addState(ACTIVE,active);
            fields.addState(REST,TvSettingsScene.round(0x20ffffff,px(20)));
            t.setBackgroundTintList(null);t.setBackground(fields);
            if(v.getParent() instanceof LinearLayout && v.getLayoutParams() instanceof LinearLayout.LayoutParams){
                LinearLayout g=(LinearLayout)v.getParent();
                int i=g.indexOfChild(v);
                if(g.getOrientation()==LinearLayout.VERTICAL && i>0 && g.getChildAt(i-1) instanceof EditText){
                    LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)v.getLayoutParams();
                    lp.topMargin=Math.max(lp.topMargin,px(18));
                }
            }
        }else if(v instanceof TextView){
            TextView t=(TextView)v;
            if(t.isFocusable())control(t,false);
            else t.setTextColor(TvSettingsScene.SECONDARY);
        }else if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)styleCustom(g.getChildAt(i),window);
        }
    }
    void quickPanel(ScrollView panel,LinearLayout content){
        panel.setTag("tv:popup");GradientDrawable back=surface();back.setCornerRadius(px(32));panel.setBackground(back);
        panel.setVerticalScrollBarEnabled(false);panel.setOverScrollMode(View.OVER_SCROLL_NEVER);
        content.setTag("tv:quick");content.setPadding(px(20),px(23),px(20),px(20));
        LinearLayout header=new LinearLayout(host);header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(px(12),px(3),px(12),px(16));
        TextView title=new TextView(host);type(title,34,true);title.setText("快捷控制");
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView help=new TextView(host);type(help,23,false);help.setTextColor(TvSettingsScene.SECONDARY);
        help.setText("长按确定编辑");header.addView(help);
        content.addView(header,-1,-2);
    }
    void fitQuick(Window w,int columns){
        w.setLayout(px(40+columns*232),ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    LinearLayout.LayoutParams quickSize(){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,px(130),1);
        int gap=px(7);lp.setMargins(gap,gap,gap,gap);return lp;
    }
    void quickTile(TextView tile,String icon,boolean presentation){
        tile.setTag("tv:quick:"+tile.getText());control(tile,false);
        tile.setSingleLine();tile.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(28));tile.setPadding(px(6),px(14),px(6),px(14));
        tile.setCompoundDrawablePadding(px(9));
        View.OnFocusChangeListener prior=tile.getOnFocusChangeListener();
        tile.setOnFocusChangeListener((v,on)->{
            if(prior!=null)prior.onFocusChange(v,on);
            // Keep the current target when touch resumes. Other tiles must still
            // activate on the first tap. Cover presentations manage focus separately.
            if(!presentation)v.setFocusableInTouchMode(on);
            MaterialSymbol glyph=TvSettingsScene.glyph(icon,on?INK:WHITE);
            glyph.setBounds(0,0,px(44),px(44));tile.setCompoundDrawables(null,glyph,null,null);
        });
        tile.getOnFocusChangeListener().onFocusChange(tile,false);
    }
    void routes(ScrollView scroll,LinearLayout box,TextView title,TextView status,Button close,Button[] options){
        scroll.setTag("tv:popup");scroll.setBackground(surface());scroll.setFocusable(false);
        box.setPadding(px(36),px(34),px(36),px(34));type(title,44,true);
        type(status,29,false);status.setTextColor(TvSettingsScene.SECONDARY);control(close,false);
        for(Button option:options){
            control(option,false);
            ((LinearLayout.LayoutParams)option.getLayoutParams()).topMargin=px(12);
        }
    }
    static void volume(Activity a,Window window,LinearLayout box,TextView title,TextView value,
                       Button mute,Button play,SeekBar slider){
        TvSettingsPopup ui=new TvSettingsPopup(a,window);
        box.setTag("tv:popup");box.setBackground(ui.surface());box.setPadding(ui.px(40),ui.px(40),ui.px(40),ui.px(36));
        ui.type(title,44,true);ui.type(value,38,false);
        ui.control(mute,false);ui.control(play,false);
        ((LinearLayout.LayoutParams)play.getLayoutParams()).leftMargin=ui.px(18);
        slider.getLayoutParams().height=ui.px(132);
        StateListDrawable focus=new StateListDrawable();
        GradientDrawable active=TvSettingsScene.round(0x1effffff,ui.px(22));
        active.setStroke(ui.px(3),WHITE);
        focus.addState(ACTIVE,active);
        focus.addState(REST,new ColorDrawable(Color.TRANSPARENT));
        int inset=Math.max(ui.px(25),slider.getPaddingLeft());
        slider.setBackground(focus);
        slider.setPadding(inset,0,inset,0);
        slider.setThumbTintList(ColorStateList.valueOf(WHITE));slider.setProgressTintList(ColorStateList.valueOf(WHITE));
    }
}
