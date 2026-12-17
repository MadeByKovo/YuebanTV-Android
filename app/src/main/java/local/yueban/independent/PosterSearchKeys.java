package local.yueban.independent;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.StateListDrawable;
import android.text.Editable;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.util.*;
import static android.view.KeyEvent.*;
import static local.yueban.independent.AmbientTokens.*;

/** The wide game search keeps the existing editor, result adapter and launch callbacks. */
final class PosterSearchKeys {
    private static final String ALPHABET="ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int COLUMNS=6;
    private final GameCenterUi.Search search;
    private final GameCenterUi.Panel panel;
    private final GameCenterUi ui;
    private final AmbientStyle style;
    private final AmbientTokens t;
    private final Palette colors;
    private final EditText input;
    private final TextView ime, heading;
    private final View[][] keys=new View[7][];
    private View last;

    // Bound to this search session. Reuse the bundled table without consulting another app.
    static final class Names {
        private final Map<Character,Character> letters=new HashMap<>();
        private final Map<String,String> normalized=new HashMap<>();
        private final Map<String,String> initials=new HashMap<>();
        Names(Context context){
            try(BufferedReader in=new BufferedReader(new InputStreamReader(
                    context.getAssets().open("classic-initials.txt"),java.nio.charset.StandardCharsets.UTF_8))){
                String row=in.readLine();
                if(row!=null)for(int i=0;i+1<row.length();i+=2)letters.put(row.charAt(i),row.charAt(i+1));
            }catch(IOException unavailable){ /* Literal names remain searchable. */ }
        }
        private String initials(String source){
            StringBuilder result=new StringBuilder();
            for(char c:source.toCharArray())if(Character.isLetterOrDigit(c))result.append(letters.getOrDefault(c,c).charValue());
            return result.toString();
        }
        boolean matches(String term,String... fields){
            for(String name:fields)if(name!=null&&!name.isEmpty()){
                String value=normalized.computeIfAbsent(name,GameMetadata::normalize);
                if(value.contains(term)||initials.computeIfAbsent(value,this::initials).contains(term))return true;
            }
            return false;
        }
    }

