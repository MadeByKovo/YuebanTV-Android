package local.yueban.independent;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import org.json.JSONObject;
import java.util.Locale;
import java.util.function.BiConsumer;

/** Fixed-size cabinet insert. Terminal thumbnails leave the title on the result row. */
final class SmallCartridge extends FrameLayout {
    private final int width,height;
    SmallCartridge(Context context, Bitmap material, JSONObject game,String platform,int number,
                   int width,int height,boolean thumbnail,BiConsumer<ImageView,String> art){
        this(context,material,game,platform,number,width,height,thumbnail,art,false);
    }
    SmallCartridge(Context context, Bitmap material, JSONObject game,String platform,int number,
                   int width,int height,boolean thumbnail,BiConsumer<ImageView,String> art,boolean cabinet){
        super(context);
        this.width=width;this.height=height;
        String key=game.optString("image");
        int[] colors={0xffedaf29,0xff477fbc,0xffd8bd96,0xffa12d30,0xff56844b,0xff765276,0xff49434b};
        int pigment=Math.floorMod(key.hashCode(),colors.length);
        if(platform.equals("FC")&&number>=1&&number<=7)pigment=new int[]{1,4,1,0,4,5,3}[number-1];
        if(cabinet){
            int[] shells={R.drawable.cab_shell_0,R.drawable.cab_shell_1,R.drawable.cab_shell_2,
                    R.drawable.cab_shell_3,R.drawable.cab_shell_4,R.drawable.cab_shell_5};
            ImageView molded=new ImageView(context);
            molded.setScaleType(ImageView.ScaleType.FIT_XY);
            molded.setImageResource(shells[pigment==6?2:pigment]);part(molded,0,0,1,1);
            part(ink(platform,.06f,0xff593e31),.12f,.775f,.14f,.077f);
            TextView serial=ink(String.format(Locale.ROOT,"NO.%03d",number),.052f,0xff593e31);
            serial.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);part(serial,.51f,.775f,.24f,.077f);
            ImageView shot=new ImageView(context){
                @Override public void setImageBitmap(Bitmap bitmap){
                    super.setImageBitmap(bitmap);
                    if(bitmap!=null)setBackgroundColor(edgeColor(bitmap));
                }
            };
            shot.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int pictureHeight=Math.min(Math.round(width*.697f*.75f),Math.round(height*.50f));
            part(shot,.1515f,.265f,.697f,(float)pictureHeight/height);
            TextView name=ink(game.optString("title"),.108f,0xff792734);
            name.setGravity(Gravity.CENTER);
            name.setBackgroundColor(0xffefdbbb);
            name.setTypeface(getResources().getFont(R.font.cartridge_title));
            part(name,.105f,.121f,.79f,.14f);
            art.accept(shot,key);return;
        }
        ImageView shell=new ImageView(context);
        shell.setImageBitmap(material);shell.setScaleType(ImageView.ScaleType.FIT_XY);
        shell.setColorFilter(ClassicDeck.deckTint(colors[pigment],pigment==0));
        part(shell,0,0,1,1);
        View paper=new View(context);paper.setBackgroundResource(R.drawable.deck_paper);
        part(paper,.085f,.10f,.83f,.76f);
        if(!thumbnail){
            TextView badge=ink(platform,.09f,0xffffedd4);badge.setBackgroundColor(0xff852d39);
            part(badge,.10f,.11f,.26f,.13f);
            part(ink(String.format(Locale.ROOT,"NO.%03d",number),.082f,0xff513a2c),.55f,.11f,.34f,.13f);
            TextView title=ink(game.optString("title"),.145f,0xff781e30);
            title.setTypeface(getResources().getFont(R.font.cartridge_title),Typeface.BOLD);
            part(title,.10f,.24f,.80f,.22f);
        }
        ImageView image=new ImageView(context);image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        part(image,.11f,thumbnail?.16f:.47f,.78f,thumbnail?.62f:.35f);
        art.accept(image,key);
    }
    static int edgeColor(Bitmap bitmap){
        int[] red=new int[32],green=new int[32],blue=new int[32];
        int right=bitmap.getWidth()-1,bottom=bitmap.getHeight()-1;
        for(int i=0;i<32;i++){
            int side=i/8,step=i%8;
            int x=side<2?right*step/7:side==2?0:right;
            int y=side>=2?bottom*step/7:side==0?0:bottom;
            int pixel=bitmap.getPixel(x,y);
            red[i]=android.graphics.Color.red(pixel);green[i]=android.graphics.Color.green(pixel);
            blue[i]=android.graphics.Color.blue(pixel);
        }
        java.util.Arrays.sort(red);java.util.Arrays.sort(green);java.util.Arrays.sort(blue);
        return android.graphics.Color.rgb(12+red[16]*45/100,12+green[16]*45/100,12+blue[16]*45/100);
    }
    private TextView ink(String text,float size,int color){
        TextView label=new TextView(getContext());label.setText(text);label.setSingleLine();
        label.setIncludeFontPadding(false);label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);label.setTextColor(color);label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX,height*size);return label;
    }
    private void part(View child,float x,float y,float w,float h){
        LayoutParams lp=new LayoutParams(Math.round(width*w),Math.round(height*h));
        lp.leftMargin=Math.round(width*x);lp.topMargin=Math.round(height*y);addView(child,lp);
    }
}
