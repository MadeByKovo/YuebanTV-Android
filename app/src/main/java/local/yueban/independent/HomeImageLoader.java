package local.yueban.independent;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.widget.ImageView;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

/** One activity's background and preview loads. The activity owns the shared worker. */
final class HomeImageLoader {
    private final Activity owner;
    private final Executor worker;
    private final IntSupplier generation;
    private final BooleanSupplier resumed;
    // Only the UI thread touches drawables after binding.
    private final ArrayList<Animatable> animations = new ArrayList<>(2);

    HomeImageLoader(Activity owner, Executor worker, IntSupplier generation, BooleanSupplier resumed) {
        this.owner = owner;
        this.worker = worker;
        this.generation = generation;
        this.resumed = resumed;
    }

    // Imported JPEGs have unique, immutable names. Borrow only a still-live binding,
    // without making an activity, view or full-size wallpaper a cache owner.
    private java.lang.ref.WeakReference<Bitmap> previous;
    private String previousPath;
    private long previousTime,previousBytes;
    private int trimEpoch;
    void forgetStill(){
        previous=null;
        previousPath=null;
        trimEpoch++;
    }

    void load(String path, ImageView view, Consumer<Bitmap> sample) {
        int epoch=trimEpoch;
        java.lang.ref.WeakReference<Bitmap> candidate=path.equals(previousPath)?previous:null;
        long oldTime=previousTime,oldBytes=previousBytes;
        int token = generation.getAsInt();
        view.setTag(path);
        worker.execute(() -> {
            // Check before opening the file. Catalog refreshes use this queue too.
            if (token != generation.getAsInt()) return;
            if (Build.VERSION.SDK_INT >= 28 && path.endsWith(".gif")) {
                loadGif(path, view, token, sample);
            } else {
                File file=new File(path);
                boolean owned=path.endsWith(".jpg") && file.getName().matches(
                        "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}\\.jpg")
                        && new File(owner.getFilesDir(),"backgrounds").equals(file.getParentFile());
                long modified=owned?file.lastModified():0,bytes=owned?file.length():0;
                Bitmap live=candidate==null?null:candidate.get();
                if(live!=null && !live.isRecycled() && modified>0 && bytes>0
                        && modified==oldTime && bytes==oldBytes){
                    // A stale delivery must never recycle a bitmap another view is drawing.
                    owner.runOnUiThread(()->{
                        if(!current(view,path,token))return;
                        view.setImageBitmap(live);
                        if(sample!=null)sample.accept(live);
                    });
                    return;
                }
                Bitmap bitmap;
                try {
                    bitmap = BitmapFactory.decodeFile(path);
                } catch (OutOfMemoryError unavailable) {
                    bitmap = null;
                }
                Bitmap ready = bitmap;
                if (token != generation.getAsInt()) {
                    if (ready != null) ready.recycle();
                    return;
                }
                owner.runOnUiThread(() -> {
                    if (!current(view, path, token)) {
                        if (ready != null) ready.recycle();
                        return;
                    }
                    if(ready!=null && bytes>0 && modified>0 && epoch==trimEpoch){
                        previousPath=path;
                        previousTime=modified;
                        previousBytes=bytes;
                        previous=new java.lang.ref.WeakReference<>(ready);
                    }
                    view.setImageBitmap(ready);
                    if (ready != null && sample != null) sample.accept(ready);
                });
            }
        });
    }

    void thumbnail(String path, ImageView view, Runnable failed) {
        int token=generation.getAsInt();
        view.setTag(path);
        worker.execute(()->{
            if(token!=generation.getAsInt())return;
            Bitmap sampled;
            try { sampled=WallpaperThumbnail.picture(owner,new File(path)); }
            catch(RuntimeException|OutOfMemoryError unavailable){sampled=null;}
            Bitmap result=sampled;
            owner.runOnUiThread(()->{
                if(!current(view,path,token)){
                    if(result!=null)result.recycle();
                    return;
                }
                if(result!=null)view.setImageBitmap(result);
                else failed.run();
            });
        });
    }

    private boolean current(ImageView view, String path, int token) {
        return token == generation.getAsInt() && !owner.isDestroyed() && !owner.isFinishing()
                && path.equals(view.getTag());
    }

    private void loadGif(String path, ImageView view, int token, Consumer<Bitmap> sample) {
        File file = new File(path);
        Drawable drawable;
        try {
            drawable = BackgroundLibrary.decodeGif(file);
        } catch (IOException | OutOfMemoryError unavailable) {
            return;
        }
        if (token != generation.getAsInt()) return;
        Bitmap still = sample == null ? null : AmbientControlGlass.gifSample(file);
        owner.runOnUiThread(() -> {
            try {
                if (!current(view, path, token)) return;
                view.setImageDrawable(drawable);
                if (drawable instanceof AnimatedImageDrawable) {
                    AnimatedImageDrawable gif = (AnimatedImageDrawable) drawable;
                    gif.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                    animations.add(gif);
                    if (resumed.getAsBoolean()) gif.start();
                }
                if (still != null) sample.accept(still);
            } finally {
                // The palette copies its pixels. The temporary sample is never bound to a view.
                if (still != null) still.recycle();
            }
        });
    }

    void pause() {
        for (Animatable animation : animations) animation.stop();
    }

    void resumeRetained() {
        for (Animatable animation : animations) animation.start();
    }

    void retireExcept(ImageView retained) {
        Drawable keep = retained == null ? null : retained.getDrawable();
        Iterator<Animatable> iterator = animations.iterator();
        while (iterator.hasNext()) {
            Animatable animation = iterator.next();
            if (animation == keep) continue;
            animation.stop();
            iterator.remove();
        }
    }
}
