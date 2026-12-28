package local.yueban.independent;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import androidx.core.graphics.PathParser;

import java.util.HashMap;
import java.util.Map;

/** Onboarding artwork in the approved 1920 x 1080 design coordinates. */
final class TvWizardArt {
    private static final int LIGHT = 0xffe1eaf4, WHITE = Color.WHITE, MINT = 0xff9cebd9;
    private static final int[] METAL = {0xff627284,0xffe0e6ee,0xff46576b,0xff8596ac,0xff2c3c4c,0xff7b8da3,0xff0b1929};
    private static final int[] FACE = {0xff526174,0xff2a3748,0xff131f2e,0xff0d1625};
    private static final int[] KEY = {0xff526276,0xff293546};
    private static final int[] AQUA = {0xffd0fff1,0xff8de6d4,0xff50b4b1};
    private static final String[] ROW_KEYS = {"CornerUpLeft","House","Menu"};
    private static final String[] DOCK = {"LayoutGrid","CirclePlay","CloudSun","Settings2"};
    private static final int[] DOCK_COLORS = {0x780e1d2f,0x5282cac0,0x70d59c83,0x61849cdc};
    private static final String[] APPS = {"","CirclePlay","Images","Music","Folder","Settings2"};
    private static final int[] APP_COLORS = {0xffd5fff6,0xff516f91,0xff5a9799,0xffba8276,0xff8289ac,0xff51637b};
    private static final int[] APP_END = {0xff80d9cb,0xff345070,0xff356974,0xff935e64,0xff58638a,0xff33445e};

    // Only literals from this class enter the cache. No screen bitmaps or host references.
    private static final Map<String,Path> PATHS = new HashMap<>();
    private static synchronized Path path(String data) {
        Path outline = PATHS.get(data);
        if (outline == null) {
            outline = PathParser.createPathFromPathData(data);
            PATHS.put(data,outline);
        }
        return outline;
    }

    private final Canvas c;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Bitmap coast;
    private final Typeface mark;

