package local.yueban.independent;

import android.content.Context;
import android.content.ComponentCallbacks2;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;

/** Local decode never waits for the title index, image locks, or network. Main-thread ownership. */
final class GameImageLoader implements AutoCloseable {
 interface Source {InputStream local(String key)throws Exception;}
 private static final LruCache<String,Bitmap> MEMORY=new LruCache<String,Bitmap>(24*1024*1024){protected int sizeOf(String key,Bitmap value){return value.getByteCount();}};
 // Only the main thread commits results and trims caches. A pressure event
 // invalidates cache writes without discarding the image a live view still needs.
 private static volatile int cacheGeneration;
 // Classic shelves keep their own placeholder identity. Track only their caches, never the host.
 private static final Set<LruCache<String,Bitmap>> shelves =
     Collections.newSetFromMap(new WeakHashMap<>());
 static int shelfRequest(LruCache<String,Bitmap> art) {
  shelves.add(art);
  return cacheGeneration;
 }
 static boolean currentCache(int token) { return token==cacheGeneration; }
 static void trimMemory(int level) {
  if (trimCache(MEMORY, level)) cacheGeneration++;
 }
 static boolean trimCache(LruCache<String,Bitmap> cache, int level) {
  if (level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) return false;
  if (level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN || level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
   cache.trimToSize(cache.maxSize() / 4);
  else cache.evictAll();
  // A view may still display an evicted bitmap. Never recycle it here.
  return true;
 }
 static boolean hasCache(){
  if(MEMORY.size()!=0)return true;
  for(LruCache<String,Bitmap> art:shelves)if(art.size()!=0)return true;
  return false;
 }
 static void clearCache(){
  cacheGeneration++;
  MEMORY.evictAll();
  for(LruCache<String,Bitmap> art:shelves)art.evictAll();
 }
 // Capture policy before the delayed grid/hero job. Only commits use the main thread.
 // A folder refresh gets its own identity, so replacing a document cannot reuse an old visit.
 static final class RetroRequest {
  private final int generation=cacheGeneration;
  private final GameImageLoader owner;
  private final int page;
  private RetroRequest(GameImageLoader owner){
   this.owner=owner;
   page=owner==null?0:owner.pageGeneration;
  }
  private boolean active(){
   return currentCache(generation) && (owner==null || !owner.closed && page==owner.pageGeneration);
  }
  Bitmap read(String key,Callable<Bitmap> decode)throws Exception {
   if(!active())return decode.call();
   String id="retro/"+key;
   Bitmap cached=MEMORY.get(id);
   if(cached!=null && active())return cached;
   Bitmap result=decode.call();
   if(result!=null && active()){
    if(owner==null)store(id,result,generation);
    else owner.main.post(()->{if(active())owner.remember(id,result,generation);});
   }
   return result;
  }
 }
 // Direct synchronous callers can share the same cache on the UI thread.
 // Background capture probes do not request or populate desktop memory.
 static RetroRequest directRetro(Context app){
  if(Looper.myLooper()!=Looper.getMainLooper())return null;
  return FeatureRuntime.get(app).mode(FeatureRuntime.Feature.GAME_ART_CACHE)==FeatureRuntime.Mode.OFF
      ? null : new RetroRequest(null);
 }
 RetroRequest retroRequest(){
  return runtime!=null && runtime.mode(FeatureRuntime.Feature.GAME_ART_CACHE)==FeatureRuntime.Mode.OFF
      ? null : new RetroRequest(this);
 }
 private final FeatureRuntime runtime;
 private void remember(String id, Bitmap image, int generation) {
  if(runtime!=null && runtime.mode(FeatureRuntime.Feature.GAME_ART_CACHE)==FeatureRuntime.Mode.OFF)return;
  store(id,image,generation);
 }
 private static void store(String id,Bitmap image,int generation){
  if (generation != cacheGeneration || image == null || image.getByteCount() > MEMORY.maxSize()) return;
  try { MEMORY.put(id, image); }
  catch (OutOfMemoryError unavailable) { MEMORY.evictAll(); cacheGeneration++; }
 }
 private final Source source;private final String namespace;
 private final Handler main=new Handler(Looper.getMainLooper());
 private final ThreadPoolExecutor local=new ThreadPoolExecutor(2,2,10,TimeUnit.SECONDS,new LinkedBlockingQueue<>());
 {local.allowCoreThreadTimeOut(true);}
 private final Map<String,List<WeakReference<ImageView>>> pending=new HashMap<>();
 private volatile boolean closed;
 GameImageLoader(Context context) {
  Context app = context.getApplicationContext();
  runtime = FeatureRuntime.get(app);
  namespace = context.getFilesDir().getAbsolutePath();
  source = key -> openLocal(app, key);
 }
 GameImageLoader(String namespace,Source source){runtime=null;this.namespace=namespace;this.source=source;}
 static InputStream openLocal(Context context,String key)throws Exception{
  if(key.matches("auto-010[0-9A-F]{13}-(cover|hero)")){
   File file=new File(context.getFilesDir(),"game-metadata-v1/"+key+".jpg");
   if(!file.isFile()||file.length()>6*1024*1024)throw new FileNotFoundException("图片未缓存或无效");
   return new FileInputStream(file);
  }
  if(key.startsWith("local-"))return GameMetadata.localImage(context,key);
  if(!key.matches("[a-zA-Z0-9_-]+-(cover|hero)"))throw new IOException("无效图片标识");
  return context.getAssets().open("game-art/"+key+".jpg");
 }
 static Bitmap decode(Source source,String key,int max)throws Exception{
  if(max<=0||max>1600)throw new IllegalArgumentException("无效图片尺寸");
  BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
  try(InputStream in=source.local(key)){BitmapFactory.decodeStream(in,null,options);}
  if(options.outWidth<=0||options.outHeight<=0||(long)options.outWidth*options.outHeight>32000000)throw new IOException("图片无效或过大");
  options.inSampleSize=1;
  while(options.outWidth/options.inSampleSize>max*2||options.outHeight/options.inSampleSize>max*2)options.inSampleSize*=2;
  options.inJustDecodeBounds=false;
  Bitmap bitmap;try(InputStream in=source.local(key)){bitmap=BitmapFactory.decodeStream(in,null,options);}
  if(bitmap==null)throw new IOException("图片无法解码");return bitmap;
 }
 private Future<?> heroTask;
 private volatile int heroRequest;
 private volatile int pageGeneration;
 private Bitmap localScene(String key){
  try{return decode(source,key,1280);}
  catch(Exception|OutOfMemoryError unavailable){return null;}
 }
 static GradientDrawable backdrop(){
  return new GradientDrawable(GradientDrawable.Orientation.BL_TR,new int[]{0xff050d20,0xff152c50,0xff364568,0xff111a34});
 }
 void clearHero(ImageView view){
  ++heroRequest;
  if(heroTask!=null)heroTask.cancel(false);
  view.setTag(null);
  view.setImageDrawable(null);
 }
 void hero(ImageView view,GameLibrary.Game game){hero(view,game,280,backdrop());}
 void hero(ImageView view,GameLibrary.Game game,int duration,Drawable placeholder){
  if (closed) return;
  String key=game.artKey;
  int request=++heroRequest;
  view.setTag(key);
  if(heroTask!=null)heroTask.cancel(false);
  if(view.getDrawable()==null)view.setImageDrawable(placeholder);
  String sceneId=namespace+"/scene/"+key;
  Bitmap cached=MEMORY.get(sceneId);
  if(cached!=null||!game.art){showHero(view,cached,duration,placeholder);return;}
  int generation = cacheGeneration;
  heroTask=local.submit(()->{
   if (closed || request != heroRequest) return;
   Bitmap preview=localScene(key+"-hero");
   if (closed || request != heroRequest) return;
   String cacheId = sceneId;
   if (preview == null) {
    // Previously saved covers may be replaced. Always check for a newly available hero first.
    String coverId = sceneId + "/cover";
    if (key.startsWith("auto-")) {
     File cover = new File(namespace, "game-metadata-v1/" + key + "-cover.jpg");
     coverId += "/" + cover.lastModified() + "/" + cover.length();
    }
    preview = MEMORY.get(coverId);
    cacheId = preview == null ? coverId : null;
    if (preview == null) preview = localScene(key + "-cover");
   }
   if (closed || request != heroRequest) return;
   String destination = cacheId;
   Bitmap delivered = preview;
   main.post(()->{
    if(closed||request!=heroRequest)return;
    if (destination != null) remember(destination, delivered, generation);
    showHero(view,delivered,duration,placeholder);
   });
  });
 }
 // During key repeat do not queue a database scan or a file open for every skipped row.
 void retroHero(ImageView view,GameLibrary.Game game,Callable<Bitmap> read){
  if(closed)return;
  clearHero(view);
  int request=heroRequest;
  view.setTag(game.id);
  main.postDelayed(()->{
   if(closed||request!=heroRequest)return;
   heroTask=local.submit(()->{
    if(closed||request!=heroRequest)return;
    final Bitmap image;
    try{image=read.call();}catch(Exception|OutOfMemoryError unavailable){return;}
    if(image==null||closed||request!=heroRequest)return;
    main.post(()->{
     if(!closed&&request==heroRequest&&game.id.equals(view.getTag()))view.setImageBitmap(image);
    });
   });
  },140);
 }
 private void showHero(ImageView view,Bitmap image,int duration,Drawable placeholder){
  Drawable next=image==null?placeholder:new android.graphics.drawable.BitmapDrawable(view.getResources(),image);
  Drawable old=view.getDrawable();
  if(old==next)return;
  if(old instanceof android.graphics.drawable.TransitionDrawable)old=((android.graphics.drawable.TransitionDrawable)old).getDrawable(1);
  if(duration==0||old==null||!view.isShown()){view.setImageDrawable(next);return;}
  android.graphics.drawable.TransitionDrawable fade=new android.graphics.drawable.TransitionDrawable(new android.graphics.drawable.Drawable[]{old,next});
  view.setImageDrawable(fade);fade.startTransition(duration);
 }
 // Only visible tiles schedule work. Leaving the grid or paging cancels pending reads.
 void grid(ImageView target,Callable<Bitmap> read){
  if(closed)return;
  int page=pageGeneration;
  Object binding=new Object();
  target.setTag(binding);
  target.setImageDrawable(null);
  target.postDelayed(()->{
   if(closed||pageGeneration!=page||target.getTag()!=binding||!target.isAttachedToWindow())return;
   local.execute(()->{
    if(closed||pageGeneration!=page)return;
    final Bitmap result;
    try{result=read.call();}catch(Exception|OutOfMemoryError unavailable){return;}
    if(result!=null&&!closed&&page==pageGeneration)main.post(()->{
     if(!closed&&page==pageGeneration&&target.getTag()==binding&&target.isAttachedToWindow())target.setImageBitmap(result);
    });
   });
  },140);
 }
 void load(ImageView target,String key,int max){
  if(closed)return;String id=namespace+"/"+key+"@"+max;
  if(id.equals(target.getTag())&&target.getDrawable() instanceof android.graphics.drawable.BitmapDrawable)return;
  target.setTag(id);Bitmap cached=MEMORY.get(id);
  if(cached!=null){target.setImageBitmap(cached);return;}
  target.setImageDrawable(null);
  List<WeakReference<ImageView>> waiting=pending.get(id);
  if(waiting!=null){for(WeakReference<ImageView> ref:waiting)if(ref.get()==target)return;waiting.add(new WeakReference<>(target));return;}
  pending.put(id,new ArrayList<>(Collections.singletonList(new WeakReference<>(target))));
  int page = pageGeneration, generation = cacheGeneration;
  local.execute(() -> read(id, key, max, page, generation));
 }
 private void read(String id, String key, int max, int page, int generation) {
  if (closed || page != pageGeneration) return;
  Bitmap result;
  try {
   result = decode(name -> {
    // Recheck between reading bounds and opening the full image.
    if (closed || page != pageGeneration) throw new InterruptedIOException();
    return source.local(name);
   }, key, max);
  } catch (Exception | OutOfMemoryError unavailable) {
   result = null;
  }
  if (closed || page != pageGeneration) return;
  Bitmap bitmap = result;
  main.post(() -> {
   if (closed || page != pageGeneration) return;
   remember(id, bitmap, generation);
   complete(id, bitmap);
  });
 }
 private void complete(String id,Bitmap bitmap){
  if(closed)return;List<WeakReference<ImageView>> waiting=pending.remove(id);if(waiting==null)return;
  for(WeakReference<ImageView> ref:waiting){ImageView target=ref.get();if(target!=null&&id.equals(target.getTag()))target.setImageBitmap(bitmap);}
 }
 void cancelHero(){
  heroRequest++;
  if(heroTask!=null){heroTask.cancel(false);heroTask=null;}
 }
 void detachViews() {
  pageGeneration++;
  cancelHero();
  pending.clear();
  main.removeCallbacksAndMessages(null);
 }
 @Override public void close(){closed=true;detachViews();local.shutdownNow();}
}
