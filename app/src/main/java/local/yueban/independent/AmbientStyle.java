package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.Drawable;
import java.util.ArrayList;
import java.util.function.Consumer;
import android.view.View;
import android.widget.TextView;

/** Shared poster surfaces. Wallpaper and the legacy theme are owned by HomeStore. */
final class AmbientStyle {
    private static final String PREFERENCES = "poster_appearance";
    private static final String PALETTE = "palette";
    static final String FROST_STRENGTH = "frost_strength";
    private static final String[] NAMES = {"自动适配", "珍珠白", "雾蓝", "暖瓷白", "午夜蓝"};

    final AmbientTokens tokens;
    final AmbientTokens.Palette palette;
    final AmbientComponents components;
    final boolean customized;
    final AmbientMotion motion;

    AmbientStyle(Context context, int width, int height, boolean reduced) {
        this(context,width,height,reduced,AmbientTokens.Palette.MIDNIGHT);
    }

    AmbientStyle(Context context, int width, int height, boolean reduced, AmbientTokens.Palette fallback) {
        this(context,width,height,reduced,fallback,selection(context));
    }

    static AmbientStyle classicGame(Context context,int width,int height,boolean reduced,MaterialStyle theme) {
        return new AmbientStyle(context,width,height,reduced,AmbientTokens.Palette.classicGame(theme),0);
    }

    private AmbientStyle(Context context,int width,int height,boolean reduced,AmbientTokens.Palette fallback,int selected) {
        customized = selected > 0;
        palette = customized ? AmbientTokens.Palette.values()[selected - 1] : fallback;
        tokens = new AmbientTokens(context, palette, width, height);
        motion = new AmbientMotion(tokens, reduced);
        components = new AmbientComponents(context, tokens, reduced, motion);
    }

    static String[] names() {
        return NAMES.clone();
    }

    static SharedPreferences appearancePreferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    static int selection(Context context) {
        String saved = appearancePreferences(context).getString(PALETTE, "");
        AmbientTokens.Palette[] palettes = AmbientTokens.Palette.values();
        for (int i = 0; i < palettes.length; i++) {
            if (palettes[i].name().equals(saved)) return i + 1;
        }
        return 0;
    }

    static void select(Context context, int index) {
        SharedPreferences.Editor editor = appearancePreferences(context).edit();
        if (index == 0) editor.remove(PALETTE);
        else editor.putString(PALETTE, AmbientTokens.Palette.values()[index - 1].name());
        editor.apply();
    }

    static AmbientStyle from(Context context) {
        return context instanceof HomeActivity ? ((HomeActivity) context).posterStyle() : null;
    }

