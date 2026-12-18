package local.yueban.independent;

/** Rank a small sample from the middle of a game, ignoring edge controls and FPS labels. */
final class GameFrameScore {
    static final int WIDTH=64, HEIGHT=36;
    static int rank(int[] colors, boolean manual) {
        return rank(colors,manual,false);
    }
    static int rank(int[] colors, boolean manual, boolean retro) {
        int[] bins=new int[512];
        int peak=0, edges=0, vivid=0, details=0, covered=0;
        for(int y=3;y<HEIGHT-3;y++) {
            for(int x=9;x<WIDTH-9;x++) {
                int i=y*WIDTH+x, pixel=colors[i];
                int r=pixel>>16&255, g=pixel>>8&255, b=pixel&255;
                int bin=(r>>5)*64+(g>>5)*8+(b>>5);
                peak=Math.max(peak,++bins[bin]);
                if(Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))>48)vivid++;
                if(Math.abs(light(pixel)-light(colors[i-1]))>32 ||
                        Math.abs(light(pixel)-light(colors[i-WIDTH]))>32) {
                    edges++;
                    covered|=1<<((x-9)/8+6*((y-3)/8));
                }
                if(light(pixel)>30)details++;
            }
        }
        // Manual shots can be dark or monochrome. Still reject blank or nearly flat frames.
        if(peak>1340 || details<36 || edges<10)return -1;
        int blocks=Integer.bitCount(covered);
        if(!manual && (peak>1100 || details<225 || blocks<10 || edges<80))return -1;
        int score=Math.min(edges,450)+Math.min(vivid,600)/3+blocks*14-peak/4;
        // Reject sparse startup banners even when their lettering has sharp edges.
        return !manual && score<(retro?260:300) ? -1 : Math.max(0,score);
    }
    private static int light(int p){return ((p>>16&255)*3+(p>>8&255)*6+(p&255))/10;}
}
