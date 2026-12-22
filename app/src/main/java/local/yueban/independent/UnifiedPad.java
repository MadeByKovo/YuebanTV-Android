package local.yueban.independent;

import java.util.*;

/** One physical Android pad. Order is the target button, codes are the source. */
final class UnifiedPad {
    static final String[] LABELS={"A","B","X","Y","L","R","ZL / L2","ZR / R2","左摇杆按下","右摇杆按下","+ / Start","− / Select"};
    static final int[] NORMAL={96,97,99,100,102,103,104,105,106,107,108,109};
    static final int[] POSITION={97,96,100,99,102,103,104,105,106,107,108,109};
    private static final String[] EDEN={"a","b","x","y","l","r","zl","zr","lstick","rstick","plus","minus"};
    private static final String[] RETRO={"a","b","x","y","l","r","l2","r2","l3","r3","start","select"};
    private static final String[] DIRECTIONS={"up","down","left","right"};
    final Map<String,String> eden=new LinkedHashMap<>(),retro=new LinkedHashMap<>();
    final String device;

    static int index(int code){
        for(int i=0;i<NORMAL.length;i++)if(NORMAL[i]==code)return i;
        return -1;
    }
    static boolean assign(int[] codes,int slot,int key){
        if(index(key)<0)return false;
        for(int i=0;i<codes.length;i++)if(codes[i]==key){
            codes[i]=codes[slot];codes[slot]=key;return true;
        }
        return false;
    }
    static String guid(int vendor,int product){
        return String.format(Locale.ROOT,"%016x%016x",product,vendor);
    }
    UnifiedPad(int vendor,int product,int port,String name,int[] keys,Set<Integer> axes){
        if(port<0 || (vendor==0 && product==0) || keys.length!=NORMAL.length)throw new IllegalArgumentException();
        String safe=name.replaceAll("[^\\p{L}\\p{N} ._()+-]"," ").trim();
        if(safe.length()>48)safe="Gamepad";
        device="engine:android,guid:"+guid(vendor,product)+",port:"+port+",pad:0,display:"+safe+" "+port;
        Set<Integer> seen=new HashSet<>();
        for(int i=0;i<keys.length;i++){
            int k=keys[i];
            if(index(k)<0 || !seen.add(k))throw new IllegalArgumentException();
            int axis=-1,ra=-1;
            if(k==104){
                if(axes.contains(17)){axis=17;ra=6;}
                else if(axes.contains(23)){axis=23;ra=8;}
            }else if(k==105){
                if(axes.contains(18)){axis=18;ra=7;}
                else if(axes.contains(22)){axis=22;ra=9;}
            }
            bind(EDEN[i],RETRO[i],axis<0?"button:"+k:direction(axis,"+"),
                    Integer.toString(k),axis<0?"nul":"+"+ra);
        }
        for(int i=0;i<4;i++){
            int axis=i<2?16:15;
            boolean hat=axes.contains(axis);
            String dir=DIRECTIONS[i];
            bind("d"+dir,dir,hat?direction(axis,i%2==0?"-":"+"):"button:"+(19+i),
                    hat?"h0"+dir:Integer.toString(19+i),"nul");
        }
        if(axes.contains(0)&&axes.contains(1))stick("l",0,1,0);
        if(axes.contains(11)&&axes.contains(14))stick("r",11,14,2);
    }
    private static String direction(int axis,String sign){
        return "axis:"+axis+",direction:"+sign+",threshold:0.500000";
    }
    private void eden(String key,String value){
        eden.put("player_0_"+key+"\\default","false");
        eden.put("player_0_"+key,"\""+device+","+value+"\"");
    }
    private void bind(String e,String r,String binding,String button,String axis){
        eden("button_"+e,binding);
        retro.put("input_player1_"+r+"_btn","\""+button+"\"");
        retro.put("input_player1_"+r+"_axis","\""+axis+"\"");
    }
    private void stick(String side,int x,int y,int start){
        eden(side+"stick","axis_x:"+x+",axis_y:"+y+",offset_x:0,offset_y:0,invert_x:+,invert_y:-");
        for(int i=0;i<2;i++)for(String sign:new String[]{"+","-"}){
            String key="input_player1_"+side+(i==0?"_x_":"_y_")+(sign.equals("+")?"plus":"minus");
            retro.put(key+"_axis","\""+sign+(start+i)+"\"");
            retro.put(key+"_btn","\"nul\"");
        }
    }
}
