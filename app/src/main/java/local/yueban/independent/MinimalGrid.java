package local.yueban.independent;

import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** The minimal desktop's existing app and folder tiles in the measured space below its toolbar. */
final class MinimalGrid extends ScrollView {
    private static final int COLUMNS = 4;
    // HomeActivity remembers the first tagged tile of a visible row and its offset.
    final LinearLayout grid;
    private int pitch, visibleRows, lastWidth, lastHeight;
    private int restoreRow = -1;
    private boolean touching;
    private LinearLayout shelf, common;
    private final List<View> tiles=new ArrayList<>();
    private final List<List<View>> tileRows=new ArrayList<>();
    private final Runnable settle = () -> {
        if (touching || !isShown()) return;
        int y = aligned(getScrollY());
        if (y == getScrollY()) return;
        if (ValueAnimator.areAnimatorsEnabled()) smoothScrollTo(0, y);
        else scrollTo(0, y);
    };

    MinimalGrid(HomeActivity a, List<String> ids, Function<String, View> tile, List<List<View>> focusRows) {
        super(a);
        setFocusable(false);
        setVerticalScrollBarEnabled(false);
        setVerticalFadingEdgeEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setFillViewport(true);
        grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setClipChildren(false);
        addView(grid, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        for (int start = 0; start < ids.size(); start += COLUMNS) {
            LinearLayout row = new LinearLayout(a);
            row.setBaselineAligned(false);
            row.setClipChildren(false);
            row.setWeightSum(COLUMNS);
            List<View> cells = new ArrayList<>(COLUMNS);
            for (int i = start; i < Math.min(ids.size(), start + COLUMNS); i++) {
                View cell = tile.apply(ids.get(i));
                row.addView(cell, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
                cells.add(cell);
                tiles.add(cell);
            }
            grid.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 1));
            focusRows.add(cells);
            tileRows.add(cells);
        }
    }

