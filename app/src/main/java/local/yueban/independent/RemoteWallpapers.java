package local.yueban.independent;

import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.media.ExifInterface;
import android.os.Build;
import android.net.Uri;
import java.io.*;
import java.net.URLDecoder;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import org.json.JSONObject;

/** Uses the desktop gallery for images sent by a paired controller. */
final class RemoteWallpapers {
    static final int MAX_BYTES = 20 * 1024 * 1024;
    private static final Semaphore DECODER = new Semaphore(1);

    static String id(File file) { return "picture:" + Uri.encode(file.getName()); }

    private static PhoneSetupConfig.InputError invalid(String message) {
        return new PhoneSetupConfig.InputError(message);
    }

    static void unlocked(Context app) throws PhoneSetupConfig.InputError {
        if (app.getSystemService(KeyguardManager.class).isDeviceLocked()) throw invalid("请先解锁主机");
    }

    private static String fit(String mode) throws PhoneSetupConfig.InputError {
        if (!"cover".equals(mode) && !"contain".equals(mode)) throw invalid("请选择图片显示方式");
        return mode;
    }

    static JSONObject manage(Context app, JSONObject input) throws Exception {
        unlocked(app);
        String id = input.getString("id"), action = input.getString("action");
        if (action.equals("delete") && id.startsWith("video:")) {
            for (File video : VideoWallpapers.list(app)) {
                if (!id.equals("video:" + video.getName())) continue;
                VideoWallpapers.Removal result = VideoWallpapers.remove(app, video);
                if (result == VideoWallpapers.Removal.MISSING) break;
                if (result == VideoWallpapers.Removal.FAILED) throw invalid("视频删除失败，请重试");
                app.getContentResolver().notifyChange(HomeProvider.ROOT,null);
                return new JSONObject().put("ok",true);
            }
            throw invalid("视频已不存在，请刷新");
        }
        HomeStore store = new HomeStore(app);
        synchronized (BackgroundLibrary.class) {
            File file = null;
            for (String path : store.pictures()) {
                if (id(new File(path)).equals(id)) { file = new File(path); break; }
            }
            if (action.equals("delete")) {
                if (file == null) throw invalid("只能删除图库中已添加的图片");
                BackgroundLibrary.Removal result=new BackgroundLibrary(app,store).remove(file.getAbsolutePath());
                if(result!=BackgroundLibrary.Removal.DONE)throw invalid(result.message);
            } else if (action.equals("apply")) {
                if (file == null && !id.equals("coast")) throw invalid("图片已不存在，请刷新");
                if (file != null && !file.isFile()) throw invalid("主机找不到这张图片");
                if(!store.usePicture(file==null?"":file.getAbsolutePath(),fit(input.getString("fit"))))
                    throw invalid("未能保存壁纸，请重试");
            } else throw invalid("未知的壁纸操作");
        }
        return new JSONObject().put("ok",true);
    }

