package local.yueban.independent;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.Collections;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, qualifiers="zh-rCN-w400dp-h860dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class DefaultWallpaper266Test {
    private File selectUserPhoto(Context app) throws Exception {
        File file=new File(app.getFilesDir(),"user-photo.png");
        Bitmap photo=Bitmap.createBitmap(32,18,Bitmap.Config.ARGB_8888);
        photo.eraseColor(Color.BLUE);
        try(FileOutputStream output=new FileOutputStream(file)){
            assertTrue(photo.compress(Bitmap.CompressFormat.PNG,100,output));
        } finally {photo.recycle();}
        String path=file.getAbsolutePath();
        HomeStore store=new HomeStore(app);
        assertTrue(store.addPicture(Collections.singletonList(path),path,"我的图片","contain",true));
        assertEquals(path,store.background());
        return file;
    }

    private void assertRestored(Context app,File file,byte[] original) throws Exception {
        HomeStore store=new HomeStore(app);
        String path=file.getAbsolutePath();
        assertEquals("",store.background());
        assertFalse(VideoWallpapers.dynamic(app));
        assertEquals(Collections.singletonList(path),store.pictures());
        assertArrayEquals(original,Files.readAllBytes(file.toPath()));
        assertEquals("我的图片",store.pictureName(path));
        assertEquals("contain",store.pictureFit(path));
    }

    @Test public void freshInstallUsesFullHdArtAndVersionedCardCache(){
        Context app=RuntimeEnvironment.getApplication();
        HomeStore store=new HomeStore(app);
        assertTrue(AppleTvStyle.television(app));
        assertEquals("",store.background());
        Bitmap full=BitmapFactory.decodeResource(app.getResources(),R.drawable.coast_dawn);
        assertNotNull(full);
        try {
            assertEquals(1920,full.getWidth());
            assertEquals(1080,full.getHeight());
            MaterialWallpaper.Source source=new MaterialWallpaper.Source(app,store);
            assertEquals("coast:"+BuildConfig.VERSION_CODE,source.key);
            Bitmap card=source.picture(app,1920);
            assertNotNull(card);
            try {assertTrue(full.sameAs(card));} finally {card.recycle();}
        } finally {full.recycle();}
    }

    @Test public void appGalleryNamesAndRestoresBuiltInWithoutDeletingUserPhoto() throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        File file=selectUserPhoto(app);
        byte[] original=Files.readAllBytes(file.toPath());
        try(var controller=Robolectric.buildActivity(HomeActivity.class).setup().visible()){
            HomeActivity activity=controller.get();
            assertEquals(file.getAbsolutePath(),new HomeStore(app).background());
            Method go=HomeActivity.class.getDeclaredMethod("go",String.class);
            go.setAccessible(true);
            go.invoke(activity,"gallery");
            TextView reset=activity.getWindow().getDecorView().findViewWithTag("row:使用内置背景");
            assertNotNull(reset);
            assertTrue(reset.getText().toString().contains("云海初晴"));
            assertTrue(reset.performClick());
            assertRestored(app,file,original);
        }
    }

    @Test public void remoteKeepsCoastIdAndCanReselectSavedPhoto() throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        File file=selectUserPhoto(app);
        byte[] original=Files.readAllBytes(file.toPath());
        JSONObject panel=new JSONObject().put("panel","wallpaper-panel");
        RemoteHostPanel.handle(app,new JSONObject(panel.toString()).put("value","coast"));
        assertRestored(app,file,original);
        JSONArray options=RemoteHostPanel.handle(app,panel).getJSONArray("options");
        JSONObject builtIn=options.getJSONObject(0);
        assertEquals("coast",builtIn.getString("id"));
        assertEquals("云海初晴",builtIn.getString("label"));
        assertTrue(builtIn.getBoolean("selected"));
        assertTrue(builtIn.getString("thumbnail").startsWith("data:image/jpeg;base64,"));
        assertEquals(RemoteWallpapers.id(file),options.getJSONObject(1).getString("id"));
        RemoteHostPanel.handle(app,panel.put("value",RemoteWallpapers.id(file)));
        assertEquals(file.getAbsolutePath(),new HomeStore(app).background());
    }
}
