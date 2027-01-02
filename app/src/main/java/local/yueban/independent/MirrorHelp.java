package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.view.ViewGroup;
import android.widget.ListView;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Presentation only. No display lookup, session operation or settings write. */
final class MirrorHelp {
    static final String START = "合盖接电视后，若没有自动进入，请在小屏打开悦伴。";
    static final String CONNECTED = "已检测到电视连接，若画面未出可查看帮助";
    static final String TITLE = "电视没画面？";
    static final String STEPS = "请先确认电视已选对 HDMI 输入。仍然黑屏时，可在方便中断播放时重新插拔一次。若还没恢复，请到「更多检测」导出副屏诊断。";
    static final String RATIO = "上下有黑边？先选「自动匹配显示器（最高分辨率）」。效果不合适，可选「恢复系统默认尺寸」。";

    // Keep the original single-choice list, indices, listeners and footer.
    static void ratio(Activity owner,AlertDialog dialog){
        ListView list=dialog.getListView();
        ViewGroup parent=(ViewGroup)list.getParent();
        TextView note=new TextView(owner);
        note.setText(RATIO);
        note.setFocusable(false);
        note.setClickable(false);
        note.setSingleLine(false);
        note.setEllipsize(null);
        int index=parent.indexOfChild(list);
        if("tv:popup".equals(parent.getTag())){
            TvSettingsPopup.ratioNote(owner,dialog,list,note);
            return;
        }
        note.setTextColor(SettingsUi.ink(owner));
        note.setTextSize(14);
        int inset=Math.round(note.getTextSize());
        note.setPadding(inset,0,inset,inset/2);
        LinearLayout body=new LinearLayout(owner);
        body.setOrientation(LinearLayout.VERTICAL);
        ViewGroup.LayoutParams size=list.getLayoutParams();
        parent.removeViewAt(index);
        body.addView(note,-1,-2);
        body.addView(list,new LinearLayout.LayoutParams(-1,-2,1));
        parent.addView(body,index,size);
    }

    static final String NO_TARGET = "悦伴暂时找不到可单独调整的外接屏。如果电视已有画面，可以继续使用系统镜像。";

    static void toggle(TextView text) {
        text.setVisibility(text.getVisibility() == View.GONE ? View.VISIBLE : View.GONE);
    }

    static LinearLayout section(Context context) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        Button button = new Button(context);
        button.setText(TITLE);
        TextView text = new TextView(context);
        text.setText(STEPS);
        text.setVisibility(View.GONE);
        button.setOnClickListener(v -> toggle(text));
        box.addView(button, -1, -2);
        box.addView(text, -1, -2);
        return box;
    }

    static void hint(Context context, String message) {
        try {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show();
        } catch (RuntimeException unavailable) {
            // Losing a hint must not interrupt a handoff or dismiss the picker.
        }
    }
}
