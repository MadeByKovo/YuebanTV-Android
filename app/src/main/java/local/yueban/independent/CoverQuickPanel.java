package local.yueban.independent;

import android.app.Dialog;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Touch layout for the local cover. Keep the dismissal control outside the scrolling grid. */
final class CoverQuickPanel extends LinearLayout {
    final LinearLayout sheet;
    final ScrollView viewport;
    final int iconSide;
    private final Flip5Cards cover;
    private final MaterialStyle palette;
    private final int gap,touch;
    private final float font;
    private int columns,cellWidth,cellHeight,visibleHeight;

    CoverQuickPanel(HomeActivity host,Flip5Cards cover,MaterialStyle palette,Dialog dialog){
        super(host);
        this.cover=cover;
        this.palette=palette;
        font=Math.max(1f,getResources().getConfiguration().fontScale);
        gap=cover.px(Flip5Cards.GAP);
        touch=cover.px(Flip5Cards.TOUCH);
        iconSide=cover.px(42);
        int edge=cover.px(Flip5Cards.EDGE);
        sheet=new LinearLayout(host);
        sheet.setTag("material:quick-sheet");
        sheet.setOrientation(VERTICAL);
        sheet.setPadding(edge,gap,edge,gap);
        sheet.setBackgroundColor(palette.panel);

        LinearLayout header=new LinearLayout(host);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=label("快捷控制",34);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(edge,0,edge,0);
        header.addView(title,new LayoutParams(0,-2,1));
        TextView close=button("关闭");
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v->dialog.onBackPressed());
        header.addView(close,new LayoutParams(-2,-2));
        LayoutParams top=new LayoutParams(-1,-2);
        top.bottomMargin=gap;
        sheet.addView(header,top);

        viewport=new ScrollView(host){
            @Override protected void onMeasure(int w,int h){
                int next=MeasureSpec.getMode(h)==MeasureSpec.UNSPECIFIED?0:MeasureSpec.getSize(h);
                if(visibleHeight!=next){
                    visibleHeight=next;
                    CoverQuickPanel.this.forceLayout();
                }
                super.onMeasure(w,h);
            }
        };
        viewport.setTag("material:quick-scroll");
        viewport.setScrollbarFadingEnabled(false);
        viewport.setVerticalFadingEdgeEnabled(false);
        sheet.addView(viewport,new LayoutParams(-1,0,1));
    }

    private TextView label(String text,int size){
        TextView v=new TextView(getContext());
        v.setText(text);
        v.setTextColor(palette.text);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX,cover.px(size)*font);
        v.setIncludeFontPadding(false);
        return v;
    }
    private TextView button(String text){
        TextView tile=label(text,28);
        int suffix=text.indexOf("   ");
        tile.setTag("material:quick:"+(suffix<0?text:text.substring(0,suffix)));
        tile.setFocusable(true);
        tile.setMinWidth(touch);
        tile.setMinHeight(touch);
        tile.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        tile.setBackground(MaterialPopups.states(palette,palette.card,cover.px(Flip5Cards.RADIUS),cover.px(4)));
        tile.setDefaultFocusHighlightEnabled(false);
        tile.setPadding(cover.px(16),gap,cover.px(16),gap);
        tile.setCompoundDrawablePadding(cover.px(12));
        return tile;
    }
    TextView addTile(String text){
        TextView tile=button(text);
        addView(tile,new LayoutParams(-2,-2));
        return tile;
    }

    @Override protected void onMeasure(int w,int h){
        int width=MeasureSpec.getSize(w);
        int minimum=touch;
        // Allow the user's font size and the widest label to determine the column count.
        for(int i=0;i<getChildCount();i++){
            TextView tile=(TextView)getChildAt(i);
            int label=(int)Math.ceil(tile.getPaint().measureText(tile.getText().toString()));
            minimum=Math.max(minimum,label+tile.getCompoundPaddingLeft()+tile.getCompoundPaddingRight());
        }
        columns=width>=2*minimum+gap?2:1;
        cellWidth=Math.max(1,(width-(columns-1)*gap)/columns);
        int exact=MeasureSpec.makeMeasureSpec(cellWidth,MeasureSpec.EXACTLY);
        int natural=touch;
        for(int i=0;i<getChildCount();i++){
            View v=getChildAt(i);
            v.measure(exact,MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            natural=Math.max(natural,v.getMeasuredHeight());
        }
        int rows=(getChildCount()+columns-1)/columns;
        int fit=Math.max(1,Math.min(rows,(visibleHeight+gap)/(natural+gap)));
        cellHeight=Math.max(natural,(visibleHeight+gap)/fit-gap);
        for(int i=0;i<getChildCount();i++)
            getChildAt(i).measure(exact,MeasureSpec.makeMeasureSpec(cellHeight,MeasureSpec.EXACTLY));
        setMeasuredDimension(width,Math.max(0,rows*(cellHeight+gap)-gap));
    }

    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
        for(int i=0;i<getChildCount();i++){
            int x=(i%columns)*(cellWidth+gap);
            if(getLayoutDirection()==LAYOUT_DIRECTION_RTL)x=right-left-x-cellWidth;
            int y=(i/columns)*(cellHeight+gap);
            getChildAt(i).layout(x,y,x+cellWidth,y+cellHeight);
        }
    }
}
