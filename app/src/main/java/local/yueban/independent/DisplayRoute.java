package local.yueban.independent;

import android.content.Context;
import android.view.Display;
import java.util.ArrayList;
import java.util.HashSet;

import static local.yueban.independent.DisplayInventory.Kind;
import static local.yueban.independent.DisplayPolicy.Link;

/** One inventory per decision. A cable, an available window and a local
 * controller are three different things. Never infer a panel from its ID. */
final class DisplayRoute {
    private final ArrayList<Port> ports = new ArrayList<>();
    private int count;
    private boolean incomplete;
    private Port candidate;
    private Display legacySettings;
    private int publicUnknown;
    private Display wireless;
    private int wirelessCount;
    private boolean physicalPresentation;

    static final class Port {
        final Display display;
        final int id;
        final boolean on, presentation, hinted, external, product;
        final Link link;

        Port(Display d, String primary) {
            display = d;
            id = d.getDisplayId();
            on = d.getState() == Display.STATE_ON;
            int flags = d.getFlags();
            presentation = (flags & Display.FLAG_PRESENTATION) != 0;
            String name = d.getName();
            int connection = DisplayInventory.connection(d);
            Kind kind = DisplayInventory.kind(DisplayInventory.type(d.toString(),name),connection);
            external = kind == Kind.WIRED;
            boolean same = primary != null && primary.equals(name);
            product = DisplayInventory.wired(connection);
            if ((flags & Display.FLAG_PRIVATE) != 0) link = Link.PRIVATE;
            else if (id == Display.DEFAULT_DISPLAY && (kind == Kind.UNKNOWN || kind == Kind.INTERNAL))
                link = Link.LOCAL;
            else link = switch (kind) {
                case WIRED -> id == Display.DEFAULT_DISPLAY || (same && !product) ? Link.CONFLICT : Link.WIRED;
                case INTERNAL -> Link.LOCAL;
                case SIMULATED -> Link.SIMULATED;
                case WIFI -> Link.WIFI;
                case CONFLICT -> Link.CONFLICT;
                default -> Link.UNKNOWN;
            };
            // Old ROMs omit type. A product clue or the legacy public HDMI label
            // can identify a possible mirror, never authorize a new task on its own.
            hinted = id != Display.DEFAULT_DISPLAY && link == Link.UNKNOWN
                    && (product || (presentation && !same && "HDMI".equalsIgnoreCase(name)));
        }
        boolean cable() { return link == Link.WIRED || hinted; }
    }

    static DisplayRoute read(Context context) {
        DisplayRoute route = new DisplayRoute();
        Display[] all = DisplayInventory.visible(context);
        if (all == null) { route.incomplete = true; return route; }
        String primary = DisplayInventory.primaryName(all);
        HashSet<Integer> ids = new HashSet<>();
        for (Display d : all) {
            try {
                if (!d.isValid()) continue;
                Port p = new Port(d,primary);
                if (p.id < 0 || !ids.add(p.id)) { route.incomplete = true; continue; }
                route.ports.add(p);
                // Settings layout only. A duplicate name can exclude a destination
                // without hiding the full settings overview for a physical sink.
                if (p.id!=Display.DEFAULT_DISPLAY && p.presentation && p.link!=Link.PRIVATE
                        && (p.external || p.hinted)) route.physicalPresentation=true;
                if (p.cable()) {
                    route.candidate = p;
                    route.count++;
                } else if (p.link == Link.UNKNOWN && p.presentation && p.on) {
                    route.publicUnknown++;
                    route.legacySettings = d;
                } else if (p.link == Link.WIFI && p.presentation && p.on) {
                    route.wirelessCount++;
                    route.wireless=d;
                } else if (p.link == Link.CONFLICT) route.incomplete = true;
            } catch (RuntimeException | LinkageError unreadable) {
                route.incomplete = true;
            }
        }
        return route;
    }

