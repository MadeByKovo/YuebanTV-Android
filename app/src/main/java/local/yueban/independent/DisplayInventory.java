package local.yueban.independent;

import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.display.DeviceProductInfo;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.view.Display;
import java.util.ArrayList;
import java.util.StringJoiner;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Side-effect-free display evidence, shared by diagnostics and routing. */
final class DisplayInventory {
    private DisplayInventory() {}

    static Display[] visible(Context app) {
        try {
            return app.getSystemService(DisplayManager.class).getDisplays();
        } catch (RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    private static String state(int value) {
        return switch (value) {
            case Display.STATE_ON -> "ON";
            case Display.STATE_OFF -> "OFF";
            case Display.STATE_DOZE -> "DOZE";
            case Display.STATE_DOZE_SUSPEND -> "DOZE_SUSPEND";
            case Display.STATE_ON_SUSPEND -> "ON_SUSPEND";
            case Display.STATE_VR -> "VR";
            default -> "未知(" + value + ")";
        };
    }

    static int connection(Display d) {
        if (Build.VERSION.SDK_INT >= 31) {
            DeviceProductInfo info = d.getDeviceProductInfo();
            if (info != null) return info.getConnectionToSinkType();
        }
        return DeviceProductInfo.CONNECTION_TO_SINK_UNKNOWN;
    }

    static boolean wired(int connection) {
        return connection == DeviceProductInfo.CONNECTION_TO_SINK_DIRECT
                || connection == DeviceProductInfo.CONNECTION_TO_SINK_TRANSITIVE;
    }

    // Event path: no report, names, mode strings, package checks or Display.toString().
    static String compact(Context app) {
        return snapshot(app,false);
    }

    static String snapshot(Context app, boolean inspectType) {
        Display[] displays = visible(app);
        if (displays == null) return "屏幕未知";
        StringJoiner summary = new StringJoiner(" ", "屏幕[", "]");
        String primary = inspectType ? primaryName(displays) : null;
        for (Display d : displays) {
            String id = "?";
            try {
                int number = d.getDisplayId();
                id = String.valueOf(number);
                int power = d.getState();
                String status = state(power);
                int flags = d.getFlags();
                int link = connection(d);
                boolean valid=d.isValid();
                String role = number == Display.DEFAULT_DISPLAY ? "主" : wired(link) ? "有线线索"
                        : link == DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN ? "内置" : "待定";
                if (inspectType && number != Display.DEFAULT_DISPLAY) {
                    String name = d.getName();
                    Kind k = kind(type(d.toString(),name),link);
                    String reason = exclude(valid,number,flags,power==Display.STATE_ON,k,
                            primary!=null && primary.equals(name),link);
                    role = reason==null ? "有线候选" : k.label + (k==Kind.WIRED ? "/"+reason : "");
                }
                summary.add(id + "/" + (valid ? status : "失效") + "/" + role
                        + ((flags & Display.FLAG_PRIVATE) != 0 ? "/私有" : "")
                        + ((flags & Display.FLAG_PRESENTATION) != 0 ? "/展示" : ""));
            } catch (RuntimeException | LinkageError unavailable) {
                summary.add(id + "/读取异常");
            }
        }
        return summary.toString();
    }

    // API 26–35 has no public getType(). Accept only a known system field outside
    // the exact quoted display name. Discard ambiguous or unfamiliar formats.
    private static final Pattern TYPE = Pattern.compile(
            ", type (INTERNAL|BUILT_IN|EXTERNAL|HDMI|WIFI|VIRTUAL|OVERLAY)(?=,|\\})");

    static String type(String description, String name) {
        if (name == null || description == null) return "";
        String prefix = "DisplayInfo{\"" + name + "\"";
        int start = description.indexOf(prefix);
        if (start < 0) return "";
        Matcher field = TYPE.matcher(description).region(start + prefix.length(), description.length());
        if (!field.find()) return "";
        String result = field.group(1);
        return field.find() ? "" : result;
    }

    private static String tasks(Context app) {
        try {
            return app.getPackageManager().hasSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS)
                    ? "已声明" : "未声明";
        } catch (RuntimeException | LinkageError unavailable) {
            return "未知";
        }
    }

    static String primaryName(Display[] displays) {
        for (Display d : displays) {
            try {
                if (d.getDisplayId() == Display.DEFAULT_DISPLAY && d.isValid()) return d.getName();
            } catch (RuntimeException | LinkageError unavailable) {
                // An unreadable secondary must not hide other displays.
            }
        }
        return null;
    }

    private static String size(Display d) {
        try {
            Display.Mode mode = d.getMode();
            if (mode != null) return mode.getPhysicalWidth() + "×" + mode.getPhysicalHeight()
                    + "@" + Math.round(mode.getRefreshRate()) + "Hz";
        } catch (RuntimeException | LinkageError unavailable) {
            // Mode can disappear independently of the display's state.
        }
        return "尺寸未知";
    }

    enum Kind {
        INTERNAL("内置"), WIRED("有线"), SIMULATED("虚拟或模拟"), WIFI("无线"),
        UNKNOWN("证据不足"), HINT("仅有产品连接线索"), CONFLICT("类型与连接证据冲突");
        final String label;
        Kind(String label) { this.label = label; }
    }

    static Kind kind(String type, int link) {
        return switch (type) {
            case "VIRTUAL", "OVERLAY" -> Kind.SIMULATED;
            case "WIFI" -> Kind.WIFI;
            case "INTERNAL", "BUILT_IN" -> wired(link) ? Kind.CONFLICT : Kind.INTERNAL;
            case "EXTERNAL", "HDMI" -> link == DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN
                    ? Kind.CONFLICT : Kind.WIRED;
            default -> wired(link) ? Kind.HINT : link == DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN
                    ? Kind.INTERNAL : Kind.UNKNOWN;
        };
    }

    private static String exclude(boolean valid,int id,int flags,boolean on,Kind kind,boolean same,int link){
        return !valid ? "已失效" : id==Display.DEFAULT_DISPLAY ? "主屏"
                : (flags & Display.FLAG_PRIVATE)!=0 ? "私有屏"
                : !on ? "未处于 ON" : kind != Kind.WIRED ? kind.label
                : same && !wired(link) ? "同名屏缺少产品连接证据" : null;
    }
    private static String describeOne(Display d, int id, String primary, ArrayList<String> candidates, String description) {
        int state = d.getState(), flags = d.getFlags(), link = connection(d);
        String name = d.getName();
        boolean main = id == Display.DEFAULT_DISPLAY;
        boolean same = !main && primary != null && primary.equals(name);
        boolean restricted = (flags & Display.FLAG_PRIVATE) != 0;
        boolean presentation = (flags & Display.FLAG_PRESENTATION) != 0;
        String type = type(description, name);
        Kind kind = kind(type, link);
        String mode = size(d);
        boolean valid = d.isValid();
        boolean available = valid && !main && !restricted && state == Display.STATE_ON;
        String reason = exclude(valid,id,flags,state==Display.STATE_ON,kind,same,link);
        if (reason == null) candidates.add("id=" + id);
        String product = link == DeviceProductInfo.CONNECTION_TO_SINK_DIRECT ? "直连"
                : link == DeviceProductInfo.CONNECTION_TO_SINK_TRANSITIVE ? "转接"
                : link == DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN ? "内置" : "未知";
        return state(state) + " flags=0x" + Integer.toHexString(flags) + " " + mode
                + (main ? " 主屏" : "") + (restricted ? " 私有" : "") + " " + kind.label
                + "（类型 " + (type.isEmpty() ? "未知" : type) + "，产品连接 " + product + "）"
                + (same ? " 与主屏同名" : "")
                + "\n  公开展示条件 " + (!presentation ? "缺展示标志" : available ? "符合" : "不符合")
                + "，" + (reason == null ? "有线候选" : "排除有线候选（" + reason + "）");
    }

    static String describe(Context app) {
        return describe(app,Display::toString);
    }

    static String describe(Context app, Function<Display,String> descriptions) {
        StringBuilder report = new StringBuilder("可见逻辑屏（只读对照）\n系统多屏独立任务能力 ")
                .append(tasks(app)).append("，未测试单屏启动或实际出画")
                .append("\n候选只用于对照。缺少候选或逻辑屏 OFF 时，电视仍可能在镜像。");
        Display[] displays = visible(app);
        if (displays == null) return report.append("\n无法枚举，有线候选未知").toString();
        String primary = primaryName(displays);
        ArrayList<String> candidates = new ArrayList<>();
        boolean incomplete = false;
        for (Display d : displays) {
            String id = "?";
            try {
                int number = d.getDisplayId();
                id = String.valueOf(number);
                String row = describeOne(d, number, primary, candidates, descriptions.apply(d));
                report.append("\nid=").append(id).append(' ').append(row);
            } catch (RuntimeException | LinkageError unavailable) {
                incomplete = true;
                report.append("\nid=").append(id).append(" 读取异常，未列入候选");
            }
        }
        report.append("\n有线候选 ");
        report.append(candidates.isEmpty() ? "未发现" : String.join("、", candidates));
        if (candidates.size() > 1) report.append("（多个候选，无法唯一确定）");
        if (incomplete) report.append("（部分屏幕信息不完整）");
        return report.toString();
    }
}