    // Put both groups in the same vertical scroll range. The rail above this view stays fixed.
    void shelf(List<View> pins) {
        shelf=new LinearLayout(getContext());
        shelf.setTag("minimal:shelf");
        shelf.setOrientation(LinearLayout.VERTICAL);
        shelf.setClipChildren(false);
        common=new LinearLayout(getContext());
        common.setBaselineAligned(false);
        common.setWeightSum(COLUMNS);
        common.setClipChildren(false);
        for(View pin:pins)common.addView(pin,new LinearLayout.LayoutParams(0,-1,1));
        TextView all=(TextView)pins.get(pins.size()-1);
        all.setText("全部应用 ›");
        android.graphics.drawable.Drawable gridIcon=new MaterialSymbol("apps",0xffffffff,0,0,false);
        int edge=Math.round(21*getResources().getDisplayMetrics().density);
        gridIcon.setBounds(0,0,edge,edge);
        all.setCompoundDrawables(null,gridIcon,null,null);
        all.setCompoundDrawablePadding(edge/5);
        all.setSingleLine(false);
        all.setMaxLines(2);
        all.setGravity(android.view.Gravity.CENTER);
        all.setMinWidth(0);all.setMinimumWidth(0);
        all.setMinHeight(0);all.setMinimumHeight(0);
        all.setTextColor(0xffffffff);
        all.setPadding(0,edge/2,0,edge/2);
        android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed},MinimalCover.surface(0x55ffffff,24,0));
        bg.addState(new int[]{android.R.attr.state_focused},MinimalCover.surface(0x36ffffff,24,0xffffffff));
        bg.addState(new int[]{},MinimalCover.surface(0x27ffffff,24,0));
        all.setBackground(bg);
        shelf.addView(heading("常用应用"),-1,1);
        shelf.addView(common,-1,1);
        shelf.addView(heading("全部应用"),-1,1);
        grid.addView(shelf,0,new LinearLayout.LayoutParams(-1,1));
    }

    private TextView heading(String label){
        TextView title=new TextView(getContext());
        title.setText(label);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(0xffffffff);
        title.setGravity(android.view.Gravity.CENTER_VERTICAL);
        title.setIncludeFontPadding(false);
        return title;
    }

    android.widget.EditText search(List<List<View>> rows){
        android.widget.EditText input=new android.widget.EditText(getContext());
        input.setTag("minimal:search");
        input.setHint("搜索应用");
        input.setTextColor(0xffffffff);
        input.setHintTextColor(0xffc4cfdd);
        input.setBackground(MinimalCover.surface(0x26ffffff,24,0));
        input.setSingleLine();
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        input.setSelectAllOnFocus(false);
        rows.add(1,java.util.Collections.singletonList(input));
        if(tiles.isEmpty()){input.setEnabled(false);return input;}
        TextView empty=heading("没有匹配的应用");
        empty.setGravity(android.view.Gravity.CENTER);
        empty.setTextSize(15);
        input.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int n,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable query){
                if(!isAttachedToWindow())return;
                String word=query.toString().trim().toLowerCase(java.util.Locale.ROOT);
                for(List<View> line:tileRows)rows.remove(line);
                tileRows.clear();
                grid.removeAllViews();
                LinearLayout tray=null;
                List<View> line=null;
                for(View tile:tiles){
                    if(tile.getParent() instanceof ViewGroup)((ViewGroup)tile.getParent()).removeView(tile);
                    String label=String.valueOf(tile.getContentDescription());
                    if(!label.toLowerCase(java.util.Locale.ROOT).contains(word))continue;
                    if(line==null || line.size()==COLUMNS){
                        line=new ArrayList<>(COLUMNS);
                        rows.add(line);tileRows.add(line);
                        tray=new LinearLayout(getContext());
                        tray.setWeightSum(COLUMNS);tray.setBaselineAligned(false);tray.setClipChildren(false);
                        grid.addView(tray,new LinearLayout.LayoutParams(-1,1));
                    }
                    line.add(tile);
                    tray.addView(tile);
                }
                if(line==null)grid.addView(empty,new LinearLayout.LayoutParams(-1,-2));
                pitch=lastWidth=0;
                restoreRow=0;
                scrollTo(0,0);
                requestLayout();
            }
        });
        return input;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        int height = MeasureSpec.getSize(heightSpec) - getPaddingTop() - getPaddingBottom();
        if (width > 0 && height > 0 && (width != lastWidth || height != lastHeight)) {
            if (shelf==null && pitch > 0 && restoreRow < 0) restoreRow = aligned(getScrollY()) / pitch;
            lastWidth = width;
            lastHeight = height;
            int column = Math.max(1, width / COLUMNS);
            float textScale = Math.max(1f, Math.min(1.32f, getResources().getConfiguration().fontScale));
            int minimum = Math.round(Math.max(76f, Math.min(132f, column * .67f))
                    + column * .20f * (textScale - 1f));
            visibleRows = Math.max(1, Math.min(3, height / minimum));
            pitch = height / visibleRows;
            if(shelf!=null){
                int title=Math.round(Math.min(width*.084f,height*.125f));
                int available=height-2*title;
                int fullRows=Math.max(1,Math.min(3,available/minimum));
                pitch=Math.max(minimum,available/fullRows);
                int first=height-(fullRows-1)*pitch;
                int commonHeight=Math.max(minimum,first-2*title);
                for(int index:new int[]{0,2}){
                    TextView t=(TextView)shelf.getChildAt(index);
                    t.setTextSize(TypedValue.COMPLEX_UNIT_PX,Math.min(width*.046f,title*.65f));
                    t.setPadding(Math.round(width*.012f),0,0,0);
                    t.getLayoutParams().height=title;
                }
                common.getLayoutParams().height=commonHeight;
                shelf.getLayoutParams().height=commonHeight+2*title;
                for(int i=0;i<common.getChildCount();i++){
                    View pin=common.getChildAt(i);
                    int gap=Math.round(column*.048f);
                    ((LinearLayout.LayoutParams)pin.getLayoutParams()).setMargins(gap,4,gap,4);
                    if(pin instanceof TextView)((TextView)pin).setTextSize(TypedValue.COMPLEX_UNIT_PX,column*.145f);
                    else fitTile(pin,column-gap*2,commonHeight-8,textScale);
                    pin.forceLayout();
                }
                common.forceLayout();
                shelf.forceLayout();
            }
            grid.setPadding(0, 0, 0, shelf==null?height-pitch*visibleRows:0);
            int xGap = Math.round(column * .04f);
            int yGap = Math.round(Math.min(column, pitch) * .047f);
            int cellWidth = Math.max(1, column - 2 * xGap);
            int cellHeight = Math.max(1, pitch - 2 * yGap);
            for (int i = 0; i < grid.getChildCount(); i++) {
                View child = grid.getChildAt(i);
                if (child==shelf || !(child instanceof LinearLayout)) continue;
                LinearLayout row = (LinearLayout) child;
                row.getLayoutParams().height = pitch;
                for (int j = 0; j < row.getChildCount(); j++) {
                    View cell = row.getChildAt(j);
                    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) cell.getLayoutParams();
                    lp.setMargins(xGap, yGap, xGap, yGap);
                    fitTile(cell, cellWidth, cellHeight, textScale);
                    cell.forceLayout();
                }
                row.forceLayout();
            }
            grid.forceLayout();
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    // Keep the original artwork, focus ring, caption, tags and listeners. HomeDockTile.Face
    // derives its own height from width, so reserve a full line before measuring the face.
    private static void fitTile(View cell, int w, int h, float scale) {
        if (!(cell instanceof HomeDockTile)) return;
        HomeDockTile tile = (HomeDockTile) cell;
        if (!(tile.getChildAt(0) instanceof FrameLayout) || !(tile.getChildAt(1) instanceof TextView)) return;
        FrameLayout face = (FrameLayout) tile.getChildAt(0);
        if(face instanceof HomeDockTile.Face)((HomeDockTile.Face)face).minimalCorners();
        TextView caption = (TextView) tile.getChildAt(1);
        int gap = Math.round(Math.min(w, h) * .035f);
        caption.setVisibility(VISIBLE);
        caption.setIncludeFontPadding(false);
        caption.setEllipsize(TextUtils.TruncateAt.END);
        caption.setPadding(0, gap, 0, 0);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(1f, Math.min(w * .18f * scale, h * .222f)));
        caption.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int room = Math.max(1, h - caption.getMeasuredHeight() - gap);
        int width = Math.max(1, Math.min(w, room * 16 / 9));
        ViewGroup.LayoutParams frame = face.getLayoutParams();
        frame.width = width;
        int height = Math.max(1, Math.round(width * 9f / 16f));
        frame.height = height;
        if (face.getChildAt(0) instanceof ImageView) {
            View icon = face.getChildAt(0);
            ViewGroup.LayoutParams art = icon.getLayoutParams();
            // Banners and folder artwork already fill the face. Only resize fixed-size icons.
            if (art.width > 0 && art.height > 0) {
                art.width = art.height = Math.max(1, Math.round(height * .81f));
                icon.forceLayout();
            }
        }
        face.forceLayout();
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (restoreRow < 0) return;
        int first = restoreRow;
        restoreRow = -1;
        View focused = grid.getFocusedChild();
        if (focused != null && !isInTouchMode()) first = reveal(first, grid.indexOfChild(focused));
        scrollTo(0, aligned(first * pitch));
    }

    int aligned(int y) {
        if (shelf!=null || pitch <= 0) return Math.max(0, y);
        int max = Math.max(0, grid.getChildCount() - visibleRows);
        return Math.max(0, Math.min(max, Math.round(y / (float) pitch))) * pitch;
    }

    private int reveal(int first, int row) {
        return Math.max(row - visibleRows + 1, Math.min(first, row));
    }

    @Override protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
        if (shelf!=null || pitch <= 0) return super.computeScrollDeltaToGetChildRectOnScreen(rect);
        // HomeActivity requests a rectangle larger than the tile for its animated focus ring.
        int row = Math.max(0, rect.centerY() / pitch);
        int first = reveal(aligned(getScrollY()) / pitch, row);
        return aligned(first * pitch) - getScrollY();
    }

    private void scheduleSnap() {
        removeCallbacks(settle);
        if (!touching && getScrollY() != aligned(getScrollY())) postDelayed(settle, 110);
    }

    @Override protected void onScrollChanged(int l, int t, int oldL, int oldT) {
        super.onScrollChanged(l, t, oldL, oldT);
        scheduleSnap();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touching = true;
            removeCallbacks(settle);
        }
        boolean handled = super.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL ||
                (action == MotionEvent.ACTION_DOWN && !handled)) {
            touching = false;
            scheduleSnap();
        }
        return handled;
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(settle);
        touching = false;
        super.onDetachedFromWindow();
    }
}
