package local.yueban.independent;

import android.content.Context;
import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.FileOutputStream;
import android.content.SharedPreferences;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Environment;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;

final class VideoWallpapers {
    static final int MAX_BYTES = 1024 * 1024 * 1024;

    private static boolean isVideoFile(File file) {
        String name = file.getName().toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(".mp4") || name.endsWith(".mov");
    }

    static File directory(Context c) throws IOException {
        File movies = c.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
        if (movies == null) throw new IOException("视频存储不可用");
        File directory = new File(movies,"wallpapers");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("无法创建视频目录");
        return directory;
    }

    static File[] list(Context c) {
        File[] files = null;
        try { files = directory(c).listFiles(f -> f.isFile() && isVideoFile(f)); }
        catch (IOException ignored) {}
        if (files == null) return new File[0];
        Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
        return files;
    }

    static File current(Context c) {
        String name = scenes(c).getString("uploaded_video","");
        if (name.isEmpty() || !new File(name).getName().equals(name)) return null;
        try {
            File file = new File(directory(c),name);
            return file.isFile() ? file : null;
        } catch (IOException e) { return null; }
    }

    enum Selection { CHANGED, UNCHANGED, MISSING }
    enum Removal { CURRENT, OTHER, MISSING, FAILED }

    private static SharedPreferences scenes(Context context) {
        return context.getSharedPreferences("home_scenes", 0);
    }

    static boolean dynamic(Context context) {
        return scenes(context).getBoolean("aerial", true);
    }

    static boolean sceneAvailable(Context context, int index) {
        if (index < 0 || index >= AerialWallpaper.NAMES.length) return false;
        if (index == 2) return AerialWallpaper.hasBundledVideo(context);
        File file = AerialWallpaper.file(context, index);
        return file != null && file.isFile();
    }

    private static boolean available(Context context, File video) {
        try {
            return isVideoFile(video) && directory(context).equals(video.getParentFile())
                    && video.isFile();
        } catch (IOException unavailable) { return false; }
    }

    private static void activate(Context context, File video) {
        scenes(context).edit().putString("uploaded_video", video.getName()).putBoolean("aerial", true).apply();
    }

    // A picker can stay open while another controller changes the active source.
    // Check the live file and mode under the same lock used for uploads and removal.
    static synchronized Selection selectVideo(Context context, File video) {
        if (!available(context, video)) return Selection.MISSING;
        if (dynamic(context) && video.equals(current(context))) return Selection.UNCHANGED;
        activate(context, video);
        return Selection.CHANGED;
    }

    static synchronized Selection selectScene(Context context, int index) {
        if (!sceneAvailable(context, index)) return Selection.MISSING;
        if (dynamic(context) && current(context) == null && AerialWallpaper.selection(context) == index)
            return Selection.UNCHANGED;
        scenes(context).edit().remove("uploaded_video").putInt("video_scene", index)
                .putBoolean("aerial", true).apply();
        return Selection.CHANGED;
    }

    static synchronized Selection selectStatic(Context context) {
        if (!dynamic(context)) return Selection.UNCHANGED;
        scenes(context).edit().putBoolean("aerial", false).apply();
        return Selection.CHANGED;
    }

    static synchronized Removal remove(Context context, File video) {
        if (!available(context, video)) return Removal.MISSING;
        boolean selected = video.equals(current(context));
        if (!video.delete()) return Removal.FAILED;
        if (!selected) return Removal.OTHER;
        scenes(context).edit().remove("uploaded_video").putBoolean("aerial", false).apply();
        return Removal.CURRENT;
    }

    static String label(File file) {
        String name = file.getName();
        return name.substring(0,name.length()-4).replaceFirst(" \\[yb-[a-f0-9-]{36}\\]$","");
    }

    static void importDocument(Context context, Uri uri) throws IOException {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) throw new IOException("请选择本地视频文件");
        ContentResolver resolver = context.getContentResolver();
        String name = "动态壁纸";
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) name = cursor.getString(0);
        }
        File directory = directory(context);
        long limit = Math.min(MAX_BYTES, directory.getUsableSpace() - 32L * 1024 * 1024);
        File temp = File.createTempFile("wallpaper-", ".tmp", directory);
        try {
            try (InputStream input = resolver.openInputStream(uri); OutputStream output = new FileOutputStream(temp)) {
                if (input == null) throw new IOException("无法读取视频");
                byte[] buffer = new byte[65536];
                long copied = 0;
                int size;
                while ((size = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("视频导入已中止");
                    copied += size;
                    if (copied > limit) throw new IOException("视频超过 1 GB 或可用空间不足");
                    output.write(buffer, 0, size);
                }
            }
            publish(context, temp, name);
        } finally {
            if (temp.exists()) temp.delete();
        }
    }

    static void publish(Context c, File temp, String title) throws IOException {
        validate(temp);
        save(c,temp,title,null,true);
    }

    static void validateUploadedVideo(File temp) throws IOException {
        android.media.MediaMetadataRetriever reader = new android.media.MediaMetadataRetriever();
        try {
            reader.setDataSource(temp.getAbsolutePath());
            String container = reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_MIMETYPE);
            if (!"video/mp4".equalsIgnoreCase(container) && !"video/quicktime".equalsIgnoreCase(container)
                    && !"video/x-quicktime".equalsIgnoreCase(container) && !"video/mov".equalsIgnoreCase(container))
                throw new IOException("请选择 MP4 或 MOV 视频");
        } catch (RuntimeException invalid) {
            throw new IOException("无法识别 MP4 或 MOV 视频",invalid);
        } finally {
            reader.release();
        }
        validate(temp);
    }

    private static void validate(File temp) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        boolean supported = false;
        try {
            extractor.setDataSource(temp.getAbsolutePath());
            for (int i=0;i<extractor.getTrackCount();i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (!"video/avc".equals(mime) && !"video/hevc".equals(mime) && !"video/av01".equals(mime)) continue;
                int w = format.getInteger(MediaFormat.KEY_WIDTH), h = format.getInteger(MediaFormat.KEY_HEIGHT);
                supported = w>0 && h>0 && Math.max(w,h)<=4096 && Math.min(w,h)<=2160 && new android.media.MediaCodecList(
                        android.media.MediaCodecList.REGULAR_CODECS).findDecoderForFormat(format)!=null;
                if (supported) break;
            }
        } catch (RuntimeException e) { throw new IOException("无法识别视频"); }
        finally { extractor.release(); }
        if (!supported) throw new IOException("请选择最高 4K 的 H.264、HEVC 或 AV1 视频");
    }

    static synchronized File save(Context c, File temp, String title, String uploadId, boolean apply) throws IOException {
        String extension = title.toLowerCase(java.util.Locale.ROOT).endsWith(".mov") ? ".mov" : ".mp4";
        title = title.replaceAll("(?i)\\.(mp4|mov)$","").replaceAll("[^\\p{L}\\p{N} ._-]","_").trim();
        if (title.isEmpty()) title="动态壁纸";
        title=title.substring(0,Math.min(48,title.length()));
        File directory=temp.getParentFile(), dest=new File(directory,title+extension);
        if (uploadId == null) {
            for (int i=2;dest.exists();i++) dest=new File(directory,title+" ("+i+")"+extension);
        } else {
            dest=new File(directory,title+" [yb-"+uploadId+"]"+extension);
            if(dest.isFile()) return dest;
        }
        if (!temp.renameTo(dest)) throw new IOException("视频保存失败");
        if (apply) activate(c, dest);
        return dest;
    }
}