    boolean ambiguous() { return incomplete || count > 1; }
    // Wording only. This does not establish inventory completeness or eligibility.
    boolean onlyLocalVisible() { return !incomplete && ports.size()==1 && ports.get(0).link==Link.LOCAL; }
    boolean showCableHint() {
        return !ambiguous() && count==1 && publicUnknown==0 && wirelessCount==0
                && candidate.presentation && (candidate.external || candidate.product);
    }
    boolean multipleCables() { return count>1; }
    boolean physicalPresentation() { return physicalPresentation; }
    boolean disconnected() { return !incomplete && count == 0 && publicUnknown == 0; }
    boolean noOtherOutput(int localWindow) {
        return disconnected() || (!incomplete && count==0 && publicUnknown==1
                && legacySettings.getDisplayId()==localWindow);
    }
    boolean confirmed() { return !ambiguous() && count == 1 && candidate.link == Link.WIRED; }
    int id() { return !ambiguous() && count == 1 ? candidate.id : Display.INVALID_DISPLAY; }
    Display cable() { return id() < 0 ? null : candidate.display; }
    Display mirror() { return id() >= 0 && candidate.presentation ? candidate.display : null; }
    Display television() { return mirror() != null && candidate.on ? candidate.display : null; }
    boolean onlyInnerAndMirror(int target) {
        return target>CoverExtension.COVER && ports.size()==2 && local(Display.DEFAULT_DISPLAY)
                && id()==target && mirror()!=null;
    }
    Display settings() {
        if (count == 0 && !incomplete && publicUnknown+wirelessCount==1)
            return wireless==null ? legacySettings : wireless;
        return mirror();
    }
    // Details may show an ambiguous label, including a sleeping display.
    // The row is informational until the current route allows a new task.
    Display details() {
        if (mirror()!=null) return mirror();
        Display result=null;
        for (Port p:ports) {
            if (!p.presentation || p.id==Display.DEFAULT_DISPLAY || p.link==Link.LOCAL
                    || p.link==Link.SIMULATED || p.link==Link.PRIVATE) continue;
            if (result!=null) return null;
            result=p.display;
        }
        return result;
    }
    // A sleeping built-in display is useful topology evidence only.
    Display localDisplay(int id) {
        if (!incomplete) for (Port p : ports)
            if (p.id == id && p.link == Link.LOCAL) return p.display;
        return null;
    }
    boolean local(int id) {
        for (Port p : ports) if (p.id == id) return p.on && p.link == Link.LOCAL;
        return false;
    }
    boolean localPeer(int id) {
        for (Port p : ports) if (p.id != id && p.on && p.link == Link.LOCAL) return true;
        return false;
    }
    // Sizing a mirror changes Android's default canvas. A phantom panel
    // listed by a modified ROM is not evidence of an alternative controller.
    boolean canAdjustDefault() {
        return confirmed() && mirror()!=null && localPeer(Display.DEFAULT_DISPLAY)
                && CoverSession.controlsOutput(id());
    }
    boolean canResize(int display) {
        // An explicitly selected wireless session keeps its existing controls.
        if (wireless!=null && wireless==settings()) return display==wireless.getDisplayId();
        return id()==display && canAdjustDefault();
    }
    ArrayList<DisplayPolicy.Screen> screens(DisplayPolicy.Capability activity, DisplayPolicy.Capability presentation) {
        ArrayList<DisplayPolicy.Screen> result = new ArrayList<>();
        for (Port p : ports) {
            boolean eligible = p == candidate && p.presentation && confirmed();
            result.add(new DisplayPolicy.Screen(p.id,p.link,p.on,
                    eligible ? activity : DisplayPolicy.Capability.NO,
                    eligible ? presentation : DisplayPolicy.Capability.NO));
        }
        return result;
    }
    String summary() {
        if (incomplete) return "显示信息不完整或冲突，保留当前窗口";
        if (count > 1) return "多个可能的有线输出，暂停自动选屏";
        if (count == 0) return "未确认有线目标，保留本机窗口和可能的系统镜像";
        return "目标="+id()+(confirmed() ? " 有线" : " 仅兼容线索")
                +(television()==null ? " 无可用独立窗口" : " 可检查独立窗口");
    }
}
