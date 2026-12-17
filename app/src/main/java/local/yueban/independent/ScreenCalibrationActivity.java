package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.View;

/** A native pixel-space pattern, so a circle reveals display stretching directly. */
public final class ScreenCalibrationActivity extends PosterSettingsActivity {
 @Override public void onCreate(Bundle state){super.onCreate(state);getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_FULLSCREEN);MonitorLayout.fitWindow(this);Pattern pattern=new Pattern(this);if(skin!=null) pattern.setBackground(skin.panel(0,AmbientControlGlass.Layer.SETTINGS));setContentView(pattern);}
 private final class Pattern extends View {
  final Paint paint=new Paint(3);
  Pattern(Context c){super(c);setFocusable(true);setContentDescription("画面校准：四边框线、中心圆形，按返回退出");setOnClickListener(v->finish());}
  @Override protected void onDraw(Canvas canvas){
   int w=getWidth(),h=getHeight();float unit=Math.min(w,h),stroke=Math.max(2,unit/240);
   if(skin==null)canvas.drawColor(0xFF111722);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(stroke);paint.setColor(skin==null?0xFFF5F8FC:skin.ink);
   canvas.drawRect(stroke,stroke,w-stroke,h-stroke,paint);
   float x=Math.max(stroke,w*ScreenPreferences.safeArea(getContext())/100f),y=Math.max(stroke,h*ScreenPreferences.safeArea(getContext())/100f);
   paint.setColor(skin==null?0xFF76DEB3:skin.ring);canvas.drawRect(new RectF(x,y,w-x,h-y),paint);canvas.drawCircle(w/2f,h/2f,unit*.22f,paint);
   canvas.drawLine(w/2f-unit*.26f,h/2f,w/2f+unit*.26f,h/2f,paint);canvas.drawLine(w/2f,h/2f-unit*.26f,w/2f,h/2f+unit*.26f,paint);
   paint.setStyle(Paint.Style.FILL);paint.setColor(skin==null?0xFFF5F8FC:skin.ink);paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(Math.min(unit*.037f,w/22f));
   canvas.drawText("四边完整 · 圆形不变形",w/2f,Math.max(y+unit*.08f,unit*.1f),paint);
   canvas.drawText(skin==null?"绿框为安全边距 · 返回键或点击退出":"内框为安全边距 · 返回键或点击退出",w/2f,h-Math.max(y+unit*.06f,unit*.08f),paint);
  }
 }
}
