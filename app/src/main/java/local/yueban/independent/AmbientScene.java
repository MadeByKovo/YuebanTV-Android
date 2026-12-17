package local.yueban.independent;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** The host owns wallpaper decoding, video lifecycle and the resolved active background view. */
final class AmbientScene extends FrameLayout {
    static final class Preferences {
        final int legacyTheme, safeArea;
        final String image;
        final ImageView.ScaleType fit;
        final boolean aerialRequested, reduceMotion;
        Preferences(Context c){
            HomeStore store=new HomeStore(c);
            legacyTheme=store.theme();
            image=store.background();
            fit="contain".equals(store.pictureFit(image)) ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP;
            aerialRequested=c.getSharedPreferences("home_scenes",0).getBoolean("aerial",true);
            reduceMotion=store.reduceMotion();
            safeArea=ScreenPreferences.safeArea(c);
        }
    }
    /** Bind once, before adding this layer to the scene. Both views are supplied detached;
     * the caller provides the existing cached image/fallback and lifecycle-managed video. */
    static FrameLayout wallpaper(Context c, Preferences prefs, ImageView still, AerialWallpaper video){
        FrameLayout layer=new FrameLayout(c);
        still.setScaleType(prefs.fit);
        layer.addView(still,-1,-1);
        if(video!=null)layer.addView(video,-1,-1);
        return layer;
    }
    final FrameLayout content, operations;
    private final View environment;
    private final AmbientTokens tokens;
    AmbientScene(Context c, AmbientTokens tokens, View wallpaper, Rect insets){
        super(c);
        this.tokens=tokens;
        setBackgroundColor(tokens.palette.canvas);
        addView(wallpaper,-1,-1);
        environment=new View(c);
        environment.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{AmbientTokens.translucent(tokens.palette.scrim,AmbientTokens.CONTENT_TOP),
                      AmbientTokens.translucent(tokens.palette.scrim,AmbientTokens.CONTENT_BOTTOM)}));
        addView(environment,-1,-1);
        content=new FrameLayout(c);
        addView(content,-1,-1);
        operations=new FrameLayout(c);
        operations.setBackgroundColor(tokens.palette.surfaceRaised);
        addView(operations,-1,-1);
        updateInsets(insets);
        overview(true);
        operation(null);
    }
    void updateInsets(Rect insets){
        Rect safe=tokens.margins(ScreenPreferences.safeArea(getContext()),insets);
        content.setPadding(safe.left,safe.top,safe.right,safe.bottom);
        operations.setPadding(safe.left,safe.top,safe.right,safe.bottom);
    }
    void overview(boolean immersive){environment.setVisibility(immersive ? GONE : VISIBLE);}
    void operation(View current){
        operations.removeAllViews();
        if(current!=null)operations.addView(current,-1,-1);
        content.setVisibility(current==null ? VISIBLE : INVISIBLE);
        operations.setVisibility(current==null ? GONE : VISIBLE);
    }
}
