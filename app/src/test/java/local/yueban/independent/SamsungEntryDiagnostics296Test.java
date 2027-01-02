package local.yueban.independent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

/** Run the production entry script against local, immutable window snapshots. */
public class SamsungEntryDiagnostics296Test {
    private static final String HOME="local.yueban.android/local.yueban.independent.HomeActivity";
    private static final String SAMSUNG="com.sec.android.app.launcher/.activities.LauncherActivity";
    private static final String PLAYER="sample.privateplayer/.Player";
    private static final String SERVICES="""
        cmd(){ test "$*" = 'display get-displays' && echo 'Display id 0: type INTERNAL,
        Display id 1: type INTERNAL,
        Display id 54: type EXTERNAL, state OFF'; }
        dumpsys(){
          case "$*" in
            'window policy') echo 'inputRestricted=false' ;;
            device_state) echo 'mBaseState=Optional[DeviceState{identifier=0, name="CLOSED"}]
        mOverrideState=Optional.empty
        mDeviceStates={4=DeviceState{identifier=4, name="CONCURRENT_INNER_DEFAULT"}}' ;;
            'window displays') printf '%s' "$DUMP" ;;
            *) exit 70 ;;
          esac
        }
        """;
    private static final String INNER="""
        Display: mDisplayId=0 (organized)
          mSleeping=true
          mCurrentFocus=null
          mFocusedApp=null
            * Task{123 #105 type=home U=0 visible=true mode=fullscreen sz=1}
              * ActivityRecord{234 u0 %s t105}
        """.formatted(SAMSUNG);
    private static final String PANEL="""
        Display: mDisplayId=1 (organized)
          mCurrentFocus=Window{abc u0 %s}
          mFocusedApp=ActivityRecord{def u0 %s t207}
        """.formatted(HOME,HOME);
    private static final String FOCUSED="""
        Display: mDisplayId=0 (organized)
          mCurrentFocus=Window{abb u0 %s}
          mFocusedApp=ActivityRecord{eee u0 %s t105}
        """.formatted(PLAYER,PLAYER);
    private static final String PREFIX="副屏入口未通过，";

