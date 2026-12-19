package local.yueban.independent;

import android.app.*;import android.content.*;import android.graphics.Color;import android.os.*;import android.view.*;import android.widget.*;
import androidx.media3.common.*;import androidx.media3.datasource.*;import androidx.media3.exoplayer.*;import androidx.media3.exoplayer.source.*;import androidx.media3.ui.*;
import java.util.*;import java.util.concurrent.*;

/** Media3 playback for videos selected through Android Documents or user-configured HTTPS WebDAV. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class LocalVideoActivity extends Activity {
 private final ExecutorService worker=Executors.newSingleThreadExecutor();private final Handler main=new Handler(Looper.getMainLooper());
 private AlertDialog errorDialog;
 private AlertDialog panelDialog;private Runnable panelBack;private final PlayerRemoteKeys remoteKeys=new PlayerRemoteKeys();
 private AlertDialog nextDialog;private Runnable nextTick;private boolean transitioning;
 private TextView remoteHint;
 private Button qualityButton;
 private ScrollView preparationScroll;private LinearLayout preparationCopy;private FrameLayout playerRoot;
 private FrameLayout preparation;private boolean firstFrame;
 private AmbientStyle ambient;
 private long startupAt;private boolean startupReadyReported;
 private NativePlaybackSession nativeSession;
 private ExoPlayer player;private PlayerView view;private TextView status;private String id,name,path;private boolean active,loading;private org.json.JSONObject davConfig;private int generation,stalls;private long waiting,waitTotal;
 private final Runnable tick=new Runnable(){public void run(){if(player==null)return;save();trace("STAT pos="+player.getCurrentPosition()+" buffered="+player.getTotalBufferedDuration()+" state="+player.getPlaybackState()+" stalls="+stalls+" wait="+waitTotal+" dropped="+(player.getVideoDecoderCounters()==null?0:player.getVideoDecoderCounters().droppedBufferCount));main.postDelayed(this,5000);}};
 @Override protected void attachBaseContext(Context base){super.attachBaseContext(ScreenPreferences.wrap(base));}
 @Override public void onCreate(Bundle state){super.onCreate(state);if(!PosterMediaSection.ENABLED){finish();return;}id=getIntent().getStringExtra("id");name=getIntent().getStringExtra("name");if(id==null||name==null||!LocalVideoLibrary.supports(id)){finish();return;}
  ambient=new AmbientStyle(this,getResources().getDisplayMetrics().widthPixels,getResources().getDisplayMetrics().heightPixels,new HomeStore(this).reduceMotion());
  if(Build.VERSION.SDK_INT>=33)BackCallbacks.register(this);MonitorLayout.fitWindow(this);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);getWindow().getDecorView().setSystemUiVisibility(5894);
  FrameLayout root=new FrameLayout(this);playerRoot=root;root.setBackgroundColor(Color.BLACK);view=new PlayerView(this);view.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
  // The full-screen video keeps remote focus without Samsung's pale focus overlay.
  // Individual transport controls retain their own focus feedback.
  view.setDefaultFocusHighlightEnabled(false);view.setShowSubtitleButton(false);view.setControllerShowTimeoutMs(4000);view.setShowNextButton(false);view.setShowPreviousButton(false);root.addView(view,new FrameLayout.LayoutParams(-1,-1));status=new TextView(this);status.setTextColor(Color.WHITE);status.setTextSize(18);status.setPadding(24,20,24,20);status.setBackgroundColor(0x99000000);root.addView(status,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));buildPreparation(root);setContentView(root);addQualityControl();root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol||b-t!=ob-ot)fitPlayerOverlays(r-l,b-t);});
 }
 static Intent intent(Context context,String id,String title){return new Intent(context,LocalVideoActivity.class).putExtra("id",id).putExtra("name",title);}
 @Override protected void onStart(){super.onStart();if(isFinishing())return;active=true;resolve();}
 private void resolve(){
  if(player!=null||loading)return;
  loading=true;firstFrame=false;startupAt=SystemClock.elapsedRealtime();startupReadyReported=false;
  preparation.animate().cancel();preparation.setAlpha(1f);preparation.setVisibility(View.VISIBLE);status.setVisibility(View.GONE);
  int run=++generation;
  Runnable resolveSource = () -> {
   try{
    org.json.JSONObject config = null;
    String address;
    if (id.startsWith("webdav:")) {
     org.json.JSONObject ref = new WebDavStore(this).reference(id);
     config = ref.getJSONObject("config");
     address = WebDavStore.checked(WebDavStore.root(config.getString("url")), ref.getString("uri")).toASCIIString();
    } else {
     address = new LocalVideoLibrary(this).readableUri(id).toString();
    }
    org.json.JSONObject source = config;
    main.post(()->{if(!active||run!=generation||isFinishing())return;loading=false;path=address;davConfig=source;start();});
   }catch(Exception e){main.post(()->{if(active&&run==generation){loading=false;
    failure(id.startsWith("webdav:") ? "无法读取 WebDAV 来源，请检查连接和访问权限。" : MediaFailure.local(e));
   }});}
  };
  worker.execute(resolveSource);
 }
 private static DefaultLoadControl startupLoadControl(){return new DefaultLoadControl.Builder().setBufferDurationsMs(30000,90000,1500,3000).setTargetBufferBytes(128*1024*1024).build();}

 private void start(){try{if(qualityButton!=null)qualityButton.setText("播放设置");long position=getIntent().getBooleanExtra("fromBeginning",false)?0:getSharedPreferences(LocalVideoLibrary.PLAYBACK,0).getLong(id+":position",0);getIntent().removeExtra("fromBeginning");trace("PLAY resume="+position);stalls=0;waiting=0;waitTotal=0;
  org.json.JSONObject source = davConfig;
  DataSource.Factory data = source == null ? new DefaultDataSource.Factory(this) : () -> new WebDavDataSource(source);
  player=new ExoPlayer.Builder(this).setMediaSourceFactory(new DefaultMediaSourceFactory(data)).setLoadControl(startupLoadControl()).build();player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true);view.setPlayer(player);view.requestFocus();
  player.addListener(new Player.Listener(){public void onPlaybackStateChanged(int state){if(state==Player.STATE_BUFFERING){if(remoteHint!=null)remoteHint.setVisibility(View.GONE);stalls++;waiting=SystemClock.elapsedRealtime();status.setText("正在缓冲…");if(firstFrame)status.setVisibility(View.VISIBLE);}if(state==Player.STATE_READY){if(!startupReadyReported){startupReadyReported=true;trace("STARTUP ready ms="+(SystemClock.elapsedRealtime()-startupAt));}if(waiting>0){waitTotal+=SystemClock.elapsedRealtime()-waiting;waiting=0;}status.setVisibility(View.GONE);if(remoteHint!=null&&view.isControllerFullyVisible()&&firstFrame)remoteHint.setVisibility(View.VISIBLE);if(firstFrame)revealVideo();}if(state==Player.STATE_ENDED){save();offerNext();}}public void onRenderedFirstFrame(){if(!firstFrame){trace("STARTUP first_frame ms="+(SystemClock.elapsedRealtime()-startupAt));String played = id;
    Runnable markOpened = () -> new LocalVideoLibrary(LocalVideoActivity.this).opened(played);
    worker.execute(markOpened);
   }firstFrame=true;if(player!=null&&player.getPlaybackState()==Player.STATE_READY)revealVideo();}public void onPlayerError(PlaybackException error){trace("ERROR code="+error.getErrorCodeName());failure(source == null ? MediaFailure.local(error) : "WebDAV 播放失败，请检查连接、访问权限和服务器分段读取能力。");}});
  player.setMediaItem(new MediaItem.Builder().setMediaId(id).setUri(path).build(),position);player.setPlaybackSpeed(PlayerRemoteKeys.validSpeed(getSharedPreferences("media_settings",0).getFloat("playback_speed",1f)));trace("STARTUP prepare ms="+(SystemClock.elapsedRealtime()-startupAt));player.prepare();player.play();try{nativeSession=new NativePlaybackSession(this,player,name,()->{cancelNext();view.showController();});}catch(RuntimeException unavailable){android.util.Log.w("YuebanLocalVideo","Native media session unavailable",unavailable);}main.post(tick);
 }catch(Exception e){failure("无法打开播放地址，请重试。");}}
 private void addQualityControl(){
  // Keep app actions out of Media3's bottom control row: that row collapses on narrow windows.
  View builtIn=view.findViewById(androidx.media3.ui.R.id.exo_settings);if(builtIn!=null)builtIn.setVisibility(View.GONE);
  Button quality=new Button(this);qualityButton=quality;quality.setId(View.generateViewId());quality.setTag("player:settings");quality.setText("播放设置");quality.setTextSize(14);quality.setTextColor(Color.WHITE);quality.setContentDescription("播放设置、字幕、音轨与选集");quality.setOnClickListener(v->showPlaybackSettings());ambient.control(quality);
  remoteHint=new TextView(this);remoteHint.setTextSize(12);remoteHint.setTextColor(0xFFE8EDF5);remoteHint.setMaxLines(2);remoteHint.setEllipsize(android.text.TextUtils.TruncateAt.END);remoteHint.setContentDescription("确认播放或暂停，左右快退快进，下键选集，上键更多，返回逐层收起后退出");remoteHint.setVisibility(View.GONE);view.addView(remoteHint,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
  quality.setVisibility(View.GONE);view.addView(quality,new FrameLayout.LayoutParams(-2,dp(48),Gravity.TOP|Gravity.END));
  View play=view.findViewById(androidx.media3.ui.R.id.exo_play_pause);
  if(play!=null){quality.setNextFocusDownId(play.getId());play.setNextFocusUpId(quality.getId());}
  view.setControllerVisibilityListener((PlayerView.ControllerVisibilityListener)visibility->{
   boolean show=visibility==View.VISIBLE&&firstFrame;
   if(!show&&quality.hasFocus())view.requestFocus();quality.setVisibility(show?View.VISIBLE:View.GONE);remoteHint.setVisibility(show&&status.getVisibility()!=View.VISIBLE?View.VISIBLE:View.GONE);
  });
 }
 private void fitPlayerOverlays(int width,int height){
  if(width<=0||height<=0)return;
  int percent=ScreenPreferences.safeArea(this);
  int x=Math.round(width*percent/100f),y=Math.round(height*percent/100f);
  // Only overlay UI gets safe margins; video remains full-window and preserves its own aspect.
  View controller=view.findViewById(androidx.media3.ui.R.id.exo_controller);
  if(controller!=null)controller.setPadding(x,y,x,y);
  SubtitleView subtitle=view.getSubtitleView();if(subtitle!=null){subtitle.setPadding(x,y,x,y);subtitle.setBottomPaddingFraction(.08f);}
  if(qualityButton!=null){FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)qualityButton.getLayoutParams();p.topMargin=y+dp(8);p.rightMargin=x+dp(8);qualityButton.setLayoutParams(p);}
  if(remoteHint!=null){boolean shortWindow=height<dp(320);FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)remoteHint.getLayoutParams();p.leftMargin=x+dp(8);p.rightMargin=x+dp(shortWindow?148:8);p.topMargin=y+dp(shortWindow?8:64);remoteHint.setLayoutParams(p);remoteHint.setText(shortWindow?"确认播放/暂停 · 上更多 · 下选集":"确认播放/暂停 · 左右快退/快进 · 下选集 · 上更多 · 返回收起/退出");}
  FrameLayout.LayoutParams statusLayout=(FrameLayout.LayoutParams)status.getLayoutParams();statusLayout.leftMargin=x;statusLayout.rightMargin=x;statusLayout.topMargin=y+dp(64);status.setLayoutParams(statusLayout);
  if(preparationScroll!=null){FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)preparationScroll.getLayoutParams();p.width=Math.max(1,Math.min(width-2*x,dp(680)));p.height=Math.max(1,height-2*y);p.gravity=Gravity.CENTER;preparationScroll.setLayoutParams(p);preparationCopy.setPadding(dp(width<dp(480)?16:32),dp(height<dp(400)?12:28),dp(width<dp(480)?16:32),dp(height<dp(400)?12:28));}
 }
 private volatile int seriesRequest;
 private LocalVideoLibrary.Item findSeries(){
  return LocalVideoLibrary.cachedSeries(id);
 }
 private void withSeries(java.util.function.Consumer<LocalVideoLibrary.Item> ready){
  int request=++seriesRequest;
  LocalVideoLibrary.Item series=findSeries();
  if(series!=null){ready.accept(series);return;}
  // For a cold start or an invalidated index, never wait for either store on the player UI.
  int run=generation;
  String video=id;
  Runnable loadSeries = () -> {
   if(request!=seriesRequest)return;
   if(LocalVideoLibrary.cachedSeries(video)==null)new LocalVideoLibrary(getApplicationContext()).readCatalog();
   main.post(()->{
    if(request!=seriesRequest||run!=generation||!active||isFinishing()||isDestroyed()||!video.equals(id))return;
    ready.accept(findSeries());
   });
  };
  worker.execute(loadSeries);
 }
 private AlertDialog showPanel(AlertDialog.Builder builder,Runnable back,boolean bottom){
  dismissPanel();cancelNext();view.hideController();
  AlertDialog dialog=builder.setNegativeButton("返回",(d,w)->closePanel()).create();panelDialog=dialog;panelBack=back;
  dialog.setOnCancelListener(d->{if(panelDialog==dialog)closePanel();});
  PlayerRemoteKeys panelKeys=new PlayerRemoteKeys();
  dialog.setOnKeyListener((d,key,event)->{
   int normalized=RemoteKeys.normalize(key,false);
   if(normalized==KeyEvent.KEYCODE_BACK){if(panelKeys.action(event)==PlayerRemoteKeys.Action.BACK)closePanel();return true;}
   if(normalized!=key)return dialog.getWindow().superDispatchKeyEvent(new KeyEvent(event.getDownTime(),event.getEventTime(),event.getAction(),normalized,event.getRepeatCount(),event.getMetaState(),event.getDeviceId(),event.getScanCode(),event.getFlags(),event.getSource()));
   return false;
  });
  dialog.setOnDismissListener(d->{if(panelDialog==dialog){panelDialog=null;panelBack=null;view.showController();view.requestFocus();}});
  dialog.show();RemoteInput.install(dialog.getWindow());
  stylePanel(dialog,bottom);
  return dialog;
 }
 private void stylePanel(AlertDialog dialog,boolean bottom){PlayerPanelStyle.apply(this,dialog,playerRoot,bottom,ambient);}
 private void dismissPanel(){seriesRequest++;AlertDialog old=panelDialog;panelDialog=null;panelBack=null;if(old!=null)old.dismiss();}
 private void closePanel(){Runnable back=panelBack;dismissPanel();if(back!=null)back.run();else {view.showController();view.requestFocus();}}
 private void showEpisodes(){showEpisodes(null);}
 private void showEpisodes(Runnable back){
  withSeries(series->showEpisodes(back,series));
 }
 private void showEpisodes(Runnable back,LocalVideoLibrary.Item series){
  LocalVideoLibrary lib=new LocalVideoLibrary(this);
  if(series==null){showPanel(RemoteInput.dialog(this,R.style.PlayerPanelTheme).setTitle("选集").setMessage("这部影片没有其他集数。"),back,true);return;}
  List<LocalVideoLibrary.Item> eps=lib.episodes(series);String[] labels=new String[eps.size()];int current=0;
  for(int i=0;i<eps.size();i++){LocalVideoLibrary.Item ep=eps.get(i);if(ep.id.equals(id))current=i;labels[i]="第 "+ep.number+" 集"+(ep.id.equals(id)?" · 正在播放":ep.completed?" · 已看完":ep.position>0?" · 已看 "+ep.position/60000+" 分钟":"");}
  AlertDialog dialog=showPanel(RemoteInput.dialog(this,R.style.PlayerPanelTheme).setTitle(series.title).setSingleChoiceItems(labels,current,(d,w)->{
   LocalVideoLibrary.Item ep=eps.get(w);if(ep.id.equals(id)){closePanel();return;}save();Intent intent=intent(this,ep.id,ep.title);ActivityOptions options=ActivityOptions.makeBasic();if(ScreenRoute.display(this)!=null)options.setLaunchDisplayId(ScreenRoute.display(this).getDisplayId());
   try{startActivity(intent,options.toBundle());dismissPanel();finish();}catch(Exception e){Toast.makeText(this,"无法打开此集，请重试",Toast.LENGTH_SHORT).show();}
  }),back,true);
  positionCurrentEpisode(dialog,current);
 }
 private void positionCurrentEpisode(AlertDialog dialog,int current){
  ListView list=dialog.getListView();if(list==null)return;
  // AlertDialog's first focus/layout pass can reset an early setSelection to row zero.
  // Acquire focus first, then position once after that first layout has completed.
  list.requestFocus();list.setItemChecked(current,true);
  list.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener(){
   @Override public void onGlobalLayout(){
    if(list.getHeight()<=0)return;
    list.getViewTreeObserver().removeOnGlobalLayoutListener(this);
    list.post(()->{if(panelDialog==dialog&&dialog.isShowing()){list.setItemChecked(current,true);list.setSelectionFromTop(current,list.getHeight()/3);}});
   }
  });
 }
 private boolean autoplay(){return getSharedPreferences("media_settings",0).getBoolean("autoplay",true);}
 private void cancelNext(){seriesRequest++;if(nextTick!=null){main.removeCallbacks(nextTick);nextTick=null;}if(nextDialog!=null){nextDialog.dismiss();nextDialog=null;}}
 private void launchNext(LocalVideoLibrary.Item ep){if(transitioning||!active||isFinishing())return;transitioning=true;cancelNext();save();Intent intent=intent(this,ep.id,ep.title).putExtra("fromBeginning",true);ActivityOptions options=ActivityOptions.makeBasic();if(ScreenRoute.display(this)!=null)options.setLaunchDisplayId(ScreenRoute.display(this).getDisplayId());try{startActivity(intent,options.toBundle());finish();}catch(Exception e){transitioning=false;status.setText("无法打开下一集，请返回选集重试");status.setVisibility(View.VISIBLE);}}
 private void offerNext(){
  dismissPanel();
  if(!active||isFinishing()||nextDialog!=null||transitioning)return;
  withSeries(this::offerNext);
 }
 private void offerNext(LocalVideoLibrary.Item show){
  if(!active||isFinishing()||nextDialog!=null||transitioning||player==null||player.getPlaybackState()!=Player.STATE_ENDED)return;
  LocalVideoLibrary.Item next=LocalVideoLibrary.nextEpisode(show,id);if(next==null){status.setText(show==null?"播放结束":"本集播放结束：没有可安全连播的下一集，请查看选集。");status.setVisibility(View.VISIBLE);view.showController();return;}final int[] seconds={10};nextDialog=RemoteInput.dialog(this,R.style.PlayerPanelTheme).setTitle("本集已播完").setMessage(autoplay()?"10 秒后播放第 "+next.number+" 集":"自动连播已关闭").setPositiveButton("播放下一集",(d,w)->launchNext(next)).setNegativeButton("留在本集",(d,w)->cancelNext()).create();nextDialog.setOnCancelListener(d->cancelNext());nextDialog.show();RemoteInput.install(nextDialog.getWindow());stylePanel(nextDialog,true);nextDialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();if(autoplay()){nextTick=new Runnable(){public void run(){if(!active||nextDialog==null||!nextDialog.isShowing()||player==null||player.getPlaybackState()!=Player.STATE_ENDED)return;if(--seconds[0]<=0){launchNext(next);return;}nextDialog.setMessage(seconds[0]+" 秒后播放第 "+next.number+" 集");main.postDelayed(this,1000);}};main.postDelayed(nextTick,1000);}}
 private void showPlaybackSettings(){
  String speed=String.format(Locale.ROOT,"%.2f",player==null||player.getPlaybackParameters()==null?1f:player.getPlaybackParameters().speed).replaceAll("0+$","").replaceAll("\\.$","");
  String[] options={"画质 · 原画","字幕","音轨","播放速度 · "+speed+" 倍","自动连播 · "+(autoplay()?"开启":"关闭"),"选集","从头播放"};
  showPanel(RemoteInput.dialog(this,R.style.PlayerPanelTheme).setTitle("播放设置").setItems(options,(d,w)->{
   if(w==0)showQualityInfo();else if(w==1||w==2)showTracks(w==1?C.TRACK_TYPE_TEXT:C.TRACK_TYPE_AUDIO);else if(w==3)showSpeed();
   else if(w==4){getSharedPreferences("media_settings",0).edit().putBoolean("autoplay",!autoplay()).apply();cancelNext();showPlaybackSettings();}
   else if(w==5)showEpisodes(this::showPlaybackSettings);else if(player!=null){dismissPanel();cancelNext();player.seekTo(0);player.play();view.showController();view.requestFocus();}
  }),null,false);
 }
 private void showSpeed(){
  float[] speeds={.5f,.75f,1f,1.25f,1.5f,2f};String[] names={"0.5 倍","0.75 倍","1 倍 · 正常","1.25 倍","1.5 倍","2 倍"};int selected=2;
  if(player!=null&&player.getPlaybackParameters()!=null)for(int i=0;i<speeds.length;i++)if(speeds[i]==player.getPlaybackParameters().speed)selected=i;
  showPanel(RemoteInput.dialog(this,R.style.PlayerPanelTheme).setTitle("播放速度").setSingleChoiceItems(names,selected,(d,w)->{if(player!=null){player.setPlaybackSpeed(speeds[w]);getSharedPreferences("media_settings",0).edit().putFloat("playback_speed",speeds[w]).apply();}showPlaybackSettings();}),this::showPlaybackSettings,false);
 }
 private void showTracks(int type){
  if(player==null)return;List<Tracks.Group> groups=new ArrayList<>();List<Integer> indices=new ArrayList<>();List<String> names=new ArrayList<>();names.add(type==C.TRACK_TYPE_TEXT?"关闭字幕":"自动选择");
  for(Tracks.Group g:player.getCurrentTracks().getGroups())if(g.getType()==type)for(int i=0;i<g.length;i++)if(g.isTrackSupported(i)){Format f=g.getTrackFormat(i);groups.add(g);indices.add(i);names.add((f.label!=null?f.label:f.language!=null?f.language:"轨道 "+groups.size())+(g.isTrackSelected(i)?" · 当前":""));}
  showPanel(RemoteInput.dialog(this,R.style.PlayerPanelTheme).setTitle(type==C.TRACK_TYPE_TEXT?"字幕":"音轨").setItems(names.toArray(new String[0]),(d,w)->{
   if(player==null)return;
   TrackSelectionParameters.Builder b=player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,w==0&&type==C.TRACK_TYPE_TEXT);if(w>0)b.setOverrideForType(new TrackSelectionOverride(groups.get(w-1).getMediaTrackGroup(),indices.get(w-1)));player.setTrackSelectionParameters(b.build());showPlaybackSettings();
  }),this::showPlaybackSettings,false);
 }
 private void showQualityInfo(){
  showPanel(RemoteInput.dialog(this,R.style.PlayerPanelTheme).setTitle("原画 · 画质信息").setMessage(PlaybackQuality.describe(player==null?null:player.getVideoFormat())),this::showPlaybackSettings,false);
 }
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 private TextView label(String text,int size,int color){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);return v;}
 private void buildPreparation(FrameLayout root){
  preparation=new FrameLayout(this);preparation.setBackgroundColor(ambient.palette.scene);preparation.setClickable(true);root.addView(preparation,new FrameLayout.LayoutParams(-1,-1));
  LinearLayout copy=new LinearLayout(this);preparationCopy=copy;copy.setOrientation(LinearLayout.VERTICAL);copy.setGravity(Gravity.CENTER_VERTICAL);copy.setPadding(dp(32),dp(28),dp(32),dp(28));
  TextView eyebrow=ambient.components.text("悦伴影音",AmbientTokens.SECTION,AmbientTokens.TITLE_WEIGHT,ambient.browseInk());copy.addView(eyebrow);
  TextView title=ambient.components.text(name,AmbientTokens.HERO_TITLE,AmbientTokens.TITLE_WEIGHT,ambient.browseInk());title.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);title.setMaxLines(3);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setPadding(0,dp(14),0,dp(12));copy.addView(title);
  long resume=getSharedPreferences(LocalVideoLibrary.PLAYBACK,0).getLong(id+":position",0);
  if(resume>0){TextView position=label("从 "+timeLabel(resume)+" 继续观看",17,0xFFCBD3DF);position.setPadding(0,0,0,dp(24));copy.addView(position);}
  LinearLayout waitingRow=new LinearLayout(this);waitingRow.setGravity(Gravity.CENTER_VERTICAL);ProgressBar spinner=new ProgressBar(this);spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xFFE3EAF4));waitingRow.addView(spinner,new LinearLayout.LayoutParams(dp(24),dp(24)));TextView message=label("正在准备播放",18,Color.WHITE);message.setPadding(dp(14),0,0,0);waitingRow.addView(message);copy.addView(waitingRow);
  TextView hint=label("按返回可回到影片",14,0xFF99A7BA);hint.setPadding(0,dp(24),0,0);copy.addView(hint);
  preparationScroll=new ScrollView(this);preparationScroll.setTag("player:preparation");preparationScroll.setFillViewport(true);preparationScroll.addView(copy,new ScrollView.LayoutParams(-1,-2));FrameLayout.LayoutParams layout=new FrameLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels,dp(680)),-1,Gravity.CENTER);preparation.addView(preparationScroll,layout);
 }
 private String timeLabel(long millis){long seconds=millis/1000;return seconds>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60):String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60);}
 private void revealVideo(){if(preparation.getVisibility()!=View.VISIBLE)return;view.hideController();preparation.animate().alpha(0f).setDuration(AmbientTokens.Motion.HERO.duration(ambient.motion.instant())).withEndAction(()->{preparation.setVisibility(View.GONE);view.requestFocus();}).start();}
 private void failure(String text){
  dismissPanel();release();
  preparation.animate().cancel();preparation.setAlpha(1f);preparation.setVisibility(View.GONE);
  status.setText(text);status.setVisibility(View.VISIBLE);
  if(!active||isFinishing())return;
  if(errorDialog!=null)errorDialog.dismiss();
  errorDialog=RemoteInput.dialog(this,R.style.PlayerPanelTheme).setMessage(text)
    .setPositiveButton("重试",(d,w)->resolve()).setNegativeButton("返回",(d,w)->finish()).create();
  errorDialog.show();RemoteInput.install(errorDialog.getWindow());stylePanel(errorDialog,false);
 }
 private void save(){if(player==null||player.getPlaybackState()==Player.STATE_IDLE||!firstFrame&&player.getPlaybackState()!=Player.STATE_ENDED)return;long position=player.getPlaybackState()==Player.STATE_ENDED?0:Math.max(0,player.getCurrentPosition());long duration=player.getDuration();SharedPreferences.Editor e=getSharedPreferences(LocalVideoLibrary.PLAYBACK,0).edit().putLong(id+":position",position).putLong(id+":updated",System.currentTimeMillis()).putBoolean(id+":completed",player.getPlaybackState()==Player.STATE_ENDED);if(duration>0)e.putLong(id+":duration",duration);e.apply();}
 private void release(){davConfig=null;cancelNext();main.removeCallbacks(tick);if(nativeSession!=null){nativeSession.close();nativeSession=null;}if(player!=null){save();trace("CLOSE pos="+player.getCurrentPosition());view.setPlayer(null);player.release();player=null;}}
 @Override protected void onPause(){dismissPanel();cancelNext();save();super.onPause();}
 @Override protected void onStop(){active=false;generation++;loading=false;release();super.onStop();}
 @Override protected void onDestroy(){dismissPanel();if(errorDialog!=null)errorDialog.dismiss();if(ambient!=null)ambient.motion.close();worker.shutdownNow();super.onDestroy();}
 @Override public boolean dispatchKeyEvent(KeyEvent event){
  // Dialogs own directional focus and selection; never turn panel navigation into a seek.
  if(panelDialog!=null&&panelDialog.isShowing())return panelDialog.dispatchKeyEvent(event);
  if(errorDialog!=null&&errorDialog.isShowing()||nextDialog!=null&&nextDialog.isShowing())return super.dispatchKeyEvent(event);
  PlayerRemoteKeys.Action action=remoteKeys.action(event);if(action==PlayerRemoteKeys.Action.PASS)return super.dispatchKeyEvent(event);
  if(action==PlayerRemoteKeys.Action.CONSUME)return true;
  if(action==PlayerRemoteKeys.Action.BACK){backLayer();return true;}
  if(player==null||!firstFrame||preparation.getVisibility()==View.VISIBLE)return true;
  switch(action){
   case TOGGLE:if(player.getPlayWhenReady())player.pause();else {if(player.getPlaybackState()==Player.STATE_ENDED)player.seekTo(0);player.play();}view.showController();break;
   case PLAY:if(player.getPlaybackState()==Player.STATE_ENDED)player.seekTo(0);player.play();view.showController();break;
   case PAUSE:player.pause();view.showController();break;
   case SEEK_BACK:case SEEK_FORWARD:
    if(player.isCurrentMediaItemSeekable()){cancelNext();player.seekTo(PlayerRemoteKeys.seekPosition(player.getCurrentPosition(),action==PlayerRemoteKeys.Action.SEEK_FORWARD?10000:-10000,player.getDuration()));view.showController();}else Toast.makeText(this,"当前影片暂不支持跳转",Toast.LENGTH_SHORT).show();break;
   case EPISODES:showEpisodes();break;
   case MORE:showPlaybackSettings();break;
   default:break;
  }
  return true;
 }
 private void backLayer(){seriesRequest++;if(panelDialog!=null){closePanel();return;}if(view!=null&&view.isControllerFullyVisible()){view.hideController();view.requestFocus();return;}save();finish();}
 @Override public void onBackPressed(){backLayer();}
 @androidx.annotation.RequiresApi(33)
 private static final class BackCallbacks {
  static void register(LocalVideoActivity activity){activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,activity::backLayer);}
 }
 private void trace(String text){android.util.Log.i("YuebanLocalVideo",text);}
}
