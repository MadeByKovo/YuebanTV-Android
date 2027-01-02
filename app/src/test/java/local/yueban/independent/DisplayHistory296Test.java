package local.yueban.independent;

import org.junit.Test;
import static org.junit.Assert.*;
import local.yueban.independent.DisplayHistory.Origin;
import local.yueban.independent.DisplayHistory.Step;

public class DisplayHistory296Test {
    private final DisplayHistory history=new DisplayHistory();
    @Test public void foldSuccessKeepsColdStartRefusal(){
        history.start(1,1000,5000,Origin.MANUAL,54,"0/OFF 1/ON");
        history.reject(1,"未发现来源");
        history.reject(1,"不应覆盖");
        history.progress(1,1345,Step.FALLBACK);
        history.progress(1,1490,Step.INTERRUPTED);
        history.start(3,3000,4000,Origin.FOLD,54,"0/ON 1/ON");
        history.progress(3,3260,Step.REQUESTED);
        history.progress(3,3360,Step.ATTACHED);
        history.progress(3,3590,Step.INTERRUPTED);
        String report=history.summary();
        for(String s:new String[]{"小屏直接进入","输出=54","首次拒绝  未发现来源","0/OFF 1/ON",
                "+345 ms","自动合盖","0/ON 1/ON","并发遥控窗口已挂载","+360 ms"})
            assertTrue(report,report.contains(s));
        assertFalse(report.contains("不应覆盖"));
        assertFalse(report.contains("已中断"));
        assertTrue(report.indexOf("未发现来源")<report.indexOf("自动合盖"));
    }
    @Test public void oldResponseCanExplainOnlyItsOwnAttempt(){
        history.start(2,10,20,Origin.RETRY,42,"old");
        history.progress(2,19,Step.INTERRUPTED);
        history.start(4,20,21,Origin.RECONNECT,42,"new");
        history.reject(2,"晚到的结果");
        history.progress(2,40,Step.ATTACHED);
        history.progress(4,21,Step.RETRY);
        String s=history.summary();
        assertTrue(s,s.indexOf("晚到的结果")>s.indexOf("old"));
        assertTrue(s.indexOf("晚到的结果")<s.indexOf("new"));
        assertTrue(s.contains("已中断"));
        assertFalse(s.contains("窗口已挂载"));
        assertTrue(s.contains("等待重查"));
    }
    @Test public void attemptBoundAndLateDroppedReceipt(){
        for(int n=1;n<=10;n++)history.start(n,n,n,Origin.WAKE,n,"x");
        history.reject(2,"已淘汰");
        String s=history.summary();
        assertFalse(s.contains("第2次"));
        assertFalse(s.contains("已淘汰"));
        assertTrue(s.contains("第3次"));
        assertTrue(s.contains("第10次"));
        assertEquals(8,s.split("亮屏恢复",-1).length-1);
    }
    @Test public void repeatedCallbacksCannotEvictOtherEventsOrAttempts(){
        history.start(9,1,2,Origin.FOLD,13,"source");
        for(int i=0;i<17;i++)history.observe(i,"编号"+i+"!");
        for(int i=0;i<100;i++)history.observe(90+i,"编号16!");
        String s=history.summary();
        assertTrue(s.contains("source"));
        assertFalse(s.contains("编号0!"));
        assertTrue(s.contains("编号1!"));
        assertEquals(16,s.split("编号",-1).length-1);
        history.observe(200,"编号1!");
        assertEquals(16,history.summary().split("编号",-1).length-1);
    }
}
