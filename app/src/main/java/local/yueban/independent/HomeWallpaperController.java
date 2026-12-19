package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Owns local wallpaper actions. HomeActivity keeps the actual surface and playback state. */
final class HomeWallpaperController {
    private static final int PICK_PICTURES = 10;
    private static final int PICK_VIDEO = 11;

    interface Listener {
        void videoChanged(boolean resetPlayback);
    }

    private final Activity activity;
    private final HomeStore store;
    private final BackgroundLibrary pictures;
    // A slow document provider must not hold up app scans or the other import queue.
    private final ExecutorService imageWorker = Executors.newSingleThreadExecutor();
    private final ExecutorService videoImports = Executors.newSingleThreadExecutor();
    private final Consumer<String> toast;
    private final Listener listener;
    private boolean importing;
    private boolean closed;

    HomeWallpaperController(Activity activity, HomeStore store,
                            Consumer<String> toast, Listener listener) {
        this.activity = activity;
        this.store = store;
        this.pictures = new BackgroundLibrary(activity, store);
        this.toast = toast;
        this.listener = listener;
    }

    void close() {
        closed = true;
        pictures.cancelImports();
        imageWorker.shutdownNow();
        videoImports.shutdownNow();
    }

    private boolean active() {
        return !closed && !activity.isDestroyed() && !activity.isFinishing();
    }

    boolean videoSelected() {
        return VideoWallpapers.dynamic(activity) && (VideoWallpapers.current(activity) != null
                || AerialWallpaper.selection(activity) != 2 || AerialWallpaper.hasBundledVideo(activity));
    }

    String summary(boolean playbackAllowed) {
        if (!videoSelected()) return store.background().isEmpty() ? "内置背景" : "固定图片";
        if (WallpaperMode.current(activity) == WallpaperMode.STILL) return "静态首帧";
        if (store.reduceMotion()) return "视频已暂停";
        return playbackAllowed ? "动态视频" : "横屏播放视频";
    }

    String videoLabel() {
        if (!VideoWallpapers.dynamic(activity)) return "选择已保存的视频或导入";
        File current = VideoWallpapers.current(activity);
        if (current != null) return VideoWallpapers.label(current);
        int index = AerialWallpaper.selection(activity);
        if (index == 2 && !AerialWallpaper.hasBundledVideo(activity)) return "静态背景（未选择视频）";
        return AerialWallpaper.NAMES[index];
    }

    void openUpload() {
        activity.startActivity(AmbientControlGlass.child(activity, new Intent(activity, WallpaperUploadActivity.class)));
    }

    void pickPictures() {
        if (importing) { toast.accept("图片正在导入，请稍候"); return; }
        if (store.pictures().size() >= BackgroundLibrary.LIMIT) {
            toast.accept("最多 8 张，请先删除不需要的图片");
            return;
        }
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { activity.startActivityForResult(pick, PICK_PICTURES); }
        catch (RuntimeException unavailable) { toast.accept("未找到图片选择器"); }
    }

    private void pickVideo() {
        try { activity.startActivityForResult(LocalMediaStore.videoPicker(), PICK_VIDEO); }
        catch (ActivityNotFoundException unavailable) { toast.accept("未找到视频选择器"); }
    }