    GradientDrawable surface(int color, int edge) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(tokens.px(AmbientTokens.CARD_RADIUS));
        if (edge != Color.TRANSPARENT) shape.setStroke(tokens.px(AmbientTokens.RING), edge);
        return shape;
    }

    GradientDrawable environment() {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{AmbientTokens.translucent(palette.scene, AmbientTokens.CONTENT_TOP),
                          AmbientTokens.translucent(palette.scene, AmbientTokens.CONTENT_BOTTOM), palette.scene});
    }

    // One instance per render. Media and apps own the root for the whole render.
    // A classic shelf can be replaced by its collection without recreating the bar.
    private final ArrayList<Consumer<Boolean>> channelBindings = new ArrayList<>();
    private boolean galleryVisible, fixedChannel;
    void bindChannel(Consumer<Boolean> binding) {
        channelBindings.add(binding);
        binding.accept(channelVisible());
    }
    void showGallery(boolean active) {
        if (active == galleryVisible) return;
        galleryVisible = active;
        for (Consumer<Boolean> binding : channelBindings) binding.accept(channelVisible());
    }
    boolean galleryVisible() { return galleryVisible; }
    boolean channelVisible() { return fixedChannel || galleryVisible; }
    int galleryMuted() { return AmbientTokens.gallerySecondary(palette); }

    // A single cached 16x9 sample also serves paused video. Never sample the screen or
    // process a full-size bitmap on focus changes. Sheets reuse the resolved colors.
    private AmbientControlGlass.Wallpaper sceneSample;
    private boolean split, darkTop, darkFoot;
    boolean sampledChannel() {
        return !customized && sceneSample != null && palette == sceneSample.channelPalette;
    }
    void channelSample(AmbientControlGlass.Wallpaper sample, boolean wideGame) {
        sceneSample=sample;
        split=wideGame;
        darkTop=split && (palette.dark || (!sampledChannel() && edgeDark(0)));
        darkFoot=split && (palette.dark || (!sampledChannel() && edgeDark(8)));
    }
    private boolean fixedMist() {
        return customized && palette == AmbientTokens.Palette.MIST;
    }
    private boolean edgeDark(int y) {
        if (fixedMist()) return false;
        if(sceneSample==null)return false;
        android.graphics.Bitmap b=sceneSample.image;
        float peak=0;
        for(int i=0;i<b.getWidth();i++)peak=Math.max(peak,Color.luminance(b.getPixel(i,y)));
        return peak<AmbientTokens.CHANNEL_EDGE_LUMA;
    }
    int headerInk() {return darkTop && !sampledChannel() ? AmbientTokens.CHANNEL_PAPER : palette.textPrimary;}
    int footerInk() {return darkFoot && !sampledChannel() ? AmbientTokens.CHANNEL_PAPER : palette.textPrimary;}
    // Use the most demanding pixel in the sampled band, not the whole-image mean.
    // Interpolate between bands so existing wallpaper detail survives bright scenes.
    // Resolve the minimum tint needed for the current text, once per sampled band.
    // A readable wallpaper needs no light wash. Keep the other channels unchanged.
    private int gameTint(int ink,int surface,int band){
        if(sceneSample==null)return AmbientTokens.CHANNEL_UNSAMPLED;
        android.graphics.Bitmap b=sceneSample.image;
        float text=Color.luminance(ink)+.05f;
        int minimum=0;
        for(int x=0;x<b.getWidth();x++){
            int pixel=b.getPixel(x,band);
            int low=minimum,high=AmbientTokens.GAME_ALPHA_LIMIT;
            while(low<high){
                int test=low==minimum?low:(low+high)/2;
                int a=Color.alpha(AmbientTokens.translucent(surface,test));
                int mixed=Color.rgb((Color.red(surface)*a+Color.red(pixel)*(255-a))/255,
                        (Color.green(surface)*a+Color.green(pixel)*(255-a))/255,
                        (Color.blue(surface)*a+Color.blue(pixel)*(255-a))/255);
                float bg=Color.luminance(mixed)+.05f;
                boolean readable=text>.5f ? text>=bg*AmbientTokens.GAME_CONTRAST
                        : bg>=text*AmbientTokens.GAME_CONTRAST;
                if(readable)high=test;else low=test+1;
            }
            minimum=low;
        }
        return minimum;
    }

    // Use one continuous backdrop. The extreme opposite wallpaper pixel is the
    // worst case when the live wallpaper no longer matches the cached sample.
    private int appTintFloor(){
        int surface=palette.dark?palette.canvas:palette.surfaceRaised;
        int edge=palette.dark?255:0;
        float ink=Color.luminance(palette.textPrimary)+.05f;
        for(int n=0;n<=100;n++){
            int a=Color.alpha(AmbientTokens.translucent(surface,n));
            int rest=edge*(255-a);
            int mixed=Color.rgb((Color.red(surface)*a+rest)/255,
                    (Color.green(surface)*a+rest)/255,(Color.blue(surface)*a+rest)/255);
            float background=Color.luminance(mixed)+.05f;
            if((palette.dark?ink/background:background/ink)>=AmbientTokens.APP_TEXT_CONTRAST)return n;
        }
        return 100;
    }
    int[] channelStops() {return channelStops(false);}
    private int[] channelStops(boolean apps) {
        int floor=apps?appTintFloor():0;
        int[] stops=new int[AmbientTokens.CHANNEL_BANDS];
        final int topEnd=4,footStart=30;
        int[] coverage=null;
        if(split && sceneSample!=null){
            // Spread each sample's minimum shade across neighbouring bands. A single
            // bright horizon should not produce a sharp horizontal strip.
            int rows=sceneSample.image.getHeight();
            coverage=new int[stops.length];
            for(int row=0;row<rows;row++){
                int from=gameTint(palette.textPrimary,palette.canvas,row);
                int center=Math.round(row*(stops.length-1f)/(rows-1));
                for(int i=0;i<stops.length;i++){
                    int distance=Math.max(0,Math.abs(i-center)-((stops.length-1)/(rows-1))/2);
                    coverage[i]=Math.max(coverage[i],from-distance*AmbientTokens.GAME_TINT_FALLOFF);
                }
            }
        }
        for(int i=0;i<stops.length;i++){
            // Dark game pages use light text throughout. Keep the same tint and
            // smoothly release the edge shade without undercutting local contrast.
            if(coverage!=null && palette.dark){
                int distance=Math.max(0,Math.min(i-topEnd,footStart-i));
                int edgeShade=AmbientTokens.CHANNEL_EDGE_SHADE-distance*AmbientTokens.GAME_TINT_FALLOFF;
                stops[i]=AmbientTokens.translucent(palette.canvas,Math.max(coverage[i],edgeShade));
                continue;
            }
            boolean edge=(i<=topEnd && darkTop)||(i>=footStart && darkFoot);
            boolean inverse=palette.dark || edge;
            int surface=edge ? AmbientTokens.CHANNEL_DUSK : inverse ? palette.canvas : palette.surfaceRaised;
            int alpha=sceneSample==null ? AmbientTokens.CHANNEL_UNSAMPLED : AmbientTokens.CHANNEL_MIN;
            if(coverage!=null && !edge){
                surface=palette.canvas;
                alpha=coverage[i];
            }else if(sceneSample!=null) {
                android.graphics.Bitmap b=sceneSample.image;
                int band=Math.round(i*(b.getHeight()-1f)/(stops.length-1));
                for(int x=0;x<b.getWidth();x++){
                    int pixel=b.getPixel(x,band);
                    float lum=Color.luminance(pixel);
                    int need=inverse ? Math.round(100f*Math.max(0,1-(float)Math.sqrt(AmbientTokens.CHANNEL_BODY_DARK/Math.max(.001f,lum)))+AmbientTokens.CHANNEL_MIN)
                            : Math.round(AmbientTokens.CHANNEL_MAX_LIGHT*Math.max(0,1-lum/AmbientTokens.CHANNEL_BODY_LIGHT));
                    alpha=Math.max(alpha,Math.min(AmbientTokens.CHANNEL_MAX_DARK,need));
                }
            }
            if(edge)alpha=Math.max(alpha,AmbientTokens.CHANNEL_EDGE_SHADE);
            if(coverage!=null){
                if((i==5 && darkTop)||(i==29 && darkFoot)){
                    surface=AmbientTokens.CHANNEL_DUSK;
                    alpha=AmbientTokens.CHANNEL_EDGE_SHADE/2;
                }else if(!palette.dark && ((i==6 && darkTop)||(i==28 && darkFoot)))alpha/=2;
            }else{
                if(i==5 && darkTop && !palette.dark)alpha/=2;
                if(i==29 && darkFoot && !palette.dark)alpha/=2;
            }
            stops[i]=AmbientTokens.translucent(surface,Math.max(floor,alpha));
        }
        return stops;
    }

    void bindGallerySurface(View tint) { bindChannelSurface(tint, false); }

    void bindChannelSurface(View tint, boolean fixed) { bindChannelSurface(tint,fixed,false); }
    void bindChannelSurface(View tint, boolean fixed, boolean apps) {
        fixedChannel = fixed;
        boolean shareBackdrop = apps || split;
        boolean mist = fixedMist() && shareBackdrop;
        // Before a wallpaper sample arrives, use the same palette canvas on both pages.
        if (sceneSample == null && shareBackdrop && (mist || !customized)) {
            android.graphics.drawable.ColorDrawable base = new android.graphics.drawable.ColorDrawable(palette.canvas);
            base.setAlpha(AmbientTokens.AUTO_GLASS_ALPHA);
            bindTreatment(tint, base, 0);
            return;
        }
        if (mist || (shareBackdrop && sampledChannel())) {
            android.graphics.drawable.BitmapDrawable glass = new android.graphics.drawable.BitmapDrawable(
                    tint.getResources(), mist ? sceneSample.mistGlass() : sceneSample.channelGlass());
            glass.setFilterBitmap(true);
            glass.setGravity(android.view.Gravity.FILL);
            // The dark bitmap already carries per-sample opacity for bright areas.
            if (!palette.dark) glass.setAlpha(AmbientTokens.AUTO_GLASS_ALPHA);
            bindTreatment(tint, glass, 0);
            return;
        }
        boolean dark = palette.dark;
        // Keep the reading zones legible even when the photograph behind a dark sample is white.
        boolean adaptiveDark = dark && !customized;
        int outer = adaptiveDark ? palette.scrim : dark ? palette.scene : palette.surfaceRaised;
        // A warm tinted tile cannot serve as a contrast guarantee over unknown art.
        // Keep the full reading canvas until a matching sample can be bound.
        int center = dark || !customized ? palette.canvas : palette.surface;
        GradientDrawable channel = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, (fixed || split) ? channelStops(apps) : new int[]{
                AmbientTokens.translucent(outer, adaptiveDark ? 84 : dark ? AmbientTokens.CHANNEL_DARK_TOP : AmbientTokens.CHANNEL_LIGHT_TOP),
                AmbientTokens.translucent(center, adaptiveDark ? 83 : dark ? AmbientTokens.CHANNEL_DARK_CENTER : AmbientTokens.CHANNEL_LIGHT_CENTER),
                AmbientTokens.translucent(outer, dark ? AmbientTokens.CHANNEL_DARK_BASE : AmbientTokens.CHANNEL_LIGHT_BASE)
        });
        Drawable treatment=channel;
        if(split && sceneSample!=null){
            // Diffuse just the fine wallpaper texture with the existing low-resolution sample.
            // No screen capture, full-size bitmap or re-sampling during focus changes.
            android.graphics.drawable.BitmapDrawable soft=new android.graphics.drawable.BitmapDrawable(
                    tint.getResources(),sceneSample.image);
            soft.setFilterBitmap(true);
            soft.setGravity(android.view.Gravity.FILL);
            soft.setAlpha(Color.alpha(AmbientTokens.translucent(palette.canvas,AmbientTokens.GAME_TEXTURE)));
            treatment=new android.graphics.drawable.LayerDrawable(new Drawable[]{soft,channel});
        }
        bindTreatment(tint, treatment, split && sceneSample != null ? 0 : AmbientTokens.CHANNEL_SCENE_ALPHA);
    }

    private void bindTreatment(View tint, Drawable finish, int backingAlpha) {
        Drawable original = tint.getBackground();
        int alpha = original.getAlpha();
        bindChannel(active -> {
            original.setAlpha(active ? backingAlpha : alpha);
            tint.setForeground(active ? finish : null);
        });
    }

    int browseInk() { return channelVisible() ? palette.textPrimary : AmbientTokens.Palette.MIDNIGHT.textPrimary; }
    int browseMuted() { return channelVisible() ? galleryMuted() : AmbientTokens.Palette.MIDNIGHT.textSecondary; }

    StateListDrawable states(int idle) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled}, surface(palette.canvas, Color.TRANSPARENT));
        states.addState(new int[]{android.R.attr.state_pressed}, surface(palette.surfaceRaised, palette.selectedIndicator));
        states.addState(new int[]{android.R.attr.state_focused}, surface(palette.surfaceRaised, palette.focusRing));
        states.addState(new int[]{android.R.attr.state_selected}, surface(palette.surface, palette.selectedIndicator));
        states.addState(new int[0], surface(idle, Color.TRANSPARENT));
        return states;
    }

    void control(TextView view) {
        view.setBackground(states(palette.surface));
        view.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{palette.textSecondary, palette.textPrimary}));
        view.setDefaultFocusHighlightEnabled(false);
    }

    void focus(View view, boolean focused, boolean card) {
        boolean animate = !motion.instant();
        boolean drawerTile=String.valueOf(view.getTag()).startsWith("apps:all:") && view.getContext() instanceof HomeActivity && ((HomeActivity)view.getContext()).immersiveApps();
        float scale = focused && card && animate ? (drawerTile ? AmbientTokens.APP_ZOOM : AmbientTokens.SCALE) : 1f;
        float lift = focused && card && animate ? -tokens.px(AmbientTokens.LIFT) : 0f;
        float z = focused && animate ? tokens.px(AmbientTokens.SHADOW) : 0f;
        float fromScale = view.getScaleX(), fromLift = view.getTranslationY(), fromZ = view.getTranslationZ();
        AmbientTokens.Motion duration = String.valueOf(view.getTag()).startsWith("nav:")
                ? AmbientTokens.Motion.NAV : focused ? AmbientTokens.Motion.FOCUS_IN : AmbientTokens.Motion.FOCUS_OUT;
        motion.run(view, duration.ms,
                fraction -> {
                    float value = AmbientMotion.mix(fromScale, scale, fraction);
                    view.setScaleX(value);
                    view.setScaleY(value);
                    view.setTranslationY(AmbientMotion.mix(fromLift, lift, fraction));
                    view.setTranslationZ(AmbientMotion.mix(fromZ, z, fraction));
                }, null);
    }
}
