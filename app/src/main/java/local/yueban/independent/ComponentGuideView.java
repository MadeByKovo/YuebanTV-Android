package local.yueban.independent;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

/** Short user-facing cards; technical diagnostics stay behind an explicit secondary entry. */
// Created only in code: callbacks are required and XML inflation is unsupported.
@android.annotation.SuppressLint("ViewConstructor")
final class ComponentGuideView extends ScrollView {
 private final Activity owner;
 private final LinearLayout content;
 private final TextView headline,subtitle,time;
 private final Map<String,CardView> cards=new LinkedHashMap<>();
 private final List<View> focus=new ArrayList<>();
 private final int columns;
 ComponentGuideView(Activity a,String title,ComponentGuide.Result result,Consumer<String> open,Runnable refresh,Runnable details,Runnable back){
  super(a);owner=a;setFillViewport(true);setClipToPadding(false);
  setBackgroundColor(SettingsUi.BACKGROUND);
  columns=a.getResources().getConfiguration().screenWidthDp>=600?2:1;
  content=new LinearLayout(a);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(20),dp(16),dp(20),dp(16));addView(content);
  TextView heading=text(title,26,0xFFF2F7FB);heading.setTypeface(null,Typeface.BOLD);content.addView(heading);
  headline=text("",20,0xFFF2F7FB);headline.setTag("status:summary");LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=dp(10);hp.bottomMargin=dp(12);content.addView(headline,hp);
  subtitle=text("",14,0xFFA8B9CC);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.topMargin=dp(5);sp.bottomMargin=dp(14);content.addView(subtitle,sp);subtitle.setVisibility(GONE);
  TextView builtin=text("看本地影片  ·  已内置，无需另外安装",15,0xFF9EDDC3);builtin.setPadding(dp(14),dp(10),dp(14),dp(10));builtin.setBackground(background(0xFF1B302E,0xFF25423D,1));content.addView(builtin,new LinearLayout.LayoutParams(-1,-2));
  LinearLayout row=null;int i=0;
  for(ComponentGuide.Card card:result.cards){
   if(i%columns==0){row=new LinearLayout(a);row.setOrientation(LinearLayout.HORIZONTAL);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.topMargin=dp(12);content.addView(row,rp);}
   CardView tile=new CardView(card,()->open.accept(card.id));cards.put(card.id,tile);focus.add(tile);
   LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-2,1);if(i%columns>0)cp.leftMargin=dp(12);row.addView(tile,cp);i++;
  }
  LinearLayout footer=new LinearLayout(a);footer.setOrientation(LinearLayout.HORIZONTAL);LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);fp.topMargin=dp(16);content.addView(footer,fp);
  Button check=button("重新检查","status:refresh",refresh),tech=button("检测详情","status:advanced",details),exit=button("返回","status:back",back);
  for(Button b:new Button[]{check,tech,exit}){LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(0,dp(46),1);if(footer.getChildCount()>0)bp.leftMargin=dp(10);footer.addView(b,bp);focus.add(b);}
  time=text("",12,0xFF7F91A6);time.setTag("status:time");time.setPadding(0,dp(10),0,0);content.addView(time);
  // Four cards form a real DPAD grid; no full-page rebuild during refresh.
  List<CardView> grid=new ArrayList<>(cards.values());
  for(i=0;i<grid.size();i++){View v=grid.get(i);v.setNextFocusLeftId(grid.get(i%columns==0?i:i-1).getId());v.setNextFocusRightId(grid.get(i%columns==columns-1||i+1==grid.size()?i:i+1).getId());v.setNextFocusUpId(grid.get(i<columns?i:i-columns).getId());v.setNextFocusDownId(i+columns<grid.size()?grid.get(i+columns).getId():check.getId());}
  check.setNextFocusUpId(grid.get(grid.size()-columns).getId());tech.setNextFocusUpId(grid.get(grid.size()-1).getId());exit.setNextFocusUpId(grid.get(grid.size()-1).getId());check.setNextFocusRightId(tech.getId());tech.setNextFocusLeftId(check.getId());tech.setNextFocusRightId(exit.getId());exit.setNextFocusLeftId(tech.getId());
  update(result,"");
 }
 void update(ComponentGuide.Result result,String stamp){headline.setText(result.cards.stream().anyMatch(c->c.tone==ComponentGuide.Tone.ATTENTION)?"有功能需要处理":"只设置你需要的功能");subtitle.setText(result.description);for(ComponentGuide.Card card:result.cards){CardView v=cards.get(card.id);if(v!=null)v.update(card);}time.setText(stamp);}
 void focusCard(String id){View v=cards.get(id);if(v==null&&!cards.isEmpty())v=cards.values().iterator().next();if(v!=null)v.requestFocus();}
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 private TextView text(String s,int size,int color){TextView v=new TextView(owner);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setIncludeFontPadding(false);return v;}
 private GradientDrawable background(int color,int stroke,int width){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(16));d.setStroke(dp(width),stroke);return d;}
 private Button button(String s,String tag,Runnable action){Button b=new Button(owner);b.setId(View.generateViewId());b.setTag(tag);b.setText(s);b.setAllCaps(false);b.setTextSize(14);b.setTextColor(0xFFD4DFED);b.setPadding(dp(8),0,dp(8),0);b.setBackground(SettingsUi.states(owner));b.setOnClickListener(v->action.run());return b;}
 private final class CardView extends LinearLayout {
  final TextView name,state,description,action;
  CardView(ComponentGuide.Card card,Runnable go){super(owner);setId(View.generateViewId());setTag("guide:"+card.id);setOrientation(VERTICAL);setPadding(dp(14),dp(11),dp(14),dp(11));setFocusable(true);setClickable(true);setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);setBackground(SettingsUi.states(owner));
   LinearLayout top=new LinearLayout(owner);top.setGravity(Gravity.CENTER_VERTICAL);addView(top,new LinearLayout.LayoutParams(-1,-2));
   name=text(card.title,20,0xFFF5F7FB);name.setTypeface(null,Typeface.BOLD);top.addView(name,new LinearLayout.LayoutParams(0,-2,1));
   state=text("",13,0xFFB5C8DE);state.setPadding(dp(9),dp(5),dp(9),dp(5));state.setBackground(background(0xFF2B3748,0xFF2B3748,1));top.addView(state);
   description=text("",14,0xFFB1C0D2);description.setMinLines(2);description.setMaxLines(3);LinearLayout.LayoutParams d=new LinearLayout.LayoutParams(-1,-2);d.topMargin=dp(9);addView(description,d);description.setVisibility(GONE);
   action=text("",15,0xFFBCD8FF);action.setTypeface(null,Typeface.BOLD);LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,-2);ap.topMargin=dp(7);addView(action,ap);
   setOnClickListener(v->go.run());setOnFocusChangeListener((v,on)->{if(on)v.requestRectangleOnScreen(new Rect(0,0,v.getWidth(),v.getHeight()),false);});update(card);
  }
  void update(ComponentGuide.Card c){setEnabled(c.actionAvailable);name.setText(c.title);state.setText(c.status);description.setText(c.description);action.setText(c.actionLabel);int color=c.tone==ComponentGuide.Tone.ATTENTION?0xFFFFCF8B:c.tone==ComponentGuide.Tone.GOOD?0xFF9EDDC3:0xFFBED0E5;state.setTextColor(color);setContentDescription(c.title+"，"+c.status+"，"+c.description+"，"+c.actionLabel);}
 }
}
