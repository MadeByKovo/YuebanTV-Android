package local.yueban.independent;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.icu.text.BreakIterator;
import android.view.View;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Two levels of print fitted to the central cartridge's narrow paper column. */
final class DeckTitle extends View {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final String[] parts;
    private final float unit;
    private final List<String> primary=new ArrayList<>(), secondary=new ArrayList<>();
    private float size, blockHeight;

    DeckTitle(Context context,String title,Typeface face,int color,float unit){
        super(context);
        this.unit=unit;
        String clean=title.trim();
        String[] split=clean.split("\\s+[-—]\\s+|[：:]\\s*",2);
        if(split.length==1){
            split=clean.split("(?<=[\\p{IsHan}0-9])\\s+(?=[\\p{IsHan}])",2);
        }
        parts=split;
        ink.setTypeface(face);
        ink.setColor(color);
        setContentDescription(title);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        for(int step=34;step>=1;step--){
            size=step*unit;
            ink.setTextSize(size);
            boolean fits=wrap(parts[0],w,primary,step>17);
            secondary.clear();
            if(parts.length>1){
                ink.setTextSize(size*.75f);
                fits=wrap(parts[1],w,secondary,step>17)&&fits;
            }
            blockHeight=size*(1.20f*primary.size()+.90f*secondary.size()
                    +(secondary.isEmpty()?0:.12f));
            if(fits && blockHeight<=h)break;
        }
    }

    // Balance lines at Chinese dictionary boundaries. Shrink before splitting a word.
    private boolean wrap(String text,int width,List<String> lines,boolean avoidSingles){
        lines.clear();
        BreakIterator words=BreakIterator.getWordInstance(Locale.CHINA);
        words.setText(text);
        List<Integer> ends=new ArrayList<>();
        for(int i=words.first();i!=BreakIterator.DONE;i=words.next())ends.add(i);
        // The general Chinese dictionary splits these recurring game names internally.
        for(String name:new String[]{"超武斗会","完结篇","中途岛","兽魔","学习卡","高达","伊甸"}){
            int start=text.indexOf(name);
            while(start>=0){
                final int from=start,to=start+name.length();
                ends.removeIf(boundary -> boundary>from && boundary<to);
                start=text.indexOf(name,to);
            }
        }
        int n=ends.size();
        double[] cost=new double[n];
        Arrays.fill(cost,Double.POSITIVE_INFINITY);
        cost[n-1]=0;
        int[] next=new int[n];
        for(int i=n-2;i>=0;i--){
            for(int j=i+1;j<n;j++){
                String line=text.substring(ends.get(i),ends.get(j)).trim();
                if(line.isEmpty())continue;
                float room=width-ink.measureText(line);
                if(room<0)break;
                if(avoidSingles && line.length()==1 && text.length()>1
                        && Character.isIdeographic(line.charAt(0)))continue;
                double score=cost[j]+room*room+width*width*.20;
                if(score<cost[i]){cost[i]=score;next[i]=j;}
            }
        }
        if(!Double.isFinite(cost[0]))return false;
        for(int i=0;i<n-1;i=next[i])lines.add(text.substring(ends.get(i),ends.get(next[i])).trim());
        return true;
    }

    @Override protected void onDraw(Canvas canvas){
        float y=drawLines(canvas,primary,(getHeight()-blockHeight)/2,size);
        drawLines(canvas,secondary,y+size*.12f,size*.75f);
    }
    private float drawLines(Canvas canvas,List<String> lines,float y,float fontSize){
        ink.setTextSize(fontSize);
        float advance=fontSize*1.2f;
        float offset=(advance-ink.descent()-ink.ascent())/2;
        for(String line:lines){canvas.drawText(line,0,y+offset,ink);y+=advance;}
        return y;
    }
}
