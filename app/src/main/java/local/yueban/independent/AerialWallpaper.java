package local.yueban.independent;

import android.content.Context;
import android.graphics.Matrix;
import android.net.Uri;
import android.view.TextureView;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

/** Silent landscape backdrop. The existing image remains visible until the first frame. */
final class AerialWallpaper extends TextureView {
    private ExoPlayer player;
    private long position;
    private boolean failed;
    private boolean playbackActive = true;
    private boolean frameReady;
    private boolean frameVisible = true;

    void setPlaybackActive(boolean active) {
        playbackActive = active;
        if (player != null) player.setPlayWhenReady(active);
    }

    void setFrameVisible(boolean visible) {
        frameVisible = visible;
        setAlpha(frameReady && frameVisible ? 1f : 0f);
    }

    private float aspect = 16f/9f;
    private void crop(int width,int height) {
        if (width<=0 || height<=0) return;
        float ratio=aspect*height/width;
        Matrix m=new Matrix();
        m.setScale(Math.max(1f,ratio),Math.max(1f,1f/ratio),width/2f,height/2f);
        setTransform(m);
    }

    AerialWallpaper(Context context, long position) {
        super(context);
        this.position = position;
        setAlpha(0f);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    static final String[] NAMES = {"雨日和室 · 4K","香港航拍","内置原创航拍"};
    static java.io.File file(Context context, int index) {
        java.io.File directory = context.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES);
        if (directory == null || index < 0 || index > 1) return null;
        return new java.io.File(directory, index == 0 ? "anime-rain.mp4" : "hong-kong.mp4");
    }

    static boolean hasBundledVideo(Context context) {
        return bundledResource(context) != 0;
    }

    private static int bundledResource(Context context) {
        return context.getResources().getIdentifier("aerial_original", "raw", context.getPackageName());
    }

    static int selection(Context context) {
        android.content.SharedPreferences prefs = context.getSharedPreferences("home_scenes",0);
        int selected = prefs.getInt("video_scene", prefs.getBoolean("hong_kong",true) ? 0 : 2);
        for (int i = Math.max(0,selected); i < 2; i++) {
            java.io.File video = file(context,i);
            if (video != null && video.isFile()) return i;
        }
        return 2;
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (width <= height || height <= 0) {
            stop();
            return;
        }
        crop(width,height);
        if (player != null || failed) return;
        java.io.File video = VideoWallpapers.current(getContext());
        if (video == null) video = file(getContext(), selection(getContext()));
        Uri source;
        if (video != null) {
            source = Uri.fromFile(video);
        } else {
            int resource = bundledResource(getContext());
            if (resource == 0) return;
            source = Uri.parse("android.resource://" + getContext().getPackageName() + "/" + resource);
        }
        player = new ExoPlayer.Builder(getContext()).build();
        player.setVolume(0f);
        player.setVideoTextureView(this);
        player.setRepeatMode(Player.REPEAT_MODE_ONE);
        player.addListener(new Player.Listener() {
            @Override public void onVideoSizeChanged(androidx.media3.common.VideoSize size) {
                if (size.width>0 && size.height>0) {
                    aspect=(float)size.width*size.pixelWidthHeightRatio/size.height;
                    crop(getWidth(),getHeight());
                }
            }
            @Override public void onRenderedFirstFrame() {
                frameReady = true;
                setFrameVisible(frameVisible);
            }
            @Override public void onPlayerError(PlaybackException error) {
                failed = true;
                stop();
            }
        });
        player.setMediaItem(MediaItem.fromUri(source), position);
        player.prepare();
        player.setPlayWhenReady(playbackActive);
    }

    android.graphics.Bitmap preview() {
        if (!isAvailable() || getAlpha() == 0f || getHeight() == 0) return null;
        int width = Math.min(1280, getWidth());
        return width > 0 ? getBitmap(width, Math.max(1, Math.round((float) width * getHeight() / getWidth()))) : null;
    }

    android.graphics.Bitmap controlFrame() {
        return isAvailable() && getAlpha() > 0f ? getBitmap(16, 9) : null;
    }

    long stop() {
        animate().cancel();
        frameReady = false;
        setFrameVisible(frameVisible);
        if (player != null) {
            position = player.getCurrentPosition();
            player.release();
            player = null;
        }
        return position;
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}
