package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import static android.widget.LinearLayout.LayoutParams;

/** Keep the platform listeners, checked state, editing view and actual dialog buttons. */
final class CoverAlert {
    private final Activity a;
    private final MaterialStyle style;
    private final int gap,touch;
    CoverAlert(Activity a,MaterialStyle style){
        this.a=a;this.style=style;
        gap=px(10);touch=px(100);
    }
    private int px(int n){return Flip5Cards.screenPx(a,n);}
    private static void detach(View v){
        if(v.getParent() instanceof ViewGroup)((ViewGroup)v.getParent()).removeView(v);
    }
    private android.graphics.drawable.Drawable radio(boolean checked){
        android.graphics.drawable.GradientDrawable ring=new android.graphics.drawable.GradientDrawable();
        ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ring.setSize(px(40),px(40));
        ring.setStroke(px(4),checked?style.stroke:style.secondary);
        if(!checked)return ring;
        android.graphics.drawable.GradientDrawable dot=new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setColor(style.stroke);
        android.graphics.drawable.LayerDrawable marker=new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{ring,dot});
        int delta=px(10);marker.setLayerInset(1,delta,delta,delta,delta);
        return marker;
    }
    private void choices(ListView list,boolean[] initial){
        ListAdapter source=list.getAdapter();
        boolean[] checked=new boolean[source.getCount()];
        for(int i=0;i<checked.length;i++)checked[i]=initial!=null && i<initial.length?initial[i]:list.isItemChecked(i);
        list.setPadding(0,0,0,0);
        list.setTag("cover:choices");
        list.setDivider(new ColorDrawable(style.panel));
        list.setDividerHeight(px(4));
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setVerticalScrollBarEnabled(true);
        int[] minimum={touch};
        list.setAdapter(new BaseAdapter(){
            @Override public int getCount(){return source.getCount();}
            @Override public Object getItem(int i){return source.getItem(i);}
            @Override public long getItemId(int i){return source.getItemId(i);}
            @Override public boolean areAllItemsEnabled(){return source.areAllItemsEnabled();}
            @Override public boolean isEnabled(int i){return source.isEnabled(i);}
            @Override public int getItemViewType(int i){return source.getItemViewType(i);}
            @Override public int getViewTypeCount(){return source.getViewTypeCount();}
            @Override public View getView(int i,View recycled,ViewGroup parent){
                View row=source.getView(i,recycled,parent);
                row.setEnabled(isEnabled(i));
                row.setMinimumHeight(minimum[0]);
                if(row instanceof TextView){
                    TextView t=(TextView)row;
                    t.setBackground(MaterialPopups.states(style,style.card,px(20),px(4)));
                    t.setTextColor(style.text);t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
                    CoverPanelLayout.action(a,t,28);
                    if(t instanceof CheckedTextView){
                        CheckedTextView choice=(CheckedTextView)t;
                        if(list.getChoiceMode()==ListView.CHOICE_MODE_SINGLE){
                            android.graphics.drawable.StateListDrawable mark=new android.graphics.drawable.StateListDrawable();
                            mark.addState(new int[]{android.R.attr.state_checked},radio(true));
                            mark.addState(new int[0],radio(false));
                            // Android themes may supply a start drawable instead of a check mark.
                            choice.setCheckMarkTintList(null);choice.setCheckMarkDrawable(null);
                            choice.setCompoundDrawablesRelativeWithIntrinsicBounds(mark,null,null,null);
                            choice.setCompoundDrawablePadding(px(22));
                        }else choice.setCheckMarkTintList(android.content.res.ColorStateList.valueOf(style.stroke));
                        choice.setChecked(list.isItemChecked(i));
                    }
                }
                row.setLayoutParams(new AbsListView.LayoutParams(-1,-2));
                return row;
            }
        });
        for(int i=0;i<checked.length;i++)if(checked[i])list.setItemChecked(i,true);
        list.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            // Allocate leftover space to complete visible rows. Longer labels still wrap.
            int room=b-t,divider=list.getDividerHeight();
            int count=Math.max(1,Math.min(list.getCount(),(room+divider)/(touch+divider)));
            int height=Math.max(touch,(room+divider)/count-divider);
            if(height==minimum[0])return;
            minimum[0]=height;
            ((BaseAdapter)list.getAdapter()).notifyDataSetChanged();
        });
    }
    void build(AlertDialog dialog,CharSequence heading,View custom,boolean[] initial){
        Window win=dialog.getWindow();
        MaterialPopups.window(win,style);
        LinearLayout panel=new LinearLayout(a);
        panel.setTag("cover:alert");panel.setOrientation(LinearLayout.VERTICAL);
        int side=px(16);
        panel.setPadding(side,px(8),side,px(9));
        if(!TextUtils.isEmpty(heading)){
            TextView title=new TextView(a);
            title.setText(heading);title.setTag("cover:title");title.setContentDescription(heading);
            title.setTextColor(style.text);title.setTypeface(Typeface.DEFAULT_BOLD);
            CoverPanelLayout.type(a,title,33);
            title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);
            title.setPadding(px(6),px(6),px(6),px(10));
            panel.addView(title,-1,-2);
        }
        ListView list=dialog.getListView();
        TextView message=dialog.findViewById(android.R.id.message);
        boolean showList=list!=null && list.getAdapter()!=null && list.getCount()>0;
        View body;
        if(showList){
            detach(list);choices(list,initial);body=list;
        }else{
            ScrollView scroll=new ScrollView(a);scroll.setFocusable(false);
            LinearLayout inner=new LinearLayout(a);inner.setOrientation(LinearLayout.VERTICAL);
            scroll.addView(inner);
            if(message!=null && message.getVisibility()==View.VISIBLE){
                detach(message);
                message.setTextColor(style.text);
                CoverPanelLayout.type(a,message,27);
                message.setPadding(px(8),px(6),px(8),px(14));
                inner.addView(message,-1,-2);
            }
            if(custom!=null){
                detach(custom);
                MaterialPopups.content(custom,style);
                styleBody(custom);
                if(custom instanceof ScrollView && inner.getChildCount()==0)scroll=(ScrollView)custom;
                else inner.addView(custom,-1,-2);
            }else if(list!=null && inner.getChildCount()==0){
                TextView empty=new TextView(a);
                empty.setText("暂无可选项目");empty.setTextColor(style.secondary);
                CoverPanelLayout.type(a,empty,27);
                empty.setPadding(gap,gap,gap,gap);inner.addView(empty);
            }
            body=scroll;
        }
        panel.addView(body,new LayoutParams(-1,-2,1));
        LinearLayout footer=new LinearLayout(a);footer.setTag("cover:actions");
        for(int id:new int[]{AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL,AlertDialog.BUTTON_POSITIVE}){
            Button b=dialog.getButton(id);
            if(b==null || b.getVisibility()!=View.VISIBLE)continue;
            detach(b);MaterialPopups.item(b,style);
            b.setAllCaps(false);b.setGravity(Gravity.CENTER);
            CoverPanelLayout.action(a,b,27);
            b.setPadding(px(6),px(8),px(6),px(8));
            LayoutParams lp=new LayoutParams(0,-2,1);
            if(footer.getChildCount()>0)lp.leftMargin=gap;
            footer.addView(b,lp);
        }
        if(footer.getChildCount()>0){footer.setPadding(0,gap,0,0);panel.addView(footer,-1,-2);}
        ViewGroup parent=win.findViewById(android.R.id.content);
        parent.removeAllViews();parent.addView(panel,-1,-2);
        CoverPanelLayout.bind(a,win,false);
        dialog.setOnShowListener(ignore->{
            if(!showList){SettingsUi.focusContent(dialog,true);return;}
            // Keep the checked item, without scrolling a fraction of a row off the top.
            int index=Math.max(0,list.getCheckedItemPosition());
            list.requestFocus();
            int visible=Math.max(1,(list.getHeight()+list.getDividerHeight())/(touch+list.getDividerHeight()));
            list.setSelectionFromTop(index<visible?0:Math.min(index,Math.max(0,list.getCount()-visible)),0);
        });
    }
    void styleBody(View v){
        if(v instanceof SeekBar){
            v.setMinimumHeight(touch);
            ((SeekBar)v).setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    (style.secondary&0x00ffffff)|0x68000000));
            if(v.getLayoutParams()!=null && v.getLayoutParams().height>0)v.getLayoutParams().height=touch;
        }
        if(v instanceof TextView){
            TextView t=(TextView)v;
            if(t instanceof Button || t instanceof EditText || t.isClickable() || t.isFocusable()){
                t.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
                CoverPanelLayout.action(a,t,27);
                if(t.getLayoutParams()!=null && t.getLayoutParams().height>0)t.getLayoutParams().height=-2;
            }else CoverPanelLayout.type(a,t,26);
        }
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)styleBody(group.getChildAt(i));
        }
    }
}
