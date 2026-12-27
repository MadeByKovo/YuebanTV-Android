package local.yueban.independent;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static local.yueban.independent.AmbientTokens.*;

/** Only replaces the TV home content. No changes to the normal launcher or system text scale. */
final class FamilyDesktop extends LinearLayout {
    private final AmbientStyle style;
    private final AmbientTokens t;
    private final List<List<View>> rows;
    private final Consumer<String> remember;
    private final boolean loaded;
    private boolean ready;

    FamilyDesktop(HomeActivity host, AmbientStyle style, FamilyMode mode, List<AppCatalog.Entry> catalog,
                  boolean loaded, String error, List<List<View>> rows, Consumer<String> remember, Runnable edit, Runnable exit){
        super(host);
        this.style=style;
        this.rows=rows;
        this.remember=remember;
        this.loaded=loaded;
        t=style.tokens.gamePanel();
        boolean large=mode.larger(), portrait=t.stackedGame();
        int gap=t.px(GAP), pad=t.px(PAD);
        setTag("family:root");
        setOrientation(VERTICAL);
        setPadding(gap,pad,gap,pad);

        LinearLayout header=new LinearLayout(host);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int actionSize=large?GALLERY_CAPTION:SECTION;
        if(!portrait){
            TextView heading=label("长辈模式",large?GALLERY_TOOL:GALLERY_CAPTION);
            heading.setTextColor(Palette.MIDNIGHT.textPrimary);
            heading.setShadowLayer(t.px(LIFT),0,t.px(RING),Palette.MIDNIGHT.scrim);
            heading.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            header.addView(heading,new LayoutParams(0,-2,1));
        }
        TextView settings=action("family:edit","应用和字号",actionSize,edit);
        TextView leave=action("family:exit","退出长辈模式",actionSize,exit);
        header.addView(settings,new LayoutParams(portrait?0:-2,-2,portrait?1:0));
        LayoutParams end=new LayoutParams(portrait?0:-2,-2,portrait?1:0);
        end.leftMargin=gap;
        header.addView(leave,end);
        rows.add(Arrays.asList(settings,leave));
        addView(header,new LayoutParams(-1,-2));

        ScrollView scroll=new ScrollView(host);
        scroll.setFillViewport(true);
        scroll.setFocusable(false);
        LinearLayout grid=new LinearLayout(host);
        grid.setOrientation(VERTICAL);
        grid.setGravity(Gravity.CENTER_VERTICAL);
        grid.setPadding(0,gap,0,gap);
        scroll.addView(grid,new ScrollView.LayoutParams(-1,-2));
        addView(scroll,new LayoutParams(-1,0,1));

        List<AppCatalog.Entry> apps=mode.selected(catalog);
        if(apps.isEmpty()){
            String message=loaded?"暂无可用应用，请在「应用和字号」中选择应用":
                    error.isEmpty()?"正在加载应用":error+"，请按「应用和字号」重试";
            TextView empty=label(message,actionSize);
            empty.setBackground(style.surface(style.palette.surface,Color.TRANSPARENT));
            empty.setPadding(gap,gap,gap,gap);
            grid.addView(empty,new LayoutParams(-1,-2));
            return;
        }
        int columns=portrait?2:large?3:4;
        int icon=t.px(large?MIN_CELL+GAP:MIN_CELL);
        for(int first=0;first<apps.size();first+=columns){
            LinearLayout line=new LinearLayout(host);
            line.setGravity(Gravity.CENTER_HORIZONTAL);
            LayoutParams band=new LayoutParams(-1,-2);
            if(first>0)band.topMargin=gap;
            grid.addView(line,band);
            List<View> cells=new ArrayList<>();
            rows.add(cells);
            int count=apps.size()<columns?apps.size():columns;
            float side=(columns-count)/2f;
            if(side>0)line.addView(new View(host),new LayoutParams(0,-1,side));
            for(int i=0;i<count;i++){
                LayoutParams slot=new LayoutParams(0,-1,1);
                if(i>0)slot.leftMargin=gap;
                if(first+i>=apps.size()){
                    line.addView(new View(host),slot);
                    continue;
                }
                AppCatalog.Entry app=apps.get(first+i);
                LinearLayout card=new LinearLayout(host);
                card.setOrientation(VERTICAL);
                card.setGravity(Gravity.CENTER);
                card.setPadding(pad,gap,pad,pad);
                ImageView image=new ImageView(host);
                if(app.icon!=null)image.setImageDrawable(new PosterTvIcon(app.icon));
                else image.setImageResource(android.R.drawable.sym_def_app_icon);
                card.addView(image,new LayoutParams(icon,icon));
                TextView name=label(app.title,large?GALLERY_TOOL:GALLERY_CAPTION);
                name.setIncludeFontPadding(false);
                card.setMinimumHeight(t.px(large?MIN_CELL*2:MIN_CELL*2-GAP));
                name.setPadding(0,pad,0,0);
                card.addView(name,new LayoutParams(-1,-2));
                bind(card,name,"family:app:"+app.id(),()->UnifiedAppLaunch.open(host,app.component,null));
                cells.add(card);
                line.addView(card,slot);
            }
            if(side>0)line.addView(new View(host),new LayoutParams(0,-1,side));
        }
    }

