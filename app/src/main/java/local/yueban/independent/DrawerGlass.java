package local.yueban.independent;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.Locale;

/** Full TV drawer only. The clear rim and the frosted interior share one wallpaper frame. */
final class DrawerGlass extends Drawable {
    static final String FRAME = "drawer_inset", CUSTOM = "drawer_rgb";
    static final int SIDE = 107, TOP = 107, HEADER = 64, GRID_TOP = 28;
    static final int MARGIN = 48, CORNER = 61;
    static final int PEARL = 0xfff6f7fb, MIST = 0xff8ac6ff, WARM = 0xffffc486, NIGHT = 0xff0a1c3c;
    private static final int SAMPLE_WIDTH = 320;
    private final AmbientControlGlass.Skin skin;
    private final Bitmap source;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF frame = new RectF();
    private final Matrix transform = new Matrix();
    private final boolean inset;
    private final int tint;
    private float radius;
    private Bitmap texture;
    private int rendered = -1, alpha = 255;

    static int preset(AmbientTokens.Palette palette, int adaptive) {
        if (palette == AmbientTokens.Palette.PEARL) return PEARL;
        if (palette == AmbientTokens.Palette.MIST) return MIST;
        if (palette == AmbientTokens.Palette.PORCELAIN) return WARM;
        if (palette == AmbientTokens.Palette.MIDNIGHT) return NIGHT;
        return adaptive;
    }

    static int custom(Context context) {
        return AmbientStyle.appearancePreferences(context).getInt(CUSTOM, 0);
    }

    static boolean inset(Context context) {
        return AmbientStyle.appearancePreferences(context).getBoolean(FRAME, true);
    }

    static boolean dark(int color) {
        return luma(color) < 112;
    }

    private static int luma(int color) {
        return (54 * Color.red(color) + 183 * Color.green(color) + 19 * Color.blue(color)) >> 8;
    }

    DrawerGlass(AmbientControlGlass.Skin skin, Bitmap image, int tint, boolean inset) {
        this.skin = skin;
        this.source = image;
        this.tint = tint;
        this.inset = inset;
        rim.setStyle(Paint.Style.STROKE);
    }

