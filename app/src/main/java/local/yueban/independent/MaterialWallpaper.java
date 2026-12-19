package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.Executor;

/** Material uses the selected home media, and only the overview displays it. */
final class MaterialWallpaper extends FrameLayout {
    static final int SOLID=0, WALLPAPER=1, ADAPTIVE=2;
    static final String[] MODES={"原生纯色背景","自定义壁纸背景","壁纸主色自适应背景"};
    static int mode(Context context){
        int mode=context.getSharedPreferences("material_home",0).getInt("background_mode",SOLID);
        return mode>=0&&mode<MODES.length?mode:SOLID;
    }

    static final class Source {
        final String picture, key;
        final boolean contain;
        final Uri video;
        Source(Context context,HomeStore store){
            picture=store.background();
            contain="contain".equals(store.pictureFit(picture));
            File movie=null;
            int resource=0;
            if(context.getSharedPreferences("home_scenes",0).getBoolean("aerial",true)){
                movie=VideoWallpapers.current(context);
                if(movie==null)movie=AerialWallpaper.file(context,AerialWallpaper.selection(context));
                if(movie==null&&AerialWallpaper.hasBundledVideo(context)){
                    resource=context.getResources().getIdentifier("aerial_original","raw",context.getPackageName());
                }
            }
            video=movie!=null&&movie.isFile()?Uri.fromFile(movie):resource!=0?
                    Uri.parse("android.resource://"+context.getPackageName()+"/"+resource):null;
            String builtin=String.valueOf(BuildConfig.VERSION_CODE);
            key=video!=null?(movie!=null?stamp(movie):"raw:"+resource+":"+builtin):
                    picture.isEmpty()?"coast:"+builtin:stamp(new File(picture));
        }
        private static String stamp(File file){
            return file.getAbsolutePath()+":"+file.length()+":"+file.lastModified();
        }
        Integer sample(Context context){
            Bitmap bitmap=null;
            try{
                if(video!=null){
                    if(Build.VERSION.SDK_INT<27)return null;
                    MediaMetadataRetriever metadata=new MediaMetadataRetriever();
                    try{
                        metadata.setDataSource(context,video);
                        bitmap=metadata.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,64,36);
                    }finally{metadata.release();}
                }else bitmap=picture(context,80);
                return bitmap==null?null:primary(bitmap);
            }catch(IOException|RuntimeException|OutOfMemoryError failed){
                return null;
            }finally{if(bitmap!=null)bitmap.recycle();}
        }
        Bitmap picture(Context context,int maxEdge){
            BitmapFactory.Options options=new BitmapFactory.Options();
            options.inScaled=false;
            options.inJustDecodeBounds=true;
            decode(context,options);
            options.inSampleSize=1;
            while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>maxEdge*1.5f)
                options.inSampleSize*=2;
            options.inJustDecodeBounds=false;
            return decode(context,options);
        }
        private Bitmap decode(Context c,BitmapFactory.Options options){
            return picture.isEmpty()?BitmapFactory.decodeResource(c.getResources(),R.drawable.coast_dawn,options):
                    BitmapFactory.decodeFile(picture,options);
        }
    }

    // A small RGB histogram retains the prevailing hue even in photographs with complementary colors.
    static Integer primary(Bitmap bitmap){
        int[][] bins=new int[512][4];
        int winner=0;
        for(int y=0;y<bitmap.getHeight();y+=Math.max(1,bitmap.getHeight()/48)){
            for(int x=0;x<bitmap.getWidth();x+=Math.max(1,bitmap.getWidth()/64)){
                int pixel=bitmap.getPixel(x,y);
                if(Color.alpha(pixel)<128)continue;
                int r=Color.red(pixel),g=Color.green(pixel),b=Color.blue(pixel);
                int bucket=((r>>5)<<6)|((g>>5)<<3)|(b>>5);
                int[] bin=bins[bucket];
                bin[0]++;bin[1]+=r;bin[2]+=g;bin[3]+=b;
                if(bin[0]>bins[winner][0])winner=bucket;
            }
        }
        int[] bin=bins[winner];
        return bin[0]==0?null:Color.rgb(bin[1]/bin[0],bin[2]/bin[0],bin[3]/bin[0]);
    }

    /** Cache raw colors per selected source. Theme changes can recolor without decoding the media again. */
    static final class Colors {
        private final Context context;
        private final Executor worker;
        private final SharedPreferences cache;
        private String pending;
        Colors(Context context,Executor worker){
            this.context=context.getApplicationContext();this.worker=worker;
            cache=context.getSharedPreferences("material_wallpaper_cache",0);
        }
        Integer read(Source source,Runnable updated){
            if(source.key.equals(cache.getString("source",""))){
                pending=null;
                return cache.contains("primary")?cache.getInt("primary",0):null;
            }
            if(!source.key.equals(pending)){
                pending=source.key;
                worker.execute(()->{
                    Integer color=source.sample(context);
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{
                        if(!source.key.equals(pending))return;
                        pending=null;
                        SharedPreferences.Editor edit=cache.edit().putString("source",source.key);
                        if(color==null)edit.remove("primary");else edit.putInt("primary",color);
                        edit.apply();
                        updated.run();
                    });
                });
            }
            return null;
        }
    }

    private final Source source;
    private final Executor worker;
    private final ImageView image;
    private final boolean motion;
    private AerialWallpaper player;
    private boolean showing,requested,foreground;
    private long position;
    private volatile int requestGeneration;
    MaterialWallpaper(Context context,Source source,Executor worker,boolean motion,boolean foreground){
        super(context);
        this.foreground=foreground;this.source=source;this.worker=worker;this.motion=motion;
        image=new ImageView(context);
        image.setScaleType(source.contain?ImageView.ScaleType.FIT_CENTER:ImageView.ScaleType.CENTER_CROP);
        addView(image,new LayoutParams(-1,-1));
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }
    void foreground(boolean value){if(foreground!=value){foreground=value;update();}}
    void overview(boolean active){
        if(showing==active)return;
        showing=active;
        update();
    }
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();update();}
    @Override protected void onDetachedFromWindow(){showing=false;requestGeneration++;requested=false;
        if(image.getDrawable() instanceof Animatable)((Animatable)image.getDrawable()).stop();
        image.setImageDrawable(null);update();super.onDetachedFromWindow();}
    private void update(){
        boolean active=foreground&&showing&&isAttachedToWindow();
        setVisibility(active?VISIBLE:GONE);
        // A finished static poster can serve a round trip between tabs. Release it on pause or detach.
        if(!active&&(!foreground||!isAttachedToWindow()||image.getDrawable()==null||
                image.getDrawable() instanceof Animatable)){
            requestGeneration++;
            requested=false;
            Drawable previous=image.getDrawable();
            if(previous instanceof Animatable)((Animatable)previous).stop();
            image.setImageDrawable(null);
        }
        if(active&&!requested){
            requested=true;
            int generation=requestGeneration;
            Context context=getContext().getApplicationContext();
            worker.execute(()->{
                if(generation!=requestGeneration)return;
                Drawable poster=null;
                try{
                    if(motion&&source.video==null&&Build.VERSION.SDK_INT>=28&&source.picture.endsWith(".gif"))
                        poster=BackgroundLibrary.decodeGif(new File(source.picture));
                    else{
                        Bitmap bitmap=source.picture(context,1920);
                        if(bitmap!=null)poster=new BitmapDrawable(context.getResources(),bitmap);
                    }
                }catch(IOException|RuntimeException|OutOfMemoryError ignored){}
                Drawable result=poster;
                new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{
                    if(generation!=requestGeneration||!isAttachedToWindow())return;
                    if(player!=null && player.hasPoster())return;
                    image.setImageDrawable(result);
                    if(Build.VERSION.SDK_INT>=28 && result instanceof android.graphics.drawable.AnimatedImageDrawable)
                        ((android.graphics.drawable.AnimatedImageDrawable)result).setRepeatCount(android.graphics.drawable.AnimatedImageDrawable.REPEAT_INFINITE);
                    if(foreground&&showing&&result instanceof Animatable)((Animatable)result).start();
                });
            });
        }
        if(active&&(motion||WallpaperMode.current(getContext())==WallpaperMode.STILL)&&source.video!=null&&player==null){
            player=new AerialWallpaper(getContext(),position,image);
            addView(player,new LayoutParams(-1,-1));
        }else if(!active&&player!=null){
            position=player.stop();removeView(player);player=null;
        }
        if(image.getDrawable() instanceof Animatable){
            Animatable animated=(Animatable)image.getDrawable();
            if(active)animated.start();else animated.stop();
        }
    }
}
