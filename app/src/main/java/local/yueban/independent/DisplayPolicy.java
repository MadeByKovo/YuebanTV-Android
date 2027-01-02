package local.yueban.independent;

import java.util.HashSet;
import java.util.List;

/**
 * Pure display decision shared by the application and offline replay.
 * generation is a local connection instance, never an Android display ID.
 * Replace it on unplug, process/user change, or loss of physical continuity.
 */
final class DisplayPolicy {
    enum Link { LOCAL, WIRED, WIFI, SIMULATED, PRIVATE, UNKNOWN, CONFLICT }
    enum Capability { UNKNOWN, YES, NO }
    enum Playback { UNKNOWN, PLAYING, IDLE }
    enum Pending { NONE, SUBMITTED, OUTCOME_UNKNOWN, ACTIVITY_REFUSED, PRESENTATION_REFUSED, WRONG_WINDOW }
    enum Action {
        PRESERVE, PAUSE, SELECT_OUTPUT, CHECK_ONLY, KEEP_SEPARATE,
        TRY_ACTIVITY, TRY_PRESENTATION, RELEASE_OWN_PROBE
    }
    record Screen(int id, Link link, boolean on, Capability activity, Capability presentation) {}
    record Control(int id, boolean localInputVerified, boolean ownWindowVisible) {}
    // Evidence comes from a separate observer. No reuse of a receipt across a reconnection.
    record Window(long generation, int output, int contentDisplay, boolean independentContent,
                  boolean sameUser, boolean verifiedTask, boolean confirmedOutput) {}
    record Session(long generation, int target, Pending pending, boolean ownsProbe) {}
    record Snapshot(long generation, List<Screen> screens, Control control, Window window, Session session,
                    boolean safeFocus, boolean exited, boolean separateRequested, Playback playback) {}
    record Decision(Action action, Integer target, String reason) {}

    private static Decision stay(String reason) { return new Decision(Action.PRESERVE,null,reason); }
    private static Decision hold(String reason) { return new Decision(Action.PAUSE,null,reason); }
    static Decision decide(Snapshot s) {
        if (s.exited()) return stay("已退出，禁止后台拉回");
        if (s.generation()<=0 || !s.safeFocus()) return hold("连接、用户和焦点尚未核实");
        var control=s.control();
        if (control==null || !control.localInputVerified() || !control.ownWindowVisible())
            return hold("本机可操作窗口未确认");
        var session=s.session();
        var window=s.window();
        if ((session!=null && session.generation()!=s.generation()) ||
                (window!=null && window.generation()!=s.generation()))
            return hold("连接已变化，丢弃旧结果后重新观察");
        boolean local=false,source=false;
        Screen only=null,known=null;
        int count=0;
        var ids=new HashSet<Integer>();
        for (Screen screen:s.screens()) {
            if (screen.id()<0 || !ids.add(screen.id())) return hold("屏幕列表不一致");
            if (window!=null && screen.id()==window.contentDisplay())
                source=screen.link()==Link.LOCAL || (screen.link()==Link.WIRED && screen.id()==window.output());
            if (screen.id()==control.id()) {
                local=screen.on() && screen.link()==Link.LOCAL;
            } else if (screen.link()==Link.WIRED) {
                count++;
                only=screen;
                if (window!=null && screen.id()==window.output()) known=screen;
            }
        }
        if (!local) return hold("保留唯一入口，重新核对触屏");
        if (session!=null && session.pending()!=Pending.NONE) {
            if (session.pending()==Pending.WRONG_WINDOW)
                return session.ownsProbe()
                        ? new Decision(Action.RELEASE_OWN_PROBE,null,"只撤回本次创建且仍归本次所有的测试窗口")
                        : hold("窗口落错屏，无法确认归属");
            if (session.pending()==Pending.PRESENTATION_REFUSED)
                return stay("展示窗口已被拒绝，不重复尝试");
            if (session.pending()!=Pending.ACTIVITY_REFUSED)
                return new Decision(Action.CHECK_ONLY,null,"已提交或结果不明，不重复启动");
        }
        if (count==0) return stay("缺少可靠的有线目标，保留现有画面");
        if (window!=null) {
            if (known==null || !window.sameUser() || !window.verifiedTask() || !window.confirmedOutput()
                    || !source ||
                    (session!=null && session.target()!=known.id()))
                return hold("已有画面的归属尚未确认");
            if (window.contentDisplay()==control.id() || !window.independentContent())
                return stay("保留同屏镜像，不用遥控页替换内容");
            return new Decision(Action.KEEP_SEPARATE,known.id(),"已有独立内容与控制窗口，复用原任务");
        }
        if (!s.separateRequested()) return stay("保留本机和现有镜像");
        if (count!=1) return new Decision(Action.SELECT_OUTPUT,null,"多个输出，等待明确选择");
        if (session!=null && session.target()!=only.id()) return hold("有线目标已变化");
        if (s.playback()!=Playback.IDLE) return stay("正在播放或状态未明");
        if (!only.on()) return stay("逻辑屏未亮，保留可能存在的系统镜像");
        if (session==null || session.pending()==Pending.NONE) {
            if (only.activity()==Capability.YES)
                return new Decision(Action.TRY_ACTIVITY,only.id(),"保留本机入口，只请求一次独立任务");
            if (only.activity()==Capability.UNKNOWN) return stay("独立任务能力待核实");
        }
        if (only.presentation()==Capability.YES)
            return new Decision(Action.TRY_PRESENTATION,only.id(),"仅尝试展示悦伴自有内容");
        return stay("没有已确认的分屏能力");
    }
}