    private static String replay(String command,String services,String snapshot)throws Exception{
        assertEquals(SamsungDisplayProtocol.bind(SamsungDisplayProtocol.ENTRY,54,"").trim()+"-$?",command);
        for(String query:List.of("cmd display get-displays","dumpsys window policy",
                "dumpsys device_state","dumpsys window displays")){
            assertTrue(command.contains(query));
            assertEquals(command.indexOf(query),command.lastIndexOf(query));
        }
        assertFalse(command.contains("am start") || command.contains("input -") || command.contains("cmd device_state"));
        ProcessBuilder b=new ProcessBuilder("/bin/sh","-c",services+PermissionShellOutput.command(command));
        b.environment().put("DUMP",snapshot);
        Process shell=b.redirectErrorStream(true).start();
        assertTrue(shell.waitFor(5,TimeUnit.SECONDS));
        String output=new String(shell.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
        assertEquals(output,0,shell.exitValue());
        return PermissionShellOutput.completed(output);
    }
    private static void denied(String services,String windows,String expected)throws Exception{
        List<String> events=new ArrayList<>();
        String result=SamsungDisplayProtocol.prepareManual(54,command->{
            events.add("read");
            return replay(command,services,windows);
        },()->{fail("unexpected launcher release");return false;},events::add);
        assertEquals("",result);
        assertEquals(List.of("read",PREFIX+expected),events);
    }
    @Test public void policyAndStateFailuresIdentifyFirstBlockedCheck()throws Exception{
        String dump=INNER+PANEL;
        denied(SERVICES.replace("54:","21:"),dump,"未确认目标有线输出");
        denied(SERVICES.replace("inputRestricted=false","inputRestricted=true"),dump,"未确认系统已解除输入限制");
        denied(SERVICES.replace("mBaseState=","other="),dump,"未读取到折叠状态");
        denied(SERVICES.replace("CLOSED","OPENED"),dump,"未确认设备处于合盖状态");
        denied(SERVICES.replace("mOverrideState=","other="),dump,"未读取到显示状态覆盖信息");
        denied(SERVICES.replace("Optional.empty","Optional.busy"),dump,"未确认显示状态覆盖已解除");
        denied(SERVICES.replace("CONCURRENT_INNER_DEFAULT","UNKNOWN"),dump,"未识别到三星双屏并发模式");
    }
    @Test public void distinguishesMissingFocusFromExplicitNullAndOtherWindows()throws Exception{
        String app="mFocusedApp=ActivityRecord{def u0 "+HOME+" t207}";
        String window="mCurrentFocus=Window{abc u0 "+HOME+"}";
        denied(SERVICES,INNER,"缺少副屏窗口信息");
        denied(SERVICES,INNER+PANEL.replace(" u0 "," u10 "),"副屏焦点涉及其他用户");
        denied(SERVICES,INNER+PANEL.replace(app,""),"未确认副屏焦点应用");
        denied(SERVICES,INNER+PANEL.replace(app,"mFocusedApp=null"),"系统报告副屏焦点应用为空");
        denied(SERVICES,INNER+PANEL.replace(HOME,PLAYER),"副屏焦点应用不是悦伴首页");
        denied(SERVICES,INNER+PANEL.replace(window,""),"未确认副屏窗口焦点");
        denied(SERVICES,INNER+PANEL.replace(window,"mCurrentFocus=null"),"系统报告副屏焦点窗口为空");
        denied(SERVICES,INNER+PANEL.replace("abc u0 "+HOME,"abc u0 "+PLAYER),"副屏焦点窗口与悦伴首页不符");
        denied(SERVICES,INNER+PANEL.replace("t207","t0"),"未确认副屏首页任务编号");
        denied(SERVICES,INNER+PANEL.replace("t207","t105"),"主屏和副屏指向同一任务");
    }
    @Test public void explainsMissingSourceAndSleepingSamsungChecks()throws Exception{
        denied(SERVICES,PANEL,"缺少主屏窗口信息");
        denied(SERVICES,INNER.replace("mCurrentFocus=null","mCurrentFocus=Window{a u0 "+PLAYER+"}")+PANEL,
                "主屏有焦点窗口但未确认对应应用");
        denied(SERVICES,INNER.replace("visible=true","visible=false")+PANEL,"未确认主屏顶部任务属于当前机主且全屏可见");
        denied(SERVICES,"Display: mDisplayId=0\nmFocusedApp=null\n"+PANEL,"未识别到可用的主屏来源");
        denied(SERVICES,INNER.replace("t105","t311")+PANEL,"三星桌面与主屏首页任务编号不一致");
        denied(SERVICES,INNER.replace("mSleeping=true","mSleeping=false")+PANEL,"三星桌面未满足休眠首页条件");
    }
    @Test public void protectedSourcesAndWindowConflictsRemainBlocked()throws Exception{
        denied(SERVICES,FOCUSED.replace(PLAYER,"com.android.settings/.Settings")+PANEL,"主屏来源属于受保护的系统页面");
        denied(SERVICES,FOCUSED.replace(PLAYER,"local.yueban.android/.Other")+PANEL,"主屏悦伴页面不是首页");
        denied(SERVICES,FOCUSED.replace("t105","invalid")+PANEL,"未确认主屏任务编号");
        denied(SERVICES,FOCUSED.replace("abb u0 "+PLAYER,"abb u0 "+HOME)+PANEL,"主屏焦点窗口与来源不符");
    }
    @Test public void successPreservesExactReceiptsAndCallCounts()throws Exception{
        for(String source:List.of(PLAYER,HOME,SAMSUNG)){
            List<String> events=new ArrayList<>();
            String result=SamsungDisplayProtocol.prepareManual(54,command->{
                events.add("read");
                return replay(command,SERVICES,INNER.replace(SAMSUNG,source)+PANEL);
            },()->events.add("release"),events::add);
            assertEquals(source.equals(PLAYER)?"keep":source.equals(HOME)?"home 105":"samsung 105",result);
            assertEquals(source.equals(SAMSUNG)?List.of("read","read","release"):List.of("read","release"),events);
        }
    }
    @Test public void samsungRecheckReportsOneFailureAndNeverReleases()throws Exception{
        for(String second:List.of("samsung 106","unavailable-57","unavailable-57\n"+PLAYER)){
            List<String> events=new ArrayList<>();
            assertEquals("",SamsungDisplayProtocol.prepareManual(54,command->{
                events.add("read");return events.size()==1?"samsung 105":second;
            },()->{fail();return false;},events::add));
            String reason=second.equals("samsung 106")?"三星桌面复查结果不一致":
                    second.equals("unavailable-57")?"三星桌面复查时系统报告副屏焦点窗口为空":
                            "三星桌面复查时未取得有效的入口检查结果";
            assertEquals(List.of("read","read",PREFIX+reason),events);
        }
    }
    @Test public void malformedRowsNeverAuthorizeOrEnterReport()throws Exception{
        for(String row:List.of("","unavailable-91",PLAYER,"home 105\n"+PLAYER,"unavailable-31 "+PLAYER,"keep\nOK")){
            List<String> events=new ArrayList<>();
            assertEquals("",SamsungDisplayProtocol.prepareManual(54,c->row,()->{fail();return false;},events::add));
            assertEquals(List.of(PREFIX+"未取得有效的入口检查结果"),events);
        }
    }
    @Test public void invalidNumbersAndFailedReleaseAreDistinct()throws Exception{
        List<String> events=new ArrayList<>();
        assertEquals("",SamsungDisplayProtocol.prepareManual(1,c->{fail();return "";},()->false,events::add));
        assertEquals("",SamsungDisplayProtocol.prepareManual(54,c->"home 2147483648",()->{fail();return false;},events::add));
        assertEquals("",SamsungDisplayProtocol.prepareManual(54,c->"keep",()->false,events::add));
        IOException failure=new IOException(PLAYER);
        try{
            SamsungDisplayProtocol.prepareManual(54,c->"keep",()->{throw failure;},events::add);
            fail();
        }catch(IOException thrown){assertSame(failure,thrown);}
        assertEquals(List.of(PREFIX+"有线输出编号无效",PREFIX+"主屏任务编号超出范围",
                PREFIX+"副屏临时首页未满足交还条件",PREFIX+"交还副屏临时首页时发生异常"),events);
    }
}