    @Override protected void onBoundsChange(Rect b) {
        frame.set(b);
        if (!inset || b.isEmpty()) return;
        float scale = Math.min(b.width() / 1920f, b.height() / 1080f);
        frame.inset(MARGIN * scale, MARGIN * scale);
        radius = CORNER * scale;
        rim.setStrokeWidth(Math.max(1f, 2.5f * scale));
        rim.setShader(new LinearGradient(b.left,b.top,b.right,b.bottom,
                new int[]{0xdaffffff,0x55ffffff,0x96ffffff,0x32ffffff},
                new float[]{0f,.39f,.68f,1f}, Shader.TileMode.CLAMP));
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (alpha == 0 || b.isEmpty()) return;
        int save = alpha == 255 ? -1 : canvas.saveLayerAlpha(b.left,b.top,b.right,b.bottom,alpha);
        if (rendered != skin.strength) {
            rendered = skin.strength;
            texture = null;
            if (source != null) {
                try {
                    texture = frost(source,tint,!skin.light,rendered);
                } catch (OutOfMemoryError unavailable) {
                    // A flat fallback must still cover every widget behind the drawer.
                }
            }
            paint.setShader(texture == null ? null
                    : new BitmapShader(texture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        }
        if (inset) {
            if (source == null) canvas.drawColor(skin.light ? 0xff8999a7 : 0xff0b1525);
            else canvas.drawBitmap(source,null,b,clear);
            canvas.drawRoundRect(frame.left-2,frame.top,frame.right+2,frame.bottom+4,
                    radius,radius,shadow);
        }
        if (texture == null) paint.setColor(skin.light ? 0xffe2e9f0 : NIGHT);
        else {
            transform.setScale(b.width()/(float)texture.getWidth(), b.height()/(float)texture.getHeight());
            transform.postTranslate(b.left,b.top);
            paint.getShader().setLocalMatrix(transform);
        }
        canvas.drawRoundRect(frame,radius,radius,paint);
        if (inset) canvas.drawRoundRect(frame,radius,radius,rim);
        if (save >= 0) canvas.restoreToCount(save);
    }

    private final Paint clear = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    { shadow.setColor(0x30213647); }

    // Three separable box passes on a bounded sample. Each pass transposes its result,
    // so the vertical pass has the same contiguous reads and clamped edges.
    private static void box(int[] p, int[] out, int w, int h, int radius) {
        int n=radius*2+1;
        for(int y=0;y<h;y++) {
            int s=y*w, r=0,g=0,b=0;
            for(int x=-radius;x<=radius;x++) {
                int px=p[s+Math.min(w-1,Math.max(0,x))];
                r+=Color.red(px);g+=Color.green(px);b+=Color.blue(px);
            }
            for(int x=0;x<w;x++) {
                out[x*h+y]=Color.rgb((r+n/2)/n,(g+n/2)/n,(b+n/2)/n);
                int add=p[s+Math.min(w-1,x+radius+1)], remove=p[s+Math.max(0,x-radius)];
                r+=Color.red(add)-Color.red(remove);
                g+=Color.green(add)-Color.green(remove);
                b+=Color.blue(add)-Color.blue(remove);
            }
        }
    }

    private static int clamp(int n) { return Math.max(0,Math.min(255,n)); }

    static Bitmap frost(Bitmap image,int tint,boolean dark,int level) {
        int w=Math.min(image.getWidth(),SAMPLE_WIDTH);
        int h=Math.min(image.getHeight(),SAMPLE_WIDTH*9/16);
        Bitmap sample=Bitmap.createScaledBitmap(image,w,h,true);
        int[] px=new int[w*h];
        sample.getPixels(px,0,w,0,0,w,h);
        int radius=Math.round((1f+.5f*(.16f*level+.0073f*level*level))*w/960f);
        if(radius>0) {
            int[] tmp=new int[px.length];
            for(int pass=0;pass<3;pass++) {
                box(px,tmp,w,h,radius);
                box(tmp,px,h,w,radius);
            }
        }
        // Leave a tint floor even at zero frost. Changing strength never resets the hue.
        float weight=(dark?.36f:.26f)+.0041f*level;
        float chroma=(tint==PEARL?.82f:.63f)-.004f*level;
        float tr=Color.red(tint)*weight,tg=Color.green(tint)*weight,tb=Color.blue(tint)*weight;
        for(int i=0;i<px.length;i++) {
            int v=px[i];
            float y=(54*Color.red(v)+183*Color.green(v)+19*Color.blue(v))/256f;
            float l=dark?6+y*.61f:71+y*.76f;
            int r=Math.round((l+(Color.red(v)-y)*chroma)*(1-weight)+tr);
            int g=Math.round((l+(Color.green(v)-y)*chroma)*(1-weight)+tg);
            int b=Math.round((l+(Color.blue(v)-y)*chroma)*(1-weight)+tb);
            int value=(54*r+183*g+19*b)>>8;
            int offset=dark?Math.min(0,94-value):Math.max(0,156-value);
            r=clamp(r+offset);g=clamp(g+offset);b=clamp(b+offset);
            // Also constrain extremely saturated user colours for white captions.
            if(dark) { r=Math.min(145,r);g=Math.min(114,g);b=Math.min(170,b); }
            px[i]=Color.rgb(r,g,b);
        }
        return Bitmap.createBitmap(px,w,h,Bitmap.Config.ARGB_8888);
    }

    @Override public void setAlpha(int a) {alpha=a;invalidateSelf();}
    @Override public int getAlpha() {return alpha;}
    @Override public void setColorFilter(ColorFilter f) {paint.setColorFilter(f);invalidateSelf();}
    @Override public int getOpacity() {return PixelFormat.TRANSLUCENT;}

    /** A local draft: dismissing with Back never changes the user's palette or wallpaper. */
    static void settings(HomeActivity owner) {
        SharedPreferences prefs=AmbientStyle.appearancePreferences(owner);
        int selected=AmbientStyle.selection(owner);
        int initial=custom(owner);
        int fallback=preset(selected==0?null:AmbientTokens.Palette.values()[selected-1], MIST);
        int rgb=initial==0?fallback:initial;
        boolean[] draft={inset(owner),initial!=0};
        int[] values={Color.red(rgb),Color.green(rgb),Color.blue(rgb)};
        LinearLayout list=new LinearLayout(owner);
        list.setOrientation(LinearLayout.VERTICAL);
        int gap=SettingsUi.dialogRowGap(owner);
        SettingsUi.padDialogBody(list);
        ScrollView scroll=new ScrollView(owner);
        scroll.addView(list);
        TextView boundary=new TextView(owner),mode=new TextView(owner);
        boundary.setTag("glass:frame");mode.setTag("glass:tint");
        SettingsUi.button(boundary);SettingsUi.button(mode);
        boundary.setFocusable(true);mode.setFocusable(true);
        SettingsUi.addDialogRow(list,boundary);
        SettingsUi.addDialogRow(list,mode);
        View swatch=new View(owner);
        LinearLayout.LayoutParams swatchSize=new LinearLayout.LayoutParams(-1,SettingsUi.dp(owner,32));
        swatchSize.setMargins(0,gap,0,gap);
        list.addView(swatch,swatchSize);
        LinearLayout sliders=new LinearLayout(owner);
        sliders.setOrientation(LinearLayout.VERTICAL);list.addView(sliders);
        String[] channels={"红","绿","蓝"};
        Runnable refresh=()->{
            boundary.setText("边界　"+(draft[0]?"圆角留边":"满屏"));
            mode.setText(draft[1]?String.format(Locale.ROOT,"色调　自定义  #%02X%02X%02X",values[0],values[1],values[2])
                    :"色调　跟随海报配色 · "+AmbientStyle.names()[selected]);
            sliders.setVisibility(draft[1]?View.VISIBLE:View.GONE);
            swatch.setVisibility(draft[1]?View.VISIBLE:View.GONE);
            swatch.setBackgroundColor(Color.rgb(values[0],values[1],values[2]));
        };
        boundary.setOnClickListener(v->{draft[0]=!draft[0];refresh.run();});
        mode.setOnClickListener(v->{draft[1]=!draft[1];refresh.run();});
        for(int i=0;i<3;i++) {
            final int channel=i;
            LinearLayout row=new LinearLayout(owner);row.setGravity(Gravity.CENTER_VERTICAL);
            TextView title=new TextView(owner);title.setText(channels[i]+"  "+values[i]);title.setTextSize(15);
            row.addView(title,new LinearLayout.LayoutParams(SettingsUi.dp(owner,72),-2));
            SeekBar bar=new SeekBar(owner);
            bar.setMax(255);bar.setProgress(values[i]);bar.setKeyProgressIncrement(5);
            bar.setContentDescription(channels[i]);bar.setTag("glass:rgb:"+i);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar v,int n,boolean user){
                    values[channel]=n;title.setText(channels[channel]+"  "+n);refresh.run();
                }
                public void onStartTrackingTouch(SeekBar bar){}
                public void onStopTrackingTouch(SeekBar bar){}
            });
            row.addView(bar,new LinearLayout.LayoutParams(0,SettingsUi.dp(owner,44),1));
            LinearLayout.LayoutParams channelRow=new LinearLayout.LayoutParams(-1,-2);
            if(i>0)channelRow.topMargin=gap/2;
            sliders.addView(row,channelRow);
        }
        refresh.run();
        AlertDialog popup=SettingsUi.posterDialog(owner,false,owner.posterStyle())
                .setTitle("全部应用 · 玻璃设置")
                .setView(scroll)
                .setPositiveButton("保存",(d,which)->{
                    SharedPreferences.Editor edit=prefs.edit().putBoolean(FRAME,draft[0]);
                    if(draft[1])edit.putInt(CUSTOM,Color.rgb(values[0],values[1],values[2]));
                    else edit.remove(CUSTOM);
                    edit.apply();
                })
                .setNegativeButton("取消",null).create();
        // Keep native actions and their key handling. Only this dialog needs extra space.
        for(int id:new int[]{AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_POSITIVE}) {
            View action=popup.getButton(id);
            if(action.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
                android.view.ViewGroup.MarginLayoutParams lp=
                        (android.view.ViewGroup.MarginLayoutParams)action.getLayoutParams();
                if(id==AlertDialog.BUTTON_NEGATIVE)lp.setMarginEnd(lp.getMarginEnd()+gap/2);
                else lp.setMarginStart(lp.getMarginStart()+gap/2);
                action.setLayoutParams(lp);
            }
        }
        popup.setOnShowListener(d->boundary.requestFocusFromTouch());
        popup.show();
    }
}
