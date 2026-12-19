/** Host cases from the 731N display, layer and window dumps. No device writes. */
public final class HdmiCutoutTest {
    static final String MAIN = "Display id 0: DisplayInfo{rotation 1, state ON, committedState ON, type INTERNAL, uniqueId \"local:1\"}\n";
    static final String HDMI = "Display id 16: DisplayInfo{state ON, committedState ON, type EXTERNAL, uniqueId \"local:4613495151013844485\", connectionToSinkType=2, edidStr}\n";
    static final String SCREENS = MAIN + HDMI;
    static final String MIRROR = "RequestedLayerState{Display 16 name=\"BOE105HDR\"#8030 layerStack=16}\n"
            + "RequestedLayerState{Display 0 name=\"内置屏幕\"#32(MirrorRoot)#8037 parentId=8030}\n";
    static final String ZERO = "0, 0 - 0, 0", LEFT = "111, 0 - 0, 0";
    static String window(int id, String rect) {
        return "  Display: mDisplayId="+id+" (organized)\n      mDisplayCutout=DisplayCutout{insets=Rect("+rect+") waterfall=Insets{}}\n";
    }
    static final String TARGET = window(16,ZERO)+window(1,"0, 0 - 0, 66");
    static final String BEFORE = TARGET+window(0,LEFT);
    static final String ACTIVE = TARGET+window(0,ZERO);

    static void check(String name, int expected, boolean owned, String displays, String layers, String windows) {
        int got = HdmiCutout.decision(owned,displays,layers,windows);
        if (got != expected) throw new AssertionError(name+": "+got);
        System.out.println("PASS "+name);
    }
    static void reject(String name,String displays,String layers,String windows) {
        check(name+"-unowned",0,false,displays,layers,windows);
        check(name+"-release",-1,true,displays,layers,windows);
    }
    public static void main(String[] args) {
        check("full-window-settings",1,false,SCREENS,MIRROR,BEFORE);
        check("reverse",1,false,SCREENS.replace("rotation 1","rotation 3"),MIRROR,TARGET+window(0,"0, 0 - 111, 0"));
        check("already-hidden",0,false,SCREENS,MIRROR,ACTIVE);
        check("stable",0,true,SCREENS,MIRROR,ACTIVE);
        check("reconnect-new-id",1,false,SCREENS.replace("id 16","id 23"),MIRROR.replace("16","23"),BEFORE.replace("Id=16","Id=23"));
        String noEdid = MAIN + "Display id 17: DisplayInfo{state ON, committedState ON, type EXTERNAL, uniqueId \"local:5\", address StablePhysical{id=5, port=5}, deviceProductInfo null, removeMode 0}\n";
        String layers = MIRROR.replace("16","17").replace("BOE105HDR","HDMI 屏幕");
        String windows = window(17,ZERO)+window(0,"94, 0 - 0, 0");
        check("physical-no-edid",1,false,noEdid,layers,windows);
        String nav = "        InsetsSource id=a20001 type=navigationBars frame=[1824,0][1920,1080] visible=false flags= sideHint=RIGHT\n";
        String visible = nav.replace("visible=false","visible=true");
        reject("side-nav-no-edid",noEdid,layers,windows+visible);
        reject("side-nav",SCREENS,MIRROR,BEFORE+visible);
        reject("reverse-side-nav",SCREENS,MIRROR,BEFORE+visible.replace("RIGHT","LEFT"));
        reject("unknown-side-visibility",SCREENS,MIRROR,BEFORE+nav.replace("visible=false ",""));
        reject("conflicting-side-visibility",SCREENS,MIRROR,BEFORE+nav+visible);
        check("side-nav-after-rotation",0,true,SCREENS,MIRROR,ACTIVE+nav);
        check("hidden-side-nav",1,false,SCREENS,MIRROR,BEFORE+nav);
        check("hidden-side-nav-no-edid",1,false,noEdid,layers,windows+nav);
        check("hidden-side-nav-reverse",1,false,SCREENS.replace("rotation 1","rotation 3"),MIRROR,
                TARGET+window(0,"0, 0 - 94, 0")+nav.replace("RIGHT","LEFT"));
        check("hidden-duplicate-source",1,false,SCREENS,MIRROR,BEFORE+nav+"        mSource="+nav);
        check("transient-navigation-stable",0,true,SCREENS,MIRROR,ACTIVE+visible);
        check("hidden-already-clear",0,false,SCREENS,MIRROR,ACTIVE+nav);
        check("cover-side-not-main",1,false,SCREENS,MIRROR,TARGET+visible+window(0,LEFT)+nav);
        reject("hidden-unplug",MAIN,"",window(0,ZERO)+nav);
        reject("hidden-independent",SCREENS,"",BEFORE+nav);
        reject("hidden-ambiguous",SCREENS+HDMI.replace("id 16","id 17"),MIRROR,BEFORE+nav);
        check("bottom-nav",1,false,SCREENS,MIRROR,BEFORE+nav.replace("RIGHT","BOTTOM"));
        reject("no-edid-local-mismatch",noEdid.replace("local:5","local:7"),layers,windows);
        reject("no-edid-virtual",noEdid.replace("StablePhysical","Virtual"),layers,windows);
        reject("no-edid-independent",noEdid,layers.replace("MirrorRoot","Independent"),windows);
        reject("no-edid-multiple",noEdid+HDMI,layers,windows);
        reject("unplug",MAIN,"",window(0,ZERO));
        reject("portrait",SCREENS.replace("rotation 1","rotation 0"),MIRROR,ACTIVE);
        reject("cover",SCREENS.replace("rotation 1, state ON","rotation 1, state OFF"),MIRROR,ACTIVE);
        reject("independent",SCREENS,MIRROR.replace("parentId=8030","parentId=8031"),BEFORE);
        reject("secondary-mirror",SCREENS,MIRROR.replace("Display 0","Display 1"),BEFORE);
        reject("wireless",SCREENS.replace("EXTERNAL","WIFI"),MIRROR,BEFORE);
        reject("virtual",SCREENS.replace("local:46","virtual:46"),MIRROR,BEFORE);
        reject("off",MAIN+HDMI.replace("state ON","state OFF"),MIRROR,BEFORE);
        reject("ambiguous",SCREENS+HDMI.replace("id 16","id 17"),MIRROR,BEFORE);
        reject("external-cutout",SCREENS,MIRROR,window(16,LEFT)+window(0,LEFT));
        reject("unknown",SCREENS,MIRROR,TARGET);
        reject("top",SCREENS,MIRROR,TARGET+window(0,"0, 111 - 0, 0"));
        reject("incomplete",SCREENS,"",BEFORE);
    }
}
