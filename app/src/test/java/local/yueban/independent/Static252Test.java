package local.yueban.independent;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35)
public class Static252Test {
    private Uri input(Context app,int width,int height,Bitmap.CompressFormat format) throws Exception {
        File file=File.createTempFile("static-", ".image",app.getCacheDir());
        Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.GREEN);
        try(FileOutputStream out=new FileOutputStream(file)){
            assertTrue(bitmap.compress(format,95,out));
        } finally { bitmap.recycle(); }
        return Uri.fromFile(file);
    }

    private void size(String path,int width,int height){
        Bitmap image=BitmapFactory.decodeFile(path);
        assertNotNull(image);
        try {
            assertEquals(width,image.getWidth());
            assertEquals(height,image.getHeight());
            assertTrue(Color.green(image.getPixel(width/2,height/2))>240);
        } finally { image.recycle(); }
    }

    @Test public void galleryKeepsSelectionAndSetupSelectsFullHdCopy() throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        HomeStore store=new HomeStore(app);
        BackgroundLibrary gallery=new BackgroundLibrary(app,store);
        Uri source=input(app,2560,1440,Bitmap.CompressFormat.PNG);
        store.background("previous");
        assertEquals(1,gallery.importPictures(Collections.singletonList(source)));
        assertEquals("previous",store.background());
        size(store.pictures().get(0),1920,1080);
        assertTrue(gallery.importAndSelect(source));
        assertEquals(store.pictures().get(1),store.background());
        size(store.background(),1920,1080);
        assertNotEquals(store.pictures().get(0),store.background());
    }

    @Test public void portraitJpegBeyondSecondSampleBoundaryRetainsAspectRatio() throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        HomeStore store=new HomeStore(app);
        assertTrue(new BackgroundLibrary(app,store).importAndSelect(input(app,2322,4128,Bitmap.CompressFormat.JPEG)));
        size(store.background(),1080,1920);
    }

    @Test public void smallPhotosStayNativeAndExistingUhdSampleIsRetained() throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        HomeStore store=new HomeStore(app);
        BackgroundLibrary gallery=new BackgroundLibrary(app,store);
        assertTrue(gallery.importAndSelect(input(app,641,359,Bitmap.CompressFormat.PNG)));
        size(store.background(),641,359);
        assertTrue(gallery.importAndSelect(input(app,3840,2160,Bitmap.CompressFormat.JPEG)));
        size(store.background(),1920,1080);
    }

    private void plan(int w,int h,int sample,int target){
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.outWidth=w; options.outHeight=h;
        BackgroundLibrary.planStill(options);
        assertEquals(sample,options.inSampleSize);
        assertEquals(target,options.inTargetDensity);
        assertEquals(target==0 ? 0 : Math.max(w,h),options.inDensity);
        assertFalse(options.inJustDecodeBounds);
    }

    @Test public void resolutionBoundariesRespectDecodeBudgetAndNoUpscaling(){
        plan(2048,1152,1,0);
        plan(2049,1152,1,1920);
        plan(3840,2160,2,0);
        plan(4096,2304,2,0);
        plan(4128,2322,2,3840);
        plan(8192,4608,4,0);
        plan(1,2560,2,0);
        plan(3000,3000,2,0);
        plan(2880,2880,1,1920);
        plan(2881,2880,2,0);
        plan(Integer.MAX_VALUE,Integer.MAX_VALUE,1048576,0);
    }

    @Test public void invalidAndCancelledImportsLeaveSelectionAlone() throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        HomeStore store=new HomeStore(app);
        store.background("previous");
        BackgroundLibrary gallery=new BackgroundLibrary(app,store);
        assertFalse(gallery.importAndSelect(Uri.fromFile(File.createTempFile("invalid",".jpg",app.getCacheDir()))));
        gallery.cancelImports();
        assertFalse(gallery.importAndSelect(input(app,2560,1440,Bitmap.CompressFormat.PNG)));
        assertEquals("previous",store.background());
        assertTrue(store.pictures().isEmpty());
    }
}
