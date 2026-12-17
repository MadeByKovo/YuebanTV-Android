package local.yueban.independent;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.function.*;

final class ClassicSearch extends Dialog {
    static final class Session {
        boolean resume;
        String query="", focus="key:A";
        int page;
        final Map<Character,Character> initials=new HashMap<>();
    }
    private static final int CREAM=0xfff5e8d5, INK=0xff463931, RED=0xff852d39,
            SCREEN=0xff273632, MINT=0xffdaebd2, GOLD=0xffffc563, PAGE=4;
    private final Activity host;
    private final List<JSONObject> games=new ArrayList<>();
    private final Map<JSONObject,Integer> cartridgeNumbers=new IdentityHashMap<>();
    private final BiConsumer<ImageView,String> art;
    private final Consumer<JSONObject> launch;
    private final Function<JSONObject,String> favoriteLabel;
    private final Consumer<JSONObject> toggleFavorite;
    private final Session state;
    private final android.graphics.Bitmap material;
    private final List<JSONObject> matches=new ArrayList<>();
    private LinearLayout shell, rows, pager;
    private EditText input;
    private TextView count;
    private float unit;

    ClassicSearch(Activity host,List<List<JSONObject>> platformLibraries,BiConsumer<ImageView,String> art,
                  Consumer<JSONObject> launch,Session state,android.graphics.Bitmap material,
                  Function<JSONObject,String> favoriteLabel,Consumer<JSONObject> toggleFavorite){
        super(host,android.R.style.Theme_Material_Light_NoActionBar);
        this.favoriteLabel=favoriteLabel;this.toggleFavorite=toggleFavorite;this.material=material;this.host=host;this.art=art;this.launch=launch;this.state=state;
        for(List<JSONObject> library:platformLibraries){
            games.addAll(library);
            for(int i=0;i<library.size();i++)cartridgeNumbers.put(library.get(i),i+1);
        }
    }
    private int px(float n){return Math.round(n*unit);}
    private GradientDrawable surface(int top,int base,int stroke,int radius){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,base});
        d.setCornerRadius(px(radius));d.setStroke(Math.max(1,px(1.5f)),stroke);return d;
    }
    private LinearLayout box(boolean vertical){
        LinearLayout l=new LinearLayout(host);l.setOrientation(vertical?1:0);return l;
    }
    private void pad(View v,int x,int y){v.setPadding(px(x),px(y),px(x),px(y));}
    private void fixed(LinearLayout parent,View child,int size){
        boolean col=parent.getOrientation()==1;
        parent.addView(child,new LinearLayout.LayoutParams(col?-1:px(size),col?px(size):-1));
    }
    private void fill(LinearLayout parent,View child,float weight){
        boolean col=parent.getOrientation()==1;
        parent.addView(child,new LinearLayout.LayoutParams(col?-1:0,col?0:-1,weight));
    }
    private TextView label(String text,int size,int color){
        TextView v=new TextView(host);v.setText(text);v.setTextColor(color);
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(size));v.setGravity(Gravity.CENTER_VERTICAL);
        v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;
    }
    private void gap(LinearLayout parent,int size){fixed(parent,new View(host),size);}
    private void control(View v,String tag,boolean dark,Runnable action){
        StateListDrawable bg=new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed},surface(RED,0xff74303a,GOLD,7));
        bg.addState(new int[]{android.R.attr.state_focused},surface(0xff96414c,RED,GOLD,7));
        bg.addState(new int[]{},dark?surface(0xff394b44,0xff304039,0xff596a60,6):
                surface(0xfff7ebd9,0xffdecab3,0xffaf9581,7));
        v.setElevation(dark?0:px(1.6f));v.setBackground(bg);v.setFocusableInTouchMode(true);v.setDefaultFocusHighlightEnabled(false);v.setTag(tag);
        v.setOnClickListener(view->action.run());
        v.setOnFocusChangeListener((view,on)->{
            if(on)state.focus=tag;
            if(v instanceof TextView)((TextView)v).setTextColor(on||dark?CREAM:INK);
        });
    }
    private TextView button(String title,String tag,Runnable action){
        TextView v=label(title,19,INK);v.setGravity(Gravity.CENTER);control(v,tag,false,action);return v;
    }
    @Override protected void onCreate(Bundle bundle){
        super.onCreate(bundle);
        Window w=getWindow();
        if(android.os.Build.VERSION.SDK_INT>=28){
            WindowManager.LayoutParams params=w.getAttributes();
            params.layoutInDisplayCutoutMode=android.os.Build.VERSION.SDK_INT>=30 && MonitorLayout.materialHdmi(host)
                    ?WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    :WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(params);
        }
        w.setLayout(-1,-1);
        w.getDecorView().setSystemUiVisibility(host.getWindow().getDecorView().getSystemUiVisibility());
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
        View decor=host.getWindow().getDecorView();
        unit=Math.min(decor.getWidth()/1000f,decor.getHeight()/600f);
        if(unit<=0)unit=1;
        String initialFocus=state.focus;
        shell=box(true);shell.setFocusableInTouchMode(true);pad(shell,32,18);
        shell.setBackground(surface(0xfff4e7d6,0xffd6c2aa,0xffc2a990,10));setContentView(shell);
        LinearLayout head=box(false);fixed(shell,head,54);
        fill(head,label("悦伴经典游戏   /   卡带检索",27,RED),1);
        fixed(head,button("返回卡带台","back",this::dismiss),132);
        gap(shell,13);
        LinearLayout body=box(false);fill(shell,body,1);
        LinearLayout keys=box(true);fill(body,keys,4);gap(body,20);
        fixed(keys,label("全平台搜索 · FC / SFC / MD",18,RED),38);
        input=new EditText(host);input.setSingleLine();input.setTextColor(MINT);input.setHintTextColor(0xffa9b9ac);
        input.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(20));input.setHint("游戏名或拼音首字母");
        input.setBackground(surface(SCREEN,0xff1f2e29,0xff806d59,7));pad(input,12,3);
        input.setText(state.query);input.setSelection(input.length());fixed(keys,input,48);
        input.setOnFocusChangeListener((v,on)->{if(on)state.focus="input";});
        input.setTag("input");
        gap(keys,12);
        String letters="ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        for(int y=0;y<6;y++){
            LinearLayout line=box(false);fill(keys,line,1);
            for(int x=0;x<6;x++){
                String c=letters.substring(y*6+x,y*6+x+1);
                fill(line,button(c,"key:"+c,()->input.append(c)),1);if(x<5)gap(line,5);
            }
            gap(keys,5);
        }
        LinearLayout edit=box(false);fixed(keys,edit,42);
        fill(edit,button("中文输入","ime",()->{
            input.requestFocusFromTouch();
            ((InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(input,InputMethodManager.SHOW_IMPLICIT);
        }),2);gap(edit,5);
        fill(edit,button("退格","delete",()->{if(input.length()>0)input.getText().delete(Character.offsetByCodePoints(input.getText(),input.length(),-1),input.length());}),1);
        gap(edit,5);fill(edit,button("清空","clear",()->input.setText("")),1);
        LinearLayout screen=box(true);fill(body,screen,6);pad(screen,16,12);
        android.graphics.drawable.LayerDrawable bezel=new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{surface(0xff615044,0xfff3dfbd,0xffab9279,12),
                surface(0xff192620,SCREEN,0xff35463c,9)});
        int inset=px(3);bezel.setLayerInset(1,inset,inset,inset,inset);screen.setBackground(bezel);
        count=label("",20,MINT);fixed(screen,count,37);gap(screen,5);
        rows=box(true);fill(screen,rows,1);pager=box(false);fixed(screen,pager,36);
        gap(shell,9);fixed(shell,label("方向键  选择     ·     A  确认     ·     返回  退出检索",15,INK),28);
        filter();
        input.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void afterTextChanged(Editable e){}
            public void onTextChanged(CharSequence s,int start,int before,int count){state.query=s.toString();state.page=0;filter();}
        });
        View initial=shell.findViewWithTag(initialFocus);
        if(initial==null)initial=shell.findViewWithTag("key:A");
        initial.requestFocusFromTouch();
    }
    static boolean matches(Activity host,Session state,JSONObject game) {
        String needle=GameMetadata.normalize(state.query);
        if(needle.isEmpty())return false;
        String title=game.optString("title").toLowerCase(Locale.ROOT);
        if(GameCenterUi.matches(state.query, title, game.optString("name")))return true;
        if(state.initials.isEmpty()){
            try(BufferedReader in=new BufferedReader(new InputStreamReader(host.getAssets().open("classic-initials.txt"),"UTF-8"))){
                String table=in.readLine();if(table!=null)for(int i=0;i+1<table.length();i+=2)state.initials.put(table.charAt(i),table.charAt(i+1));
            }catch(IOException ignored){}
        }
        StringBuilder initials=new StringBuilder();
        for(char c:title.toCharArray()){
            if(state.initials.containsKey(c))initials.append(state.initials.get(c));
            else if(Character.isLetterOrDigit(c))initials.append(c);
        }
        return initials.indexOf(needle)>=0;
    }
    private void filter(){
        matches.clear();
        for(JSONObject game:games)if(matches(host,state,game))matches.add(game);
        results();
    }
    private void turn(int step){
        state.page+=step;results();View first=rows.getChildAt(0);if(first instanceof LinearLayout)((LinearLayout)first).getChildAt(0).requestFocusFromTouch();
    }
    private void results(){
        rows.removeAllViews();pager.removeAllViews();
        boolean empty=state.query.trim().isEmpty();
        count.setText(empty?"检索结果":"检索结果   /   "+matches.size()+" 款");
        if(matches.isEmpty()){
            TextView message=label(empty?"输入名称，或用方向键选择字母":"没有找到匹配的卡带",21,MINT);
            message.setGravity(Gravity.CENTER);fill(rows,message,1);return;
        }
        int pages=(matches.size()+PAGE-1)/PAGE;state.page=Math.min(state.page,pages-1);
        for(int i=state.page*PAGE;i<Math.min(matches.size(),(state.page+1)*PAGE);i++){
            JSONObject g=matches.get(i);
            String platform=g.optString("platform");
            int number=cartridgeNumbers.get(g);
            FrameLayout thumb=new SmallCartridge(host,material,g,platform,number,px(62),px(52),true,art);
            LinearLayout row=box(false);row.setGravity(Gravity.CENTER_VERTICAL);pad(row,9,4);
            LinearLayout pair=box(false);fixed(rows,pair,63);fill(pair,row,1);gap(pair,5);
            String tag="result:"+i;
            control(row,tag,true,()->{state.focus=tag;state.resume=true;dismiss();launch.accept(g);});
            row.addView(thumb,new LinearLayout.LayoutParams(px(62),px(52)));gap(row,12);
            TextView title=label(g.optString("title"),20,CREAM);title.setSingleLine();title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setTypeface(host.getResources().getFont(R.font.cartridge_title),Typeface.BOLD);
            fill(row,title,1);TextView badge=label(platform,15,CREAM);badge.setGravity(Gravity.CENTER);
            badge.setBackground(surface(RED,0xff742636,0xffc79976,4));
            row.addView(badge,new LinearLayout.LayoutParams(px(44),px(24)));TextView favorite=button(favoriteLabel.apply(g),"favorite:"+i,()->{});
            favorite.setOnClickListener(v->{toggleFavorite.accept(g);favorite.setText(favoriteLabel.apply(g));});
            ClassicDeck.preventXClick(favorite);
            fixed(pair,favorite,100);
            row.setId(View.generateViewId());favorite.setId(View.generateViewId());
            row.setNextFocusRightId(favorite.getId());favorite.setNextFocusLeftId(row.getId());
            gap(rows,5);
        }
        fill(pager,label((state.page+1)+" / "+pages,16,MINT),1);
        if(state.page>0)fixed(pager,button("上一页","prev",()->turn(-1)),80);
        if(state.page+1<pages){gap(pager,6);fixed(pager,button("下一页","next",()->turn(1)),80);}
    }
    boolean favoriteShortcut(KeyEvent event){
        View focus=getCurrentFocus();
        if(focus==null || !(focus.getTag() instanceof String))return false;
        String tag=(String)focus.getTag();
        if(!tag.startsWith("result:") && !tag.startsWith("favorite:"))return false;
        View button=getWindow().getDecorView().findViewWithTag("favorite:"+tag.substring(tag.indexOf(':')+1));
        if(button==null)return false;
        if(event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0)button.performClick();
        return true;
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        int code=e.getKeyCode();
        if(code==KeyEvent.KEYCODE_BUTTON_B){if(e.getAction()==KeyEvent.ACTION_UP)dismiss();return true;}
        if(code==KeyEvent.KEYCODE_BUTTON_A){
            if(e.getAction()==KeyEvent.ACTION_UP && getCurrentFocus()!=null)getCurrentFocus().performClick();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
