package local.yueban.independent;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Snapshot of the editable pins and the TV dock. Missing locked apps keep their slots. */
final class PhoneAppOrder {
    private final Context context;
    private final HomeStore home;
    private final List<AppCatalog.Entry> apps;
    private final TvDesktop desktop;

    PhoneAppOrder(Context context, HomeStore home) {
        this.context=context;
        this.home=home;
        apps=AppCatalog.labels(context);
        desktop=new TvDesktop(context);
    }

    JSONObject snapshot() throws Exception {
        synchronized(HomeStore.PIN_LOCK) {
            boolean tv=AppleTvStyle.television(context);
            Set<String> visible=new LinkedHashSet<>();
            JSONArray items=new JSONArray(), art=new JSONArray();
            for(AppCatalog.Entry app:apps){
                String id=app.id();
                JSONObject item=new JSONObject().put("id",id).put("name",app.title);
                if(tv){
                    String name=desktop.alias(id);
                    item.put("name",name.isEmpty()?app.title:name).put("original",app.title)
                            .put("alias",name).put("customIcon",desktop.customIcon(id)).put("hidden",desktop.hidden(id));
                    if(desktop.customIcon(id))art.put(desktop.encodedIcon(id));
                    if(!desktop.hidden(id))visible.add(id);
                }
                items.put(item);
            }
            JSONObject order=new JSONObject();
            List<String> slots=tv?desktop.slots():Collections.emptyList();
            if(tv){
                JSONArray preview=new JSONArray();
                for(String id:slots)preview.put(visible.contains(id)?id:JSONObject.NULL);
                // Match HomeActivity.dockOrder(true) after pins. The first count unique
                // candidates suffice even if the user removes every pin in the draft.
                Set<String> fill=new LinkedHashSet<>();
                if(!desktop.locked()){
                    fill.addAll(home.recent());
                    fill.addAll(home.media());
                    fill.addAll(visible);
                    fill.retainAll(visible);
                }
                JSONArray fallback=new JSONArray();
                for(String id:fill)if(fallback.length()<desktop.count())fallback.put(id);
                order.put("locked",desktop.locked()).put("count",desktop.count()).put("shape",desktop.shape())
                     .put("slots",preview).put("fallback",fallback);
            }
            JSONObject state=new JSONObject().put("style",AppleTvStyle.wireId(AppleTvStyle.selected(context)))
                    .put("apps",items).put("pins",new JSONArray(home.pins())).put("order",order);
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            digest.update(state.toString().getBytes(StandardCharsets.UTF_8));
            digest.update(new JSONArray(slots).toString().getBytes(StandardCharsets.UTF_8));
            order.put("version",Base64.encodeToString(digest.digest(art.toString().getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP));
            return state;
        }
    }

    JSONObject check(JSONObject data) throws Exception {
        JSONObject order=snapshot().getJSONObject("order");
        if((data.has("version") || data.has("positions") || data.has("appearance"))
                && !order.getString("version").equals(data.opt("version")))
            throw new PhoneSetupConfig.InputError("电视端应用或位置已变化，请刷新后重新整理");
        return order;
    }

    Set<String> installed(){
        Set<String> ids=new HashSet<>();
        for(AppCatalog.Entry app:apps)ids.add(app.id());
        return ids;
    }

    List<String> positions(JSONObject data,JSONObject order) throws Exception {
        if(!data.has("positions"))return null;
        List<String> result=desktop.slots();
        JSONArray visible=order.optJSONArray("slots"), input=data.optJSONArray("positions");
        Set<String> left=new HashSet<>();
        if(order.optBoolean("locked") && input!=null && visible!=null){
            for(int i=0;i<visible.length();i++)if(!visible.isNull(i))left.add(visible.getString(i));
            int n=0;
            for(int i=0;i<visible.length();i++){
                if(visible.isNull(i))continue;
                Object id=input.opt(n++);
                if(!left.remove(id))throw new PhoneSetupConfig.InputError("锁定位置无效，请刷新后重新整理");
                result.set(i,(String)id);
            }
            if(n==input.length())return result;
        }
        throw new PhoneSetupConfig.InputError("首页位置已变化，请刷新后重新整理");
    }

    void appearance(JSONObject input) throws Exception {
        if(!AppleTvStyle.television(context))throw new PhoneSetupConfig.InputError("请先切换到极简桌面");
        String id=input.optString("id","");
        if(!installed().contains(id) || !(input.opt("name") instanceof String)
                || (input.has("icon") && !(input.opt("icon") instanceof String)))
            throw new PhoneSetupConfig.InputError("应用或设置无效，请刷新列表");
        desktop.saveStyle(id,input.getString("name"),input.has("icon")?input.getString("icon"):null);
    }

    JSONObject saved() throws Exception {
        return new JSONObject().put("ok",true).put("version",snapshot().getJSONObject("order").getString("version"));
    }

    // Only resolve requested, launchable activities. Never send the entire artwork catalog with state.
    JSONObject icons(JSONObject data) throws Exception {
        JSONArray ids=data.optJSONArray("ids");
        Set<String> wanted=new HashSet<>(), allowed=installed();
        if(ids==null || ids.length()>10)throw new PhoneSetupConfig.InputError("每次最多读取 10 个图标");
        for(int i=0;i<ids.length();i++){
            String id=ids.optString(i,"");
            if(!allowed.contains(id) || !wanted.add(id))throw new PhoneSetupConfig.InputError("应用已变化，请刷新列表");
        }
        JSONObject icons=new JSONObject();
        PackageManager pm=context.getPackageManager();
        for(AppCatalog.Entry app:apps){
            String id=app.id();
            if(!wanted.contains(id))continue;
            Bitmap bitmap=null,custom=null;
            try{
                boolean tv=AppleTvStyle.television(context),wide=tv&&desktop.shape()==0;
                if(tv)custom=TvDesktop.decode(desktop.encodedIcon(id));
                Drawable drawable=custom==null?null:new android.graphics.drawable.BitmapDrawable(context.getResources(),custom);
                if(drawable==null && wide)drawable=pm.getActivityBanner(app.component);
                if(drawable==null)drawable=pm.getActivityIcon(app.component);
                if(drawable==null)continue;
                if(tv)drawable=wide?PosterTvIcon.banner(drawable):new PosterTvIcon(drawable);
                bitmap=Bitmap.createBitmap(wide?128:80,wide?72:80,Bitmap.Config.ARGB_8888);
                drawable.setBounds(0,0,bitmap.getWidth(),bitmap.getHeight());
                drawable.draw(new Canvas(bitmap));
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                if(bitmap.compress(Bitmap.CompressFormat.PNG,100,bytes))
                    icons.put(id,"data:image/png;base64,"+Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP));
            }catch(PackageManager.NameNotFoundException | RuntimeException unavailable){
                // The package may have disappeared. The UI retains its label in that case.
            }finally{
                if(bitmap!=null)bitmap.recycle();
                if(custom!=null)custom.recycle();
            }
        }
        return new JSONObject().put("icons",icons);
    }
}
