package local.yueban.independent;

import java.util.function.Consumer;

/** Only fixed descriptions cross into the in-memory report. The shell reply
 * may contain unrelated diagnostics and must never be included verbatim. */
final class SamsungEntryDiagnostics {
    private SamsungEntryDiagnostics() {}

    static String reject(Consumer<String> diagnostic, String description) {
        if (diagnostic != null) diagnostic.accept("副屏入口未通过，" + description);
        return "";
    }

    // Codes are the failure statuses of the existing ENTRY checks, never
    // authorization tokens. Unknown or mixed output remains a rejection.
    static String reason(String row) {
        return switch (row) {
            case "unavailable-31" -> "未确认目标有线输出";
            case "unavailable-32" -> "未确认系统已解除输入限制";
            case "unavailable-33" -> "未读取到折叠状态";
            case "unavailable-34" -> "未确认设备处于合盖状态";
            case "unavailable-35" -> "未读取到显示状态覆盖信息";
            case "unavailable-36" -> "未确认显示状态覆盖已解除";
            case "unavailable-37" -> "未识别到三星双屏并发模式";
            case "unavailable-40" -> "副屏焦点涉及其他用户";
            case "unavailable-41" -> "未确认副屏焦点应用";
            case "unavailable-42" -> "副屏焦点应用不是悦伴首页";
            case "unavailable-43" -> "未确认副屏窗口焦点";
            case "unavailable-44" -> "副屏焦点窗口与悦伴首页不符";
            case "unavailable-45" -> "未确认副屏首页任务编号";
            case "unavailable-46" -> "主屏和副屏指向同一任务";
            case "unavailable-47" -> "主屏有焦点窗口但未确认对应应用";
            case "unavailable-48" -> "未确认主屏顶部任务属于当前机主且全屏可见";
            case "unavailable-49" -> "未识别到可用的主屏来源";
            case "unavailable-50" -> "三星桌面与主屏首页任务编号不一致";
            case "unavailable-51" -> "三星桌面未满足休眠首页条件";
            case "unavailable-52" -> "主屏来源属于受保护的系统页面";
            case "unavailable-53" -> "主屏悦伴页面不是首页";
            case "unavailable-54" -> "未确认主屏任务编号";
            case "unavailable-55" -> "主屏焦点窗口与来源不符";
            case "unavailable-56" -> "系统报告副屏焦点应用为空";
            case "unavailable-57" -> "系统报告副屏焦点窗口为空";
            case "unavailable-58" -> "缺少副屏窗口信息";
            case "unavailable-59" -> "缺少主屏窗口信息";
            default -> "未取得有效的入口检查结果";
        };
    }
}
