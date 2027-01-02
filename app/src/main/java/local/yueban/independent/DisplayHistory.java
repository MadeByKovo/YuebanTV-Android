package local.yueban.independent;

import java.util.ArrayDeque;
import java.util.Locale;

/** In-process only. IDs belong to the current connection. No Activity or Display references. */
final class DisplayHistory {
    private static final int ATTEMPTS=8, CHANGES=16;
    private final ArrayDeque<Attempt> attempts=new ArrayDeque<>(ATTEMPTS);
    private final ArrayDeque<String> changes=new ArrayDeque<>(CHANGES);
    private String lastChange;
    private int sequence;

    enum Origin {
        MANUAL("小屏直接进入"), RETRY("恢复双屏"), FOLD("自动合盖"),
        WAKE("亮屏恢复"), RECONNECT("重新接线");
        final String label;
        Origin(String label){this.label=label;}
    }

    enum Step {
        CHECKING("正在检查"), RETRY("等待重查"), INTERRUPTED("已中断，未确认挂窗"),
        MISSED("未取得有效并发回执"), STALE("已有回执，窗口或会话条件已变化"),
        FALLBACK("并发未确认，满足备用流程前提"), REQUESTED("已请求并发遥控，等待窗口"),
        DENIED("系统拒绝遥控窗口"), ATTACHED("并发遥控窗口已挂载");
        final String text;
        Step(String text){this.text=text;}
    }

    private static final class Attempt {
        final long ticket,start;
        final String header,screens;
        String refusal;
        Step step=Step.CHECKING;
        long elapsed;
        Attempt(long ticket,long now,String header,String screens){
            this.ticket=ticket;
            this.start=now;
            this.header=header;
            this.screens=screens;
        }
    }

    synchronized void start(long ticket,long now,long wall,Origin origin,int sink,String screens){
        if(attempts.size()==ATTEMPTS)attempts.removeFirst();
        String header=String.format(Locale.ROOT,"%tT  第%d次  %s  输出=%d",wall,++sequence,origin.label,sink);
        attempts.addLast(new Attempt(ticket,now,header,screens));
    }

    // A late response belongs only to its submitting ticket, even after another fold.
    synchronized void reject(long ticket,String reason){
        for(Attempt a:attempts)if(a.ticket==ticket && a.refusal==null){
            a.refusal=reason;
            return;
        }
    }
    synchronized void progress(long ticket,long now,Step step){
        Attempt a=attempts.peekLast();
        if(a==null || a.ticket!=ticket)return;
        if(a.step!=Step.CHECKING && a.step!=Step.REQUESTED)return;
        a.step=step;
        a.elapsed=Math.max(0,now-a.start);
    }
    synchronized void observe(long wall,String text){
        if(text.equals(lastChange))return;
        lastChange=text;
        if(changes.size()==CHANGES)changes.removeFirst();
        changes.addLast(String.format(Locale.ROOT,"%tT  %s",wall,text));
    }
    synchronized String summary(){
        StringBuilder b=new StringBuilder("并发尝试 · 最近 8 次，按发生顺序");
        if(attempts.isEmpty())b.append("\n暂无并发请求。普通镜像和独立桌面可单独运行");
        for(Attempt a:attempts){
            b.append('\n').append(a.header).append("\n  当时屏幕  ").append(a.screens);
            if(a.refusal!=null)b.append("\n  首次拒绝  ").append(a.refusal);
            b.append("\n  阶段  ").append(a.step.text);
            if(a.step!=Step.CHECKING)b.append("  +").append(a.elapsed).append(" ms");
        }
        b.append("\n\n显示变化和悦伴窗口 · 最近 16 条");
        if(changes.isEmpty())b.append("\n暂无记录");
        for(String change:changes)b.append('\n').append(change);
        return b.toString();
    }
}
