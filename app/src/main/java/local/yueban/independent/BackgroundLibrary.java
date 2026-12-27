package local.yueban.independent;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import java.io.*;
import java.util.*;

final class BackgroundLibrary {
    static final int LIMIT=8;
    private final Context context;
    private final HomeStore store;
    // Local batches belong to one controller. Other importers have independent instances.
    // A provider can consume the worker interrupt while a document is open.
    private volatile boolean importsCancelled;
    void cancelImports() { importsCancelled = true; }
    BackgroundLibrary(Context context,HomeStore store) { this.context=context;this.store=store; }
    int importPictures(List<Uri> uris) { return importPictures(uris,false); }
    boolean importAndSelect(Uri uri) { return importPictures(Collections.singletonList(uri),true)==1; }
    private synchronized int importPictures(List<Uri> uris,boolean select) {
        int added=0;
        for(Uri uri:uris) {
            if(importsCancelled || store.pictures().size()>=LIMIT)break;
            File temporary=null;Bitmap bitmap=null;
            try {
                BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
                try(InputStream in=context.getContentResolver().openInputStream(uri)) {
                    if (importsCancelled) break;
                    BitmapFactory.decodeStream(in,null,options);
                }
                if (importsCancelled) break;
                if(options.outWidth<1 || options.outHeight<1)continue;
                if (android.os.Build.VERSION.SDK_INT >= 28 && "image/gif".equals(options.outMimeType)) {
                    File dir = new File(context.getFilesDir(), "backgrounds");
                    if (!dir.isDirectory() && !dir.mkdirs()) continue;
                    temporary = File.createTempFile("animation-", ".tmp", dir);
                    try (InputStream in = context.getContentResolver().openInputStream(uri);
                         OutputStream out = new FileOutputStream(temporary)) {
                        byte[] buffer = new byte[32768];
                        int count, total = 0;
                        while ((count = in.read(buffer)) != -1) {
                            if (importsCancelled) return added;
                            total += count;
                            if (total > 20 * 1024 * 1024) throw new IOException();
                            out.write(buffer, 0, count);
                        }
                    }
                    if (importsCancelled) break;
                    decodeGif(temporary);
                    if (importsCancelled) break;
                    File dest = new File(dir, UUID.randomUUID() + ".gif");
                    if (!temporary.renameTo(dest)) throw new IOException();
                    if(append(dest,select))added++;
                    continue;
                }
                bitmap=decodeStill(uri,options);
                if (importsCancelled) break;
                if(bitmap==null)continue;
                int orientation=ExifInterface.ORIENTATION_NORMAL;
                try(InputStream in=context.getContentResolver().openInputStream(uri)){orientation=new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL);}catch(IOException ignored){}
                if (importsCancelled) break;
                Bitmap upright=orient(bitmap,orientation);if(upright!=bitmap){bitmap.recycle();bitmap=upright;}
                File dir=new File(context.getFilesDir(),"backgrounds");if(!dir.isDirectory()&&!dir.mkdirs())continue;
                File dest=new File(dir,UUID.randomUUID()+".jpg");temporary=new File(dest+".tmp");
                try(OutputStream out=new FileOutputStream(temporary)) { if(!bitmap.compress(Bitmap.CompressFormat.JPEG,90,out))throw new IOException(); }
                if (importsCancelled) break;
                if(!temporary.renameTo(dest))throw new IOException();
                if(append(dest,select))added++;
            } catch(Exception|OutOfMemoryError ignored) { }
            finally { if(bitmap!=null)bitmap.recycle();if(temporary!=null)temporary.delete(); }
        }
        return added;
    }

    // Keep the original sample if it already covers Full HD. Otherwise decode one
    // step finer and downscale during decoding, without retaining a second bitmap.
    static void planStill(BitmapFactory.Options options) {
        int longest=Math.max(options.outWidth,options.outHeight);
        int sample=1;
        while(longest/sample>2048)sample*=2;
        options.inJustDecodeBounds=false;
        options.inSampleSize=sample;
        options.inDensity=options.inTargetDensity=0;
        if(sample==1 || longest/sample>=1920)return;
        int finer=sample/2;
        long width=(options.outWidth-1L+finer)/finer;
        long height=(options.outHeight-1L+finer)/finer;
        // Bound the intermediate decode, including odd dimensions and square photos.
        if(width*height>3840L*2160 || Math.min(width,height)<2)return;
        options.inSampleSize=finer;
        options.inScaled=true;
        options.inDensity=longest;
        options.inTargetDensity=1920*finer;
    }

    private Bitmap decodeStill(Uri uri,BitmapFactory.Options options) throws IOException {
        planStill(options);
        try(InputStream in=context.getContentResolver().openInputStream(uri)) {
            if(importsCancelled)return null;
            Bitmap image=BitmapFactory.decodeStream(in,null,options);
            if(image!=null || options.inTargetDensity==0)return image;
        } catch(OutOfMemoryError lowMemory) {
            if(options.inTargetDensity==0)throw lowMemory;
        }
        // A constrained decoder can still import at the previous bounded sample.
        if(importsCancelled)return null;
        BitmapFactory.Options fallback=new BitmapFactory.Options();
        fallback.inSampleSize=options.inSampleSize*2;
        try(InputStream in=context.getContentResolver().openInputStream(uri)) {
            return importsCancelled ? null : BitmapFactory.decodeStream(in,null,fallback);
        }
    }

    @android.annotation.TargetApi(28)
    static android.graphics.drawable.Drawable decodeGif(File file) throws IOException {
        return android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(file),
                (decoder, info, source) -> {
                    int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    if (longest > 2048) decoder.setTargetSampleSize((int)Math.ceil(longest / 2048.0));
                });
    }

    static Bitmap orient(Bitmap bitmap,int orientation){
        Matrix m=new Matrix();
        switch(orientation){
         case 2:m.setScale(-1,1);break;
         case 3:m.setRotate(180);break;
         case 4:m.setScale(1,-1);break;
         case 5:m.setRotate(90);m.postScale(-1,1);break;
         case 6:m.setRotate(90);break;
         case 7:m.setRotate(90);m.postScale(1,-1);break;
         case 8:m.setRotate(270);break;
         default:return bitmap;
        }
        return Bitmap.createBitmap(bitmap,0,0,bitmap.getWidth(),bitmap.getHeight(),m,true);
    }
    private boolean append(File file,boolean select) {
        synchronized(BackgroundLibrary.class) {
            List<String> files=store.pictures();
            // Recheck after waiting for concurrent gallery changes, before publication.
            if(importsCancelled || files.size()>=LIMIT){file.delete();return false;}
            files.add(file.getAbsolutePath());
            if(store.addLocalPicture(files,file.getAbsolutePath(),select))return true;
            if(!store.pictures().contains(file.getAbsolutePath()))file.delete();
            return false;
        }
    }
    enum Removal {
        DONE(""), MISSING("图片已不在图库，请刷新"),
        SAVE_FAILED("图库保存失败，未删除图片，请重试"),
        CLEANUP_FAILED("图片副本清理失败，已保留图库记录，请重试"),
        RESTORE_UNCONFIRMED("图片副本已保留，图库恢复未确认，请刷新检查");

        final String message;
        Removal(String message) { this.message=message; }
    }

    Removal remove(String path) {
        synchronized(BackgroundLibrary.class) {
            List<String> files=store.pictures();
            if(!files.remove(path))return Removal.MISSING;
            return store.removePicture(files,path,()->deleteCopy(new File(path)));
        }
    }

    private boolean deleteCopy(File file) {
        File root=new File(context.getFilesDir(),"backgrounds");
        // Legacy imports may reference an original. Remove only their gallery entry.
        if(!root.equals(file.getAbsoluteFile().getParentFile()))return true;
        try {
            if(java.nio.file.Files.isSymbolicLink(root.toPath())
                    || !root.getCanonicalFile().equals(file.getCanonicalFile().getParentFile()))return false;
            java.nio.file.Path path=file.toPath();
            if(java.nio.file.Files.notExists(path,java.nio.file.LinkOption.NOFOLLOW_LINKS))return true;
            if(!java.nio.file.Files.isRegularFile(path,java.nio.file.LinkOption.NOFOLLOW_LINKS))return false;
            java.nio.file.Files.deleteIfExists(path);
            return true;
        } catch(IOException | SecurityException e) {
            return false;
        }
    }
}
