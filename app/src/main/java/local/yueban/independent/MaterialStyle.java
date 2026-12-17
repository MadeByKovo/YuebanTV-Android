package local.yueban.independent;

import android.app.Activity;
import android.graphics.Color;

final class MaterialStyle {
    static final int NAV=148, PAD=22, GAP=14, RADIUS=18, TITLE=32, BODY=17, ICON=69, STROKE=3;
    static final int SECTION=21, CAPTION=15, ROW_ICON=54, ICON_INSET=3;
    static final int SETTING_DETAIL=14, SETTING_CATEGORY_ICON=22;
    static final int CONTROL_HEIGHT=46, CONTROL_PAD=10, SYMBOL=20;
    static final int HERO_ART=148, SMALL_ART=28, APP_WIDTH=120, RECORD_WIDTH=240;
    static final float SCALE=1.04f, LARGE_WEIGHT=1.45f;
    static final int FEATURE_HEIGHT=210, PREVIEW=220;
    static final int GAME_TINT=280;
    static final int NAV_MOTION=150, FOCUS=160, PAGE=200, PANEL=220, BACKGROUND=400;
    // The theme preference is an existing numeric ID; these four slots are intentionally stable.
    static final String[] NAMES={"石墨深色","暖白浅色","暖砂","跟随壁纸主色"};
    final int page,nav,card,focus,stroke,text,secondary,icon,panel,divider;
    final boolean light;
    private final int theme;
    private final Integer sourceColor, wallpaperTint;

    MaterialStyle(Activity activity,int index){this(activity,index,null,false);}
    MaterialStyle(Activity activity,int index,Integer backgroundPrimary,boolean adaptBackground){
        sourceColor = (index==3 || adaptBackground) ? backgroundPrimary : null;
        theme=index>=0 && index<NAMES.length?index:1;
        boolean graphite=theme==0;
        boolean sand=theme==2;
        light=!graphite;
        int base=graphite?0xff222425:sand?0xfff3eee7:0xfff5f4f1;
        int side=graphite?0xff1b1d1e:sand?0xffe9e2d9:0xffeae9e5;
        int active=graphite?0xff384045:sand?0xffe4d9cb:0xffd9e4f0;
        int line=graphite?0xffa9c2c9:sand?0xff76604d:0xff496783;
        wallpaperTint=(theme==3 || adaptBackground) && backgroundPrimary!=null?muted(backgroundPrimary):null;
        if(wallpaperTint!=null){
            int tint=wallpaperTint|0xff000000;
            // Keep neutral, opaque reading surfaces even for black, white or vivid artwork.
            base=mix(base,tint,graphite?.02f:theme==3?.12f:.06f);
            side=mix(side,tint,graphite?.024f:theme==3?.19f:.10f);
            active=mix(active,tint,graphite?.045f:.20f);
            line=mix(line,tint,graphite?.14f:.065f);
        }
        page=base;nav=side;focus=active;stroke=line;
        text=graphite?0xfff5f3ee:sand?0xff342d24:0xff252828;
        secondary=graphite?0xffd4d8d6:sand?0xff504739:0xff424b49;
        icon=secondary;card=mix(page,text,graphite?.028f:.059f);
        panel=mix(page,light?Color.WHITE:Color.BLACK,light?.16f:.08f);
        divider=mix(panel,secondary,.24f);
    }
    // Only pass the active theme and its sampled source colour. No wallpaper bitmap or poster preferences.
    private static final String THEME="material.settings.theme", SOURCE="material.settings.primary";
    android.content.Intent attach(android.content.Intent intent){
        intent.putExtra(THEME,theme);
        if(sourceColor!=null)intent.putExtra(SOURCE,sourceColor);
        else intent.removeExtra(SOURCE);
        return intent;
    }
    static MaterialStyle inherited(Activity activity){
        android.content.Intent intent=activity.getIntent();
        int index=intent==null?-1:intent.getIntExtra(THEME,-1);
        if(index<0 || index>=NAMES.length)return null;
        Integer source=intent.hasExtra(SOURCE)?Integer.valueOf(intent.getIntExtra(SOURCE,0)):null;
        return new MaterialStyle(activity,index,source,source!=null);
    }
    private static int muted(int color){
        int gray=Math.round(Color.red(color)*.2126f+Color.green(color)*.7152f+Color.blue(color)*.0722f);
        return mix(color|0xff000000,Color.rgb(gray,gray,gray),.50f);
    }
    int wallpaperSurface(){return (page&0x00ffffff)|(light?0xc8000000:0xcf000000);}
    private static final int[] TILES={0xffc7ded5,0xffe8d4bc,0xffcfdce7,0xffded8e7};
    private static final int[] INKS={0xff28584c,0xff795434,0xff405e72,0xff60526e};
    int tile(int n){
        int color=light?TILES[n]:mix(page,INKS[n],.36f);
        if(theme==2)color=mix(color,page,.22f);
        return wallpaperTint==null?color:mix(color,wallpaperTint|0xff000000,.08f);
    }
    int ink(int n){return light?INKS[n]:text;}
    private static final int[][] HARDWARE={
        {0xfff3e6c9,0xff98473e,0xff60433a,0xff925049},
        {0xffb8b7c3,0xff535463,0xff9e9aaf,0xff786d94},
        {0xff384046,0xff20272b,0xff56616a,0xffb8534c}
    };
    static int platformTint(int system){return system==0?1:system==1?3:2;}
    private static final int[] GRAPHITE_MD={0xff859299,0xff293039,0xffb2bec2,0xffd37668};
    int hardware(int system,int surface){
        return system==2 && !light?GRAPHITE_MD[surface]:HARDWARE[system][surface];
    }
    private static final android.animation.ArgbEvaluator ARGB=new android.animation.ArgbEvaluator();
    static int mix(int a,int b,float amount){return (Integer) ARGB.evaluate(amount,a,b);}
}