    PosterSearchKeys(GameCenterUi ui,GameCenterUi.Search search,AmbientStyle style){
        this.ui=ui;this.search=search;this.style=style;t=style.tokens.gameDialog();colors=style.palette;
        panel=search.panel;input=search.query;
        LinearLayout body=panel.body;
        LinearLayout shell=(LinearLayout)body.getParent();
        LinearLayout top=(LinearLayout)shell.getChildAt(0);
        int pad=t.px(SEARCH_PAD), gap=t.px(SEARCH_GAP);
        shell.setPadding(pad,pad,pad,pad);
        top.getLayoutParams().height=t.px(SEARCH_HEADER);
        TextView title=(TextView)top.getChildAt(0);
        type(title,SEARCH_TITLE);title.setTextColor(colors.textPrimary);
        styleKey(panel.back,SEARCH_TOOL);
        panel.back.setTag("game:keys:back");
        top.updateViewLayout(panel.back,new LinearLayout.LayoutParams(t.px(SEARCH_ACTION),t.px(GALLERY_ACTION)));

        LinearLayout controls=(LinearLayout)input.getParent();
        body.removeAllViews();
        controls.removeAllViews();
        body.addView(controls,-1,t.px(SEARCH_INPUT));
        input.setShowSoftInputOnFocus(false);
        input.setHint("游戏名、模拟器名或拼音首字母");
        styleKey(input,SEARCH_RESULT);
        input.setGravity(Gravity.CENTER_VERTICAL);input.setPadding(t.px(PAD),0,t.px(PAD),0);
        input.setHintTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused},{}},
                new int[]{colors.focusEdge,colors.textSecondary}));
        input.setOnClickListener(v->keyboard());
        input.setOnKeyListener((v,k,e)->{
            if(k!=KEYCODE_DPAD_CENTER && k!=KEYCODE_ENTER && k!=KEYCODE_BUTTON_A)return false;
            if(e.getAction()==ACTION_UP)keyboard();
            return true;
        });
        controls.addView(input,new LinearLayout.LayoutParams(0,-1,1));
        ime=button("中文输入","ime",this::keyboard,SEARCH_TOOL);
        styleKey(search.submit,SEARCH_TOOL);search.submit.setTag("game:keys:submit");
        for(TextView button:new TextView[]{ime,search.submit}){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(t.px(SEARCH_ACTION),-1);
            lp.setMarginStart(gap);controls.addView(button,lp);
        }
        LinearLayout split=new LinearLayout(ui.host);
        LinearLayout.LayoutParams fill=new LinearLayout.LayoutParams(-1,0,1);
        fill.topMargin=t.px(GAP);body.addView(split,fill);
        LinearLayout board=ui.column(),list=ui.column();
        split.addView(board,new LinearLayout.LayoutParams(0,-1,4));
        LinearLayout.LayoutParams side=new LinearLayout.LayoutParams(0,-1,5);
        side.setMarginStart(pad);split.addView(list,side);
        for(int r=0;r<keys.length;r++){
            LinearLayout row=new LinearLayout(ui.host);
            LinearLayout.LayoutParams line=new LinearLayout.LayoutParams(-1,0,1);
            if(r>0)line.topMargin=gap;
            board.addView(row,line);
            boolean tools=r==keys.length-1;
            keys[r]=new View[tools?3:COLUMNS];
            for(int c=0;c<keys[r].length;c++){
                TextView key;
                if(!tools){
                    String ch=String.valueOf(ALPHABET.charAt(r*COLUMNS+c));
                    key=button(ch,ch,()->edit(ch),SEARCH_KEY);
                }else if(c==0)key=button("空格","space",()->edit(" "),SEARCH_TOOL);
                else if(c==1)key=button("删除","delete",()->edit(""),SEARCH_TOOL);
                else key=button("清空","clear",()->input.setText(""),SEARCH_TOOL);
                keys[r][c]=key;
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
                if(c>0)lp.setMarginStart(gap);
                row.addView(key,lp);
            }
        }
        last=keys[0][0];
        heading=style.components.text("搜索结果",SEARCH_TOOL,TITLE_WEIGHT,colors.textPrimary);
        heading.setTag("game:keys:count");type(heading,SEARCH_TOOL);
        list.addView(heading,-1,t.px(SEARCH_FOOT));
        search.status.setText("选择字母或数字，结果会显示在这里");
        search.status.setTextColor(colors.textSecondary);type(search.status,SEARCH_TOOL);
        list.addView(search.status,new LinearLayout.LayoutParams(-1,0,1));
        search.grid.setVerticalSpacing(gap);
        search.grid.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.addView(search.grid,new LinearLayout.LayoutParams(-1,0,1));
        TextView help=style.components.text("方向键  选择      确认  输入      最右列按 → 查看结果      ←  回到键盘",LABEL,NORMAL_WEIGHT,colors.textSecondary);
        help.setGravity(Gravity.CENTER_VERTICAL);type(help,LABEL);
        LinearLayout.LayoutParams footer=new LinearLayout.LayoutParams(-1,t.px(SEARCH_FOOT));
        footer.topMargin=gap;body.addView(help,footer);
    }

    private void type(TextView v,int size){
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,Math.min(t.font(size),t.px(size*1.15f)));
        v.setMinHeight(0);v.setIncludeFontPadding(false);
    }
    private void styleKey(TextView v,int size){
        type(v,size);v.setPadding(0,0,0,0);v.setGravity(Gravity.CENTER);
        v.setMaxLines(1);v.setDefaultFocusHighlightEnabled(false);
        int[] focus={android.R.attr.state_focused},press={android.R.attr.state_pressed},idle={};
        StateListDrawable states=new StateListDrawable();
        states.addState(press,style.surface(colors.selectedIndicator,0));
        states.addState(focus,style.surface(colors.focusRing,0));
        states.addState(idle,style.surface(translucent(colors.surfaceRaised,GALLERY_SELECTED),0));
        v.setBackground(states);
        v.setTextColor(new ColorStateList(new int[][]{press,focus,idle},new int[]{colors.focusEdge,colors.focusEdge,colors.textPrimary}));
    }
    private TextView button(String caption,String id,Runnable action,int size){
        TextView key=ui.action(caption,action);styleKey(key,size);key.setTag("game:keys:"+id);
        return key;
    }
    void resultStyle(TextView row){
        type(row,SEARCH_RESULT);row.setMinHeight(t.px(SEARCH_ROW));
        row.setPadding(t.px(PAD),t.px(SEARCH_GAP),t.px(PAD),t.px(SEARCH_GAP));
        row.setGravity(Gravity.CENTER_VERTICAL);
        int[] selected={android.R.attr.state_selected},pressed={android.R.attr.state_pressed},idle={};
        StateListDrawable bg=new StateListDrawable();
        bg.addState(selected,style.surface(colors.focusRing,0));
        bg.addState(pressed,style.surface(colors.focusRing,0));
        bg.addState(idle,style.surface(translucent(colors.surfaceRaised,GALLERY_IDLE),0));
        row.setBackground(bg);
        row.setTextColor(new ColorStateList(new int[][]{selected,pressed,idle},new int[]{colors.focusEdge,colors.focusEdge,colors.textPrimary}));
    }
    void count(int n){heading.setText(n==0?"搜索结果":"搜索结果  ·  "+n);}
    void size(Window window,ResponsiveLayout layout){
        window.setLayout(Math.min(layout.availableWidthPx-t.px(GAP),t.px(SEARCH_WIDTH)),
                Math.min(layout.availableHeightPx-t.px(GAP),t.px(SEARCH_HEIGHT)));
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    void open(){
        panel.setOnShowListener(d->last.requestFocusFromTouch());
        panel.open(last);
    }
    private void keyboard(){
        input.requestFocusFromTouch();
        InputMethodManager ime=ui.host.getSystemService(InputMethodManager.class);
        if(ime!=null)ime.showSoftInput(input,InputMethodManager.SHOW_IMPLICIT);
    }
    private void hide(){
        InputMethodManager ime=ui.host.getSystemService(InputMethodManager.class);
        if(ime!=null)ime.hideSoftInputFromWindow(input.getWindowToken(),0);
    }
    private void edit(String value){
        Editable text=input.getText();
        int a=input.getSelectionStart(),b=input.getSelectionEnd();
        if(a<0||b<0)a=b=text.length();
        int start=Math.min(a,b),end=Math.max(a,b);
        if(value.isEmpty() && start==end && start>0)start=Character.offsetByCodePoints(text,start,-1);
        text.replace(start,end,value);
        input.setSelection(Math.min(start+value.length(),text.length()));
    }
    void results(){
        hide();
        if(search.task!=null && search.task.submitPending())return;
        if(search.shown.isEmpty()){last.requestFocusFromTouch();return;}
        search.grid.requestFocusFromTouch();
        search.grid.setSelection(0);
    }
    boolean move(View current,int code){
        if(current==search.grid){
            if(code==KEYCODE_DPAD_LEFT)return last.requestFocusFromTouch();
            int at=search.grid.getSelectedItemPosition();
            if(code==KEYCODE_DPAD_UP && at<=0)return search.submit.requestFocusFromTouch();
            if(code==KEYCODE_DPAD_UP||code==KEYCODE_DPAD_DOWN)
                search.grid.setSelection(Math.max(0,Math.min(search.shown.size()-1,at+(code==KEYCODE_DPAD_UP?-1:1))));
            return true;
        }
        if(current==panel.back){
            if(code==KEYCODE_DPAD_DOWN)return search.submit.requestFocusFromTouch();
            if(code==KEYCODE_DPAD_LEFT)return input.requestFocusFromTouch();
            return true;
        }
        if(current==input||current==ime||current==search.submit){
            if(code==KEYCODE_DPAD_UP)return panel.back.requestFocusFromTouch();
            if(code==KEYCODE_DPAD_DOWN){
                if(current==search.submit)results();
                else {hide();last.requestFocusFromTouch();}
                return true;
            }
            if(current==input){
                if(code==KEYCODE_DPAD_RIGHT && input.getSelectionEnd()==input.length())return ime.requestFocusFromTouch();
                return false;
            }
            if(code==KEYCODE_DPAD_LEFT)return (current==ime?input:ime).requestFocusFromTouch();
            return search.submit.requestFocusFromTouch();
        }
        for(int r=0;r<keys.length;r++)for(int c=0;c<keys[r].length;c++)if(keys[r][c]==current){
            last=current;
            if(code==KEYCODE_DPAD_UP && r==0)return input.requestFocusFromTouch();
            if(code==KEYCODE_DPAD_RIGHT && c==keys[r].length-1){results();return true;}
            int next=r+(code==KEYCODE_DPAD_DOWN?1:code==KEYCODE_DPAD_UP?-1:0);
            if(next>=keys.length)return true;
            int column=c*keys[next].length/keys[r].length+(code==KEYCODE_DPAD_RIGHT?1:code==KEYCODE_DPAD_LEFT?-1:0);
            if(column>=0)last=keys[next][column];
            return last.requestFocusFromTouch();
        }
        return last.requestFocusFromTouch();
    }
}
