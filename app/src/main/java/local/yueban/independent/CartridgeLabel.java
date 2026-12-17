package local.yueban.independent;

import android.graphics.*;


/** Shared face material and device-resolution screen printing for the deck. */
final class CartridgeLabel {
    static final int INK=0xff30221a;
    /** Hardware canvas overlay, measured in final view pixels. */
    static final class Heading extends android.view.View {
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final String main,sub;
        private final boolean wide;
        private float left,base,subBase,mainSize,subSize;
        Heading(android.content.Context context,String title,boolean wide,Typeface typeface,int color){
            super(context);
            this.wide=wide;
            int split=title.indexOf(' ');
            main=split<0?title:title.substring(0,split);
            sub=split<0?"":title.substring(split+1);
            ink.setColor(color);
            ink.setTypeface(Typeface.create(typeface,Typeface.BOLD));
            ink.setTextSkewX(-.075f);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        private float fit(String line,float maxWidth,float maxHeight){
            ink.setTextSize(maxHeight);
            Rect bounds=new Rect();
            ink.getTextBounds(line,0,line.length(),bounds);
            return maxHeight*Math.min(1f,Math.min(maxWidth/Math.max(1f,ink.measureText(line)),
                    maxHeight/Math.max(1,bounds.height())));
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            float unit=w/(wide?426f:146f);
            left=(wide?12:4)*unit;
            base=h*(sub.isEmpty()?.78f:.60f);
            subBase=h*.91f;
            mainSize=fit(main,w-2*left,Math.min((wide?68:29.5f)*unit,h*(sub.isEmpty()?.90f:.63f)));
            subSize=fit(sub,w-2*left,(wide?25:16)*unit);
        }
        @Override protected void onDraw(Canvas canvas){
            ink.setTextSize(mainSize);canvas.drawText(main,left,base,ink);
            if(!sub.isEmpty()){ink.setTextSize(subSize);canvas.drawText(sub,left,subBase,ink);}
        }
    }
    static Bitmap unlabelledFace(Bitmap shell){
        // The original 557 x 532 shell contains a baked paper insert. Fill only
        // the inset with grain sampled from the lower lip of this same shell.
        Bitmap result=shell.copy(Bitmap.Config.ARGB_8888,true);
        Bitmap grain=Bitmap.createBitmap(shell,77,430,396,49);
        Paint material=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        material.setShader(new BitmapShader(grain,Shader.TileMode.MIRROR,Shader.TileMode.MIRROR));
        new Canvas(result).drawRoundRect(52,54,505,420,13,13,material);
        return result;
    }
}
