package local.yueban.independent;

import android.content.Context;
import android.graphics.Rect;

/** Poster-only B.5 reference pixels. Recreate for new window bounds or configuration. */
final class AmbientTokens {
    static final int WIDTH=1920, HEIGHT=1080, COLUMNS=6;
    static final int CARD_RADIUS=24, DOCK_RADIUS=32, GAP=28, LABEL=24, SECTION=35,
            CAPTION=21, HERO_TITLE=84, PAD=18, ROW=84, EDGE=1, RING=3, LIFT=8, MIN_CELL=184;
    // Minimum contrast on the shared application wallpaper, including a changing video.
    static final float APP_TEXT_CONTRAST=4.65f;
    static final int NORMAL_WEIGHT=400, TITLE_WEIGHT=600;
    static final float SCALE=1.08f, PRESS_SCALE=.98f, SELECT_START=.32f;
    static final int CONTENT_TOP=58, CONTENT_BOTTOM=76, SHELF_CARD_WIDTH=254, HERO_ART_HEIGHT=450;
    static final int GALLERY_CARD_WIDTH=294, GALLERY_CAPTION=45, GALLERY_FOOT=116, GALLERY_FOOT_ROW=72,
            GALLERY_ACTION=68, GALLERY_TOOL=54;
    // A still has one deterministic polarity. Only a refresh of the same moving
    // source has memory. Never let the preceding wallpaper decide a new still.
    static final float AUTO_LIGHT=.40f, AUTO_ENTER_LIGHT=.44f, AUTO_ENTER_DARK=.36f;
    // Retain the accepted light treatment of the built-in coast.
    static final float AUTO_COAST_LIGHT=.23f;
    static final int AUTO_GLASS_ALPHA=234, AUTO_ROW_REST=14, AUTO_ROW_FOCUS=78;
    static final float AUTO_TEXT_MARGIN=4.70f, AUTO_EDGE_MARGIN=3.10f;
    static final float AUTO_DARK_TEXT_MARGIN=4.90f, AUTO_DARK_EDGE_MARGIN=3.25f;
    static final float AUTO_CHROMA_LIMIT=96f, AUTO_DARK_DETAIL=.49f, AUTO_LIGHT_DETAIL=.70f;
    static final float AUTO_PANEL_TINT=.12f, AUTO_RAISED_TINT=.29f, AUTO_SECONDARY_MIX=.15f;
    // Wallpaper chroma is confined to surfaces. Reading colors and the remote
    // focus indicator are shared by the list, application page and control sheets.
    enum Automatic {
        LIGHT(0xffe9edf1,0xffdce3e9,0xfff9fafb,0xffc8d6e1,0xff1b2733,0xff384856,
                0xff233f57,0xffffffff,0xff324b61,0xffe4eaf0,0xffdce6ef,0xffebf2f8),
        DARK(0xff171f29,0xff101720,0xff242f3b,0xff3b4c5d,0xfff5f7fa,0xffc1cbd6,
                0xffe2f0ff,0xff152231,0xffd2e3f2,0xff101c2b,0xff1c2835,0xff324252);
        final int canvas, rail, card, selected, ink, muted, active, onActive, value, backing, surface, raised;
        Automatic(int canvas,int rail,int card,int selected,int ink,int muted,int active,
                  int onActive,int value,int backing,int surface,int raised) {
            this.canvas=canvas; this.rail=rail; this.card=card; this.selected=selected;
            this.ink=ink; this.muted=muted; this.active=active; this.onActive=onActive;
            this.value=value; this.backing=backing; this.surface=surface; this.raised=raised;
        }
    }
    static final int CHANNEL_SCENE_ALPHA=12, CHANNEL_LIGHT_TOP=82, CHANNEL_LIGHT_CENTER=80, CHANNEL_LIGHT_BASE=90,
            CHANNEL_DARK_TOP=74, CHANNEL_DARK_CENTER=73, CHANNEL_DARK_BASE=86;
    // Poster library, in the same 1920 x 1080 coordinates as the shell.
    static final int GAME_COLUMNS=5, GAME_ROWS=3, GAME_STACK_COLUMNS=3, GAME_STACK_ROWS=4, GAME_STACK_HERO=560;
    static final int LIST_ROWS=7, LIST_LINE=96, LIST_LABEL=32, LIST_TITLE=76, LIST_LEAD=94,
            LIST_HEART=74, LIST_TYPE=158, LIST_PREVIEW=152, LIST_HEAD=82, LIST_FOOT=76;
    static final int LIST_APP_ICON=112, LIST_TABS=32, LIST_NOTE=23;
    static final int GAME_TAB=100, GAME_SOURCE=210, GAME_TOOL_LABEL=29, GAME_TOOL_HEIGHT=62,
            GAME_BAR_PAD=10, GAME_BAR_GAP=8, GAME_BAR_TOP=16, GAME_TAB_FILL=55,
            GAME_MENU=320, GAME_MENU_LINE=84, GAME_MENU_PAD=12, GAME_MENU_FILL=97;
    // Wide poster game page only. Percentages refer to the local glass, never the wallpaper.
    static final int GAME_INSET=14, GAME_GUTTER=40, GAME_TOP=36, GAME_ROW_GAP=6,
            GAME_GLASS=25, GAME_GLASS_DARK=36, GAME_FOCUS=88, GAME_IDLE=22, GAME_EDGE=35,
            GAME_BUTTON_FILL=38, GAME_MIN_GLASS=13, GAME_MAX_GLASS=54, GAME_ALPHA_LIMIT=88,
            GAME_SYMBOL=44, GAME_PLATFORM=26, GAME_ACTION=26, GAME_BUTTON_GAP=16,
            GAME_RULE_WIDTH=34, GAME_RULE_HEIGHT=4, GAME_HERO_PAD=42, GAME_APP_ICON=98,
            GAME_ROW_RADIUS=16, GAME_ROW_INSET=16, GAME_CAST=23, GAME_RAISED=4,
            GAME_TEXTURE=34, GAME_CURSOR=20, GAME_TINT_FALLOFF=9, GAME_FOCUS_DARK=52;
    static final float GAME_CONTRAST=5.1f, GAME_ZOOM=1.024f;
    static final int SEARCH_WIDTH=1560, SEARCH_HEIGHT=888, SEARCH_PAD=42, SEARCH_HEADER=78,
            SEARCH_GAP=12, SEARCH_KEY=34, SEARCH_TOOL=29, SEARCH_TITLE=40,
            SEARCH_INPUT=80, SEARCH_ACTION=168, SEARCH_RESULT=32, SEARCH_ROW=84, SEARCH_FOOT=52;
    static final float LIST_LEFT=.47f, LIST_RIGHT=.53f;
    static final int CHANNEL_DUSK=0xff102639, CHANNEL_PAPER=0xfff4faff;
    static final float CHANNEL_EDGE_LUMA=.24f, CHANNEL_BODY_LIGHT=.44f, CHANNEL_BODY_DARK=.115f;
    static final int CHANNEL_BANDS=33, CHANNEL_EDGE_SHADE=36, CHANNEL_MAX_DARK=80,
            CHANNEL_MAX_LIGHT=64, CHANNEL_MIN=10, CHANNEL_UNSAMPLED=68, LIST_DIVIDER=16;
    static final int GALLERY_IDLE=64, GALLERY_SELECTED=90, GALLERY_CLOCK=52;
    static final float GALLERY_TEXT_MIX=.48f;
    static final int ENVIRONMENT_CACHE=96, ENVIRONMENT_COLUMNS=12, ENVIRONMENT_ROWS=8;
    // Normalized composition within the poster host, independent of output density.
    static final float IMMERSIVE_COPY_WIDTH=.54f, IMMERSIVE_COMPACT_COPY_WIDTH=.9f,
            IMMERSIVE_ART_CENTER_X=.75f, IMMERSIVE_ART_CENTER_Y=.40f,
            IMMERSIVE_ART_WIDTH=.74f, IMMERSIVE_ART_HEIGHT=.78f,
            IMMERSIVE_OBJECT_WIDTH=.40f, IMMERSIVE_OBJECT_HEIGHT=.50f,
            IMMERSIVE_WIDE_ASPECT=1.44f;
    static final float CLASSIC_HERO_MIN_WIDTH=.30f, CLASSIC_HERO_WIDTH=.35f,
            CLASSIC_HERO_MAX_WIDTH=.38f, CLASSIC_HERO_MAX_HEIGHT=.46f, CLASSIC_HERO_CENTER_Y=.435f,
            CLASSIC_HERO_CLEARANCE=.003f;
    // Keep both rows of TV navigation above the bright, full-color portion of the artwork.
    static final float MASK_TEXT_START=.55f, MASK_TEXT_END=.71f,
            MASK_NAV_END=.215f, MASK_FULL_COLOR_START=.30f, MASK_SHELF_START=.58f,
            MASK_SHELF_END=.65f;
    enum Environment {
        LIGHT(0xfff0efed, 0xffe8e7e4, 0xffdfdeda, .93f, .18f),
        DARK(0xff333331, 0xff2c2c2b, 0xff212120, .32f, .26f),
        CONTENT(0xff172128, 0xff13202a, 0xff0e171e, .40f, .74f);
        final int top, middle, bottom;
        final float value, saturation;
        Environment(int top, int middle, int bottom, float value, float saturation) {
            this.top=top;
            this.middle=middle;
            this.bottom=bottom;
            this.value=value;
            this.saturation=saturation;
        }
    }
    static final float ENVIRONMENT_TOP_ART=.64f, ENVIRONMENT_MIDDLE_ART=.36f, ENVIRONMENT_BOTTOM_ART=.16f;
    static final int APP_COLS=6, APP_TITLE=44, APP_LABEL=25, APP_ACTION=24,
            APP_SIDE=80, APP_TOP=80, APP_FEW_TOP=322, APP_HEAD=60,
            APP_X=16, APP_Y=36, APP_GAP=34, APP_CAPTION=13;
    static final float APP_WALL=.68f, APP_ZOOM=1.065f;
    static final float DRAWER_TRANSMISSION = .72f;
    static final int DRAWER_ELEVATION = 2;
    static final int DRAWER_DIM_LIGHT = 26, DRAWER_DIM_DARK = 20;
    static int drawerDim(Palette palette) {
        return translucent(palette.shade, palette.dark ? DRAWER_DIM_DARK : DRAWER_DIM_LIGHT);
    }
    static final int QUICK_PADDING=26, QUICK_ROW=66, QUICK_TITLE=36, QUICK_ACTION=24, SHEET_MARGIN=58;
    static final float EASE_X1=.22f,EASE_Y1=.68f,EASE_X2=.3f,EASE_Y2=1f,
            HERO_ALPHA=.76f,PRESSED_LIFT=.65f,PRESSED_GAIN=.55f;
    static final int HERO_INFO_SHIFT=5,HERO_ART_SHIFT=9,PAGE_SHIFT=18,SIDE_SHIFT=40,DRAWER_SHIFT=96,SHADOW=12,
            QUICK_WIDTH=660,SIDE_WIDTH=670,QUICK_TOP=134,SIDE_TOP=142;
    static final int HOME_TIME=112,HOME_DATE=32,HOME_GREETING=30,HOME_DETAIL=25,DOCK_BOTTOM=124;
    enum Motion {
        FOCUS_IN(160), FOCUS_OUT(140), PRESS(90), NAV(180), SHELF(220),
        HERO(280), ENVIRONMENT(340), PAGE(220), DRAWER(300), LAYER_IN(240), LAYER_OUT(200);
        final int ms;
        Motion(int ms){this.ms=ms;}
        int duration(boolean reduced){return reduced ? 0 : ms;}
    }
    static final class Palette {
        static final Palette PEARL = new Palette("PEARL", 0, false, 0xfff0f3f6, 0xfffafcff, 0xffffffff, 0xff202a35, 0xff485969, 0xff315269, 0xffffffff, 0xff294c65, 0xffb4c8d7, 0xfffafaf7, 0xff233a39, 0xff203932, 0xff29443b, 0xff192920, 48, 75);
        static final Palette MIST = new Palette("MIST", 1, false, 0xffceddeb, 0xffe2eef7, 0xfff3f9ff, 0xff20303a, 0xff415865, 0xff1b507a, 0xffffffff, 0xff214e72, 0xff82b0cf, 0xffeff4f7, 0xff173e54, 0xff264c68, 0xff325c7d, 0xff152c44, 44, 76);
        static final Palette PORCELAIN = new Palette("PORCELAIN", 2, false, 0xffe5d2ba, 0xfff4e6d6, 0xfffff3e5, 0xff332c29, 0xff60534c, 0xff8b4b2f, 0xfffffbf5, 0xff6f422e, 0xffc59571, 0xfffbf5ed, 0xff4b322c, 0xff53382e, 0xff795646, 0xff322620, 44, 78);
        static final Palette MIDNIGHT = new Palette("MIDNIGHT", 3, true, 0xff152139, 0xff1a2946, 0xff283c5b, 0xfff0f3f5, 0xffc4cfd8, 0xffbdd7ff, 0xff182738, 0xffbed3fd, 0xff5c799f, 0xff213043, 0xff101c37, 0xff101b34, 0xff243760, 0xff10192d, 62, 82);
        final int canvas, surface, surfaceRaised, textPrimary, textSecondary, focusRing, focusEdge, selectedIndicator, accent, scrim, glass, scene, atmosphere, shade, veil, opacity;
        // Only the four presets are persisted. Wallpaper colors belong to a single sample.
        private final String name;
        private final int index;
        final boolean dark;
        String name() { return name; }
        int ordinal() { return index; }
        @Override public String toString() { return name; }
        static Palette[] values() { return new Palette[]{PEARL,MIST,PORCELAIN,MIDNIGHT}; }
        static Palette adaptive(AmbientControlGlass.Adaptive a) {
            Palette family=a.light ? PEARL : MIDNIGHT;
            return new Palette("AUTO",-1,!a.light,a.canvas,a.channelSurface,a.channelRaised,a.ink,a.muted,
                    a.active,a.onActive,a.active,a.selected,a.rail,family.glass,
                    family.scene,family.atmosphere,family.shade,family.veil,family.opacity);
        }
        boolean isClassicGame(){return index==-2;}
        static Palette classicGame(MaterialStyle theme) {
            Palette family=theme.light ? PEARL : MIDNIGHT;
            return new Palette("CLASSIC_GAME",-2,!theme.light,theme.page,theme.card,theme.focus,
                    theme.text,theme.secondary,theme.stroke,theme.page,theme.stroke,theme.focus,
                    theme.panel,theme.nav,theme.page,theme.nav,family.shade,family.veil,family.opacity);
        }
        private Palette(String name,int index,boolean dark,int canvas, int surface, int surfaceRaised, int textPrimary, int textSecondary, int focusRing, int focusEdge, int selectedIndicator, int accent, int scrim, int glass, int scene, int atmosphere, int shade, int veil, int opacity){
            this.name=name;
            this.index=index;
            this.dark=dark;
            this.canvas=canvas;
            this.surface=surface;
            this.surfaceRaised=surfaceRaised;
            this.textPrimary=textPrimary;
            this.textSecondary=textSecondary;
            this.focusRing=focusRing;
            this.focusEdge=focusEdge;
            this.selectedIndicator=selectedIndicator;
            this.accent=accent;
            this.scrim=scrim;
            this.glass=glass;
            this.scene=scene;
            this.atmosphere=atmosphere;
            this.shade=shade;
            this.veil=veil;
            this.opacity=opacity;
        }
    }
    final Palette palette;
    final float unit, fontScale, density;
    final int width, height;
    AmbientTokens(Context c, Palette palette, int width, int height){
        this.palette=palette;
        this.width=width;
        this.height=height;
        density=c.getResources().getDisplayMetrics().density;
        unit=Math.max(density*.5f, Math.min(width/(float)WIDTH,height/(float)HEIGHT));
        fontScale=c.getResources().getConfiguration().fontScale;
    }
    // Orientation reflows the same game controls. Keep the search dialog on its own wide canvas.
    static boolean stackedGame(int width,int height){return width<=height;}
    boolean stackedGame(){return stackedGame(width,height);}
    // Size it against the usable window, after system bars and camera cutouts.
    AmbientTokens gamePanel(){
        if(stackedGame())return new AmbientTokens(this,Math.min(width/(float)HEIGHT,height/(float)WIDTH));
        return gameDialog();
    }
    AmbientTokens gameDialog(){
        float fit=Math.min(width/(float)WIDTH,height/(float)HEIGHT);
        return fit<unit || fontScale>1.5f ? new AmbientTokens(this,fit) : this;
    }
    private AmbientTokens(AmbientTokens base,float fit){
        palette=base.palette;density=base.density;width=base.width;height=base.height;
        unit=fit;
        fontScale=Math.min(1.5f,base.fontScale);
    }
    int px(float n){return Math.max(1,Math.round(n*unit));}
    float font(int n){return n*unit*fontScale;}
    Rect margins(int percent, Rect windowInsets){
        ResponsiveLayout host=new ResponsiveLayout(width-windowInsets.left-windowInsets.right,
                height-windowInsets.top-windowInsets.bottom,percent,density,fontScale,false);
        int x=Math.round(host.horizontalInset*density), y=Math.round(host.verticalInset*density);
        return new Rect(x+windowInsets.left,y+windowInsets.top,x+windowInsets.right,y+windowInsets.bottom);
    }
    static int galleryCard(Palette palette, boolean active) {
        return translucent(active ? palette.surfaceRaised : palette.surface,
                active ? GALLERY_SELECTED : GALLERY_IDLE);
    }

    static int gallerySecondary(Palette palette) {
        float weight=palette.ordinal()<0 ? AUTO_SECONDARY_MIX : GALLERY_TEXT_MIX;
        return android.graphics.Color.rgb(
                Math.round(AmbientMotion.mix(android.graphics.Color.red(palette.textSecondary),android.graphics.Color.red(palette.textPrimary),weight)),
                Math.round(AmbientMotion.mix(android.graphics.Color.green(palette.textSecondary),android.graphics.Color.green(palette.textPrimary),weight)),
                Math.round(AmbientMotion.mix(android.graphics.Color.blue(palette.textSecondary),android.graphics.Color.blue(palette.textPrimary),weight)));
    }

    static int translucent(int rgb,int percent){return (rgb & 0xffffff) | (Math.round(255*percent/100f)<<24);}
}
