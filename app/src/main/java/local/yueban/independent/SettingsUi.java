package local.yueban.independent;

import android.app.AlertDialog;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.content.res.ColorStateList;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.view.Window;
import android.widget.TextView;
import android.widget.LinearLayout;

/** Shared visual vocabulary for settings; does not own actions or preference state. */
final class SettingsUi {
 static final int BACKGROUND=0xFF111722,TEXT=0xFFF1F5FC,MUTED=0xFF9DAEC4,ACCENT=0xFFACD3FF;
 static int dp(Context c,int n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
 // Shared spacing for stacked dialog controls. GONE rows take their margin with them.
 static int dialogRowGap(Context c){
  Activity cover=CoverPanelLayout.owner(c);
  return cover==null?dp(c,12):CoverPanelLayout.px(cover,8);
 }
 static void padDialogBody(LinearLayout body){
  Context c=body.getContext();
  Activity cover=CoverPanelLayout.owner(c);
  if(cover!=null){
   int p=CoverPanelLayout.px(cover,6);
   body.setPadding(p,0,p,0);
   return;
  }
  int side=dp(c,24);
  body.setPadding(side,dialogRowGap(c),side,dp(c,16));
 }
 static void addDialogRow(LinearLayout body,View row){
  LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
  if(body.getChildCount()>0)params.topMargin=dialogRowGap(body.getContext());
  body.addView(row,params);
 }
 static GradientDrawable surface(Context c,int color,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,14));d.setStroke(dp(c,2),stroke);return d;}
 static void background(View view, int radius, AmbientControlGlass.Layer layer){
  AmbientControlGlass.Skin skin=AmbientControlGlass.from(view.getContext());
  if(skin==null) view.setBackgroundColor(BACKGROUND);
  else view.setBackground(skin.panel(radius,layer));
 }
 static int ink(Context c){AmbientControlGlass.Skin skin=AmbientControlGlass.from(c);return skin==null?TEXT:skin.ink;}
 static int muted(Context c){AmbientControlGlass.Skin skin=AmbientControlGlass.from(c);return skin==null?MUTED:skin.muted;}
 static StateListDrawable states(Context c){
  AmbientControlGlass.Skin skin=AmbientControlGlass.from(c);
  if(skin!=null)return skin.states(AmbientControlGlass.buttonRadius(c));
  StateListDrawable d=new StateListDrawable();d.addState(new int[]{-android.R.attr.state_enabled},surface(c,0xFF18212D,0xFF18212D));d.addState(new int[]{android.R.attr.state_focused},surface(c,0xFF263D56,GlassMenu.OUTLINE));d.addState(new int[]{android.R.attr.state_pressed},surface(c,0xFF304965,GlassMenu.OUTLINE));d.addState(new int[]{android.R.attr.state_selected},surface(c,0xFF263D56,0xFF567797));d.addState(new int[]{},surface(c,0xFF1D2939,0xFF1D2939));return d;}
 static void button(TextView v){Context c=v.getContext();v.setBackground(states(c));v.setBackgroundTintList(null);v.setTextColor(new android.content.res.ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{MUTED,TEXT}));v.setTextSize(17);v.setAllCaps(false);v.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);v.setPadding(dp(c,16),dp(c,13),dp(c,16),dp(c,13));v.setMinHeight(dp(c,54));v.setDefaultFocusHighlightEnabled(false);AmbientControlGlass.Skin skin=AmbientControlGlass.from(c);if(skin!=null)skin.control(v,AmbientControlGlass.buttonRadius(c));}
 static void decorate(AlertDialog dialog){
  if(dialog.getWindow().getDecorView().findViewWithTag("minimal:sheet")!=null)return;
  if(dialog.getWindow().getDecorView().findViewWithTag("tv:popup")!=null ||
          dialog.getWindow().getDecorView().findViewWithTag("cover:alert")!=null)return;
  for(int id:new int[]{AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEUTRAL}){
   TextView button=dialog.getButton(id);
   if(button!=null){
    MaterialStyle material=MaterialPopups.current(button.getContext());
    if(material!=null)MaterialPopups.item(button,material);
    else GlassMenu.styleItem(button);
    button.setBackgroundTintList(null);
    button.setAllCaps(false);
    button.setGravity(Gravity.CENTER);
   }
  }
 }
 static AlertDialog.Builder dialog(Context c){return dialog(c,false);}
 static AlertDialog.Builder dialog(Context c,boolean focusFirstItem){return builder(c,focusFirstItem,false,null);}
 static AlertDialog.Builder quickDialog(android.app.Activity activity,boolean focusFirstItem){return builder(activity,focusFirstItem,true,null);}
 static AlertDialog.Builder posterDialog(Context context,boolean focusFirstItem,AmbientStyle style){
  return builder(context,focusFirstItem,false,style);
 }
 static AlertDialog.Builder quickDialog(Activity activity,boolean focusFirstItem,AmbientStyle style){
  return builder(activity,focusFirstItem,true,style);
 }
 private static AlertDialog.Builder builder(Context c,boolean focusFirstItem,boolean compact,AmbientStyle style){
  AmbientControlGlass.Skin skin=AmbientControlGlass.from(c);
  MaterialStyle material=MaterialPopups.current(c);
  boolean light=material!=null?material.light:skin!=null?skin.light:style!=null && style.palette!=AmbientTokens.Palette.MIDNIGHT;
  int theme=light
    ? AlertDialog.THEME_DEVICE_DEFAULT_LIGHT : AlertDialog.THEME_DEVICE_DEFAULT_DARK;
  return new AlertDialog.Builder(c,theme){
  private CharSequence heading;
  private View custom;
  private boolean[] initialChecks;
  @Override public AlertDialog.Builder setMultiChoiceItems(CharSequence[] labels,boolean[] checked,android.content.DialogInterface.OnMultiChoiceClickListener listener){
   initialChecks=checked;
   return super.setMultiChoiceItems(labels,checked,listener);
  }
  @Override public AlertDialog.Builder setTitle(CharSequence title){heading=title;return super.setTitle(title);}
  @Override public AlertDialog.Builder setView(View view){custom=view;return super.setView(view);}
  @Override public AlertDialog create(){
   AlertDialog dialog=super.create();
   // Inflate the real controls before measuring, while the window is still off screen.
   dialog.create();
   Window window=dialog.getWindow();
   RemoteInput.install(window);
   if(c instanceof HomeActivity && ((HomeActivity)c).minimalPanelsActive()){
    MinimalPanels ui=new MinimalPanels((HomeActivity)c);
    new MinimalSheet(ui,dialog,heading,null).alert(dialog,custom);
    return dialog;
   }
   if(c instanceof Activity && material==null && TvSettingsPopup.enabled((Activity)c)){
    TvSettingsPopup.apply((Activity)c,dialog,heading,custom,initialChecks);
    return dialog;
   }
   decorate(dialog);
   Activity cover=material==null?null:CoverPanelLayout.owner(c);
   if(cover!=null){
    new CoverAlert(cover,material).build(dialog,heading,custom,initialChecks);
    return dialog;
   }
   if(material!=null)MaterialPopups.alert(dialog,material);
   else if(skin==null)GlassMenu.styleWindow(c,window,true);
   else {
    GlassMenu.styleControlWindow(c,window,skin);
    int radius=AmbientControlGlass.buttonRadius(c);
    for(int id:new int[]{AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEUTRAL}){
     TextView button=dialog.getButton(id);
     if(button!=null)skin.control(button,radius);
    }
    View decor=window.getDecorView();
    ColorStateList colors=skin.textColors();
    ColorStateList accent=ColorStateList.valueOf(skin.ring);
    styleDialogContent(decor,colors,accent,skin.muted);
    if(dialog.getListView()!=null){
     android.widget.ListView list=dialog.getListView();
     list.setSelector(skin.states(radius));
     // The platform inflates and recycles choice rows while the list scrolls.
     decor.getViewTreeObserver().addOnPreDrawListener(()->{
      styleDialogContent(list,colors,accent,skin.muted);
      return true;
     });
    }
   }
   if (material==null && skin==null && style!=null) {
    window.setBackgroundDrawable(style.surface(style.palette.surfaceRaised, 0));
    for (int id : new int[]{AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEUTRAL}) {
     TextView button = dialog.getButton(id);
     if (button!=null) style.control(button);
    }
    if (dialog.getListView()!=null) dialog.getListView().setSelector(style.states(android.graphics.Color.TRANSPARENT));
   }
   Context owner=c;
   while(owner instanceof ContextWrapper && !(owner instanceof Activity)){
    Context base=((ContextWrapper)owner).getBaseContext();
    if(base==owner)break;
    owner=base;
   }
   if(owner instanceof Activity){
    if(compact || skin!=null || material!=null)window.setGravity(Gravity.CENTER);
    if(skin!=null && android.os.Build.VERSION.SDK_INT>=30 && MonitorLayout.enabled((Activity)owner)){
     android.view.WindowManager.LayoutParams params=window.getAttributes();
     params.layoutInDisplayCutoutMode=android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
     window.setAttributes(params);
    }
    GlassMenu.fitDialog((Activity)owner,window,compact);
   }
   dialog.setOnShowListener(ignored->focusContent(dialog,material!=null || skin!=null || focusFirstItem));
   return dialog;
  }
 };}
 // Run once at show time. A late layout or status refresh must not steal focus.
 static void focusContent(AlertDialog dialog,boolean preferContent){
  android.widget.ListView list=dialog.getListView();
  if(preferContent && list!=null && list.getAdapter()!=null){
   android.widget.ListAdapter rows=list.getAdapter();
   int index=list.getCheckedItemPosition();
   if(index<0 || index>=rows.getCount() || !rows.isEnabled(index)){
    index=0;
    while(index<rows.getCount() && !rows.isEnabled(index))index++;
   }
   if(index<rows.getCount()){
    list.requestFocusFromTouch();
    list.setSelection(index);
    return;
   }
  }
  if(preferContent){
   View target=firstControl(dialog.getWindow().getDecorView(),dialog);
   if(target!=null && target.requestFocusFromTouch())return;
  }
  // Message-only confirmations (reset, unpair, install) stay on the safe action.
  View cancel=dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
  if(cancel!=null && cancel.getVisibility()==View.VISIBLE && cancel.isEnabled()){
   cancel.requestFocusFromTouch();
  }else if(dialog.getWindow().getDecorView().findViewWithTag("tv:popup")!=null){
   // Informational prompts may only offer an acknowledgement.
   View ok=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
   if(ok!=null && ok.isShown() && ok.isEnabled())ok.requestFocusFromTouch();
  }
 }
 private static View firstControl(View view,AlertDialog dialog){
  if(view.getVisibility()!=View.VISIBLE || !view.isEnabled())return null;
  if(view==dialog.getButton(-1) || view==dialog.getButton(-2) || view==dialog.getButton(-3))return null;
  if(view.isFocusable() && (view instanceof EditText || view instanceof android.widget.SeekBar
      || view instanceof android.widget.Button || (view instanceof TextView && view.isClickable())))return view;
  if(view instanceof ViewGroup){
   ViewGroup group=(ViewGroup)view;
   for(int i=0;i<group.getChildCount();i++){
    View target=firstControl(group.getChildAt(i),dialog);
    if(target!=null)return target;
   }
  }
  return null;
 }
 private static void styleDialogContent(View view,ColorStateList colors,ColorStateList accent,int muted){
  if(view instanceof TextView){
   TextView label=(TextView)view;
   if(!colors.equals(label.getTextColors()))label.setTextColor(colors);
   if(label instanceof CheckedTextView){
    CheckedTextView choice=(CheckedTextView)label;
    if(!accent.equals(choice.getCheckMarkTintList()))choice.setCheckMarkTintList(accent);
   }else if(label instanceof EditText){
    label.setHintTextColor(muted);
    label.setBackgroundTintList(accent);
   }
  }else if(view instanceof ViewGroup){
   ViewGroup group=(ViewGroup)view;
   for(int i=0;i<group.getChildCount();i++)styleDialogContent(group.getChildAt(i),colors,accent,muted);
  }
 }
 private SettingsUi(){}
}
