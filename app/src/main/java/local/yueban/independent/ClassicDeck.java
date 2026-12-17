package local.yueban.independent;

import android.app.Activity;

import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;
import java.util.*;
import java.util.function.*;

/** A cartridge shelf rendered inside the classic tab, using the original panel geometry. */
final class ClassicDeck extends FrameLayout {
    private static final int RED=0xff852d39, INK=0xff392f32;
    static final String[] SYSTEM={"FC","SFC","MD"};
    static final String[] NAMES={"红白机 FC","超任 SFC","世嘉 MD"};
    private static final int[][] BOX={{107,180,259,654},{272,180,424,654},{437,180,589,654},{602,114,1159,657},{1172,180,1324,654},{1337,180,1489,654},{1502,180,1654,654}};
    private final Bitmap deckFace;
    private static final int[] PIGMENTS={0xffcc8526,0xff33679e,0xffd8bd96,0xffa12d30,0xff56844b,0xff765276,0xff49434b};
    private final Activity activity;
    private final Map<String,List<JSONObject>> catalog;
    private final SharedPreferences prefs;
    private final BiConsumer<ImageView,String> art;
    private final Consumer<JSONObject> launch;
    private String system;
    private final List<View> platforms=new ArrayList<>(), actions=new ArrayList<>();
    private int index;
    private String drawer;
    private List<Integer> entries;
    private int first;
    private int targetPage=-1, lastCell;
    private TextView locator;
    private final List<View> cells=new ArrayList<>();
    private final List<View> footer=new ArrayList<>();
    private Bitmap panel;
    private final Typeface titleFace;

    boolean navigate(View current,int key){
        if(drawer!=null)return navigateDrawer(current,key);
        boolean up=key==KeyEvent.KEYCODE_DPAD_UP,down=key==KeyEvent.KEYCODE_DPAD_DOWN;
        int step=key==KeyEvent.KEYCODE_DPAD_LEFT?-1:key==KeyEvent.KEYCODE_DPAD_RIGHT?1:0;
        if(current==null || platforms.isEmpty() || (!up && !down && step==0))return false;
        View tab=getRootView().findViewWithTag("nav:classic");
        if(current==tab && down)return platforms.get(0).requestFocusFromTouch();
        if(current==this){
            if(step!=0){move(step);return true;}
            return (up?platforms.get(Math.max(0,Arrays.asList(SYSTEM).indexOf(system))):actions.get(2)).requestFocusFromTouch();
        }
        List<View> row=platforms.contains(current)?platforms:actions;
        int col=row.indexOf(current);
        if(col<0)return false;
        if(step!=0)return row.get(Math.max(0,Math.min(row.size()-1,col+step))).requestFocusFromTouch();
        if(row==platforms && up)return tab!=null && tab.requestFocusFromTouch();
        if(row==actions && down)return true;
        return requestFocusFromTouch();
    }

