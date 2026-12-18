package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.concurrent.*;

/** User-owned display corrections; never edits ROM associations or play history. */
public final class GameMetadataEditorActivity extends Activity {
    private static final int PICK_IMAGE=7392;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private GameLibrary library;private GameLibrary.Game game;
    private TextView status,source;private EditText query,title,overview;private LinearLayout results;private ImageView poster;
    private boolean busy;private int generation;
    private GameCenterUi ui;
    @Override public void onCreate(Bundle state){super.onCreate(state);ScreenPreferences.apply(this,getResources().getConfiguration());library=new GameLibrary(this);game=library.lookup(getIntent().getStringExtra("id"));if(game==null){finish();return;}
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            |WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        ui = new GameCenterUi(this);
        LinearLayout stage = ui.page("编辑游戏资料");
        editorScroll=new ScrollView(this);
        ScrollView scroll=editorScroll;
        scroll.setFillViewport(true);
        stage.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(stage);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setFocusableInTouchMode(true);
        int width=getResources().getConfiguration().screenWidthDp;
        int inset=dp(Math.max(12,(width-Math.min(740,width-32))/2));
        page.setPadding(inset,dp(16),inset,dp(24));
        scroll.addView(page);
        LinearLayout hero=new LinearLayout(this);
        header=hero;
        hero.setFocusable(true);
        ui.control(hero);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(hero);
        int size=dp(width<380?82:116);
        poster=new ImageView(this);
        poster.setBackground(ui.skin.inset(dp(12)));
        poster.setClipToOutline(true);
        poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
        poster.setContentDescription("当前游戏封面");
        hero.addView(poster,new LinearLayout.LayoutParams(size,size));
        LinearLayout info=new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(16),0,0,0);
        hero.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        gameName=label(game.title,width<380?20:26);
        gameName.setTypeface(Typeface.DEFAULT_BOLD);
        GameCenterUi.fitTitle(gameName, false);
        info.addView(gameName);
        source=label("",13);
        source.setTextColor(ui.skin.muted);
        info.addView(source);
        LinearLayout body=section(page,"编辑资料");
        status=label("名称和简介保存在本机，重新扫描时保留。",13);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        body.addView(label("游戏名称",16));title=field(false);title.setTag("game-editor:title");body.addView(title);
        body.addView(label("简介",16));overview=field(true);overview.setTag("game-editor:overview");overview.setMinLines(3);body.addView(overview);
        button(body,"保存名称与简介","game-editor:save",()->{if(busy)return;try{library.editText(game,title.getText().toString(),overview.getText().toString());reloadFields();status.setText("已保存游戏名称与简介。");}catch(Exception e){status.setText("尚未保存：请检查存储空间和文字长度。名称1–300字、简介最多12000字。");}});
        button(body,"从手机选择封面","game-editor:local",()->{if(busy)return;try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),PICK_IMAGE);}catch(Exception e){status.setText("没有可用的图片选择器");}});
        if(android.os.Build.VERSION.SDK_INT>=34 && (RetroGames.owned(game.id)||"Switch".equals(game.platform))){
            TextView toggle=ui.action(captureLabel(),()->{
                boolean on=!GameCoverCapture.enabled(this);
                GameCoverCapture.enabled(this,on);
                ((TextView)getWindow().getDecorView().findViewWithTag("game-editor:autocover")).setText(captureLabel());
                status.setText(on?"已开启。仅截取从悦伴启动的游戏窗口，图片只保存在本机。":"已关闭自动补图。已有封面会保留。");
            });
            toggle.setTag("game-editor:autocover");
            ui.addRow(body,toggle);
            body.addView(label("适用于全部 Eden 和 RetroArch 游戏。需开启悦伴手机遥控辅助服务，游戏中可用手机遥控更换封面。",13));
        }
        body=section(page,"本机名称匹配");query=field(false);query.setHint("游戏名称");query.setText(game.english.isEmpty()?GameMetadata.clean(game.title):game.english);query.setTag("game-editor:query");body.addView(query);
        button(body,"搜索候选资料","game-editor:search",this::search);
        results=new LinearLayout(this);results.setOrientation(LinearLayout.VERTICAL);body.addView(results);
        reloadFields();if(state!=null){title.setText(state.getString("title",title.getText().toString()));overview.setText(state.getString("overview",overview.getText().toString()));query.setText(state.getString("query",query.getText().toString()));}
        showPoster();
        if (!page.isInTouchMode()) header.requestFocus();
    }
    private int navigationKey = KeyEvent.KEYCODE_UNKNOWN;

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (event.getAction() == KeyEvent.ACTION_UP && navigationKey == key) {
            navigationKey = KeyEvent.KEYCODE_UNKNOWN;
            return true;
        }
        View focused = getCurrentFocus();
        WindowInsets insets = getWindow().getDecorView().getRootWindowInsets();
        if (event.getAction() != KeyEvent.ACTION_DOWN || title == null ||
                (android.os.Build.VERSION.SDK_INT >= 30 && insets != null && insets.isVisible(WindowInsets.Type.ime()))) {
            return super.dispatchKeyEvent(event);
        }
        if ((key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER)
                && focused instanceof EditText) {
            getSystemService(android.view.inputmethod.InputMethodManager.class)
                    .showSoftInput(focused, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        } else if (key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_DPAD_UP) {
            java.util.ArrayList<View> controls = new java.util.ArrayList<>();
            collectControls(findViewById(android.R.id.content), controls);
            if (controls.isEmpty()) return super.dispatchKeyEvent(event);
            int current = controls.indexOf(focused);
            int next = current < 0 ? 0 : current + (key == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1);
            View target = controls.get(Math.max(0, Math.min(next, controls.size() - 1)));
            target.requestFocusFromTouch();
            if (target == header) editorScroll.scrollTo(0, 0);
            else target.requestRectangleOnScreen(new Rect(0, 0, target.getWidth(), target.getHeight()));
        } else {
            return super.dispatchKeyEvent(event);
        }
        navigationKey = key;
        return true;
    }

    private void collectControls(View view, java.util.List<View> controls) {
        if (view.getVisibility() != View.VISIBLE || !view.isEnabled()) return;
        if (view == header || view instanceof EditText || (view instanceof TextView && view.isClickable())) {
            controls.add(view);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collectControls(group.getChildAt(i), controls);
        }
    }

    private ScrollView editorScroll;
    private LinearLayout header;

    private TextView gameName;

    private LinearLayout section(LinearLayout page, String heading) {
        LinearLayout group = ui.column();
        group.setPadding(dp(14), dp(10), dp(14), dp(14));
        group.setBackground(ui.skin.inset(dp(14)));
        ui.addRow(page, group);
        group.addView(ui.heading(heading, 19));
        return group;
    }

    private int dp(int value) { return ui.dp(value); }

    private TextView label(String text, int size) {
        TextView label = ui.label(text, size, false);
        label.setPadding(0, dp(8), 0, dp(8));
        return label;
    }

    private EditText field(boolean multiline) { return ui.input("", multiline); }

    private String captureLabel(){
        return "缺封面时自动截取游戏画面  ·  "+(GameCoverCapture.enabled(this)?"已开启":"已关闭");
    }
    private void button(LinearLayout parent, String text, String tag, Runnable action) {
        TextView button = ui.action(text, action);
        button.setTag(tag);
        ui.addRow(parent, button);
    }

    private void reloadFields() {
        GameLibrary.Game current = library.lookup(game.id);
        if (current != null) game = current;
        gameName.setText(game.title);
        title.setText(game.title);
        overview.setText(library.overview(game));
        source.setText(GameCenterUi.facts(game.platform,
                library.details(game).optBoolean("manual") ? "已手动编辑" : "本机资料"));
    }

    private void search() {
        if (busy) return;
        String term = query.getText().toString().trim();
        if (term.isEmpty()) { status.setText("请输入游戏名称"); return; }
        busy = true;
        status.setText("正在搜索本机名称…");
        results.removeAllViews();
        worker.execute(() -> {
            try {
                JSONArray found = GameMetadata.get(this).candidates(term);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    busy = false;
                    status.setText(found.length() == 0 ? "没有找到匹配的游戏" : "选择候选以核对游戏名称");
                    for (int i = 0; i < found.length(); i++) {
                        JSONObject candidate = found.optJSONObject(i);
                        button(results, candidate.optString("title"),
                                "game-editor:candidate:" + candidate.optString("titleId"), () -> preview(candidate));
                    }
                });
            } catch (Exception unavailable) {
                done("本机名称暂时无法读取，仍可直接编辑资料。", false);
            }
        });
    }

    private void preview(JSONObject candidate) {
        GameCenterUi.Panel panel = ui.new Panel("确认游戏资料", false);
        LinearLayout list = panel.scrollBody();
        list.addView(ui.heading(candidate.optString("title"), 18));
        list.addView(ui.label("应用后保留当前简介、封面及游玩记录。", 14, true));
        View apply = ui.action("应用名称", () -> {
            try {
                JSONObject names = new JSONObject().put("title", candidate.getString("title"));
                if (!library.overview(game).isEmpty()) names.put("overview", library.overview(game));
                library.metadata(game, candidate.optString("titleId"), names, true);
                reloadFields();
                showPoster();
                status.setText("已应用游戏名称。");
                panel.dismiss();
            } catch (Exception unavailable) {
                ui.notice("资料未能保存，请重试");
            }
        });
        ui.addRow(list, apply);
        panel.open(apply);
    }
    private static Bitmap decode(InputStream in)throws Exception{ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>8*1024*1024)throw new IOException();bytes.write(b,0,n);}byte[] raw=bytes.toByteArray();BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(raw,0,raw.length,opt);opt.inSampleSize=1;while(opt.outWidth/opt.inSampleSize>800||opt.outHeight/opt.inSampleSize>800)opt.inSampleSize*=2;opt.inJustDecodeBounds=false;return BitmapFactory.decodeByteArray(raw,0,raw.length,opt);}
    private void showPoster() {
        final int version = ++generation;
        final GameLibrary.Game snapshot = game;
        poster.setImageDrawable(null);
        worker.execute(() -> {
            Bitmap image = null;
            try (InputStream input = GameImageLoader.openLocal(this, snapshot.artKey + "-cover")) {
                image = decode(input);
            } catch (Exception unavailable) { }
            Bitmap bitmap = image;
            runOnUiThread(() -> {
                if (!isDestroyed() && version == generation) poster.setImageBitmap(bitmap);
            });
        });
    }
    private void done(String message,boolean refresh){runOnUiThread(()->{if(isDestroyed())return;busy=false;status.setText(message);if(refresh){reloadFields();showPoster();}});}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request!=PICK_IMAGE||result!=RESULT_OK||data==null||data.getData()==null)return;if(busy)return;busy=true;status.setText("正在保存本地封面…");android.net.Uri uri=data.getData();worker.execute(()->{try(InputStream input=getContentResolver().openInputStream(uri)){if(input==null)throw new IOException();String key=GameMetadata.importImage(this,input);library.localArt(game,key);done("本地封面已保存，离线也可显示。",true);}catch(Exception e){done("图片无效或过大，请选择小于8MB、3200万像素以内的图片。",false);}});}
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);if(title==null||overview==null||query==null)return;state.putString("title",title.getText().toString());state.putString("overview",overview.getText().toString());state.putString("query",query.getText().toString());}
    @Override protected void onDestroy(){generation++;worker.shutdownNow();super.onDestroy();}
}
