package local.yueban.independent;

import android.app.*;
import android.os.Bundle;
import android.content.*;
import android.net.Uri;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/** Read-only saved records view; no directory scan, grant, import or preference write. */
public final class GameRecordsActivity extends Activity {
    static final int EXPORT=7391;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private GameLibrary library;
    private String exportSnapshot;
    private GameCenterUi ui;
    private DisplayManager displays;
    private boolean external;
    private int phoneUi,phoneCutout;
    private boolean phoneFullscreen;
    private final DisplayManager.DisplayListener outputChanges=new DisplayManager.DisplayListener(){
        @Override public void onDisplayAdded(int id){syncOutput();}
        @Override public void onDisplayChanged(int id){syncOutput();}
        @Override public void onDisplayRemoved(int id){syncOutput();}
    };

    // On One UI, a wired mirror can be reported as a logical display in STATE_OFF.
    // Only the TV needs the full frame. Restore the original phone window on disconnect.
    private void syncOutput(){
        if(isFinishing() || isDestroyed())return;
        boolean now=MonitorLayout.windowOutput(this);
        if(now==external)return;
        Window window=getWindow();
        View decor=window.getDecorView();
        int fullscreen=WindowManager.LayoutParams.FLAG_FULLSCREEN;
        if(now){
            phoneUi=decor.getSystemUiVisibility();
            phoneFullscreen=(window.getAttributes().flags & fullscreen)!=0;
            if(Build.VERSION.SDK_INT>=28)phoneCutout=window.getAttributes().layoutInDisplayCutoutMode;
            window.addFlags(fullscreen);
            MonitorLayout.fitWindow(this);
        }else{
            if(Build.VERSION.SDK_INT>=30)window.setDecorFitsSystemWindows(true);
            if(Build.VERSION.SDK_INT>=28){
                WindowManager.LayoutParams params=window.getAttributes();
                params.layoutInDisplayCutoutMode=phoneCutout;
                window.setAttributes(params);
            }
            if(!phoneFullscreen)window.clearFlags(fullscreen);
            decor.setSystemUiVisibility(phoneUi);
        }
        external=now;
        decor.requestApplyInsets();
        decor.requestLayout();
    }
    @Override protected void onStart(){
        super.onStart();
        displays=getApplicationContext().getSystemService(DisplayManager.class);
        if(displays!=null)displays.registerDisplayListener(outputChanges,null);
        syncOutput();
    }
    @Override protected void onStop(){
        if(displays!=null)displays.unregisterDisplayListener(outputChanges);
        displays=null;
        super.onStop();
    }
    @Override public void onMultiWindowModeChanged(boolean multi,android.content.res.Configuration config){
        super.onMultiWindowModeChanged(multi,config);
        syncOutput();
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScreenPreferences.apply(this, getResources().getConfiguration());
        syncOutput();
        library = new GameLibrary(this);
        if (state != null) exportSnapshot = state.getString("localGameExportV2");
        ui = new GameCenterUi(this);
        LinearLayout page = ui.page("已保存游戏");
        ScrollView scroll = new ScrollView(this);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout body = ui.column();
        scroll.addView(body);
        setContentView(page);
        TextView export = ui.action("导出游戏清单", this::chooseExport);
        ui.addRow(body, export);
        if (library.recordsMalformed())
            ui.addRow(body, ui.label("部分旧记录暂时无法读取，可导出留存。", 14, true));
        java.util.List<GameLibrary.Game> games = library.savedGames();
        for (GameLibrary.Game game : games) addRecord(body, game.title, game.platform, game.id, library.uri(game));
        int classicCount = 0;
        if(NavigationPreferences.CLASSIC_GAMES_ENABLED) try {
            for (org.json.JSONObject game : ClassicUserCatalog.all(this)) {
                addRecord(body, game.optString("title"), game.optString("platform"),
                        game.optString("image"), game.optString("uri"));
                classicCount++;
            }
        } catch (org.json.JSONException malformed) {
            ui.addRow(body, ui.label("部分经典游戏记录暂时无法读取。", 14, true));
        }
        if (games.isEmpty() && classicCount == 0)
            ui.addRow(body, ui.empty("还没有已保存的游戏"));
        if (!page.isInTouchMode()) export.requestFocus();
        if (state == null && getIntent().getBooleanExtra("export", false)) export.post(this::chooseExport);
    }

    private void addRecord(LinearLayout body, String title, String platform, String id, String file) {
        TextView row = ui.action(title + "\n" + platform, () -> {
            GameCenterUi.Panel panel = ui.new Panel("详细资料", false);
            LinearLayout list = panel.scrollBody();
            list.addView(ui.heading(title, 17));
            ui.addRow(list, ui.label(platform, 14, true));
            TextView details = ui.label("", 14, false);
            ui.addRow(list, details);
            worker.execute(() -> {
                String status = fileStatus(this, file);
                runOnUiThread(() -> {
                    if (panel.isShowing()) details.setText(status + "\n\n游戏 ID\n" + id +
                            "\n\n文件地址\n" + (file.isEmpty() ? "未关联文件" : file));
                });
            });
            panel.open(panel.back);
        });
        ui.addRow(body, row);
        worker.execute(() -> {
            String status = fileStatus(this, file);
            runOnUiThread(() -> {
                if (!isDestroyed()) row.setText(title + "\n" + GameCenterUi.facts(platform, status));
            });
        });
    }

    static String fileStatus(Context context,String uri){
        if(uri.isEmpty())return "未关联文件";
        try(android.os.ParcelFileDescriptor fd=context.getContentResolver().openFileDescriptor(Uri.parse(uri),"r")){
            return fd==null?"文件暂不可读取":"文件可读取";
        }catch(SecurityException e){return "缺少文件读取授权";}
        catch(Exception e){return "文件暂不可读取";}
    }
    private void chooseExport(){
        try{exportSnapshot=library.exportSaved().toString(2);
            Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE,"FlipBox-saved-games.json");
            startActivityForResult(i,EXPORT);
        }catch(Exception e){ui.notice("无法打开导出入口，原记录已保留");}
    }
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putString("localGameExportV2",exportSnapshot);}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=EXPORT)return;
        String snapshot=exportSnapshot;exportSnapshot=null;
        if(result!=RESULT_OK||data==null||data.getData()==null||snapshot==null)return;
        Uri destination=data.getData();worker.execute(()->{
            boolean ok=false;
            try(OutputStream out=getContentResolver().openOutputStream(destination,"wt")){if(out==null)throw new IOException();out.write(snapshot.getBytes(StandardCharsets.UTF_8));ok=true;}catch(Exception ignored){}
            final boolean success=ok;runOnUiThread(()->{if(!isDestroyed())ui.notice(success ? "游戏清单已导出" : "导出未完成，原记录已保留");});
        });
    }
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