    private TextView favoriteButton, drawerCount;
    static void preventXClick(View favorite){
        // An unhandled gamepad X can synthesize a confirm click on Android TV.
        favorite.setOnKeyListener((view,key,event)->key==KeyEvent.KEYCODE_BUTTON_X);
    }
    private JSONObject selectedFavoriteGame(){
        if(drawer==null)return games().get(index);
        return games().get(entries.get(first+lastCell));
    }
    boolean favoriteShortcut(View focus,KeyEvent event){
        if(focus==null || games().isEmpty())return false;
        if(drawer==null){
            if(focus!=this && focus!=favoriteButton && !"classic:deckStart".equals(focus.getTag()))return false;
        }else if(entries.isEmpty() || (focus!=favoriteButton && !cells.contains(focus)))return false;
        if(event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0)toggleFavorite(selectedFavoriteGame());
        return true;
    }
    private String favoriteLabel(JSONObject game){
        return prefs.getBoolean("fav:"+game.optString("image"),false)?"取消收藏":"收藏游戏";
    }
    private void refreshFavorite(){
        if(favoriteButton==null)return;
        JSONObject game=selectedFavoriteGame();
        favoriteButton.setText(favoriteLabel(game));
        favoriteButton.setActivated(prefs.getBoolean("fav:"+game.optString("image"),false));
    }
    private static final int WARM_FOCUS=0xffffcc78, WARM_REST=0xffefc594;
    private android.graphics.drawable.Drawable keyGlow(int restingTint){
        android.graphics.drawable.StateListDrawable glow=new android.graphics.drawable.StateListDrawable();
        glow.addState(new int[]{android.R.attr.state_pressed},warmGlow(0xffffd084));
        glow.addState(new int[]{android.R.attr.state_focused},warmGlow(WARM_FOCUS));
        glow.addState(new int[]{},warmGlow(restingTint));
        return glow;
    }
    private void installFavoriteLight(){
        TextView key=favoriteButton;
        android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_selected},favoriteLight(0xffffd084,0xfffffff1));
        states.addState(new int[]{android.R.attr.state_pressed},favoriteLight(0xffffd084,0xfffffff1));
        states.addState(new int[]{android.R.attr.state_focused,android.R.attr.state_activated},favoriteLight(WARM_FOCUS,0xfffff2b2));
        states.addState(new int[]{android.R.attr.state_focused},favoriteLight(0xfff7d5a2,0xffffdf85));
        states.addState(new int[]{android.R.attr.state_activated},favoriteLight(WARM_REST,0xffffcf67));
        states.addState(new int[]{},favoriteLight(0x18d29361,0xff917d69));
        key.setForeground(null);
        key.setOutlineProvider(null);
        key.setBackground(states);
        refreshFavorite();
    }
    private android.graphics.drawable.Drawable warmGlow(int tint){
        android.graphics.drawable.ShapeDrawable glow=new android.graphics.drawable.ShapeDrawable(
                new android.graphics.drawable.shapes.OvalShape());
        glow.setShaderFactory(new android.graphics.drawable.ShapeDrawable.ShaderFactory(){
            @Override public Shader resize(int width,int height){
                RadialGradient halo=new RadialGradient(0,0,1,tint,tint & 0x00ffffff,Shader.TileMode.CLAMP);
                android.graphics.Matrix matrix=new android.graphics.Matrix();
                matrix.setScale(Math.max(1,width*.49f),Math.max(1,height*.47f));
                matrix.postTranslate(width*.5f,height*.52f);
                halo.setLocalMatrix(matrix);
                return halo;
            }
        });
        return glow;
    }
    private android.graphics.drawable.Drawable favoriteLight(int tint,int lamp){
        android.graphics.drawable.LayerDrawable result=new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{warmGlow(tint),face(lamp,0xff925f36,5)});
        result.setLayerSize(1,Math.max(1,Math.round(44*sx)),Math.max(1,Math.round(7*sy)));
        result.setLayerGravity(1,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        result.setLayerInsetBottom(1,Math.round(5*sy));
        return result;
    }
    private android.graphics.drawable.Drawable startButtonSurface(){
        // Draw the rounded edges at the actual display size.
        int[][] colors={{0xff9c705d,0xff714b3b},{0xffa03342,0xff440c14},
                {0xffe38b91,0xff922937,0xff68121e},{0xff9e2839,0xff841927,0xff701420}};
        android.graphics.drawable.Drawable[] layers=new android.graphics.drawable.Drawable[colors.length+1];
        for(int i=0;i<colors.length;i++){
            android.graphics.drawable.GradientDrawable layer=new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,colors[i]);
            layer.setCornerRadius(1000f);
            layers[i]=layer;
        }
        android.graphics.drawable.BitmapDrawable texture=(android.graphics.drawable.BitmapDrawable)
                activity.getDrawable(R.drawable.classic_start_texture);
        float[] radii=new float[8];
        Arrays.fill(radii,1000f);
        android.graphics.drawable.ShapeDrawable faceTexture=new android.graphics.drawable.ShapeDrawable(
                new android.graphics.drawable.shapes.RoundRectShape(radii,null,null));
        faceTexture.getPaint().setFilterBitmap(true);
        faceTexture.setShaderFactory(new android.graphics.drawable.ShapeDrawable.ShaderFactory(){
            @Override public Shader resize(int width,int height){
                Bitmap bitmap=texture.getBitmap();
                android.graphics.BitmapShader shader=new android.graphics.BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
                android.graphics.Matrix scale=new android.graphics.Matrix();
                scale.setScale((float)width/bitmap.getWidth(),(float)height/bitmap.getHeight());
                shader.setLocalMatrix(scale);
                return shader;
            }
        });
        layers[colors.length-1]=faceTexture;
        layers[colors.length]=keyGlow(0);
        android.graphics.drawable.LayerDrawable surface=new android.graphics.drawable.LayerDrawable(layers);
        int[][] insets={{2,6,2,2},{4,3,4,6},{6,2,6,12},{8,4,8,14},{8,4,8,14}};
        for(int i=0;i<insets.length;i++){
            int[] v=insets[i];
            surface.setLayerInset(i,Math.round(v[0]*sx),Math.round(v[1]*sy),
                    Math.round(v[2]*sx),Math.round(v[3]*sy));
        }
        return surface;
    }
    private void toggleFavorite(JSONObject game){
        String key="fav:"+game.optString("image");
        boolean add=!prefs.getBoolean(key,false);
        prefs.edit().putBoolean(key,add).apply();
        refreshFavorite();
        if(favoriteButton!=null && favoriteButton.isShown()){
            TextView keyView=favoriteButton;
            keyView.setSelected(true);
            keyView.postDelayed(()->keyView.setSelected(false),180);
        }
        if("收藏".equals(drawer) && drawerCount!=null){
            int count=0;
            for(int id:entries)if(prefs.getBoolean("fav:"+games().get(id).optString("image"),false))count++;
            drawerCount.setText(count+" 款");
        }
        Toast.makeText(activity,(add?"已收藏 · ":"已取消收藏 · ")+game.optString("title"),Toast.LENGTH_SHORT).show();
    }
    private ClassicSearch terminal;
    private final ClassicSearch.Session searchSession;
    private float sx,sy;

    ClassicDeck(Activity a,Map<String,List<JSONObject>> catalog,SharedPreferences prefs,ClassicSearch.Session searchSession,BiConsumer<ImageView,String> art,Consumer<JSONObject> launch){
        super(a);this.searchSession=searchSession;activity=a;this.catalog=catalog;this.prefs=prefs;this.art=art;this.launch=launch;
        titleFace=getResources().getFont(R.font.cartridge_title);
        deckFace=CartridgeLabel.unlabelledFace(BitmapFactory.decodeResource(getResources(),R.drawable.cartridge_red));
        setTag("classic:deck");
        setFocusableInTouchMode(true);
        setDefaultFocusHighlightEnabled(false);
        system=prefs.getString("deck.system","FC");
        if(!catalog.containsKey(system))system="FC";
        if (catalog.get(system).isEmpty()) {
            for (String available : SYSTEM) {
                if (!catalog.get(available).isEmpty()) { system = available; break; }
            }
        }
        restore();
    }
    private List<JSONObject> games(){return catalog.get(system);}
    private void restore(){index=Math.max(0,ClassicGamesSection.ReturnPoint.find(games(),prefs.getString("deck."+system,""))); }
    private void select(int pos){
        if(games().isEmpty())return;
        index=Math.floorMod(pos,games().size());
        prefs.edit().putString("deck."+system,games().get(index).optString("image")).apply();
        drawShelf();
    }
    private final FrameLayout[] cartridges=new FrameLayout[7];
    private final ImageView[] shadows=new ImageView[7];

    private View slotLamp;
    private FrameLayout cardParent;
    private int originX,originY;

    void move(int offset){
        if(games().isEmpty())return;
        RectF[] previous=new RectF[7];
        for(int i=0;i<7;i++){
            View card=cartridges[i];
            if(card==null)continue;
            int[] box=BOX[i];
            float x=box[0]*sx+card.getTranslationX(),y=box[1]*sy+card.getTranslationY();
            previous[i]=new RectF(x,y,x+(box[2]-box[0])*sx*card.getScaleX(),
                    y+(box[3]-box[1])*sy*card.getScaleY());
        }
        // Keep each occupied side slot visible until its replacement settles.
        FrameLayout[] previousSlots=cartridges.clone();
        select(index+offset);
        for(int slot=0;slot<previousSlots.length;slot++){
            FrameLayout backing=previousSlots[slot];
            if(slot==3 || backing==null)continue;
            backing.setTranslationX(0);backing.setTranslationY(0);
            backing.setScaleX(1);backing.setScaleY(1);
            backing.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            backing.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            backing.getChildAt(backing.getChildCount()-1).setVisibility(View.GONE);
            addView(backing,indexOfChild(cartridges[0]),backing.getLayoutParams());
        }
        for(int i=0;i<7;i++){
            int from=i+offset;
            RectF start=from>=0 && from<7?previous[from]:null;
            FrameLayout card=cartridges[i];int[] box=BOX[i];
            if(start!=null){
                card.setTranslationX(start.left-box[0]*sx);card.setTranslationY(start.top-box[1]*sy);
                card.setScaleX(start.width()/((box[2]-box[0])*sx));
                card.setScaleY(start.height()/((box[3]-box[1])*sy));
            }else card.setTranslationX(offset*55*sx);
        }
        pose(true,previousSlots);
    }
    @Override protected void onFocusChanged(boolean focused,int direction,Rect old){
        super.onFocusChanged(focused,direction,old);
        if(cartridges!=null)pose(true);
    }
    private void pose(boolean animate){pose(animate,null);}
    private void pose(boolean animate,FrameLayout[] previousSlots){
        if(drawer!=null)return;
        boolean focus=isFocused();
        for(int i=0;i<7;i++){
            FrameLayout card=cartridges[i];if(card==null)continue;
            boolean raised=focus && i==3;
            float zoom=raised?1.01f:1f;
            float x=raised?-(BOX[i][2]-BOX[i][0])*sx*.005f:0;
            float y=raised?-30*getRootView().getHeight()/1080f:0;
            float alpha=focus && i!=3?.91f:1f;
            card.animate().cancel();
            if(animate){
                FrameLayout backing=previousSlots==null || i==3?null:previousSlots[i];
                if(backing!=null)card.animate().setListener(new android.animation.AnimatorListenerAdapter(){
                    @Override public void onAnimationEnd(android.animation.Animator animation){
                        if(backing.getParent()==ClassicDeck.this)removeView(backing);
                        card.animate().setListener(null);
                    }
                });
                card.animate().translationX(x).translationY(y).scaleX(zoom).scaleY(zoom)
                    .alpha(alpha).setDuration(200).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            }
            else{card.setTranslationX(x);card.setTranslationY(y);card.setScaleX(zoom);card.setScaleY(zoom);card.setAlpha(alpha);}
            ImageView shadow=shadows[i];
            shadow.setAlpha(raised?.58f:.47f);
            shadow.setTranslationY(raised?22*sy:0);
        }
        if(slotLamp!=null){
            slotLamp.animate().cancel();
            if(animate)slotLamp.animate().alpha(focus?1f:0f).setDuration(180).start();
            else slotLamp.setAlpha(focus?1f:0f);
        }

    }
    protected void onSizeChanged(int w,int h,int ow,int oh){super.onSizeChanged(w,h,ow,oh);post(this::drawShelf);}
    private void place(View v,int x,int y,int w,int h){
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(Math.max(1,Math.round(w*sx)),Math.max(1,Math.round(h*sy)));
        if(cardParent!=null){x-=originX;y-=originY;}
        lp.leftMargin=Math.round(x*sx);lp.topMargin=Math.round(y*sy);
        (cardParent==null?this:cardParent).addView(v,lp);
    }
    private ImageView image(int res,int x,int y,int w,int h){
        ImageView v=new ImageView(activity);v.setScaleType(ImageView.ScaleType.FIT_XY);if(res!=0)v.setImageResource(res);place(v,x,y,w,h);return v;
    }
    private TextView text(String value,int x,int y,int w,int h,int size,int color,Runnable action){
        TextView v=new TextView(activity);v.setGravity(Gravity.CENTER);v.setSingleLine();v.setText(value);
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,size*Math.min(sx,sy));v.setTypeface(Typeface.DEFAULT_BOLD);v.setTextColor(color);
        place(v,x,y,w,h);
        if(action!=null){(y<100?platforms:actions).add(v);v.setFocusableInTouchMode(true);v.setOnClickListener(b->action.run());
            styleKey(v, color==0xffffebd3);
        }
        return v;
    }
    private android.graphics.drawable.GradientDrawable face(int fill,int rim,float radius){
        android.graphics.drawable.GradientDrawable face=new android.graphics.drawable.GradientDrawable();
        face.setColor(fill);
        face.setCornerRadius(radius*sx);
        face.setStroke(Math.max(1,Math.round(2*sx)),rim);
        return face;
    }

    private void styleKey(TextView key,boolean primary){
        key.setDefaultFocusHighlightEnabled(false);
        android.graphics.drawable.StateListDrawable surface=new android.graphics.drawable.StateListDrawable();
        int radius=primary?42:12;
        surface.addState(new int[]{android.R.attr.state_pressed},face(Color.TRANSPARENT,RED,radius));
        surface.addState(new int[]{android.R.attr.state_focused},face(Color.TRANSPARENT,primary?0xffffd8a0:RED,radius));
        surface.addState(new int[]{},face(Color.TRANSPARENT,Color.TRANSPARENT,radius));
        key.setForeground(surface);
        android.animation.StateListAnimator motion=new android.animation.StateListAnimator();
        keyPose(motion,new int[]{android.R.attr.state_pressed},1,0);
        keyPose(motion,new int[]{android.R.attr.state_focused},-3,5);
        keyPose(motion,new int[]{},0,0);
        key.setStateListAnimator(motion);
    }

    private void keyPose(android.animation.StateListAnimator motion,int[] state,int y,int z){
        android.animation.ObjectAnimator pose=android.animation.ObjectAnimator.ofPropertyValuesHolder((Object)null,
                android.animation.PropertyValuesHolder.ofFloat(View.TRANSLATION_Y,y*sy),
                android.animation.PropertyValuesHolder.ofFloat(View.TRANSLATION_Z,z*sy));
        pose.setDuration(100);
        motion.addState(state,pose);
    }

    private void stackedPrint(String value,int x,int y,int w,int h,int size,int color){
        TextView label=text(value,x,y,w,h,size,color,null);
        label.setSingleLine(false);
        label.setMaxLines(2);
        label.setIncludeFontPadding(false);
        label.setTypeface(Typeface.DEFAULT,Typeface.BOLD_ITALIC);
        label.setLineSpacing(0,.84f);
    }
    private void functionKey(String title,int x,int y,int width,int height,Runnable action){
        TextView key=text(title,x,y,width,height,32,INK,action);
        int icon=title.startsWith("最近")?R.drawable.deck_clock:title.equals("我的收藏")?
                R.drawable.deck_heart:title.startsWith("全部")?R.drawable.deck_grid:0;
        if(icon!=0){
            key.setTextColor(RED);
            key.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,key.getTextSize()*1.11f);
            android.graphics.drawable.Drawable vector=activity.getDrawable(icon).mutate();
            int side=Math.round(key.getTextSize()*.96f);
            vector.setTint(RED);
            vector.setBounds(0,0,side,side);
            android.text.SpannableString caption=new android.text.SpannableString("■  "+title);
            caption.setSpan(new android.text.style.ImageSpan(vector,android.text.style.ImageSpan.ALIGN_BASELINE),0,1,0);
            key.setText(caption);
        }
        key.setForeground(null);
        key.setStateListAnimator(null);
        key.setBackground(null);
        key.setOutlineProvider(null);
        key.setBackground(keyGlow(0x88efc594));
        View lamp=indicator(x+(width-54)/2,y+height/2+23,54,6);
        lamp.setOutlineProvider(null);
        light(lamp,true);
        lamp.setAlpha(0f);
        android.animation.ValueAnimator transition=android.animation.ValueAnimator.ofFloat(0f,1f);
        android.animation.ArgbEvaluator colors=new android.animation.ArgbEvaluator();
        transition.addUpdateListener(a->{
            float t=(float)a.getAnimatedValue();
            key.setTextColor((int)colors.evaluate(t,icon==0?INK:RED,RED));
            lamp.setAlpha(t);
        });
        key.setOnFocusChangeListener((v,on)->{
            float from=lamp.getAlpha();
            transition.cancel();
            transition.setFloatValues(from,on?1f:0f);
            transition.setDuration(140);
            transition.start();
        });
    }

    private TextView hint;
    private View indicator(int x,int y,int w,int h){
        View lamp=new View(activity);
        lamp.setTranslationZ(7*sy);
        place(lamp,x,y,w,h);
        light(lamp,false);
        return lamp;
    }
    private void light(View lamp,boolean on){
        lamp.setBackground(face(on?0xffffcb65:0xff806953,on?0xff80501d:0xff594634,5));
    }
    private final android.view.ViewTreeObserver.OnGlobalFocusChangeListener hintListener=(old,next)->updateHint(next);
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        getViewTreeObserver().addOnGlobalFocusChangeListener(hintListener);
    }
    @Override protected void onDetachedFromWindow(){
        getViewTreeObserver().removeOnGlobalFocusChangeListener(hintListener);
        super.onDetachedFromWindow();
    }
    private void updateHint(View focus){
        if(hint==null)return;
        String message;
        if(drawer!=null){
            message=targetPage>=0?"左右调页　上下十页　A 到达":cells.contains(focus)?("收藏".equals(drawer)?"方向键选卡带　OK 取出":"下键到收藏按钮　OK 取出"):focus==favoriteButton?("收藏".equals(drawer)?"OK 切换收藏　↑ 回卡带":"OK 切换收藏　↑ 回卡带　↓ 下一行"):"左右选择　OK 确认　返回退出";
        }else if(focus==this)message="◀ ▶  切换    Ⓐ  开始";
        else if(platforms.contains(focus))message=platforms.indexOf(focus)==3?"Ⓐ  进入搜索":"◀ ▶  选平台    Ⓐ  切换";
        else if(focus==favoriteButton && focus!=null)message="OK  "+favoriteLabel(selectedFavoriteGame());
        else if(actions.contains(focus))message=actions.indexOf(focus)==2?"Ⓐ  开始游戏":"Ⓐ  进入";
        else message="◀ ▶  选栏目    ▼  卡带台";
        hint.setText(message);
    }
    private void drawShelf(){
        if(getWidth()==0 || getHeight()==0)return;
        for(View card:cartridges)if(card!=null)card.animate().cancel();
        Arrays.fill(cartridges,null);slotLamp=null;
        favoriteButton=null;hint=null;platforms.clear();actions.clear();removeAllViews();sx=getWidth()/1672f;sy=getHeight()/941f;
        if(drawer!=null){drawDrawer();return;}
        image(R.drawable.deck_cavity,0,0,1672,941);TextView logo=text("YUEBAN CLASSICS",103,4,345,53,34,RED,null);
        logo.setTypeface(Typeface.create("sans-serif-black",Typeface.BOLD_ITALIC));
        logo.setContentDescription("返回悦伴");logo.setOnClickListener(v->activity.onBackPressed());
        logo.setFocusable(false);
        for(int i=0;i<3;i++){String id=SYSTEM[i];int x=555+i*218;
            TextView platform=text(NAMES[i],x,1,208,58,32,system.equals(id)?RED:INK,()->{system=id;prefs.edit().putString("deck.system",id).apply();restore();drawShelf();platforms.get(Arrays.asList(SYSTEM).indexOf(id)).requestFocusFromTouch();});
            View lamp=indicator(x+82,53,44,9);
            platform.setForeground(null);
            platform.setOutlineProvider(null);
            platform.setBackground(keyGlow(system.equals(id)?WARM_REST:0x88efc594));
            platform.setOnFocusChangeListener((v,on)->light(lamp,on));
        }
        functionKey("⌕ 搜索",1365,1,235,58,this::openSearch);
        for(int x:new int[]{240,405,570,1140,1305,1470})image(R.drawable.cartridge_divider,x,183,52,476);
        for(int i=0;i<7;i++)if(i!=3)card(i);
        image(R.drawable.cartridge_lip,0,641,1672,109);card(3);
        for(int x:new int[]{661,929}){View line=new View(activity);line.setBackgroundColor(RED);place(line,x,698,160,3);}
        text("▲",844,660,54,27,23,RED,null);
        slotLamp=new View(activity);
        slotLamp.setBackground(face(0xffffcb65,0xffa86e30,5));
        place(slotLamp,827,651,86,9);
        for(int i=0;i<7&&!games().isEmpty();i++){
            int[] b=BOX[i];boolean center=i==3;
            text(String.format(Locale.ROOT,"%03d",1+Math.floorMod(index+i-3,games().size())),
                    center?(b[0]+b[2])/2-48:b[0],center?686:660,center?96:b[2]-b[0],center?43:63,26,center?RED:INK,null);
        }
        pose(false);
        functionKey("最近玩过",89,753,230,90,()->list("最近玩过"));
        functionKey("我的收藏",330,753,208,90,()->list("收藏"));
        
        TextView start=text("▶ 开始游戏",597,750,479,97,42,0xffffebd3,this::play);
        start.setForeground(null);
        start.setBackground(startButtonSurface());
        start.setOutlineProvider(null);
        start.setTag("classic:deckStart");
        View startLamp=indicator(814,831,44,9);
        start.setOnFocusChangeListener((v,on)->{
            light(startLamp,on);
            start.setTextColor(on?INK:0xffffebd3);
        });
        if(!games().isEmpty()){
            favoriteButton=text(favoriteLabel(games().get(index)),1115,758,205,84,30,RED,
                    ()->toggleFavorite(selectedFavoriteGame()));
            preventXClick(favoriteButton);
            installFavoriteLight();
        }
        functionKey("全部游戏  "+games().size()+"  ›",1325,750,310,97,()->list("全部游戏"));
        if(games().isEmpty())text("该平台暂无游戏",540,310,600,150,45,INK,null);
        if(panel==null)panel=BitmapFactory.decodeResource(getResources(),R.drawable.cartridge_panel);
        View hintBacking=new View(activity){
            final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
            protected void onDraw(Canvas c){
                c.scale(getWidth()/440f,getHeight()/52f);
                // Sample the same horizontal position just above the printed legend.
                // Fade the top and bottom into the surrounding original plastic.
                for(int row=0;row<52;row++){
                    paint.setAlpha(Math.min(255,Math.min(row,51-row)*32));
                    int sourceY=880-Math.abs(row-26)/2;
                    c.drawBitmap(panel,new Rect(633,sourceY,1073,sourceY+1),new Rect(0,row,440,row+1),paint);
                }
            }
        };
        place(hintBacking,633,874,440,52);
        hint=text("",596,875,480,57,23,INK,null);
        updateHint(findFocus());
        setContentDescription(system+" "+(games().isEmpty()?"":games().get(index).optString("title")));
    }
    private void card(int slot){
        if(games().isEmpty())return;
        int at=Math.floorMod(index+slot-3,games().size());JSONObject game=games().get(at);
        int[] b=BOX[slot];int w=b[2]-b[0],h=b[3]-b[1];String key=game.optString("image");
        int pigment=Math.floorMod(key.hashCode(),PIGMENTS.length);
        if(system.equals("FC") && at<7)pigment=new int[]{1,4,1,0,4,5,3}[at];
        int accent=pigment==0?0xffedaf29:pigment==1?0xff477fbc:PIGMENTS[pigment];
        FrameLayout group=new FrameLayout(activity);
        group.setPivotX(0);group.setPivotY(0);place(group,b[0],b[1],w,h);
        cartridges[slot]=group;cardParent=group;originX=b[0];originY=b[1];
        group.setClipChildren(false);
        group.setClipToPadding(false);
        // Keep the contact shadow under the moving shell, away from adjacent labels.
        shadows[slot]=image(R.drawable.cartridge_shadow,b[0]+w/20,b[1]+h*3/4,w-w/10,h/4+15);
        ImageView shell=image(0,b[0],b[1],w,h);
        shell.setImageBitmap(deckFace);
        shell.setColorFilter(deckTint(accent,pigment==0));
        boolean wide=slot==3;
        ImageView reflection=image(R.drawable.deck_reflection,b[0],b[1],w,h);
        if(pigment==0)reflection.setAlpha(.42f);
        int inset=Math.round(w*(wide?.083f:.084f));
        int innerWidth=w-2*inset;
        int left=b[0]+inset;
        int top=b[1]+Math.round(h*.125f);
        int paperHeight=Math.round(h*(wide?.725f:.72f));
        View recess=new View(activity);
        android.graphics.drawable.GradientDrawable moulding=new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff705336,0xffa88b65,0xffe4c48c,0xffffe4ab});
        moulding.setCornerRadius((wide?18:12)*sx);
        recess.setBackground(moulding);
        place(recess,left-3,top-3,innerWidth+6,paperHeight+7);
        View paper=new View(activity);
        paper.setBackgroundResource(R.drawable.deck_paper);
        paper.setOutlineProvider(new android.view.ViewOutlineProvider(){
            public void getOutline(View view,android.graphics.Outline outline){
                outline.setRoundRect(0,0,view.getWidth(),view.getHeight(),(wide?15:9)*sx);
            }
        });
        paper.setClipToOutline(true);
        place(paper,left,top,innerWidth,paperHeight);
        if(wide)centralInsert(game,at,left,top,innerWidth,paperHeight);
        else narrowInsert(game,at,left,top,innerWidth,paperHeight,key);
        View hit=new View(activity);place(hit,b[0],b[1],w,h);hit.setContentDescription(game.optString("title"));hit.setOnClickListener(v->{requestFocusFromTouch();if(slot==3)play();else select(at);});hit.setFocusable(false);
        cardParent=null;
    }
    private void centralInsert(JSONObject game,int at,int left,int top,int width,int height){
        int rail=Math.round(width*.24f),pad=6;
        View badge=new View(activity);
        badge.setBackgroundResource(R.drawable.central_platform);
        place(badge,left+pad,top+5,rail-18,38);
        TextView platform=text(system,left+pad,top+5,rail-31,38,29,0xffffedd4,null);
        platform.setIncludeFontPadding(false);platform.setTypeface(Typeface.DEFAULT,Typeface.BOLD_ITALIC);
        String family=system.equals("FC")?"FAMILY COMPUTER":system.equals("SFC")?"SUPER FAMICOM":"MEGA DRIVE";
        TextView familyText=text(family,left+pad,top+45,rail-pad-2,22,13,RED,null);
        familyText.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        View rule=new View(activity);rule.setBackgroundColor(0xffc8a077);
        place(rule,left+pad,top+73,rail-pad-4,1);
        TextView serial=text(String.format(Locale.ROOT,"NO.%03d",at+1),left+pad,top+80,rail-pad,28,19,INK,null);
        serial.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        place(new DeckTitle(activity,game.optString("title"),titleFace,RED,Math.min(sx,sy)),
                left+pad,top+112,rail-pad-1,height-240);
        View stripes=new View(activity);stripes.setBackgroundResource(R.drawable.central_stripes);
        place(stripes,left+pad,top+height-119,53,20);
        TextView bits=text(system.equals("FC")?"8-BIT":"16-BIT",left+pad,top+height-95,rail-pad,25,17,INK,null);
        bits.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        View lowerRule=new View(activity);lowerRule.setBackgroundColor(0xffc8a077);
        place(lowerRule,left+pad,top+height-56,rail-pad-4,1);
        stackedPrint("YUEBAN\nCLASSICS",left+pad,top+height-51,rail-pad-6,45,17,RED);
        ImageView shot=image(0,left+rail+3,top+6,width-rail-9,height-12);
        shot.setBackgroundColor(0xff302821);
        shot.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.accept(shot,game.optString("image"));
    }
    private void narrowInsert(JSONObject game,int at,int left,int top,int innerWidth,int paperHeight,String key){
        int bannerHeight=Math.round(paperHeight*.125f);
        int badgeWidth=Math.round(innerWidth*.53f);
        View badge=new View(activity){
            final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
            protected void onDraw(Canvas canvas){
                Path shape=new Path();
                shape.moveTo(0,0);shape.lineTo(getWidth(),0);
                shape.lineTo(getWidth()*.84f,getHeight());shape.lineTo(0,getHeight());shape.close();
                ink.setColor(0xff92182c);canvas.drawPath(shape,ink);
            }
        };
        place(badge,left+3,top+3,badgeWidth,bannerHeight-3);
        text(system,left+2,top,badgeWidth-9,bannerHeight,25,0xffffedd4,null)
                .setTypeface(Typeface.DEFAULT,Typeface.BOLD_ITALIC);
        text(String.format(Locale.ROOT,"NO.%03d",at+1),left+badgeWidth,top,innerWidth-badgeWidth-4,bannerHeight,
                14,INK,null).setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        View rule=new View(activity);
        rule.setBackgroundColor(0xffbb8250);
        int ruleWidth=innerWidth-badgeWidth-8;
        place(rule,left+innerWidth-ruleWidth-5,top+bannerHeight-1,ruleWidth,1);
        int titleY=top+bannerHeight;
        int windowY=top+Math.round(paperHeight*.316f);
        int windowHeight=Math.round(paperHeight*.553f);
        place(new CartridgeLabel.Heading(activity,game.optString("title"),false,titleFace,0xff761c29),
                left+4,titleY,innerWidth-8,windowY-titleY);
        int stripeWidth=34;
        View stripes=new View(activity){
            final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
            final int[] colors={0xffa42429,0xffed9128,0xff286489};
            protected void onDraw(Canvas c){
                c.scale(getWidth()/72f,getHeight()/25f);
                for(int i=0;i<3;i++){
                    int x=i*20;Path band=new Path();
                    band.moveTo(x+12,0);band.lineTo(x+31,0);band.lineTo(x+19,25);
                    band.lineTo(x,25);band.close();ink.setColor(colors[i]);c.drawPath(band,ink);
                }
            }
        };
        place(stripes,left+innerWidth-stripeWidth-9,windowY+windowHeight+9,
                stripeWidth,16);
        int footerY=windowY+windowHeight;
        int footerHeight=top+paperHeight-footerY;
        ImageView controller=image(R.drawable.deck_controller,left+6,footerY+footerHeight/4,
                20,footerHeight/2);
        controller.setScaleType(ImageView.ScaleType.FIT_CENTER);
        text(system.equals("FC")?"8-BIT":"16-BIT",left+28,footerY,46,
                footerHeight,13,INK,null);
        int margin=5;
        ImageView shot=new ImageView(activity){
            @Override public void setImageBitmap(Bitmap bitmap){
                super.setImageBitmap(bitmap);
                if(bitmap!=null)setBackgroundColor(SmallCartridge.edgeColor(bitmap));
            }
        };
        place(shot,left+margin,windowY+2,innerWidth-margin*2,windowHeight-4);
        shot.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.accept(shot,key);
    }
    static ColorFilter deckTint(int pigment,boolean yellow){
        float[] matrix=new float[20];
        for(int channel=0;channel<3;channel++){
            int base=(pigment>>(16-channel*8))&255;
            float contrast=(.48f+base/460f)*(yellow?.78f:1f);
            int row=channel*5;
            matrix[row]=contrast*.66f;
            matrix[row+1]=contrast*.26f;
            matrix[row+2]=contrast*.08f;
            matrix[row+4]=base-108*contrast;
        }
        matrix[18]=1;
        return new ColorMatrixColorFilter(matrix);
    }
    ColorFilter tint(int color){
        float[] m=new float[20];
        for(int i=0;i<3;i++){int component=color>>(16-8*i)&255;float slope=0.55f+component/185f;
            m[i*5]=slope*.66f;m[i*5+1]=slope*.26f;m[i*5+2]=slope*.08f;m[i*5+4]=component-108*slope;}
        m[18]=1;return new ColorMatrixColorFilter(m);
    }
    private void play(){if(!games().isEmpty())launch.accept(games().get(index));}
    public boolean onKeyDown(int code,KeyEvent event){
        if(code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER||code==KeyEvent.KEYCODE_BUTTON_A){if(event.getRepeatCount()==0)play();return true;}
        return super.onKeyDown(code,event);
    }
    void fromMaterial(String destination){
        if("搜索".equals(destination))openSearch();
        else if("全部游戏".equals(destination)||"收藏".equals(destination)||"最近玩过".equals(destination))list(destination);
    }
    private void list(String kind){
        ArrayList<Integer> ids=new ArrayList<>();
        for(int i=0;i<games().size();i++){String key=games().get(i).optString("image");
            if(kind.equals("收藏")&&!prefs.getBoolean("fav:"+key,false))continue;
            if(kind.equals("最近玩过")&&!prefs.contains("played:"+key))continue;
            ids.add(i);}
        if(kind.equals("最近玩过"))ids.sort((a,b)->Long.compare(played(b),played(a)));
        drawer=kind;entries=ids;first=0;targetPage=-1;lastCell=0;drawShelf();
        if ("收藏".equals(kind)) focusFavoritePlatform(); else focusDrawer(0);
    }
    private void focusFavoritePlatform(){
        platforms.get(Arrays.asList(SYSTEM).indexOf(system)).requestFocusFromTouch();
    }
    private void switchFavoritePlatform(int slot){
        system=SYSTEM[slot];
        prefs.edit().putString("deck.system",system).apply();
        restore();
        list("收藏");
    }
    void openSearch(){
        if(terminal!=null && terminal.isShowing())return;
        if(getWidth()==0 || platforms.size()<4){
            postOnAnimation(()->{if(isAttachedToWindow())openSearch();});
            return;
        }
        searchSession.resume=false;
        List<List<JSONObject>> platformsToSearch=new ArrayList<>();
        for(String id:SYSTEM)platformsToSearch.add(catalog.get(id));
        terminal=new ClassicSearch(activity,platformsToSearch,art,launch,searchSession,deckFace,this::favoriteLabel,this::toggleFavorite);
        terminal.setOnDismissListener(dialog->{
            terminal=null;
            ClassicDeck current=activity.getWindow().getDecorView().findViewWithTag("classic:deck");
            if(!searchSession.resume && current!=null)current.post(()->{
                if(current.platforms.size()>3)current.platforms.get(3).requestFocusFromTouch();
            });
        });
        terminal.show();
        RemoteInput.install(terminal.getWindow());
    }
    private void focusDrawer(int slot){
        View v=cells.isEmpty()?footer.get(drawer.equals("收藏") && footer.size()>1?1:0):cells.get(Math.min(slot,cells.size()-1));
        v.requestFocusFromTouch();
    }
    boolean closeDrawer(){
        if(drawer==null)return false;
        if(targetPage>=0){targetPage=-1;refreshLocator();updateHint(locator);return true;}
        int source=drawer.equals("最近玩过")?0:drawer.equals("收藏")?1:3;
        drawer=null;cells.clear();footer.clear();entries=null;drawShelf();
        actions.get(source==3?actions.size()-1:source).requestFocusFromTouch();return true;
    }
    private void changePage(int delta,int slot){
        int next=first+PAGE_SIZE*delta;
        if(next<0 || next>=entries.size())return;
        first=next;drawShelf();focusDrawer(slot);
    }
    private void refreshLocator(){
        if(locator!=null)locator.setText(targetPage<0?"定位页码":"第 "+(targetPage+1)+" 页");
    }
    private void locate(){
        if(targetPage<0){targetPage=first/PAGE_SIZE;refreshLocator();updateHint(locator);}
        else{first=targetPage*PAGE_SIZE;targetPage=-1;drawShelf();focusDrawer(0);}
    }
    private boolean navigateDrawer(View current,int key){
        boolean left=key==KeyEvent.KEYCODE_DPAD_LEFT,right=key==KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean up=key==KeyEvent.KEYCODE_DPAD_UP,down=key==KeyEvent.KEYCODE_DPAD_DOWN;
        int i=cells.indexOf(current),j=footer.indexOf(current);
        if ("收藏".equals(drawer)){
            int tab=platforms.indexOf(current);
            if(tab>=0 && tab<SYSTEM.length && (left||right)){
                switchFavoritePlatform(Math.floorMod(tab+(left?-1:1),SYSTEM.length));
                return true;
            }
            if(tab>=0 && tab<SYSTEM.length && down){focusDrawer(0);return true;}
            if(i>=0 && (left||right||up||down)){
                int rowStart=i/6*6;
                int count=Math.min(6,cells.size()-rowStart);
                if(up && rowStart==0)focusFavoritePlatform();
                else if(down && rowStart+count==cells.size())favoriteButton.requestFocusFromTouch();
                else if(up || down){
                    int nextStart=rowStart+(up?-6:6);
                    int nextCount=Math.min(6,cells.size()-nextStart);
                    int column=i-rowStart+(nextCount-count)/2;
                    focusDrawer(nextStart+Math.max(0,Math.min(nextCount-1,column)));
                }else if(left && i==0)changePage(-1,PAGE_SIZE-1);
                else if(right && i==cells.size()-1)changePage(1,0);
                else if(left && i>rowStart || right && i<rowStart+count-1)focusDrawer(i+(left?-1:1));
                return true;
            }
            if(j>=0 && down)return true;
            if(up && j>=0 && cells.isEmpty()){
                focusFavoritePlatform();return true;
            }
        }
        if(current==locator && targetPage>=0 && (left||right||up||down)){
            targetPage=Math.max(0,Math.min((entries.size()-1)/PAGE_SIZE,targetPage+(left?-1:right?1:up?-10:10)));
            refreshLocator();return true;
        }
        if(key==KeyEvent.KEYCODE_BUTTON_R1 || key==KeyEvent.KEYCODE_BUTTON_L1 ||
                key==KeyEvent.KEYCODE_PAGE_DOWN || key==KeyEvent.KEYCODE_PAGE_UP){
            targetPage=-1;refreshLocator();
            changePage(key==KeyEvent.KEYCODE_PAGE_DOWN || key==KeyEvent.KEYCODE_BUTTON_R1?1:-1,Math.max(0,i));return true;
        }
        if(i>=0 && (left||right||up||down)){
            if(left && i==0)changePage(-1,PAGE_SIZE-1);
            else if(right && i==cells.size()-1)changePage(1,0);
            else if(down)favoriteButton.requestFocusFromTouch();
            else focusDrawer(Math.max(0,i+(left?-1:right?1:up?-6:6)));
            return true;
        }
        if(j>=0 && (left||right||up||down)){
            if(current==favoriteButton && down && lastCell+6<cells.size())focusDrawer(lastCell+6);
            else if(up && !cells.isEmpty())focusDrawer(lastCell);
            else if(!down)footer.get(Math.max(0,Math.min(footer.size()-1,j+(left?-1:right?1:0)))).requestFocusFromTouch();
            return true;
        }
        return false;
    }
    private static final int PAGE_SIZE=18;
    private static final int[] CABINETS={R.drawable.cab_rows_0,R.drawable.cab_rows_1,
            R.drawable.cab_rows_2,R.drawable.cab_rows_3};
    private static final int[][] SHELVES={{},{615},{433,760},{330,585,840}};
    private void drawDrawer(){
        cells.clear();footer.clear();locator=null;
        boolean all="全部游戏".equals(drawer);
        int visible=Math.min(PAGE_SIZE,entries.size()-first);
        lastCell=Math.max(0,Math.min(lastCell,visible-1));
        int rows=all?3:(visible+5)/6;
        boolean compact="最近玩过".equals(drawer) && entries.size()<=6;
        int w=!all && visible<=3?305:234;
        int h=!all && visible<=3?315:243;
        image(CABINETS[rows],0,0,1672,941);
        boolean favoritesPage="收藏".equals(drawer);
        if(favoritesPage){
            text("我的收藏",40,8,290,70,38,RED,null);
            for(int i=0;i<SYSTEM.length;i++){
                final int slot=i;
                boolean active=SYSTEM[i].equals(system);
                TextView tab=text(NAMES[i],350+i*223,9,210,64,30,active?0xffffead3:INK,()->switchFavoritePlatform(slot));
                tab.setSelected(active);
                if(active)tab.setBackground(face(RED,RED,12));
            }
        }else text(system+" / "+drawer,60,8,490,70,39,RED,null);
        drawerCount=text(entries.size()+" 款",favoritesPage?1030:665,8,favoritesPage?215:340,70,32,INK,null);
        int pages=(entries.size()+PAGE_SIZE-1)/PAGE_SIZE;
        text(pages==0?"":"第 "+(first/PAGE_SIZE+1)+" / "+pages+" 页",1250,8,350,70,30,INK,null);
        TextView caption=text("",332,853,460,57,40,RED,null);
        caption.setIncludeFontPadding(false);caption.setTypeface(titleFace);
        hint=text("",347,909,648,28,18,0xff715a4d,null);
        hint.setTypeface(Typeface.DEFAULT);hint.setIncludeFontPadding(false);
        for(int pos=first;pos<Math.min(first+PAGE_SIZE,entries.size());pos++){
            int slot=pos-first,id=entries.get(pos);
            JSONObject game=games().get(id);String key=game.optString("image");
            int row=slot/6, count=all?6:Math.min(6,visible-row*6);
            int x=836+(2*(slot%6)-count+1)*(w>260?165:130)-w/2;
            int y=SHELVES[rows][row]-h;
            FrameLayout cartridge=new FrameLayout(activity);
            View contact=new View(activity);
            android.graphics.drawable.GradientDrawable shadow=new android.graphics.drawable.GradientDrawable();
            shadow.setShape(android.graphics.drawable.GradientDrawable.OVAL);shadow.setColor(0xff2e1a10);
            contact.setBackground(shadow);contact.setAlpha(.46f);
            place(contact,x+w/14,y+h-6,w*6/7,10);
            place(cartridge,x,y,w,h);
            cardParent=cartridge;originX=x;originY=y;
            place(new SmallCartridge(activity,deckFace,game,system,id+1,Math.round(w*sx),
                    Math.round(h*sy),false,art,true),x,y,w,h);
            TextView tile=text("",x,y,w,h,20,INK,()->{closeDrawer();select(id);requestFocusFromTouch();});
            tile.setContentDescription(game.optString("title"));
            ImageView reflection=image(R.drawable.cab_focus_reflection,x+w/10,y+2,w*8/10,h/13);
            reflection.setAlpha(0f);
            View lamp=indicator(x+w*43/100,y+h*90/100,w*14/100,6);
            cardParent=null;
            tile.setStateListAnimator(null);
            tile.setDefaultFocusHighlightEnabled(false);
            tile.setOnFocusChangeListener((v,on)->{cartridge.setPivotY(0f);
                float zoom=on?1.035f:1f;
                cartridge.animate().translationY(on?-9*sy:0).scaleX(zoom).scaleY(zoom).setDuration(150).start();
                reflection.animate().alpha(on?1f:0f).setDuration(130).start();
                cartridge.setTranslationZ(on?5*sy:0);
                lamp.setBackground(face(on?0xffffd471:0xff806953,on?0xffbc8139:0xff594634,5));
                contact.setAlpha(on?.74f:.42f);
                if(on){lastCell=slot;refreshFavorite();String title=game.optString("title");
                    caption.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,40*Math.min(sx,sy));
                    float measured=caption.getPaint().measureText(title);
                    if(measured>448*sx)caption.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                            Math.max(18*Math.min(sx,sy),caption.getTextSize()*448*sx/measured));
                    caption.setEllipsize(android.text.TextUtils.TruncateAt.END);caption.setText(title);}});
            cells.add(tile);
        }
        if(entries.isEmpty()){
            ImageView symbol=image(drawer.equals("收藏")?R.drawable.deck_heart:R.drawable.deck_clock,798,250,76,76);
            symbol.setColorFilter(0xffffdeb0);
            boolean favorites=drawer.equals("收藏");
            text(favorites?NAMES[Arrays.asList(SYSTEM).indexOf(system)]+" 暂无收藏":"还没有游玩记录",236,395,1200,78,44,0xffffead3,null);
            String guide=favorites?"在上方左右切换平台，或返回卡带台收藏游戏":"回到卡带台开始游戏，玩过的卡带会出现在这里";
            text(guide,140,491,1392,62,28,0xffe4cfb2,null);
        }else if(compact){
            text("上次游玩",336,95,1000,50,28,0xffeddac1,null);
            JSONObject latest=games().get(entries.get(0));
            text(latest.optString("title"),185,148,1302,68,46,0xffffecd5,null);
            String date=android.text.format.DateFormat.format("yyyy-MM-dd  HH:mm",played(entries.get(0))).toString();
            text(date,390,219,892,45,25,0xffeddac1,null);
            footer.add(text("再次游玩",1080,860,274,70,30,RED,()->launch.accept(games().get(entries.get(Math.min(lastCell,entries.size()-1))))));
        }
        if(pages>1 && drawer.equals("全部游戏")){
            locator=text("定位页码",1005,860,300,70,28,RED,this::locate);
            footer.add(locator);
        }
        footer.add(0,text("返回卡带台",48,860,282,70,30,RED,this::closeDrawer));
        if(!entries.isEmpty()){
            favoriteButton=text(favoriteLabel(selectedFavoriteGame()),800,860,200,70,27,RED,
                    ()->toggleFavorite(selectedFavoriteGame()));
            preventXClick(favoriteButton);
            installFavoriteLight();
            footer.add(1,favoriteButton);
        }
        if(first>0)footer.add(text("上一页",1325,860,145,70,26,RED,()->changePage(-1,0)));
        if(first+PAGE_SIZE<entries.size())footer.add(text("下一页",1475,860,150,70,26,RED,()->changePage(1,0)));
        for(View item:footer){
            TextView key=(TextView)item;
            String title=key.getText().toString();
            int icon=R.drawable.cabinet_back;
            if(key==locator)icon=R.drawable.deck_grid;
            else if(title.equals("再次游玩"))icon=R.drawable.cabinet_play;
            else if(key==favoriteButton)icon=R.drawable.deck_heart;
            else if(title.equals("上一页"))icon=R.drawable.cabinet_prev;
            else if(title.equals("下一页"))icon=R.drawable.cabinet_next;
            if(key!=favoriteButton){
                key.setForeground(null);
                key.setOutlineProvider(null);
                key.setBackground(keyGlow(0x88efc594));
            }
            panelIcon(key,icon);
        }
    }
    private void panelIcon(TextView key,int resource){
        android.graphics.drawable.Drawable icon=activity.getDrawable(resource).mutate();
        int size=Math.round(23*Math.min(sx,sy));icon.setBounds(0,0,size,size);
        key.setCompoundDrawables(icon,null,null,null);key.setCompoundDrawablePadding(Math.round(4*sx));
        key.setPadding(Math.round(9*sx),0,Math.round(9*sx),0);
    }
    private long played(int i){return prefs.getLong("played:"+games().get(i).optString("image"),0);}
}
