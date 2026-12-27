package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** User-selected home pages; at least one page is retained. */
final class NavigationPreferences {
 static final String STORE="home_navigation";
 static final List<String> PAGE_IDS=Collections.unmodifiableList(Arrays.asList("home","games","classic","pcstream","library"));
 static final String RETIRED_STREAMING = "streaming";
 static final Object LOCK=new Object();
 private final SharedPreferences prefs;
 // The shared IDs remain readable by classic, cover and phone setup.
 private static final String MEDIA=PosterMediaSection.PAGE;
 private static final String MEDIA_SLOT="poster.media.slot", MEDIA_START="poster.media.start";
 // Keep the stored page, label and original startup so the feature can be restored.
 static final boolean CLASSIC_GAMES_ENABLED=false;
 static boolean hiddenCompanion(CharSequence pkg){
  return !CLASSIC_GAMES_ENABLED && pkg!=null && ClassicGamesSection.PLAYER.contentEquals(pkg);
 }
 static String visibleScan(String message){
  return CLASSIC_GAMES_ENABLED?message:message.replaceAll("，[0-9]+ 款经典游戏","");
 }
 static final boolean MATERIAL_CLASSICS_ENABLED=false;
 private static final String MATERIAL_START="material.start";
 private final boolean poster,hideClassic;
 static NavigationPreferences material(Context context){
  return new NavigationPreferences(context,false,!MATERIAL_CLASSICS_ENABLED);
 }
 NavigationPreferences(Context context){this(context,false);}
 NavigationPreferences(Context context,boolean poster){
  this(context,poster,false);
 }
 private NavigationPreferences(Context context,boolean poster,boolean hideClassic){
  this.hideClassic=hideClassic || !CLASSIC_GAMES_ENABLED;
  this.poster=poster && PosterMediaSection.ENABLED;
  prefs=context.getSharedPreferences(STORE,Context.MODE_PRIVATE);
  synchronized(LOCK){
   String stored=read("pages",null);
   ArrayList<String> pages=sharedPages();
   // Only extend the previous defaults. Custom orders and explicit subsets are user choices.
   boolean upgrade=!prefs.contains("pcstream.initialized");
   if(upgrade && ("home,games,classic,library".equals(stored)||"home,games,library".equals(stored)))
    pages.add(pages.indexOf("library"),"pcstream");
   String startup=resolveStartup(pages,read("startup",null));
   if(upgrade||!String.join(",",pages).equals(stored)||!startup.equals(read("startup",null)))
    saveShared(prefs.edit().putBoolean("pcstream.initialized",true),pages,startup);
  }
 }
 static boolean isRetiredPage(String id){
  return (!CLASSIC_GAMES_ENABLED && "classic".equals(id))
      || (!PosterMediaSection.ENABLED && (PosterMediaSection.owns(id) || "choose:media".equals(id)))
      || RETIRED_STREAMING.equals(id)||"media".equals(id)||"catalog".equals(id)||"hongguo_history".equals(id)
      ||"settings_help".equals(id)||"shortcuts".equals(id)||(id!=null&&id.startsWith("choose:shortcut."));
 }
 static boolean isRetiredFocus(String tag){
  return (!CLASSIC_GAMES_ENABLED && (tag.startsWith("classic:") || tag.startsWith("game:platform:")))
      || (!PosterMediaSection.ENABLED && tag.startsWith("media:"))
      || tag.startsWith("stream:") || (tag.startsWith("nav:") && isRetiredPage(tag.substring(4)));
 }
 static String resolveStartup(List<String> pages,String selected){
  if(pages.contains(selected))return selected;
  return pages.contains("home")?"home":pages.get(0);
 }
 static String label(String id){
  if(MEDIA.equals(id))return "影音";
  if("pcstream".equals(id))return "串流";
  if("library".equals(id))return "应用";
  if("home".equals(id))return "总览";
  if("classic".equals(id))return "经典游戏";
  if("games".equals(id))return "游戏";
  return "";
 }
 String displayName(String id){
  return read("name."+id,label(id));
 }
 List<String> options(){
  if(!poster && !hideClassic)return PAGE_IDS;
  ArrayList<String> options=new ArrayList<>(PAGE_IDS);
  if(hideClassic)options.remove("classic");
  if(poster)options.add(options.indexOf("library"),MEDIA);
  return options;
 }
 private boolean accepts(String id){return (PAGE_IDS.contains(id)&&!(hideClassic&&"classic".equals(id)))||(poster&&MEDIA.equals(id));}
 void rename(String id,String name){synchronized(LOCK){
  if(!accepts(id))return;
  String value=name.trim();
  SharedPreferences.Editor editor=prefs.edit();
  if(value.isEmpty()||value.equals(label(id)))editor.remove("name."+id);
  else editor.putString("name."+id,value);
  editor.apply();
 }}
 private String read(String key,String fallback){
  try{return prefs.getString(key,fallback);}catch(ClassCastException invalid){return fallback;}
 }
 private ArrayList<String> sharedPages(){
  ArrayList<String> result=new ArrayList<>();
  String stored=read("pages",null);
  if(!prefs.contains("pages"))return new ArrayList<>(PAGE_IDS);
  if(stored!=null)for(String id:stored.split(","))
   if(PAGE_IDS.contains(id)&&!result.contains(id))result.add(id);
  if(result.isEmpty())result.add("home");
  return result;
 }
 private ArrayList<String> readPages(){
  ArrayList<String> pages=sharedPages();
  if(hideClassic){
   pages.remove("classic");
   if(pages.isEmpty())pages.add("home");
  }
  if(!poster)return pages;
  // No saved choice yet: preserve the exact pre-98 position, even for custom orders.
  String slot=read(MEDIA_SLOT,"");
  if("hidden".equals(slot))return pages;
  if("only".equals(slot))pages.clear();
  int position=pages.indexOf("library");
  if(position<0)position=pages.size();
  if(!slot.isEmpty() && !"only".equals(slot)){
   try{position=Math.max(0,Math.min(pages.size(),Integer.parseInt(slot)));}
   catch(NumberFormatException ignored){ /* use the previous default */ }
  }
  pages.add(position,MEDIA);
  return pages;
 }
 List<String> pages(){synchronized(LOCK){return Collections.unmodifiableList(readPages());}}
 String startup(){synchronized(LOCK){
  String selected=read("startup","library");
  List<String> pages=readPages();
  if(hideClassic && "classic".equals(selected))selected=read(MATERIAL_START,null);
  if(poster && pages.contains(MEDIA) && MEDIA.equals(read(MEDIA_START,null)))return MEDIA;
  return resolveStartup(pages,selected);
 }}
 private void save(List<String> pages,String startup){
  editedPages(pages,startup).apply();
 }
 // Let a confirmed transfer commit names and pages in one write, retaining hidden pages.
 SharedPreferences.Editor editedPages(List<String> pages,String startup){
  SharedPreferences.Editor edit=prefs.edit();
  if(hideClassic){
   ArrayList<String> previous=sharedPages();
   int slot=previous.indexOf("classic");
   if(slot>=0){
    // Do not persist a synthetic home page when phone setup echoes a classic-only layout.
    if(previous.size()==1 && pages.equals(Collections.singletonList("home")))return edit;
    if("classic".equals(read("startup",null))){
     edit.putString(MATERIAL_START,resolveStartup(pages,startup));
     startup="classic";
    }
    pages=new ArrayList<>(pages);
    pages.add(Math.min(slot,pages.size()),"classic");
   }
  }else if(!"classic".equals(startup))edit.remove(MATERIAL_START);
  if(poster){
   ArrayList<String> shared=new ArrayList<>(pages);
   int index=shared.indexOf(MEDIA);
   shared.remove(MEDIA);
   edit.putString(MEDIA_SLOT,index<0?"hidden":shared.isEmpty()?"only":String.valueOf(index));
   if(MEDIA.equals(startup)&&index>=0){
    edit.putString(MEDIA_START,MEDIA);
    startup=read("startup",null);
   }else edit.remove(MEDIA_START);
   // If only media remains, retain a valid last shared page for non-poster displays.
   if(shared.isEmpty())return edit;
   pages=shared;
  }
  return pageValues(edit,pages,startup);
 }
 private void saveShared(SharedPreferences.Editor edit,List<String> pages,String startup){
  pageValues(edit,pages,startup).apply();
 }
 private SharedPreferences.Editor pageValues(SharedPreferences.Editor edit,List<String> pages,String startup){
  return edit.putString("pages",String.join(",",pages))
   .putString("startup",resolveStartup(pages,startup));
 }
 void replace(List<String> pages,String startup){synchronized(LOCK){
  if(pages.isEmpty()||!pages.contains(startup))throw new IllegalArgumentException();
  for(String page:pages)if(!accepts(page))throw new IllegalArgumentException();
  save(pages,startup);
 }}
 void add(String id){synchronized(LOCK){
  if(!accepts(id))return;
  ArrayList<String> pages=readPages();if(!pages.contains(id))pages.add(id);
  save(pages,startup());
 }}
 void remove(String id){synchronized(LOCK){
  ArrayList<String> pages=readPages();
  if(pages.size()>1 && pages.remove(id))save(pages,startup());
 }}
 void move(String id,int delta){synchronized(LOCK){
  ArrayList<String> pages=readPages();int from=pages.indexOf(id);if(from<0)return;
  int to=(int)Math.max(0L,Math.min((long)pages.size()-1,(long)from+delta));
  pages.remove(from);pages.add(to,id);save(pages,startup());
 }}
 void startup(String id){synchronized(LOCK){save(readPages(),id);}}
 void reset(){synchronized(LOCK){save(Collections.singletonList("library"),"library");}}
}
