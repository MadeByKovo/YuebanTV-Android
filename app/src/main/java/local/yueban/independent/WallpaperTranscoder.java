package local.yueban.independent;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.opengl.*;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Size;
import android.view.Surface;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import static android.opengl.EGL14.*;
import static android.opengl.GLES20.*;

/** One local, silent AVC proxy. No audio, networking or changes to the selected file. */
final class WallpaperTranscoder {
    private static final int BITRATE = 6000000;
    private static final long RESERVE = 96L << 20;
    private static final int EOS = MediaCodec.BUFFER_FLAG_END_OF_STREAM;

    private static MediaFormat track(MediaExtractor input, Context c, Uri uri) throws IOException {
        input.setDataSource(c, uri, null);
        for (int i=0; i<input.getTrackCount(); i++) {
            MediaFormat format = input.getTrackFormat(i);
            if (format.getString(MediaFormat.KEY_MIME).startsWith("video/")) {
                input.selectTrack(i);
                return format;
            }
        }
        throw new IOException("No video track");
    }

    static Size dimensions(Context c, Uri uri) throws IOException {
        MediaExtractor input = new MediaExtractor();
        try {
            MediaFormat f = track(input,c,uri);
            return new Size(f.getInteger(MediaFormat.KEY_WIDTH), f.getInteger(MediaFormat.KEY_HEIGHT));
        } finally { input.release(); }
    }

    static boolean valid(Context c, File clip, Size size) {
        try { return clip.length()>0 && size.equals(dimensions(c,Uri.fromFile(clip))); }
        catch (IOException | RuntimeException invalid) { return false; }
    }

    static void convert(Context c, Uri uri, File file, Size size, BooleanSupplier active) throws IOException {
        MediaExtractor input = new MediaExtractor();
        MediaCodec decoder = null, encoder = null;
        MediaMuxer mux = null;
        try (Scaler scaler = new Scaler()) {
            MediaFormat source = track(input,c,uri);
            long seconds = source.containsKey(MediaFormat.KEY_DURATION)
                    ? source.getLong(MediaFormat.KEY_DURATION)/1000000L : 0;
            if (file.getParentFile().getUsableSpace() < RESERVE + (seconds+1)*(BITRATE/8L))
                throw new IOException("Insufficient space");
            int rotation = source.containsKey(MediaFormat.KEY_ROTATION)
                    ? source.getInteger(MediaFormat.KEY_ROTATION) : 0;
            source.setInteger(MediaFormat.KEY_ROTATION,0);
            int fps = source.containsKey(MediaFormat.KEY_FRAME_RATE)
                    ? Math.max(1,Math.min(30,source.getInteger(MediaFormat.KEY_FRAME_RATE))) : 30;
            MediaFormat dest = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC,
                    size.getWidth(),size.getHeight());
            dest.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            dest.setInteger(MediaFormat.KEY_BIT_RATE,BITRATE);
            dest.setInteger(MediaFormat.KEY_FRAME_RATE,fps);
            dest.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,2);
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            encoder.configure(dest,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
            scaler.open(encoder.createInputSurface(),size);
            encoder.start();
            decoder = MediaCodec.createDecoderByType(source.getString(MediaFormat.KEY_MIME));
            decoder.configure(source,scaler.input,null,0);
            decoder.start();
            mux = new MediaMuxer(file.getPath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            if (rotation != 0) mux.setOrientationHint(rotation);
            pump(input,decoder,encoder,mux,active,file,scaler);
            mux.stop();
        } finally {
            try { if (decoder!=null) decoder.release(); }
            finally {
                try { if (encoder!=null) encoder.release(); }
                finally {
                    try { if (mux!=null) mux.release(); }
                    finally { input.release(); }
                }
            }
        }
    }

    private static void pump(MediaExtractor input, MediaCodec decoder, MediaCodec encoder,
                             MediaMuxer mux, BooleanSupplier active, File file, Scaler scaler) throws IOException {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean readEnd=false, decodeEnd=false;
        long first=-1, last=-1, progress=SystemClock.elapsedRealtime();
        int track=-1, written=0;
        while (active.getAsBoolean()) {
            if (SystemClock.elapsedRealtime()-progress>10000) throw new IOException("Codec stalled");
            if (!readEnd) {
                int index=decoder.dequeueInputBuffer(1000);
                if (index>=0) {
                    int n=input.readSampleData(decoder.getInputBuffer(index),0);
                    readEnd=n<0;
                    decoder.queueInputBuffer(index,0,Math.max(0,n),readEnd?0:input.getSampleTime(),readEnd?EOS:0);
                    if (!readEnd) input.advance();
                }
            }
            // Drain before rendering so the encoder never waits on a full output queue.
            int encoded=encoder.dequeueOutputBuffer(info,decodeEnd?10000:0);
            if (encoded==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track=mux.addTrack(encoder.getOutputFormat());
                mux.start();
            } else if (encoded>=0) {
                if (info.size>0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0) {
                    if ((written++ % 60)==0 && file.getParentFile().getUsableSpace()<RESERVE)
                        throw new IOException("Cache full");
                    mux.writeSampleData(track,encoder.getOutputBuffer(encoded),info);
                    progress=SystemClock.elapsedRealtime();
                }
                encoder.releaseOutputBuffer(encoded,false);
                if ((info.flags & EOS)!=0) {
                    if (written==0) throw new IOException("No encoded samples");
                    return;
                }
                continue;
            }
            if (decodeEnd) continue;
            int decoded=decoder.dequeueOutputBuffer(info,3000);
            if (decoded<0) continue;
            decodeEnd=(info.flags & EOS)!=0;
            long pts=info.presentationTimeUs;
            boolean render=info.size>0 && (last<0 || pts-last>=33000);
            decoder.releaseOutputBuffer(decoded,render);
            if (render) {
                if (first<0) first=pts;
                scaler.draw(pts-first);
                last=pts;
            }
            if (decodeEnd) encoder.signalEndOfInputStream();
        }
        throw new IOException("Wallpaper no longer active");
    }