    private TextView label(String text,int size){
        TextView v=new TextView(getContext());
        v.setText(text);
        v.setTextColor(style.palette.textPrimary);
        v.setTypeface(android.os.Build.VERSION.SDK_INT>=28?Typeface.create(Typeface.DEFAULT,TITLE_WEIGHT,false):Typeface.DEFAULT_BOLD);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX,t.font(size));
        v.setGravity(Gravity.CENTER);
        v.setMaxLines(2);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }
    private TextView action(String tag,String text,int size,Runnable run){
        TextView v=label(text,size);
        int x=t.px(GAP), y=t.px(PAD);
        v.setPadding(x,y,x,y);
        v.setMinHeight(t.px(ROW));
        bind(v,v,tag,run);
        return v;
    }
    private void bind(View item,TextView label,String tag,Runnable command){
        Palette p=style.palette;
        item.setTag(tag);
        item.setFocusable(true);
        item.setOnClickListener(v->command.run());
        item.setBackground(style.surface(p.surface,Color.TRANSPARENT));
        item.setOnFocusChangeListener((v,active)->{
            v.setBackground(style.surface(active?p.focusRing:p.surface,active?p.focusEdge:Color.TRANSPARENT));
            label.setTextColor(active?p.focusEdge:p.textPrimary);
            if(active && ready && loaded)remember.accept(tag);
        });
    }
    private void select(View view){
        if(!view.requestFocus())view.requestFocusFromTouch();
        view.requestRectangleOnScreen(new Rect(0,0,view.getWidth(),view.getHeight()),true);
    }
    void restore(String tag){
        ready=true;
        View saved=tag==null?null:findViewWithTag(tag);
        select(saved!=null?saved:rows.get(rows.size()>1?1:0).get(0));
    }
    void focusExit(){select(rows.get(0).get(1));}

    boolean move(View current,int key){
        if(key!=KeyEvent.KEYCODE_DPAD_UP && key!=KeyEvent.KEYCODE_DPAD_DOWN &&
                key!=KeyEvent.KEYCODE_DPAD_LEFT && key!=KeyEvent.KEYCODE_DPAD_RIGHT)return false;
        for(int r=0;r<rows.size();r++){
            int col=rows.get(r).indexOf(current);
            if(col<0)continue;
            if(key==KeyEvent.KEYCODE_DPAD_LEFT)col--;
            if(key==KeyEvent.KEYCODE_DPAD_RIGHT)col++;
            if(key==KeyEvent.KEYCODE_DPAD_DOWN && r<rows.size()-1)r++;
            if(key==KeyEvent.KEYCODE_DPAD_UP && r>0)r--;
            List<View> line=rows.get(r);
            select(line.get(Math.max(0,Math.min(col,line.size()-1))));
            return true;
        }
        restore(null);
        return true;
    }

    static void configure(HomeActivity host,FamilyMode mode,Supplier<List<AppCatalog.Entry>> catalog,Runnable changed){
        new Editor(host,mode,catalog,changed).show();
    }

    /** Both the picker and the parent dialog have their own cancel boundary. */
    private static final class Editor {
        final HomeActivity host;
        final FamilyMode mode;
        final Supplier<List<AppCatalog.Entry>> catalog;
        final Runnable changed;
        Set<String> draft=new LinkedHashSet<>();
        boolean larger;

        Editor(HomeActivity host,FamilyMode mode,Supplier<List<AppCatalog.Entry>> catalog,Runnable changed){
            this.host=host;
            this.mode=mode;
            this.catalog=catalog;
            this.changed=changed;
            larger=mode.larger();
            for(AppCatalog.Entry app:mode.selected(catalog.get()))draft.add(app.id());
        }

        void show(){
            if(host.isFinishing() || host.isDestroyed())return;
            String[] lines={"选择应用　已选 "+draft.size()+" 个","字号　"+(larger?"特大字":"大字")};
            AlertDialog d=SettingsUi.dialog(host,true).setTitle("长辈模式")
                    .setItems(lines,(dialog,index)->{
                        if(index==0)pick();
                        else {larger=!larger;show();}
                    })
                    .setNegativeButton("取消",null)
                    .setPositiveButton(mode.enabled()?"保存":"开启",null).show();
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                if(!mode.activate(catalog.get(),draft,larger)){
                    Toast.makeText(host,"请至少选择一个可用应用",Toast.LENGTH_SHORT).show();
                    return;
                }
                d.dismiss();
                changed.run();
            });
            shortcuts(d);
        }

        void pick(){
            List<AppCatalog.Entry> apps=new ArrayList<>(mode.available(catalog.get()).values());
            if(apps.isEmpty()){
                Toast.makeText(host,"暂无可选应用，请稍后再试",Toast.LENGTH_SHORT).show();
                show();
                return;
            }
            Set<String> pending=new LinkedHashSet<>(draft);
            String[] labels=new String[apps.size()];
            boolean[] checked=new boolean[apps.size()];
            Set<String> titles=new HashSet<>(), duplicates=new HashSet<>();
            for(AppCatalog.Entry app:apps)if(!titles.add(app.title))duplicates.add(app.title);
            for(int i=0;i<apps.size();i++){
                AppCatalog.Entry app=apps.get(i);
                labels[i]=duplicates.contains(app.title)?app.title+" · "+app.component.getPackageName():app.title;
                checked[i]=pending.contains(apps.get(i).id());
            }
            AlertDialog picker=SettingsUi.dialog(host,true).setTitle("选择应用")
                    .setMultiChoiceItems(labels,checked,(dialog,index,selected)->{
                        String id=apps.get(index).id();
                        if(selected)pending.add(id);else pending.remove(id);
                    })
                    .setNegativeButton("取消",(dialog,which)->show())
                    .setPositiveButton("确定",(dialog,which)->{draft=pending;show();})
                    .setOnCancelListener(dialog->show()).show();
            shortcuts(picker);
        }

        // Reach the action without having to step through a long list.
        void shortcuts(AlertDialog d){
            d.getListView().setOnKeyListener((v,key,event)->{
                if(key!=KeyEvent.KEYCODE_DPAD_RIGHT)return false;
                if(event.getAction()==KeyEvent.ACTION_DOWN)d.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
                return true;
            });
        }
    }
}
