package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class VideoWallpaperImportTest {
    @Test public void pickerRequestsLocalVideoAndCancellationPreservesSelection() throws Exception {
        ActivityController<HomeActivity> controller = Robolectric.buildActivity(HomeActivity.class).create().start().visible();
        try {
            HomeActivity activity = controller.get();
            java.lang.reflect.Method choose = HomeActivity.class.getDeclaredMethod("chooseVideoWallpaper");
            choose.setAccessible(true);
            choose.invoke(activity);
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertEquals("扫码上传", dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
            assertEquals("本地导入", dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getText().toString());
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            ShadowActivity.IntentForResult launch = Shadows.shadowOf(activity).getNextStartedActivityForResult();
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, launch.intent.getAction());
            assertEquals("video/*", launch.intent.getType());
            assertTrue(launch.intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false));
            activity.getSharedPreferences("home_scenes",0).edit().putString("uploaded_video","previous.mp4").commit();
            activity.onActivityResult(launch.requestCode, Activity.RESULT_CANCELED, null);
            assertEquals("previous.mp4", activity.getSharedPreferences("home_scenes",0).getString("uploaded_video",""));
        } finally {
            controller.stop().destroy();
        }
    }

    @Test public void confirmedDeletionRemovesOnlySelectedVideoAndRestoresStaticWallpaper() throws Exception {
        ActivityController<HomeActivity> controller = Robolectric.buildActivity(HomeActivity.class).create().start().visible();
        try {
            HomeActivity activity = controller.get();
            File folder = VideoWallpapers.directory(activity);
            File active = new File(folder,"active.mp4");
            File keep = new File(folder,"keep.mp4");
            assertTrue(active.createNewFile());
            assertTrue(keep.createNewFile());
            activity.getSharedPreferences("home_scenes",0).edit()
                    .putString("uploaded_video",active.getName()).putBoolean("aerial",true).commit();
            HomeWallpaperController wallpapers = org.robolectric.util.ReflectionHelpers.getField(activity, "wallpapers");
            wallpapers.chooseVideoToDelete();
            android.widget.ListView videos = ShadowAlertDialog.getLatestAlertDialog().getListView();
            int index = "active".equals(videos.getItemAtPosition(0)) ? 0 : 1;
            videos.performItemClick(null,index,index);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(active.exists());
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(active.exists());
            assertTrue(keep.exists());
            assertNull(VideoWallpapers.current(activity));
            assertFalse(activity.getSharedPreferences("home_scenes",0).getBoolean("aerial",true));
        } finally {
            controller.stop().destroy();
        }
    }

    @Test public void remoteDeletePreservesOtherVideoAndFallsBackWhenCurrentIsRemoved() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        File folder = VideoWallpapers.directory(app);
        File current = new File(folder,"current.mp4");
        File other = new File(folder,"other.mp4");
        assertTrue(current.createNewFile());
        assertTrue(other.createNewFile());
        android.content.SharedPreferences prefs = app.getSharedPreferences("home_scenes",0);
        prefs.edit().putString("uploaded_video",current.getName()).putBoolean("aerial",true).commit();
        org.json.JSONObject request = new org.json.JSONObject().put("action","delete");
        RemoteWallpapers.manage(app,request.put("id","video:other.mp4"));
        assertFalse(other.exists());
        assertEquals(current,VideoWallpapers.current(app));
        assertTrue(prefs.getBoolean("aerial",false));
        RemoteWallpapers.manage(app,request.put("id","video:current.mp4"));
        assertFalse(current.exists());
        assertFalse(prefs.getBoolean("aerial",true));
        assertFalse(prefs.contains("uploaded_video"));
    }

    @org.robolectric.annotation.Implements(android.media.MediaCodecList.class)
    public static class TestAvcCodecList {
        @org.robolectric.annotation.Implementation
        protected String findDecoderForFormat(android.media.MediaFormat format) {
            return "video/avc".equals(format.getString(android.media.MediaFormat.KEY_MIME)) ? "test.avc.decoder" : null;
        }
    }

    @Config(shadows = TestAvcCodecList.class)
    @Test public void supportedTrackIsCopiedAndDuplicateImportKeepsBothFiles() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        File folder = VideoWallpapers.directory(context);
        Uri uri = Uri.parse("content://wallpaper-test/clip");
        byte[] bytes = new byte[]{1, 4, 9};
        android.media.MediaFormat format = android.media.MediaFormat.createVideoFormat("video/avc", 640, 360);
        Shadows.shadowOf(context.getContentResolver()).registerInputStreamSupplier(uri, () -> {
            File[] pending = folder.listFiles((dir, name) -> name.endsWith(".tmp"));
            assertEquals(1, pending.length);
            org.robolectric.shadows.ShadowMediaExtractor.addTrack(
                    org.robolectric.shadows.util.DataSource.toDataSource(pending[0].getAbsolutePath()), format, bytes);
            return new ByteArrayInputStream(bytes);
        });
        VideoWallpapers.importDocument(context, uri);
        File first = VideoWallpapers.current(context);
        assertNotNull(first);
        VideoWallpapers.importDocument(context, uri);
        File second = VideoWallpapers.current(context);
        assertNotEquals(first, second);
        assertArrayEquals(bytes, java.nio.file.Files.readAllBytes(first.toPath()));
        assertArrayEquals(bytes, java.nio.file.Files.readAllBytes(second.toPath()));
        assertEquals(2, VideoWallpapers.list(context).length);
        assertTrue(context.getSharedPreferences("home_scenes",0).getBoolean("aerial",false));
    }

    @Test public void remoteSaveOnlyAndRetryKeepOneListedVideoAndThePreviousSelection() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        File directory = VideoWallpapers.directory(context);
        File previous = new File(directory,"previous.mp4");
        assertTrue(previous.createNewFile());
        context.getSharedPreferences("home_scenes",0).edit()
                .putString("uploaded_video",previous.getName()).putBoolean("aerial",false).commit();
        String uploadId = java.util.UUID.randomUUID().toString();
        File saved = VideoWallpapers.save(context, File.createTempFile("upload-",".tmp",directory),
                "旅行.MP4",uploadId,false);
        File retry = File.createTempFile("upload-",".tmp",directory);
        try {
            assertEquals(saved,VideoWallpapers.save(context,retry,"旅行.MP4",uploadId,false));
        } finally { retry.delete(); }
        assertEquals("旅行",VideoWallpapers.label(saved));
        assertEquals(2,VideoWallpapers.list(context).length);
        assertEquals(previous,VideoWallpapers.current(context));
        assertFalse(context.getSharedPreferences("home_scenes",0).getBoolean("aerial",true));
    }

    @Test public void unreadableVideoLeavesExistingFileAndSelectionUntouched() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        Uri uri = Uri.parse("content://wallpaper-test/invalid");
        Shadows.shadowOf(context.getContentResolver()).registerInputStream(uri, new ByteArrayInputStream(new byte[]{1,2,3}));
        File folder = VideoWallpapers.directory(context);
        File original = new File(folder, "previous.mp4");
        assertTrue(original.createNewFile());
        context.getSharedPreferences("home_scenes",0).edit().putString("uploaded_video",original.getName()).commit();
        assertThrows(IOException.class, () -> VideoWallpapers.importDocument(context, uri));
        assertEquals(original, VideoWallpapers.current(context));
        assertArrayEquals(new String[]{original.getName()}, folder.list());
    }

    @Test public void videoAndPictureLimitsIncludeExactBoundary() {
        for (boolean video : new boolean[]{true, false}) {
            int max = (video ? 1024 : 20) * 1024 * 1024;
            assertFalse(PhoneSetupServer.validWallpaperSize(0, video));
            assertFalse(PhoneSetupServer.validWallpaperSize(-1, video));
            assertTrue(PhoneSetupServer.validWallpaperSize(max, video));
            assertFalse(PhoneSetupServer.validWallpaperSize(max + 1, video));
        }
    }

    private File uploadFixture(String type, String codec, int width) throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        File file = File.createTempFile("wallpaper-", ".tmp", VideoWallpapers.directory(context));
        byte[] bytes = {1,2,3,4};
        java.nio.file.Files.write(file.toPath(),bytes);
        org.robolectric.shadows.util.DataSource source =
                org.robolectric.shadows.util.DataSource.toDataSource(file.getAbsolutePath());
        org.robolectric.shadows.ShadowMediaMetadataRetriever.addMetadata(source,
                android.media.MediaMetadataRetriever.METADATA_KEY_MIMETYPE,type);
        org.robolectric.shadows.ShadowMediaExtractor.addTrack(source,
                android.media.MediaFormat.createVideoFormat(codec,width,2160),bytes);
        return file;
    }

    @Config(shadows = TestAvcCodecList.class)
    @Test public void qrMovKeepsFormatAndRawDataWithoutReplacingMp4() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        File previous = new File(VideoWallpapers.directory(app),"1267_raw.mp4");
        assertTrue(previous.createNewFile());
        for (String title : new String[]{"1267_raw.mov","1267_raw.MOV"}) {
            VideoWallpapers.publish(app,uploadFixture("video/quicktime","video/avc",3840),title);
            File saved = VideoWallpapers.current(app);
            assertEquals(title.endsWith(".mov") ? "1267_raw.mov" : "1267_raw (2).mov", saved.getName());
            assertTrue(VideoWallpapers.dynamic(app));
            assertArrayEquals(new byte[]{1,2,3,4},java.nio.file.Files.readAllBytes(saved.toPath()));
        }
        assertEquals(3,VideoWallpapers.list(app).length);
        assertTrue(previous.exists());
    }

    @Config(shadows = TestAvcCodecList.class)
    @Test public void remoteMovSaveRetrySelectAndDelete() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        File old = new File(VideoWallpapers.directory(app),"previous.mp4");
        assertTrue(old.createNewFile());
        assertEquals(VideoWallpapers.Selection.CHANGED,VideoWallpapers.selectVideo(app,old));
        for (String type : new String[]{"video/quicktime","video/mp4","video/x-quicktime","video/mov"}) {
            String id = java.util.UUID.randomUUID().toString();
            File temp = uploadFixture(type,"video/avc",3840);
            VideoWallpapers.validateUploadedVideo(temp);
            File saved = VideoWallpapers.save(app,temp,"旅行.MOV",id,false);
            assertEquals("旅行 [yb-"+id+"].mov",saved.getName());
            assertEquals("旅行",VideoWallpapers.label(saved));
            File retry = uploadFixture(type,"video/avc",3840);
            assertEquals(saved,VideoWallpapers.save(app,retry,"旅行.MOV",id,false));
            assertTrue(retry.delete());
            assertEquals(old,VideoWallpapers.current(app));
            assertEquals(2,VideoWallpapers.list(app).length);
            assertEquals(VideoWallpapers.Selection.CHANGED,VideoWallpapers.selectVideo(app,saved));
            assertEquals(saved,VideoWallpapers.current(app));
            RemoteWallpapers.manage(app,new org.json.JSONObject().put("action","delete").put("id","video:"+saved.getName()));
            assertFalse(saved.exists());
            assertFalse(VideoWallpapers.dynamic(app));
            assertEquals(VideoWallpapers.Selection.CHANGED,VideoWallpapers.selectVideo(app,old));
        }
    }

    @Config(shadows = TestAvcCodecList.class)
    @Test public void rejectedMovTrackOrContainerKeepsSelectedWallpaper() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        File original = new File(VideoWallpapers.directory(app),"keep.mp4");
        assertTrue(original.createNewFile());
        VideoWallpapers.selectVideo(app,original);
        for (File file : new File[]{uploadFixture("video/webm","video/avc",3840),
                uploadFixture("video/quicktime","video/avc",4097),
                uploadFixture("video/quicktime","video/hevc",3840),
                uploadFixture("video/quicktime","audio/mp4a-latm",3840)}) {
            assertThrows(IOException.class, () -> VideoWallpapers.validateUploadedVideo(file));
            assertTrue(file.delete());
        }
        assertEquals(original,VideoWallpapers.current(app));
        assertArrayEquals(new File[]{original},VideoWallpapers.list(app));
    }
}
