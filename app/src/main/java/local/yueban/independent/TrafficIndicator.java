package local.yueban.independent;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.TrafficStats;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import java.util.Locale;
import java.util.concurrent.ExecutorService;

/** Device-wide byte counters. The view owns at most one sample, never a service. */
final class TrafficIndicator extends View {
    static final String KEY="traffic_speed";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker;
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private int generation;
    private boolean running;
    private long time=-1,tx=-1,rx=-1;
    private String up="—",down="—";

    private final HomeActivity home;

    TrafficIndicator(HomeActivity context,ExecutorService worker,int color){
        super(context);
        home=context;
        this.worker=worker;
        setTag("top:traffic");
        setFocusable(false);
        ink.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        ink.setTextAlign(Paint.Align.RIGHT);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setColor(color);
        setContentDescription("实时网速");
    }

    void tint(int color){ink.setColor(color);invalidate();}

    static String rate(long before,long after,long millis){
        if(before<0 || after<before || millis<=0 || millis>5000)return "—";
        double value=(after-before)*1000.0/millis;
        String unit="B/s";
        if(value>=1024){value/=1024;unit="KB/s";}
        if(value>=1024){value/=1024;unit="MB/s";}
        if(value>=1024){value/=1024;unit="GB/s";}
        return (value>0 && value<10 && value!=Math.floor(value)
            ? String.format(Locale.ROOT,"%.1f",value) : Long.toString(Math.round(value)))+" "+unit;
    }

    void update(){
        boolean visible=isAttachedToWindow() && isShown() && getWindowVisibility()==VISIBLE;
        boolean active=visible && home.canSampleTraffic(this);
        if(!visible)clearReading();
        if(active==running)return;
        if(!active){stop();return;}
        running=true;
        sample();
    }

    private void stop(){
        running=false;
        generation++;
        main.removeCallbacks(tick);
        // Focus can return a frame after dismissal. Keep the last reading and
        // baseline across that handoff. rate() rejects gaps longer than 5 s.
    }

    private void clearReading(){
        if(time<0)return;
        time=tx=rx=-1;
        up=down="—";
        setContentDescription("实时网速");
        invalidate();
    }

    private final Runnable tick=this::sample;
    private void sample(){
        if(!running || worker.isShutdown())return;
        final int token=generation;
        worker.execute(()->{
            long sent,received;
            try{
                sent=TrafficStats.getTotalTxBytes();
                received=TrafficStats.getTotalRxBytes();
            }catch(RuntimeException unsupported){
                sent=received=-1;
            }
            final long now=SystemClock.elapsedRealtime(),out=sent,in=received;
            main.post(()->{
                if(!running || generation!=token)return;
                String nextUp=rate(tx,out,now-time),nextDown=rate(rx,in,now-time);
                time=now;tx=out;rx=in;
                if(!up.equals(nextUp)||!down.equals(nextDown)){
                    up=nextUp;down=nextDown;
                    setContentDescription("上传 "+up+"，下载 "+down);
                    invalidate();
                }
                main.postDelayed(tick,1000);
            });
        });
    }

    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();update();}
    @Override protected void onDetachedFromWindow(){stop();clearReading();super.onDetachedFromWindow();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);update();}
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);update();}
    @Override protected void onVisibilityChanged(View view,int visibility){
        super.onVisibilityChanged(view,visibility);
        if(worker!=null)update();
    }

    // Anchor the pair at the right edge, keeping navigation and the control fixed.
    static final float DOWNLOAD_END=186, ARROW_OFFSET=9, ARROW_HALF=4, GAP=12;
    static float uploadEnd(float downloadWidth){
        return DOWNLOAD_END-downloadWidth-ARROW_OFFSET-ARROW_HALF-GAP;
    }
    static final int WIDTH=196, COMPACT_WIDTH=152;
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float scale=Math.min(getWidth()/(float)WIDTH,getHeight()/44f);
        if(scale<=0)return;
        canvas.save();
        canvas.translate(getWidth()-WIDTH*scale,getHeight()/2f);
        canvas.scale(scale,scale);
        ink.setTextSize(14);
        ink.setStrokeWidth(1.6f);
        // Retain a gap even for 1024 MB/s and unusually wide fallback fonts.
        float widest=Math.max(ink.measureText(up),ink.measureText(down));
        if(widest>70)ink.setTextSize(14*70/widest);
        drawRate(canvas,uploadEnd(ink.measureText(down)),-1,up);
        drawRate(canvas,DOWNLOAD_END,1,down);
        canvas.restore();
    }

    private void drawRate(Canvas canvas,float end,int direction,String value){
        float x=end-ink.measureText(value)-ARROW_OFFSET;
        float tip=direction*5.5f;
        canvas.drawLine(x,-tip,x,tip,ink);
        canvas.drawLine(x-ARROW_HALF,tip-direction*4,x,tip,ink);
        canvas.drawLine(x+ARROW_HALF,tip-direction*4,x,tip,ink);
        canvas.drawText(value,end,-(ink.ascent()+ink.descent())/2,ink);
    }
}
