package local.yueban.independent;
import android.content.Context;
import android.graphics.*;
import android.view.*;
/** Non-interactive outline; never takes focus or intercepts touch/remote input. */
final class SplitFocusOverlay extends View {
 private final WindowManager manager;
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Rect bounds=new Rect();
 private String label="";
 private boolean attached;
 private boolean labelVisible;
 private final Runnable hideLabel=()->{labelVisible=false;invalidate();};
 SplitFocusOverlay(Context context){super(context);manager=(WindowManager)context.getSystemService(Context.WINDOW_SERVICE);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
 void show(Rect rect,String text){
  if(attached&&bounds.equals(rect)&&label.equals(text))return;
  bounds.set(rect);label=text;labelVisible=true;removeCallbacks(hideLabel);postDelayed(hideLabel,2000);
  if(!attached){WindowManager.LayoutParams p=new WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);p.gravity=Gravity.TOP|Gravity.LEFT;if(android.os.Build.VERSION.SDK_INT>=28)p.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;p.setTitle("悦伴分屏操作窗口提示");try{manager.addView(this,p);attached=true;}catch(RuntimeException ignored){return;}}
  invalidate();
 }
 void hide(){removeCallbacks(hideLabel);labelVisible=false;if(attached){try{manager.removeView(this);}catch(RuntimeException ignored){}attached=false;}}
 @Override protected void onDraw(Canvas canvas){
  super.onDraw(canvas);float density=getResources().getDisplayMetrics().density;float stroke=1*density;
  RectF r=new RectF(bounds);r.inset(stroke/2,stroke/2);
  paint.setColor(0xD9FFC06A);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(stroke);canvas.drawRoundRect(r,10*density,10*density,paint);
  if(!labelVisible)return;
  paint.setStyle(Paint.Style.FILL);paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextSize(12*density);
  float width=Math.min(bounds.width()-16*density,paint.measureText(label)+20*density),height=24*density;
  float x=bounds.centerX()-width/2,y=bounds.top+8*density;
  paint.setColor(0xDD20242C);canvas.drawRoundRect(new RectF(x,y,x+width,y+height),6*density,6*density,paint);
  paint.setColor(0xFFF5F5F5);canvas.drawText(label,bounds.centerX()-paint.measureText(label)/2,y+(height-paint.ascent()-paint.descent())/2,paint);
 }
}