    // Scale the external texture directly into the smaller encoder surface. No 4K CPU readback.
    private static final class Scaler implements AutoCloseable {
        private EGLDisplay display=EGL_NO_DISPLAY;
        private EGLContext context=EGL_NO_CONTEXT;
        private EGLSurface window=EGL_NO_SURFACE;
        private Surface output,input;
        private SurfaceTexture texture;
        private final Semaphore ready=new Semaphore(0);
        private final float[] matrix=new float[16];
        private int transform;
        private FloatBuffer vertices;

        private static void require(boolean ok) throws IOException {
            if (!ok) throw new IOException("Wallpaper renderer unavailable");
        }

        private static int shader(int type,String text) throws IOException {
            int shader=glCreateShader(type);
            glShaderSource(shader,text);
            glCompileShader(shader);
            int[] status=new int[1];
            glGetShaderiv(shader,GL_COMPILE_STATUS,status,0);
            require(status[0]==GL_TRUE);
            return shader;
        }

        void open(Surface output,Size size) throws IOException {
            this.output=output;
            display=eglGetDisplay(EGL_DEFAULT_DISPLAY);
            require(eglInitialize(display,null,0,null,0));
            int[] attrs={EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_RENDERABLE_TYPE,
                    EGL_OPENGL_ES2_BIT,EGL_SURFACE_TYPE,EGL_WINDOW_BIT,0x3142,1,EGL_NONE}; // EGL_RECORDABLE_ANDROID
            EGLConfig[] configs=new EGLConfig[1];
            int[] count=new int[1];
            require(eglChooseConfig(display,attrs,0,configs,0,1,count,0) && count[0]>0);
            context=eglCreateContext(display,configs[0],EGL_NO_CONTEXT,new int[]{EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE},0);
            window=eglCreateWindowSurface(display,configs[0],output,new int[]{EGL_NONE},0);
            require(eglMakeCurrent(display,window,window,context));
            int program=glCreateProgram();
            glAttachShader(program,shader(GL_VERTEX_SHADER,"attribute vec2 p; uniform mat4 m; varying vec2 uv;"+
                    "void main(){gl_Position=vec4(p,0.,1.);uv=(m*vec4(p*.5+.5,0.,1.)).xy;}"));
            glAttachShader(program,shader(GL_FRAGMENT_SHADER,"#extension GL_OES_EGL_image_external : require\n"+
                    "precision mediump float; varying vec2 uv; uniform samplerExternalOES s;"+
                    "void main(){gl_FragColor=texture2D(s,uv);}"));
            glLinkProgram(program);
            glGetProgramiv(program,GL_LINK_STATUS,count,0);
            require(count[0]==GL_TRUE);
            glUseProgram(program);
            transform=glGetUniformLocation(program,"m");
            int pos=glGetAttribLocation(program,"p");
            vertices=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
            vertices.put(new float[]{-1,-1,1,-1,-1,1,1,1}).rewind();
            glEnableVertexAttribArray(pos);
            glVertexAttribPointer(pos,2,GL_FLOAT,false,0,vertices);
            glViewport(0,0,size.getWidth(),size.getHeight());
            glGenTextures(1,count,0);
            int external=GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
            glBindTexture(external,count[0]);
            glTexParameteri(external,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
            glTexParameteri(external,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
            glTexParameteri(external,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
            glTexParameteri(external,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
            require(glGetError()==GL_NO_ERROR);
            texture=new SurfaceTexture(count[0]);
            texture.setOnFrameAvailableListener(t -> ready.release(),new Handler(Looper.getMainLooper()));
            input=new Surface(texture);
        }

        void draw(long timeUs) throws IOException {
            try { require(ready.tryAcquire(2500, TimeUnit.MILLISECONDS)); }
            catch (InterruptedException e) { throw new IOException("Interrupted",e); }
            texture.updateTexImage();
            texture.getTransformMatrix(matrix);
            glUniformMatrix4fv(transform,1,false,matrix,0);
            glDrawArrays(GL_TRIANGLE_STRIP,0,4);
            require(glGetError()==GL_NO_ERROR && EGLExt.eglPresentationTimeANDROID(display,window,timeUs*1000)
                    && eglSwapBuffers(display,window));
        }

        @Override public void close() {
            if (input!=null) input.release();
            if (texture!=null) texture.release();
            if (display!=EGL_NO_DISPLAY) {
                eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);
                if (window!=EGL_NO_SURFACE) eglDestroySurface(display,window);
                if (context!=EGL_NO_CONTEXT) eglDestroyContext(display,context);
                eglReleaseThread();
                eglTerminate(display);
            }
            if (output!=null) output.release();
        }
    }
}