    static String uploadId(Map<String,String> headers) throws PhoneSetupConfig.InputError {
        String uuid=headers.getOrDefault("x-wallpaper-id","");
        if (!uuid.matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")) throw invalid("上传标识无效");
        return uuid;
    }

    static boolean applyAfterUpload(Map<String,String> headers) throws PhoneSetupConfig.InputError {
        String apply=headers.get("x-wallpaper-apply");
        if (!"0".equals(apply) && !"1".equals(apply)) throw invalid("请选择上传后的操作");
        return "1".equals(apply);
    }

    static JSONObject upload(Context app, PhoneRemoteHost host, PhoneSetupServer server, String auth,
                             InputStream in, int length, Map<String,String> headers) throws Exception {
        unlocked(app);
        if (length<=0 || length>MAX_BYTES) throw invalid("请选择 20 MB 以内的图片");
        String uuid=uploadId(headers);
        String fit=fit(headers.get("x-wallpaper-fit"));
        boolean apply=applyAfterUpload(headers);
        String name=URLDecoder.decode(headers.getOrDefault("x-wallpaper-name","图片"),"UTF-8")
                .replaceAll("[\\p{Cntrl}/\\\\]"," ").trim();
        if(name.isEmpty()) name="图片";
        if(name.length()>120) name=name.substring(0,120);
        HomeStore store=new HomeStore(app);
        File dir=new File(app.getFilesDir(),"backgrounds");
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw invalid("无法创建图片目录");
        if(!DECODER.tryAcquire()) throw invalid("主机正在处理图片，请稍后重试");
        File raw=null, normalized=null;
        try {
            if(dir.getUsableSpace()<length+48L*1024*1024) throw invalid("主机存储空间不足");
            raw=File.createTempFile("wallpaper-",".upload",dir);
            try(OutputStream out=new FileOutputStream(raw)){
                byte[] buffer=new byte[32768];
                while(length>0){
                    int count=in.read(buffer,0,Math.min(length,buffer.length));
                    if(count<0)throw new EOFException();
                    out.write(buffer,0,count); length-=count;
                }
            }
            BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(raw.getPath(),bounds);
            int w=bounds.outWidth,h=bounds.outHeight;
            if(w<1||h<1||w>16384||h>16384||(long)w*h>64000000)throw invalid("无法识别图片或图片尺寸过大");
            boolean gif=Build.VERSION.SDK_INT>=28 && "image/gif".equals(bounds.outMimeType);
            File dest=new File(dir,uuid+(gif?".gif":".jpg"));
            JSONObject result=new JSONObject().put("ok",true).put("id",id(dest));
            synchronized(BackgroundLibrary.class){
                if(store.pictures().contains(dest.getAbsolutePath()) && dest.isFile())return result;
                if(store.pictures().size()>=BackgroundLibrary.LIMIT) throw invalid("图库已满，请先删除一张图片");
            }
            if(gif){
                BackgroundLibrary.decodeGif(raw);
                normalized=raw;
            }else{
                normalized=File.createTempFile("picture-",".tmp",dir);
                Bitmap bitmap;
                try { bitmap=decode(raw,w,h); }
                catch(IOException|OutOfMemoryError e){ throw invalid("无法解码图片，请重新选择或将 HEIC 导出为 JPEG"); }
                try(FileOutputStream out=new FileOutputStream(normalized)){
                    if(!bitmap.compress(Bitmap.CompressFormat.JPEG,94,out))throw invalid("无法保存图片");
                    out.getFD().sync();
                } finally { bitmap.recycle(); }
            }
            synchronized(host){
                if(!server.active() || !host.authorized(server,"/api/wallpaperUpload",auth))throw new SecurityException();
                unlocked(app);
                synchronized(BackgroundLibrary.class){
                    List<String> files=store.pictures();
                    if(files.size()>=BackgroundLibrary.LIMIT)throw invalid("图库已满，请先删除一张图片");
                    if(!normalized.renameTo(dest))throw invalid("无法写入图片");
                    files.add(dest.getAbsolutePath());
                    if(!store.addPicture(files,dest.getAbsolutePath(),name,fit,apply)){
                        if(!store.pictures().contains(dest.getAbsolutePath()))dest.delete();
                        throw invalid("无法保存图库信息");
                    }
                }
            }
            return result;
        } finally {
            if(raw!=null)raw.delete();
            if(normalized!=null)normalized.delete();
            DECODER.release();
        }
    }

    private static double scale(int w,int h) {
        return Math.min(1,Math.min(4096.0/Math.max(w,h),Math.sqrt(8847360.0/((long)w*h))));
    }

    private static Bitmap decode(File file,int w,int h) throws Exception {
        if(Build.VERSION.SDK_INT>=28)return decodeModern(file);
        double factor=scale(w,h);
        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=1;
        while(1.0/opts.inSampleSize>factor)opts.inSampleSize*=2;
        Bitmap image=BitmapFactory.decodeFile(file.getPath(),opts);
        if(image==null)throw new IOException();
        int orientation=ExifInterface.ORIENTATION_NORMAL;
        try{orientation=new ExifInterface(file.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION,orientation);}catch(IOException ignored){}
        Bitmap upright=BackgroundLibrary.orient(image,orientation);
        if(upright!=image)image.recycle();
        return upright;
    }

    @android.annotation.TargetApi(28)
    private static Bitmap decodeModern(File file) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file),(decoder,info,source)->{
            int w=info.getSize().getWidth(),h=info.getSize().getHeight();double factor=scale(w,h);
            if(factor<1)decoder.setTargetSize(Math.max(1,(int)(w*factor)),Math.max(1,(int)(h*factor)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }
}
