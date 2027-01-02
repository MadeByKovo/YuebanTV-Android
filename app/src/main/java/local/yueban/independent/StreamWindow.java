package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.hardware.display.DisplayManager;
import android.view.*;
import android.widget.*;
import java.util.WeakHashMap;

/** Browser, pairing and settings share the desktop palette. Never decorate a game surface. */
final class StreamWindow {
    private static boolean active(Activity a){
        return a.getClass().getName().startsWith("com.limelight.") && !(a instanceof com.limelight.Game)
                && a.getIntent()!=null && a.getIntent().getBooleanExtra("material_stream",false);
    }
    private final MaterialStyle classic;
    private final AmbientStyle poster;
    private final int page,text,muted,stroke;
    private final boolean light;
    private final WeakHashMap<View,Boolean> seen=new WeakHashMap<>();
    private StreamWindow(Activity a){
        android.util.DisplayMetrics metrics=a.getResources().getDisplayMetrics();
        if(AppleTvStyle.enabled(a)){
            AmbientControlGlass.Wallpaper sample=AmbientControlGlass.wallpaper(a.getIntent());
            AmbientTokens.Palette fallback=sample==null?AmbientTokens.Palette.adaptive(
                    AmbientControlGlass.Adaptive.forWallpaper(null)):sample.channelPalette;
            poster=new AmbientStyle(a,metrics.widthPixels,metrics.heightPixels,new HomeStore(a).reduceMotion(),fallback);
            classic=null;
            page=poster.palette.canvas;text=poster.palette.textPrimary;muted=poster.palette.textSecondary;
            stroke=poster.palette.focusRing;light=!poster.palette.dark;
        }else{
            poster=null;
            MaterialStyle inherited=MaterialStyle.inherited(a);
            classic=inherited!=null?inherited:new MaterialStyle(a,a.getSharedPreferences("material_home",0).getInt("theme",0),null,false);
            page=classic.page;text=classic.text;muted=classic.secondary;stroke=classic.stroke;light=classic.light;
        }
    }
    private static boolean direct(Activity a){
        return a instanceof com.limelight.PcView && a.getIntent().getBooleanExtra("material_direct_open",false);
    }
    static void theme(Activity a){
        if(!active(a))return;
        if(direct(a)){a.setTheme(android.R.style.Theme_Translucent_NoTitleBar);return;}
        boolean light=new StreamWindow(a).light;
        if(a instanceof com.limelight.preferences.AddComputerManually)
            a.setTheme(light?android.R.style.Theme_Material_Light_Dialog_NoActionBar:android.R.style.Theme_Material_Dialog_NoActionBar);
        else a.setTheme(light?android.R.style.Theme_Material_Light_NoActionBar:android.R.style.Theme_Material_NoActionBar);
    }
    static void dialog(Activity a,AlertDialog dialog){
        StreamWindow style=new StreamWindow(a);
        if(style.classic!=null){
            MaterialPopups.alert(dialog,style.classic);
            if(active(a) && Flip5Cards.localCards(a)){
                new CoverAlert(a,style.classic).styleBody(dialog.getWindow().getDecorView());
                CoverPanelLayout.bind(a,dialog.getWindow(),false);
            }
        }
        else{
            dialog.getWindow().setBackgroundDrawable(style.poster.surface(style.poster.palette.surfaceRaised,0));
            style.apply(dialog.getWindow().getDecorView());
            if(dialog.getListView()!=null)dialog.getListView().setSelector(style.poster.states(android.graphics.Color.TRANSPARENT));
        }
    }
    private static final WeakHashMap<Activity,Boolean> installed=new WeakHashMap<>();
    static void attachLegacy(Activity a){if(active(a) && installed.put(a,true)==null)attach(a);}
    static void attach(Activity a){
        if(!active(a))return;
        ViewGroup root=a.findViewById(android.R.id.content);
        if(direct(a)){root.setAlpha(0f);return;}
        if(a instanceof com.limelight.preferences.StreamSettings || a instanceof com.limelight.AppView
                || a instanceof com.limelight.PcView)
            new BrowserOutput(a,root);
        StreamWindow style=new StreamWindow(a);
        if(a instanceof com.limelight.preferences.AddComputerManually){
            if(style.classic!=null)MaterialPopups.window(a.getWindow(),style.classic);
            else a.getWindow().setBackgroundDrawable(style.poster.surface(style.page,0));
            if(style.classic!=null && Flip5Cards.localCards(a) && root.getChildCount()>0){
                View body=root.getChildAt(0);
                body.setPadding(CoverPanelLayout.px(a,20),CoverPanelLayout.px(a,16),
                        CoverPanelLayout.px(a,20),CoverPanelLayout.px(a,16));
                style.apply(body);
                new CoverAlert(a,style.classic).styleBody(body);
                if(body instanceof LinearLayout){
                    LinearLayout panel=(LinearLayout)body;
                    if(panel.getChildCount()>1 && panel.getChildAt(1) instanceof TextView)
                        CoverPanelLayout.type(a,(TextView)panel.getChildAt(1),34);
                    Button cancel=panel.findViewById(com.limelight.R.id.streamBack);
                    Button add=panel.findViewById(com.limelight.R.id.addPcButton);
                    if(cancel!=null && add!=null){
                        cancel.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
                        LinearLayout.LayoutParams slot=new LinearLayout.LayoutParams(0,-2,1);
                        slot.leftMargin=CoverPanelLayout.px(a,10);add.setLayoutParams(slot);
                    }
                    ScrollView scroll=new ScrollView(a);scroll.setFocusable(false);
                    root.removeView(panel);scroll.addView(panel,-1,-2);root.addView(scroll,-1,-2);
                }
                CoverPanelLayout.bind(a,a.getWindow(),false);
                return;
            }
            int width=a.getResources().getDisplayMetrics().widthPixels;
            a.getWindow().setLayout(Math.min(width*9/10,style.size(a,550,670,AmbientTokens.GAME_STACK_HERO*2)),WindowManager.LayoutParams.WRAP_CONTENT);
            a.getWindow().setGravity(Gravity.CENTER);
        }
        root.getViewTreeObserver().addOnGlobalLayoutListener(()->{
            if(root.getChildCount()==0)return;
            View body=root.getChildAt(0);
            if(!style.seen.containsKey(body))body.setBackgroundColor(style.page);
            style.apply(body);
        });
    }
    // A mirrored HDMI window can still receive the phone's tappable edges with both bars hidden.
    private static final class BrowserOutput implements View.OnAttachStateChangeListener, DisplayManager.DisplayListener {
        private final Activity owner;
        private final View root;
        private final DisplayManager displays;
        private boolean wired;
        private int phoneUi;
        private int left,top,right,bottom;
        BrowserOutput(Activity owner,View root){
            this.owner=owner;
            this.root=root;
            displays=owner.getSystemService(DisplayManager.class);
            root.addOnAttachStateChangeListener(this);
            root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
                if(r-l!=or-ol || b-t!=ob-ot)refresh();
            });
            if(root.isAttachedToWindow())onViewAttachedToWindow(root);
        }
        public void onViewAttachedToWindow(View view){
            if(displays!=null)displays.registerDisplayListener(this,null);
            refresh();
        }
        public void onViewDetachedFromWindow(View view){
            if(displays!=null)displays.unregisterDisplayListener(this);
        }
        public void onDisplayAdded(int id){refresh();}
        public void onDisplayRemoved(int id){refresh();}
        public void onDisplayChanged(int id){refresh();}
        private void refresh(){
            boolean next=MonitorLayout.wiredOutput(owner);
            if(wired==next)return;
            wired=next;
            Window window=owner.getWindow();
            View decor=window.getDecorView();
            if(wired){
                phoneUi=decor.getSystemUiVisibility();
                left=root.getPaddingLeft();top=root.getPaddingTop();
                right=root.getPaddingRight();bottom=root.getPaddingBottom();
                decor.setSystemUiVisibility(phoneUi | View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                        View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
                root.setPadding(0,0,0,0);
                if(android.os.Build.VERSION.SDK_INT>=29){
                    window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
                    // The list consumes the bottom edge separately. Preserve IME and all other types.
                    root.setOnApplyWindowInsetsListener((v,insets)->new WindowInsets.Builder(insets)
                            .setTappableElementInsets(android.graphics.Insets.NONE).build());
                }
            }else{
                root.setOnApplyWindowInsetsListener(null);
                root.setPadding(left,top,right,bottom);
                decor.setSystemUiVisibility(phoneUi);
                com.limelight.utils.UiHelper.applyBrowserInsets(owner);
            }
            root.requestApplyInsets();
        }
    }

    private int size(android.content.Context context,int small,int large,int reference){
        return poster==null?MaterialPopups.size(context,small,large):poster.tokens.px(reference);
    }
    private void apply(View v){
        boolean first=seen.put(v,true)==null;
        if(first && v instanceof GridView && v.getId()==com.limelight.R.id.fragmentView && v.getContext() instanceof com.limelight.AppView){
            GridView grid=(GridView)v;
            grid.setColumnWidth(size(v.getContext(),220,295,AmbientTokens.GALLERY_CARD_WIDTH));
            int gap=size(v.getContext(),8,12,AmbientTokens.PAD);
            grid.setVerticalSpacing(gap);grid.setHorizontalSpacing(gap);
            grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
            grid.setSelector(android.R.color.transparent);grid.setClipChildren(false);
            MaterialMotion motion=new MaterialMotion(MaterialTv.read(v.getContext()).effect,
                    !new HomeStore(v.getContext()).reduceMotion() && android.animation.ValueAnimator.areAnimatorsEnabled());
            grid.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
                private View last;
                private void focus(View cell,boolean on){
                    if(poster!=null)poster.focus(cell,on,true);else motion.focus(cell,on,true,false);
                }
                public void onNothingSelected(AdapterView<?> parent){if(last!=null)focus(last,false);last=null;}
                public void onItemSelected(AdapterView<?> parent,View cell,int position,long id){
                    if(last!=null && last!=cell)focus(last,false);
                    last=cell;
                    if(cell!=null)focus(cell,true);
                }
            });
        }
        if(first && v.getParent() instanceof GridView && v.findViewById(com.limelight.R.id.streamCaption)!=null)
            v.setBackground(poster==null?MaterialPopups.states(v.getContext(),classic,classic.card):poster.states(poster.palette.surface));
        if(first && v instanceof TextView){
            TextView t=(TextView)v;t.setTextColor(text);t.setHintTextColor(muted);
            if(t instanceof EditText)t.setBackgroundTintList(ColorStateList.valueOf(stroke));
            else if(t instanceof Button || t.isClickable()){
                if(poster==null)MaterialPopups.item(t,classic);else poster.control(t);
            }
            if(t.isClickable() || t instanceof EditText)t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    size(t.getContext(),16,21,AmbientTokens.GAME_TOOL_LABEL));
        }
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)apply(g.getChildAt(i));}
    }
}
