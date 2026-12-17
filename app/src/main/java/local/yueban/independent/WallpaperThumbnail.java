package local.yueban.independent;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.util.Base64;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.File;

final class WallpaperThumbnail {
    private static final LruCache<String,String> cache = new LruCache<>(48);
    static String read(Context context, File file, boolean video) {
        // API 26 has no scaled video extraction. Keep the selectable label and
        // avoid decoding an entire 4K frame just to populate a remote thumbnail.
        if(video && android.os.Build.VERSION.SDK_INT<27)return null;
        String key=(file==null?"resource":file.getAbsolutePath()+":"+file.lastModified())+":"+video;
        String hit=cache.get(key);
        if(hit!=null) return hit;
        try {
            Bitmap bitmap;
            if(video) {
                MediaMetadataRetriever reader=new MediaMetadataRetriever();
                try {
                    if(file!=null) reader.setDataSource(file.getAbsolutePath());
                    else reader.setDataSource(context,Uri.parse("android.resource://"+context.getPackageName()+"/raw/aerial_original"));
                    bitmap=reader.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,192,108);
                } finally { reader.release(); }
            } else {
                bitmap=picture(context,file);
            }
            if(bitmap==null)return null;
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try { bitmap.compress(Bitmap.CompressFormat.JPEG,72,out); } finally { bitmap.recycle(); }
            String uri="data:image/jpeg;base64,"+Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP);
            cache.put(key,uri);
            return uri;
        } catch(Exception unreadable) { return null; }
    }
    // A still frame is sufficient for the gallery, including animated GIFs.
    static Bitmap picture(Context context, File file) {
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inJustDecodeBounds=true;
        decode(context,file,opts);
        int longest=Math.max(opts.outWidth,opts.outHeight);
        while(longest/Math.max(1,opts.inSampleSize)>384)
            opts.inSampleSize=Math.max(1,opts.inSampleSize)*2;
        opts.inJustDecodeBounds=false;
        return decode(context,file,opts);
    }
    private static Bitmap decode(Context context, File file, BitmapFactory.Options options) {
        return file==null?BitmapFactory.decodeResource(context.getResources(),R.drawable.coast_dawn,options)
                :BitmapFactory.decodeFile(file.getAbsolutePath(),options);
    }
}
