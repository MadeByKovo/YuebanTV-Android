package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.InputDevice;
import android.view.KeyEvent;
import java.util.*;
import org.json.*;

/** Opt-in, per physical input device. Never changes the legacy default mappings. */
final class RemoteProfiles {
 static final int BASIC_KEYS=5; // D-pad and OK. Back can stay with Android.
 static final int[] TARGETS={19,20,21,22,23,4,82,KeyEvent.KEYCODE_POWER,KeyEvent.KEYCODE_VOLUME_MUTE,KeyEvent.KEYCODE_BUTTON_MODE,KeyEvent.KEYCODE_SETTINGS,KeyEvent.KEYCODE_TV_INPUT,KeyEvent.KEYCODE_HOME,KeyEvent.KEYCODE_VOLUME_DOWN,KeyEvent.KEYCODE_VOLUME_UP};
 static final String[] LABELS={"上","下","左","右","确定","返回","菜单","电源","静音","鼠标","设置","输入源","主页","音量−","音量+"};
 final SharedPreferences prefs;
 RemoteProfiles(Context c){prefs=c.getSharedPreferences("remote_profiles_v1",0);}
 static String identity(InputDevice d){return d==null||d.isVirtual()||d.getDescriptor()==null||d.getDescriptor().isEmpty()?null:d.getVendorId()+":"+d.getProductId()+":"+d.getDescriptor();}
 static String source(KeyEvent e){return e.getKeyCode()+":"+e.getScanCode();}
 static boolean allowed(int key,int scan,int switchKey){
  if(key==switchKey)return false;
  switch(key){case KeyEvent.KEYCODE_SLEEP:case KeyEvent.KEYCODE_WAKEUP:case KeyEvent.KEYCODE_MOVE_HOME:case KeyEvent.KEYCODE_GRAVE:case KeyEvent.KEYCODE_APP_SWITCH:case KeyEvent.KEYCODE_ASSIST:case KeyEvent.KEYCODE_VOICE_ASSIST:case KeyEvent.KEYCODE_CALL:case KeyEvent.KEYCODE_ENDCALL:return false;default:return key!=KeyEvent.KEYCODE_UNKNOWN||scan!=0;}
 }
 // Keep just the last parsed table for this reader. Another window may edit the
 // preferences, so the stored value and enabled flag are checked on every press.
 private String lastJson;
 private Map<String,Integer> lastTable;
 private synchronized Map<String,Integer> bindings(String id) {
  if (id == null) return Collections.emptyMap();
  String json = prefs.getString("map:" + id, "{}");
  if (json.equals(lastJson)) return lastTable;
  Map<String,Integer> table = new LinkedHashMap<>();
  try {
   JSONObject object = new JSONObject(json);
   Iterator<String> keys = object.keys();
   while (keys.hasNext()) {
    String key = keys.next();
    int value = object.getInt(key);
    for (int target : TARGETS) if (value == target) { table.put(key, value); break; }
   }
  } catch (JSONException ignored) {
   table.clear();
  }
  lastJson = json;
  lastTable = table;
  return table;
 }
 Map<String,Integer> read(String id) { return new LinkedHashMap<>(bindings(id)); }
 private boolean active(String id) { return id != null && prefs.getBoolean("enabled:" + id, false); }
 boolean enabled(String id) { return active(id) && !bindings(id).isEmpty(); }
 // Management operations use one snapshot. The per-input owner is authoritative:
 // an older reverse list can still contain a channel that was moved elsewhere.
 private static final class Groups {
  final List<String> saved = new ArrayList<>();
  final Map<String,Set<String>> members = new TreeMap<>();
  Groups(Map<String,?> state) {
   for (String key : state.keySet()) if (key.startsWith("map:")) saved.add(key.substring(4));
   Collections.sort(saved);
   for (String device : saved) {
    Object parent = state.get("owner:" + device);
    String root = device;
    // Keep an orphan accessible without rewriting old preferences on read.
    if (parent instanceof String && state.containsKey("map:" + parent)
        && !state.containsKey("owner:" + parent)) root = (String)parent;
    members.computeIfAbsent(root, k -> new LinkedHashSet<>()).add(device);
   }
  }
  String rootFor(String device) {
   for (Map.Entry<String,Set<String>> entry : members.entrySet())
    if (entry.getValue().contains(device)) return entry.getKey();
   return device;
  }
 }
 Map<String,String> ownersOf(Set<String> inputs) {
  Map<String,String> result = new LinkedHashMap<>();
  if (inputs.isEmpty()) return result;
  Groups groups = new Groups(prefs.getAll());
  for (String device : inputs) {
   result.put(device, groups.saved.contains(device) ? groups.rootFor(device) : "");
  }
  return result;
 }
 List<String> saved() { return new Groups(prefs.getAll()).saved; }
 List<String> visible() { return new ArrayList<>(new Groups(prefs.getAll()).members.keySet()); }
 Set<String> channels(String id) {
  if (id == null) return new LinkedHashSet<>();
  // Only a currently visible entry may manage a group. A stale dialog must not
  // operate on a device that now belongs to a different configuration.
  return new Groups(prefs.getAll()).members.getOrDefault(id, new LinkedHashSet<>());
 }
 private static void link(SharedPreferences.Editor edit, String root, Set<String> members) {
  edit.remove("owner:" + root).putStringSet("channels:" + root, new LinkedHashSet<>(members));
  for (String member : members) if (!member.equals(root))
   edit.putString("owner:" + member, root).remove("channels:" + member);
 }
 void save(String id, String name, Map<String,Integer> map) {
  saveChannels(id, name, map, Collections.emptySet());
 }
 void saveChannels(String id, String name, Map<String,Integer> map, Set<String> channels) {
  requireKeys(map, 6);
  store(id, name, map, channels, true);
 }
 String saveLocal(String id, String name, Map<String,Integer> map, Set<String> channels) {
  requireKeys(map, BASIC_KEYS);
  return store(id, name, map, channels, false);
 }
 // Only the explicit card/list editor may save a partial layout.
 String saveEditor(String id, String name, Map<String,Integer> map, Set<String> channels) {
  return store(id, name, map, channels, false);
 }
 private static void requireKeys(Map<String,Integer> map, int required) {
  for (int i = 0; i < required; i++) if (!map.containsValue(TARGETS[i])) throw new IllegalArgumentException("Missing key");
 }
 private String store(String id, String name, Map<String,Integer> map, Set<String> channels, boolean global) {
  if (id == null || id.length() > 512 || map.isEmpty() || map.size() > TARGETS.length)
   throw new IllegalArgumentException("Incomplete profile");
  Groups groups = new Groups(prefs.getAll());
  String root = groups.rootFor(id);
  Set<String> selected = new LinkedHashSet<>();
  selected.add(root);
  selected.addAll(groups.members.getOrDefault(root, Collections.emptySet()));
  selected.addAll(channels);
  for (String member : selected) if (member == null || member.length() > 512)
   throw new IllegalArgumentException("Bad identity");
  Set<String> total = new HashSet<>(groups.saved);
  total.addAll(selected);
  if (total.size() > 16) throw new IllegalArgumentException("Too many channels");

  String json = new JSONObject(map).toString();
  SharedPreferences.Editor edit = prefs.edit();
  for (Map.Entry<String,Set<String>> entry : groups.members.entrySet()) {
   if (root.equals(entry.getKey())) continue;
   Set<String> remaining = entry.getValue();
   if (!remaining.removeAll(selected) || remaining.isEmpty()) continue;
   // If the transferred input used to represent its group, keep the other
   // inputs together under a stable remaining ID. Their settings stay intact.
   String primary = remaining.contains(entry.getKey()) ? entry.getKey() : remaining.iterator().next();
   link(edit, primary, remaining);
  }
  link(edit, root, selected);
  for (String member : selected) {
   edit.putString("map:" + member, json).putString("name:" + member, name)
       .putBoolean("enabled:" + member, true).putBoolean("global:" + member, global);
  }
  edit.apply();
  return root;
 }
 void enable(String id, boolean enabled) { setFlag(id, "enabled:", enabled); }
 boolean global(String id) { return prefs.getBoolean("global:" + id, true); }
 void global(String id, boolean value) { setFlag(id, "global:", value); }
 private void setFlag(String id, String prefix, boolean value) {
  SharedPreferences.Editor edit = prefs.edit();
  for (String member : channels(id)) edit.putBoolean(prefix + member, value);
  edit.apply();
 }
 void remove(String id) {
  SharedPreferences.Editor edit = prefs.edit();
  for (String member : channels(id)) {
   edit.remove("map:" + member).remove("name:" + member).remove("enabled:" + member)
       .remove("global:" + member).remove("owner:" + member).remove("channels:" + member);
  }
  edit.apply();
 }
 String name(String id){return prefs.getString("name:"+id,"遥控器");}
 // Null means passthrough. An explicit mapping to the original code still carries an action.
 Integer binding(String id, String source, int original, int scan, boolean editing, int switchKey) {
  if (editing || !allowed(original, scan, switchKey) || !active(id)) return null;
  return bindings(id).get(source);
 }
 int target(String id, String source, int original, boolean editing, int switchKey) {
  Integer mapped = binding(id, source, original, parseScan(source), editing, switchKey);
  return mapped == null ? original : mapped;
 }
 private static int parseScan(String source){try{return Integer.parseInt(source.substring(source.indexOf(':')+1));}catch(RuntimeException e){return 0;}}
 static KeyEvent withCode(KeyEvent e,int code){return code==e.getKeyCode()?e:new KeyEvent(e.getDownTime(),e.getEventTime(),e.getAction(),code,e.getRepeatCount(),e.getMetaState(),e.getDeviceId(),e.getScanCode(),e.getFlags(),e.getSource());}
}
