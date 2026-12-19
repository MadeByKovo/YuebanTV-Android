package local.yueban.independent;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Size;
import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;
import java.nio.charset.StandardCharsets;

/** Quality is independent of the selected media. Only the local wallpaper renderer uses it. */
enum WallpaperMode {
    ORIGINAL("original", "原画模式", "按原分辨率播放，保留 4K 画质"),
    BALANCED("balanced", "均衡模式", "最高 1080P，首次使用时生成本地副本"),
    STILL("still", "节能模式", "仅显示视频首帧");

    private static final String KEY = "wallpaper_quality";
    final String id, label, detail;
    WallpaperMode(String id, String label, String detail) {
        this.id = id;
        this.label = label;
        this.detail = detail;
    }

    static WallpaperMode current(Context context) {
        String value = context.getSharedPreferences("home_scenes", 0).getString(KEY, "");
        for (WallpaperMode mode : values()) if (mode.id.equals(value)) return mode;
        return ORIGINAL;
    }

    void select(Context context) {
        context.getSharedPreferences("home_scenes", 0).edit().putString(KEY, id).apply();
    }

    static Size target(int w, int h) {
        if (w <= 0 || h <= 0) throw new IllegalArgumentException("Missing video size");
        double scale = Math.min(1920d / Math.max(w,h), 1080d / Math.min(w,h));
        if (scale >= 1) return new Size(w,h);
        // AVC encoders require even dimensions. Keep portrait and wide sources proportional.
        return new Size(Math.max(2, 2*(int)Math.round(w*scale/2)), Math.max(2, 2*(int)Math.round(h*scale/2)));
    }

    static String key(Uri uri) {
        String stamp = uri.toString();
        if ("file".equals(uri.getScheme())) {
            File file = new File(uri.getPath());
            stamp += ":" + file.length() + ":" + file.lastModified();
        } else stamp += ":" + BuildConfig.VERSION_CODE;
        return UUID.nameUUIDFromBytes(stamp.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "WallpaperPreview");
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    // Accessed only on WORK. A preview must never keep an activity or its bitmap alive.
    private static WeakReference<Bitmap> last = new WeakReference<>(null);
    private static String lastKey;

    private static Bitmap first(Context context, Uri uri, String key, Size size) throws IOException {
        Bitmap cached = last.get();
        if (key.equals(lastKey) && cached != null && !cached.isRecycled()) return cached;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, uri);
            Bitmap frame;
            if (Build.VERSION.SDK_INT >= 27) {
                frame = retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        size.getWidth(),size.getHeight());
            } else {
                frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (frame != null) {
                    Size fit = target(frame.getWidth(), frame.getHeight());
                    Bitmap scaled = Bitmap.createScaledBitmap(frame, fit.getWidth(), fit.getHeight(), true);
                    if (frame != scaled) frame.recycle();
                    frame = scaled;
                }
            }
            if (frame == null) throw new IOException("No first frame");
            lastKey = key;
            last = new WeakReference<>(frame);
            return frame;
        } finally { retriever.release(); }
    }

    // The player is never opened on a 4K source in balanced mode, including on failure.
    Future<?> prepare(Context context, Uri uri, BooleanSupplier active, Consumer<Bitmap> poster,
                      Consumer<Uri> play, Consumer<String> notify) {
        Handler main = new Handler(Looper.getMainLooper());
        return WORK.submit(() -> {
            boolean hasFrame = false;
            try {
                String token = key(uri);
                Size input = WallpaperTranscoder.dimensions(context, uri);
                Size size = target(input.getWidth(),input.getHeight());
                File dir = new File(context.getCacheDir(), "wallpaper-1080");
                File clip = new File(dir, token + ".mp4");
                if (this == BALANCED) {
                    if (input.equals(size)) {
                        main.post(() -> play.accept(uri));
                        return;
                    }
                    if (clip.isFile() && WallpaperTranscoder.valid(context,clip,size)) {
                        main.post(() -> play.accept(Uri.fromFile(clip)));
                        return;
                    }
                }
                Bitmap frame = first(context,uri,token,size);
                hasFrame = true;
                main.post(() -> poster.accept(frame));
                if (this == STILL || !active.getAsBoolean()) return;
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cache unavailable");
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) {
                    if (f.getName().matches("[0-9a-f-]{36}\\.mp4|working\\.tmp")) f.delete();
                }
                File temp = new File(dir,"working.tmp");
                try {
                    main.post(() -> notify.accept("正在生成 1080P 壁纸，完成后自动播放"));
                    WallpaperTranscoder.convert(context,uri,temp,size,active);
                    if (!active.getAsBoolean() || !token.equals(key(uri))) return;
                    if (!WallpaperTranscoder.valid(context,temp,size) || !temp.renameTo(clip))
                        throw new IOException("Incomplete wallpaper");
                    main.post(() -> play.accept(Uri.fromFile(clip)));
                } finally { if (temp.exists()) temp.delete(); }
            } catch (IOException | RuntimeException | OutOfMemoryError failed) {
                if (!active.getAsBoolean()) return;
                android.util.Log.w("WallpaperMode","Preparation failed: " + failed.getClass().getSimpleName());
                String message = hasFrame ? "无法生成 1080P 壁纸，暂时显示首帧" : "无法读取视频，暂时显示原背景";
                main.post(() -> notify.accept(message));
            }
        });
    }
}