    private TvWizardArt(Canvas c, Bitmap coast, Typeface mark) {
        this.c=c; this.coast=coast; this.mark=mark;
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    static void draw(Canvas c, String kind, Bitmap coast, Typeface mark) {
        if (kind == null) return;
        TvWizardArt art=new TvWizardArt(c,coast,mark);
        int save=c.save();
        try {
            switch (kind) {
                case "hero": art.tv(5,91,798,kind); art.remote(false); break;
                case "summary": art.tv(5,91,798,kind); break;
                case "finish": art.tv(5,91,798,kind); art.seal(740,484,90); break;
                case "guard": art.tv(37,195,411,kind); art.guard(); break;
                case "apps": art.tv(34,199,444,kind); break;
                case "box": art.box(); break;
                case "phone": art.phone(); break;
                case "phoneOK": art.phone(); art.seal(385,521,53); break;
                case "usb": art.drive(); break;
                case "play": art.tv(40,192,428,kind); break;
                case "remote": art.remote(true); break;
                default: break;
            }
        } finally {
            c.restoreToCount(save);
        }
    }

    static void icon(Canvas c,String name,float centerX,float centerY,float size,int color) {
        if (name == null || name.isEmpty()) return;
        new TvWizardArt(c,null,null).glyph(name,centerX,centerY,size,color);
    }

    private Paint fill(int color) {
        p.setShader(null); p.setColor(color); p.setStyle(Paint.Style.FILL); return p;
    }
    private Paint line(int color,float width) {
        fill(color); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(width); return p;
    }
    private Paint fade(float x,float y,float x2,float y2,int... colors) {
        fill(WHITE);
        p.setShader(new LinearGradient(x,y,x2,y2,colors,null,Shader.TileMode.CLAMP));
        return p;
    }
    private void glow(float x,float y,float rx,float ry,int color) {
        int save=c.save();
        c.translate(x,y); c.scale(1,ry/rx);
        fill(WHITE);
        p.setShader(new RadialGradient(0,0,rx,color,color & 0xffffff,Shader.TileMode.CLAMP));
        c.drawCircle(0,0,rx,p);
        c.restoreToCount(save);
    }
    private void rect(float x,float y,float width,float height,float radius,Paint paint) {
        c.drawRoundRect(x,y,x+width,y+height,radius,radius,paint);
    }
    private void shadow(float x,float y,float width,float height,float radius) {
        for(int r=28;r>=0;r-=4)
            rect(x-r,y-r,width+2*r,height+2*r,radius+r,fill(0x15030b18));
    }
    private void label(String s,float x,float base,float size,Typeface face,int color,Paint.Align align) {
        fill(color); p.setTextSize(size); p.setTypeface(face); p.setTextAlign(align);
        c.drawText(s,x,base,p);
    }
    private void glyph(String name,float x,float y,float size,int color) {
        int save=c.save();
        c.translate(x,y); c.scale(size/24,size/24); c.translate(-12,-12);
        line(color,name.equals("Check")?2.45f:1.9f);
        String data=null;
        switch(name) {
            case "CircleCheck": case "BadgeCheck": c.drawCircle(12,12,9.4f,p); data="M8 12L11 15L16 9.5"; break;
            case "CircleAlert": case "Info":
                c.drawCircle(12,12,9.4f,p);
                data="Info".equals(name)?"M12 7.5v.1M12 11v5":"M12 8v5M12 16v.1"; break;
            case "Clock": c.drawCircle(12,12,9.4f,p); data="M12 6V12L16 14"; break;
            case "Shield": data="M12 2Q16 5 20 5V12Q20 18 12 22Q4 18 4 12V5Q8 5 12 2Z";break;
            case "Package": data="M12 2L21 7V17L12 22L3 17V7ZM3 7L12 12L21 7M12 12V22M7 5L16 10";break;
            case "ArrowUp": data="M12 20V4M5 11L12 4L19 11";break;
            case "ArrowDown": data="M12 4V20M5 13L12 20L19 13";break;
            case "CircleHelp": c.drawCircle(12,12,9.4f,p); data="M9 9Q11 5 14 8Q16 10 12 13M12 16v.1"; break;
            case "Check": data="M4 12L9.5 17.5L20 6.5"; break;
            case "House": data="M3.5 10L12 3L20.5 10V20Q20.5 21 19 21H15V13H9V21H5Q3.5 21 3.5 20Z"; break;
            case "Power": c.drawArc(3,3,21,21,-53,286,false,p); data="M12 2v9"; break;
            case "Moon": data="M19 16Q12 16 9 10Q7 7 9 3C-1 6 1 21 12 21Q18 21 21 15Z"; break;
            case "ShieldCheck": data="M12 2Q16 5 20 5V12Q20 18 12 22Q4 18 4 12V5Q8 5 12 2ZM8 12L11 15L16 9.5"; break;
            case "Monitor": case "TvMinimal": case "MonitorCheck":
                rect(2,3,20,14,2,p);
                data="MonitorCheck".equals(name)?"M8 21h8M8 10l3 3 5 -6":"M8 21h8";break;
            case "Smartphone": case "SmartphoneNfc": rect(5,2,14,20,2,p); data="M11.5 18.5h1"; break;
            case "ArrowLeft": data="M20 12H4M11 5L4 12L11 19"; break;
            case "ArrowRight": data="M4 12H20M13 5L20 12L13 19"; break;
            case "ArrowUpRight": data="M5 19L19 5M6 5H19V18"; break;
            case "CornerUpLeft": data="M9 4L3 10L9 16M4 10H15Q21 10 21 16V20"; break;
            case "ChevronRight": data="M9 5L16 12L9 19"; break;
            case "ChevronLeft": data="M15 5L8 12L15 19"; break;
            case "Wifi": data="M2 8Q12 .6 22 8M5.5 12Q12 7 18.5 12M9 16Q12 14 15 16M12 20v.2"; break;
            case "WifiOff": data="M2 2L22 22M2 8L4 7M10 4Q17 3 22 8M5 12Q7 10 9 10M9 16Q12 14 15 16M12 20v.2"; break;
            case "ScanLine": data="M3 8V3H8M16 3H21V8M21 16V21H16M8 21H3V16M4 12H20"; break;
            case "RotateCw": case "RefreshCw": c.drawArc(3,3,21,21,5,320,false,p); data="M21 3V9H15"; break;
            case "FileBox": data="M6 20H4V2H14L20 8V11M14 2V8H20M10 15L16 12L22 15V20L16 23L10 20ZM10 15L16 18L22 15M16 18V23"; break;
            case "Settings2": case "Settings":
                c.drawCircle(8,7,3,p);c.drawCircle(16,17,3,p);
                data="M2 7H5M11 7H22M2 17H13M19 17H22";break;
            case "Usb": c.drawCircle(12,20,2,p);data="M12 18V2M9 5L12 2L15 5M12 17L6 13V9M12 14L18 10V7M17 6h2v2h-2ZM5 9h2";break;
            case "Menu": data="M4 5H20M4 12H20M4 19H20"; break;
            case "Play": data="M6 3L20 12L6 21Z"; break;
            case "CirclePlay": c.drawCircle(12,12,9.5f,p); data="M10 8L16 12L10 16Z"; break;
            case "Minus": data="M4 12H20"; break;
            case "Plus": data="M4 12H20M12 4V20"; break;
            case "Volume2": data="M2 9H6L11 4V20L6 15H2ZM15 9Q18 12 15 15M19 5Q25 12 19 19"; break;
            case "LayoutGrid": for(int i=0;i<4;i++)rect(3+i%2*11,3+i/2*11,7,7,1,p);break;
            case "Images": rect(3,3,18,18,2,p);c.drawCircle(8,8,2,p);data="M4 19L9 14L12 17L17 11L21 16";break;
            case "Music": c.drawCircle(6,17,3,p);c.drawCircle(17,15,3,p);data="M9 17V6L20 3V15";break;
            case "Folder": data="M3 5H9L12 8H21V19H3Z";break;
            case "CloudSun": data="M9 11Q8 6 13 7Q17 8 17 12M13 2V4M20 5L18 7M6 5L8 7M20 11H22M5 20C0 20 0 13 5 13C7 8 14 10 14 15C19 15 19 20 15 20Z";break;
            default: c.drawCircle(12,12,8,p);
        }
        if(data!=null)c.drawPath(path(data),p);
        c.restoreToCount(save);
    }

    private void tv(int x,int y,int width,String kind) {
        int save=c.save();
        c.translate(x,y); c.scale(width/798f,width/798f);
        glow(399,481,480,44,0xe9030812);
        shadow(0,17,798,449,20);
        c.drawPath(path("M72 488L137 442H161L95 491H72Z M726 488L661 442H637L703 491H726Z"),
                fade(0,442,0,493,0xff7e90a2,0xff101e2c,0xff506070));
        rect(0,0,798,449,19,fade(0,0,280,490,0xffd7e3ef,0xff667687,0xff232e3c,0xff0a111d,0xff8693a5));
        rect(2.6f,2.2f,792.8f,444,17,fill(0xff070e17));
        rect(391,442,16,3,1.5f,fill(0x97cdd8ee));
        int displaySave=c.save();
        c.clipPath(path("M20 9H778Q789 9 789 20V425Q789 436 778 436H20Q9 436 9 425V20Q9 9 20 9Z"));
        if ("apps".equals(kind)) {
            apps();
        } else {
            if(coast!=null && !coast.isRecycled()) {
                float scale=Math.max(780f/coast.getWidth(),427f/coast.getHeight());
                float w=scale*coast.getWidth(),h=scale*coast.getHeight();
                float l=(798-w)*.5f,t=9+(427-h)*.44f;
                c.drawBitmap(coast,null,new RectF(l,t,l+w,t+h),fill(WHITE));
            } else {
                rect(9,9,780,427,10,fade(0,0,0,436,0xff244260,0xff7c97af,0xffecc3a0,0xff385d6c,0xff102e41));
            }
            rect(9,9,780,427,10,fade(0,9,0,436,0x45102945,0x00000000,0x6e071527));
            if("play".equals(kind)) {
                rect(9,9,780,427,10,fill(0x420e2338));
                c.drawCircle(399,222,95,fill(0x8c142e42));
                c.drawCircle(399,222,95,line(0x90f1f9ff,3));
                c.drawPath(path("M376 187L436 222L376 257Z"),fill(WHITE));
                c.drawPath(path("M376 187L436 222L376 257Z"),line(WHITE,6));
            } else {
                label("悦伴",56,65,"guard".equals(kind)?30:23,mark,WHITE,Paint.Align.LEFT);
                label("19:36",56,154,76,Typeface.create("sans-serif-light",Typeface.NORMAL),WHITE,Paint.Align.LEFT);
                for(int i=0;i<DOCK.length;i++){
                    int left=48+97*i;
                    rect(left,345,84,61,13,fill(DOCK_COLORS[i]));
                    rect(left,345,84,61,13,line(i==0?WHITE:0x44ffffff,1.5f));
                    glyph(DOCK[i],left+42,375,30,WHITE);
                }
            }
        }
        c.drawPath(path("M9 9H582L257 436H9Z"),fade(9,9,379,436,0x20ffffff,0x00ffffff));
        c.restoreToCount(displaySave);
        c.restoreToCount(save);
    }

    private void apps() {
        rect(9,9,780,427,10,fade(65,436,751,9,0xff09162a,0xff203651,0xff62788c));
        glyph("LayoutGrid",77,63,37,WHITE);glyph("Wifi",720,63,37,WHITE);
        label("我的应用",110,76,36,Typeface.DEFAULT,WHITE,Paint.Align.LEFT);
        for(int i=0;i<6;i++){
            int left=59+i%3*234,top=119+i/3*149;
            if(i==0){
                rect(left-8,top-8,226,141,26,line(WHITE,6));
            }
            rect(left,top,210,125,20,fade(left,top,left+137,top+126,APP_COLORS[i],APP_END[i]));
            if(i==0)label("悦伴",left+105,top+83,58,mark,0xff103d47,Paint.Align.CENTER);
            else glyph(APPS[i],left+105,top+62,58,WHITE);
        }
    }

    private void seal(float x,float y,float radius) {
        glow(x,y+radius*.25f,radius*1.55f,radius*1.55f,0xcd001924);
        c.drawCircle(x,y,radius,fade(x-radius,y-radius,x+radius,y+radius,0xffd6fff1,0xff7bd6c3));
        c.drawCircle(x,y,radius*.93f,line(0x1806584e,radius*.1f));
        c.drawCircle(x,y,radius,line(0xffd1fff3,radius*.032f));
        glyph("Check",x,y,radius*1.04f,0xff153f43);
    }

    private void guard() {
        c.translate(312,338);c.scale(.978f,.978f);
        glow(90,109,135,130,0xcc001927);
        Path shield=path("M90 7C117 25 141 30 167 34V99C167 148 137 177 90 200C39 177 13 144 13 99V34C46 30 69 22 90 7Z");
        c.drawPath(shield,fade(39,8,107,200,AQUA));
        c.drawPath(shield,line(0xffd1fff6,3));
        c.drawPath(path("M90 17Q117 34 157 42V99Q157 154 90 189Q23 154 23 99V42Q59 36 90 17Z"),line(0x441c5b69,2.5f));
        glyph("House",90,100,77,0xff15525b);
    }

    private void key(int x,int y,int r,String name,boolean lit) {
        c.drawCircle(x,y+2,r+1,fill(0xff0f1724));
        c.drawCircle(x,y,r,fade(x,y-r,x+r*.2f,y+r,lit?AQUA:KEY));
        c.drawCircle(x,y,r,line(lit?0xffd5fff9:0x21ffffff,1));
        glyph(name,x,y,r*1.06f,lit?0xff0d3740:"Power".equals(name)?0xffff9c95:LIGHT);
    }

    private void arrows(int x,int y,int radius) {
        int save=c.save();
        c.translate(x,y);
        for(int i=0;i<4;i++){
            c.translate(0,-radius);
            c.drawPath(path("M-6 3L0 -4L6 3Z"),fill(LIGHT));
            c.translate(0,radius); c.rotate(90);
        }
        c.restoreToCount(save);
    }

    private void remote(boolean lit) {
        c.translate(lit?164:674,lit?66:190);
        float scale=(lit?213:197)/218f;
        c.scale(scale,scale);c.rotate(lit?12:15,109,282);
        shadow(34,30,181,546,65);
        rect(19,12,180,546,65,fill(0xff080e17));
        rect(20,5,178,548,65,fade(20,5,198,26,METAL));
        rect(23,7,170,540,62,fade(23,7,91,547,FACE));
        rect(23,7,170,540,62,line(0xff101d30,1.7f));
        c.drawCircle(108,23,2.4f,fill(0xffb9d6dd));
        key(65,62,20,"Power",false);key(151,62,20,"Settings2",false);
        c.drawCircle(108,183,76,fill(0xff0b1523));
        c.drawCircle(108,180,73,fade(91,107,116,253,KEY));
        c.drawCircle(108,180,73,line(0xff8c9bb5,1));
        c.drawCircle(108,181,43,fill(0xff111c2a));
        c.drawCircle(108,180,40,fade(86,140,113,220,FACE));
        c.drawCircle(108,180,40,line(0xff67778c,1));
        label("OK",108,187,20,Typeface.DEFAULT,WHITE,Paint.Align.CENTER);
        arrows(108,180,57);
        key(56,298,19,ROW_KEYS[0],false); key(160,298,19,ROW_KEYS[2],false);
        if(lit) {
            glow(108,298,65,65,0xdb7dfadf);
            c.drawCircle(108,298,32,line(0xff9affef,1.6f));
        }
        key(108,298,23,"House",lit);
        rect(44,349,45,112,22,fill(0xff0d1623));
        rect(45,348,43,109,22,fade(45,348,51,457,KEY));
        rect(45,348,43,109,22,line(0x22ffffff,1));
        glyph("Plus",66,372,20,LIGHT);glyph("Volume2",66,403,16,0xffb0c0d5);glyph("Minus",66,436,20,LIGHT);
        key(148,371,21,"Play",false);key(148,433,21,"LayoutGrid",false);
        c.drawCircle(108,507,4,fill(0xff0a101b));
        c.drawLine(63,490,153,490,line(0x10ffffff,1));
    }

    private void phone() {
        int save=c.save();
        c.translate(52,74); c.rotate(9,227,245);
        shadow(106,34,246,491,47);
        rect(96,8,246,491,47,fade(96,8,342,37,METAL));
        rect(99,10,239,485,45,fill(0xff080e15));
        rect(107,18,223,468,38,fade(107,18,330,486,0xff315470,0xff142337));
        rect(178,29,80,21,13,fill(0xff060d16));
        rect(175,471,86,4,2,fill(0xffebf4ff));
        glyph("Wifi",219,110,63,0xffa0f0df);
        c.drawCircle(219,256,88,fade(165,168,236,344,FACE));
        c.drawCircle(219,256,88,line(0x33e5f5ff,1.6f));
        c.drawCircle(219,256,48,fade(193,208,231,304,AQUA));
        label("OK",219,265,26,Typeface.DEFAULT_BOLD,0xff0b3740,Paint.Align.CENTER);
        arrows(219,256,67);
        for(int i=0;i<3;i++){
            float x=152+66*i;
            c.drawCircle(x,397,26,fill(0x18ffffff));
            c.drawCircle(x,397,26,line(0x22ffffff,1));
            glyph(ROW_KEYS[i],x,397,24,LIGHT);
        }
        c.restoreToCount(save);
    }

    private void drive() {
        c.translate(63,108);c.rotate(30,207,224);
        shadow(128,140,190,286,36);
        rect(145,26,137,154,5,fade(145,26,282,40,METAL));
        rect(146,25,128,145,5,fade(146,25,274,25,0xffa5b5bf,0xfff6f9f8,0xffb6c6d6,0xffe2ecfa));
        c.drawPath(path("M168 55h23v20h-23zM227 55h23v20h-23z"),fill(0xff202d3d));
        c.drawLine(213,91,213,137,line(0xff8597a7,2));
        rect(111,129,201,286,40,fade(111,129,312,177,METAL));
        rect(112,129,193,283,39,fade(112,129,192,412,FACE));
        rect(112,129,193,283,39,line(0xffc4d0d8,1.4f));
        rect(113,137,191,268,34,fade(113,137,130,405,KEY));
        rect(118,142,180,257,30,fade(118,142,190,399,FACE));
        glyph("Usb",209,233,74,0xffb2f4e6);
        rect(170,351,77,22,11,fill(0xff09131f));
        rect(170,351,77,22,11,line(0x44ffffff,1));
    }

    private void box() {
        c.translate(26,126);c.scale(.975f,.975f);
        glow(232,348,240,75,0xd6030b18);
        c.drawPath(path("M35 275L288 315L439 252V302Q438 316 418 325L329 376Q304 389 269 383L60 338Q35 333 35 313Z"),fill(0xff07101e));
        c.drawPath(path("M24 237L456 206V289Q456 305 438 316L328 371Q308 382 270 375L51 330Q24 324 24 304Z"),
                fade(24,206,433,246,0xff47546a,0xff1c2b40,0xff29384a,0xff1b2a3c,0xff415066,0xff0f1928,0xff060b14));
        c.drawPath(path("M24 237Q24 247 49 253L271 298Q304 305 327 294L439 233Q456 223 456 206V230Q455 241 439 250L326 309Q303 320 272 314L51 270Q24 264 24 253Z"),fill(0xa6060e1c));
        Path top=path("M39 216L161 161Q181 152 212 156L432 191Q477 200 438 224L327 286Q307 298 272 291L51 247Q5 235 39 216Z");
        c.translate(0,8);c.drawPath(top,fill(0xff111c2c));c.translate(0,-8);
        c.drawPath(top,fade(32,156,302,292,0xff72859b,0xff415169,0xff2f4155,0xff263548));
        c.drawPath(top,line(0xff9cadc2,2));
        c.drawPath(path("M61 218L164 169Q181 162 212 166L408 197Q449 204 420 219L319 277Q307 285 272 279L63 239Q36 232 61 218Z"),line(0x3db9cfde,1.4f));
        int save=c.save();
        c.translate(241,220);c.rotate(10);c.scale(1.19f,.47f);c.skew(-.46f,0);
        c.drawCircle(0,3,49,fill(0xff8092a6));
        c.drawCircle(0,0,49,fade(-19,-49,19,49,FACE));
        glyph("Power",0,0,57,MINT);
        c.restoreToCount(save);
        save=c.save();
        c.translate(174,318);c.rotate(11);
        rect(-31,-5,62,11,6,fill(0xff051525));glow(0,0,62,26,0x997dfadf);
        rect(-25,-2.6f,50,5,3,fill(0xffacffed));
        c.restoreToCount(save);
        for(int i=0;i<9;i++)rect(353+i*9,322-i*4.59f,4,22,2,fill(0x77030a13));
        glow(240,93,118,115,0x247dfadf);
        c.drawPath(path("M159 68Q240 -7 321 68"),line(0xff7cbbbf,8.5f));
        c.drawPath(path("M183 96Q240 44 297 96"),line(0xff96d9d2,8.5f));
        c.drawPath(path("M209 123Q240 95 271 123"),line(0xffa8ecdf,8.5f));
        c.drawCircle(240,149,8,fill(0xffc3fff1));
    }
}