    void handleResult(int request, int result, Intent data) {
        if (result != Activity.RESULT_OK || data == null || !active()) return;
        if (request == PICK_VIDEO) {
            if (data.getData() != null) importVideo(data.getData());
            return;
        }
        if (request != PICK_PICTURES || importing) return;
        List<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < Math.min(BackgroundLibrary.LIMIT, clip.getItemCount()); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null) uris.add(uri);
            }
        } else if (data.getData() != null) uris.add(data.getData());
        if (uris.isEmpty()) return;
        importing = true;
        imageWorker.execute(() -> {
            try {
                int added = pictures.importPictures(uris);
                activity.runOnUiThread(() -> finishPictureImport(added));
            } catch (RuntimeException failure) {
                activity.runOnUiThread(() -> finishPictureImport(0));
            }
        });
    }

    private void finishPictureImport(int added) {
        importing = false;
        if (active()) toast.accept(added > 0 ? "已添加 "+added+" 张图片" : "未能导入图片，请检查格式和剩余空间");
    }

    private void importVideo(Uri uri) {
        videoImports.execute(() -> {
            try {
                VideoWallpapers.importDocument(activity.getApplicationContext(), uri);
                activity.runOnUiThread(() -> {
                    if (!active()) return;
                    listener.videoChanged(true);
                    toast.accept("已导入并选用视频壁纸");
                });
            } catch (IOException | RuntimeException failure) {
                activity.runOnUiThread(() -> {
                    if (active()) toast.accept("导入失败，请检查视频格式、读取权限和剩余空间");
                });
            }
        });
    }

    void usePicture(String path) {
        if (!store.usePicture(path, null)) toast.accept("未能保存壁纸，请重试");
        else if (!path.isEmpty()) toast.accept("已设为首页背景");
    }

    void confirmPictureRemoval(String path, AlertDialog.Builder dialog) {
        dialog.setTitle("删除这张背景？").setMessage("手机原图不会删除。")
                .setNegativeButton("取消", null).setPositiveButton("删除", (d, which) -> {
                    if (!active()) return;
                    BackgroundLibrary.Removal result = pictures.remove(path);
                    if (result != BackgroundLibrary.Removal.DONE) toast.accept(result.message);
                    if (result == BackgroundLibrary.Removal.DONE || result == BackgroundLibrary.Removal.MISSING
                            || result == BackgroundLibrary.Removal.RESTORE_UNCONFIRMED) activity.onBackPressed();
                }).show();
    }

    void chooseMode() {
        WallpaperMode[] modes = WallpaperMode.values();
        String[] titles = new String[modes.length];
        for (int i=0; i<modes.length; i++) titles[i] = modes[i].label + " · " + modes[i].detail;
        SettingsUi.quickDialog(activity, true).setTitle("动态壁纸模式")
                .setSingleChoiceItems(titles, WallpaperMode.current(activity).ordinal(), (dialog,index) -> {
                    dialog.dismiss();
                    if (!active() || modes[index] == WallpaperMode.current(activity)) return;
                    modes[index].select(activity);
                    listener.videoChanged(true);
                    if (!videoSelected()) toast.accept("已保存，选择动态视频后生效");
                    else if (store.reduceMotion() && modes[index] != WallpaperMode.STILL)
                        toast.accept("关闭「减少动态效果」后可播放视频");
                }).setNegativeButton("返回", null).show();
    }

    void chooseVideo(boolean fromHub) {
        List<String> labels = new ArrayList<>();
        List<Supplier<VideoWallpapers.Selection>> choices = new ArrayList<>();
        File current = VideoWallpapers.current(activity);
        File[] files = VideoWallpapers.list(activity);
        int checked = -1;
        for (File file : files) {
            if (file.equals(current)) checked = labels.size();
            labels.add(VideoWallpapers.label(file));
            choices.add(() -> VideoWallpapers.selectVideo(activity, file));
        }
        for (int i = 0; i < AerialWallpaper.NAMES.length; i++) {
            if (!VideoWallpapers.sceneAvailable(activity, i)) continue;
            if (current == null && i == AerialWallpaper.selection(activity)) checked = labels.size();
            int index = i;
            labels.add(AerialWallpaper.NAMES[i]);
            choices.add(() -> VideoWallpapers.selectScene(activity, index));
        }
        if (!VideoWallpapers.dynamic(activity) || checked < 0) checked = labels.size();
        labels.add("使用静态壁纸");
        choices.add(() -> VideoWallpapers.selectStatic(activity));
        if (files.length > 0) labels.add("删除单个视频…");
        AlertDialog.Builder picker = SettingsUi.quickDialog(activity, true)
                .setTitle(fromHub ? "动态视频" : "首页壁纸")
                .setSingleChoiceItems(labels.toArray(new String[0]), checked, (dialog, index) -> {
                    dialog.dismiss();
                    if (!active()) return;
                    if (index == choices.size()) { chooseVideoToDelete(); return; }
                    // The checked row describes the original snapshot, not the live selection.
                    VideoWallpapers.Selection result = choices.get(index).get();
                    if (result == VideoWallpapers.Selection.MISSING) toast.accept("视频已不存在，请刷新");
                    else if (result == VideoWallpapers.Selection.CHANGED) listener.videoChanged(true);
                });
        if (!fromHub) picker.setPositiveButton("扫码上传", (dialog, which) -> openUpload());
        picker.setNeutralButton("本地导入", (dialog, which) -> pickVideo())
                .setNegativeButton("返回", null).show();
    }

    void chooseVideoToDelete() {
        File[] files = VideoWallpapers.list(activity);
        if (files.length == 0) { toast.accept("视频已不存在，请刷新"); return; }
        String[] names = new String[files.length];
        for (int i = 0; i < files.length; i++) names[i] = VideoWallpapers.label(files[i]);
        SettingsUi.quickDialog(activity, true).setTitle("选择要删除的视频").setItems(names, (list, index) ->
                SettingsUi.quickDialog(activity, true).setTitle("删除「" + names[index] + "」？")
                        .setMessage("将删除盒子保存的这段视频。如果正在使用它，首页将切换到静态壁纸。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("删除", (dialog, which) -> deleteVideo(files[index])).show())
                .setNegativeButton("返回", null).show();
    }

    private void deleteVideo(File file) {
        if (!active()) return;
        VideoWallpapers.Removal result = VideoWallpapers.remove(activity, file);
        if (result == VideoWallpapers.Removal.MISSING) { toast.accept("视频已不存在，请刷新"); return; }
        if (result == VideoWallpapers.Removal.FAILED) { toast.accept("删除失败，请重试"); return; }
        listener.videoChanged(result == VideoWallpapers.Removal.CURRENT);
        toast.accept("已删除视频");
    }
}
