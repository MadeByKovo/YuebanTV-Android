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
}
