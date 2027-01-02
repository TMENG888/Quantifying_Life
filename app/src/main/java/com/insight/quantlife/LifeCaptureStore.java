package com.insight.quantlife;

import android.Manifest;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.CancellationSignal;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

final class LifeCaptureStore {
    private static final long MAX_AGE=120000, LINK_WINDOW=90*60000;
    private static final String FILE_ID="[a-f0-9]{32}";
    private static final ThreadPoolExecutor LEGACY_GEOCODER=new ThreadPoolExecutor(0,1,10,TimeUnit.SECONDS,
        new SynchronousQueue<>(),task->{Thread thread=new Thread(task,"life-area");thread.setDaemon(true);return thread;});

    static void create(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS life_capture_fixes(message_id TEXT PRIMARY KEY,lat REAL NOT NULL,lon REAL NOT NULL,"
            +"accuracy REAL NOT NULL,captured INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS life_capture_records(record_id TEXT PRIMARY KEY,source_id TEXT NOT NULL,"
            +"previous_id TEXT NOT NULL,recorded_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS life_capture_previous ON life_capture_records(previous_id)");
    }

    static JSONObject context(Context context,SQLiteDatabase db,JSONObject request,boolean foreground) throws Exception {
        create(db);
        String id=request.getString("messageId");
        long at;
        try(Cursor row=db.rawQuery("SELECT payload FROM messages WHERE id=?",new String[]{id})){
            if(!row.moveToFirst())throw new Exception("找不到本轮记录消息");
            JSONObject msg=new JSONObject(row.getString(0));
            if(!"user".equals(msg.optString("role")))throw new Exception("只能为用户记录读取定位");
            at=msg.optLong("createdAt");
        }
        Location current=storedFix(db,id);
        if(foreground&&current==null&&Math.abs(System.currentTimeMillis()-at)<=MAX_AGE){
            current=foregroundFix(context,at);
            if(current!=null){
                ContentValues v=new ContentValues();v.put("message_id",id);v.put("lat",current.getLatitude());v.put("lon",current.getLongitude());
                v.put("accuracy",current.getAccuracy());v.put("captured",current.getTime());
                db.insertWithOnConflict("life_capture_fixes",null,v,SQLiteDatabase.CONFLICT_IGNORE);
            }
        }
        db.execSQL("DELETE FROM life_capture_fixes WHERE captured<? AND NOT EXISTS(SELECT 1 FROM life_capture_records "
            +"WHERE source_id=life_capture_fixes.message_id)",new Object[]{at-86400000L});
        JSONArray historical=recent(db,id,at),records=request.optJSONArray("recent");
        if(records==null)records=new JSONArray();
        for(int i=0;i<historical.length();i++)records.put(historical.getJSONObject(i));
        JSONObject comparisons=new JSONObject();
        if(current!=null)for(int i=0;i<Math.min(10,records.length());i++){
            JSONObject entry=records.getJSONObject(i);
            Location earlier=storedFix(db,entry.getString("sourceId"));
            if(earlier==null||earlier.getTime()>=current.getTime()||current.getTime()-earlier.getTime()>LINK_WINDOW+MAX_AGE)continue;
            float distance=earlier.distanceTo(current),uncertainty=earlier.getAccuracy()+current.getAccuracy();
            if(distance+uncertainty<=350)comparisons.put(entry.getString("id"),"nearby");
            else if(distance-uncertainty>=450)comparisons.put(entry.getString("id"),"moved");
        }
        JSONObject result=new JSONObject().put("located",current!=null).put("comparisons",comparisons).put("recent",historical);
        if(current!=null&&foreground&&request.optBoolean("includeArea")&&Math.abs(System.currentTimeMillis()-current.getTime())<=MAX_AGE){
            String area=localArea(context,current);
            if(!area.isEmpty())result.put("currentArea",area).put("locatedAt",current.getTime());
        }
        return result;
    }

    private static String localArea(Context context,Location fix){
        if(!Geocoder.isPresent())return "";
        Geocoder geocoder=new Geocoder(context,Locale.SIMPLIFIED_CHINESE);
        try{
            List<Address> addresses;
            if(Build.VERSION.SDK_INT>=33){
                CountDownLatch done=new CountDownLatch(1);
                AtomicReference<List<Address>> result=new AtomicReference<>();
                geocoder.getFromLocation(fix.getLatitude(),fix.getLongitude(),1,new Geocoder.GeocodeListener(){
                    @Override public void onGeocode(List<Address> value){result.set(value);done.countDown();}
                    @Override public void onError(String message){done.countDown();}
                });
                if(!done.await(1800,TimeUnit.MILLISECONDS))return "";
                addresses=result.get();
            }else{
                Future<List<Address>> pending=LEGACY_GEOCODER.submit(()->geocoder.getFromLocation(fix.getLatitude(),fix.getLongitude(),1));
                try{addresses=pending.get(1800,TimeUnit.MILLISECONDS);}finally{pending.cancel(true);}
            }
            if(addresses==null||addresses.isEmpty())return "";
            Address address=addresses.get(0);
            java.util.LinkedHashSet<String> names=new java.util.LinkedHashSet<>();
            String city=address.getLocality(),district=address.getSubLocality();
            if(city==null||city.isEmpty())city=address.getAdminArea();
            if(city!=null&&!city.isEmpty())names.add(city);
            if(district!=null&&district.matches("[\\p{L}]{1,28}(?:市|区|县|旗)"))names.add(district);
            return String.join(" ",names);
        }catch(InterruptedException interrupted){Thread.currentThread().interrupt();return "";}
        catch(Exception unavailable){return "";}
    }

    private static JSONArray recent(SQLiteDatabase db,String id,long at) throws Exception {
        JSONArray result=new JSONArray();
        try(Cursor rows=db.rawQuery("SELECT r.id,r.title,c.source_id,c.recorded_at,r.payload FROM life_capture_records c "
            +"JOIN records r ON r.id=c.record_id WHERE source_id<>? AND recorded_at>=? AND recorded_at<? ORDER BY recorded_at DESC LIMIT 5",
            new String[]{id,Long.toString(at-LINK_WINDOW),Long.toString(at)})){
            while(rows.moveToNext()){
                JSONObject capture=new JSONObject(rows.getString(4)).optJSONObject("capture");
                if(capture==null)continue;
                String statement=capture.optString("statement");
                JSONArray observations=capture.optJSONArray("observations");
                String scene=observations==null||observations.length()==0?"":observations.getJSONObject(0).optString("text");
                result.put(new JSONObject().put("id",rows.getString(0)).put("title",rows.getString(1)).put("sourceId",rows.getString(2))
                    .put("at",rows.getLong(3)).put("statement",statement.substring(0,Math.min(320,statement.length())))
                    .put("scene",scene.substring(0,Math.min(240,scene.length()))));
            }
        }
        return result;
    }

    private static Location foregroundFix(Context context,long at) throws InterruptedException {
        boolean precise=context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
        if(!precise&&context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED)return null;
        LocationManager manager=context.getSystemService(LocationManager.class);
        if(manager==null)return null;
        Location latest=null;
        for(String provider:manager.getProviders(true))try{
            Location location=manager.getLastKnownLocation(provider);
            if(valid(location,at,precise)&&(latest==null||location.getTime()>latest.getTime()))latest=location;
        }catch(SecurityException|IllegalArgumentException ignored){}
        if(latest!=null||Build.VERSION.SDK_INT<30)return latest;
        CancellationSignal signal=new CancellationSignal();
        CountDownLatch done=new CountDownLatch(1);
        AtomicReference<Location> value=new AtomicReference<>();
        try{
            String provider=precise&&manager.isProviderEnabled(LocationManager.GPS_PROVIDER)?LocationManager.GPS_PROVIDER:LocationManager.NETWORK_PROVIDER;
            if(!manager.isProviderEnabled(provider))return null;
            manager.getCurrentLocation(provider,signal,context.getMainExecutor(),location->{value.set(location);done.countDown();});
            done.await(5,TimeUnit.SECONDS);
            return valid(value.get(),at,precise)?value.get():null;
        }catch(SecurityException|IllegalArgumentException ignored){return null;}
        finally{signal.cancel();}
    }

    private static boolean valid(Location fix,long at,boolean precise){
        return TrackStore.valid(fix)&&!fix.isFromMockProvider()&&fix.hasAccuracy()&&fix.getAccuracy()<=(precise?200:5000)
            &&fix.getTime()>=at-MAX_AGE&&fix.getTime()<=at+12000;
    }

    private static Location storedFix(SQLiteDatabase db,String id){
        try(Cursor row=db.rawQuery("SELECT lat,lon,accuracy,captured FROM life_capture_fixes WHERE message_id=?",new String[]{id})){
            if(!row.moveToFirst())return null;
            Location location=new Location("capture");location.setLatitude(row.getDouble(0));location.setLongitude(row.getDouble(1));
            location.setAccuracy(row.getFloat(2));location.setTime(row.getLong(3));return location;
        }
    }

    static JSONArray archive(Context context,JSONArray files) throws Exception {
        if(files.length()>10)throw new Exception("附件数量超过 10 个");
        JSONArray result=new JSONArray();
        java.util.List<File> created=new java.util.ArrayList<>();
        try{
            for(int i=0;i<files.length();i++){
                JSONObject item=files.getJSONObject(i);
                String name=item.optString("name","附件").replaceAll("[\\p{Cntrl}/\\\\]","_");
                if(name.length()>240)name=name.substring(0,240);
                String id=UUID.randomUUID().toString().replace("-","");
                File target=file(context,id);created.add(target);
                if(item.has("localId"))Files.copy(ChatAttachmentFiles.localFile(context,item.getString("localId"),item.getString("name")).toPath(),target.toPath());
                else{
                    String text=item.optString("text");
                    if(text.length()>30000)throw new Exception("文本附件过长");
                    Files.write(target.toPath(),text.getBytes(StandardCharsets.UTF_8));
                }
                result.put(new JSONObject().put("id",id).put("name",name).put("size",target.length()));
            }
            return result;
        }catch(Exception error){for(File target:created)target.delete();throw error;}
    }

    static File file(Context context,String id) throws Exception {
        if(!id.matches(FILE_ID))throw new Exception("附件编号无效");
        File dir=new File(context.getFilesDir(),"life-attachments");
        if(!dir.isDirectory()&&!dir.mkdirs()&&!dir.isDirectory())throw new Exception("附件无法保存");
        return new File(dir,id);
    }

    static void index(SQLiteDatabase db,JSONObject record) throws Exception {
        JSONObject capture=record.optJSONObject("capture");
        if(capture==null)return;
        create(db);
        long at=capture.optLong("at");String id=record.getString("id"),source=capture.optString("sourceId"),previous=capture.optString("previousId");
        if(at<=0||source.isEmpty())throw new Exception("生活记录来源无效");
        ContentValues row=new ContentValues();row.put("record_id",id);row.put("source_id",source);
        row.put("recorded_at",at);row.put("previous_id",id.equals(previous)?"":previous);
        db.insertWithOnConflict("life_capture_records",null,row,SQLiteDatabase.CONFLICT_REPLACE);
    }

    static JSONObject details(SQLiteDatabase db,String id) throws Exception {
        create(db);
        JSONObject capture;
        try(Cursor row=db.rawQuery("SELECT payload FROM records WHERE id=?",new String[]{id})){
            if(!row.moveToFirst())return null;
            capture=new JSONObject(row.getString(0)).optJSONObject("capture");
        }
        if(capture==null)return null;
        JSONArray related=new JSONArray();
        try(Cursor rows=db.rawQuery("SELECT r.id,r.title,c.recorded_at FROM life_capture_records a JOIN life_capture_records c "
            +"ON (c.record_id=a.previous_id OR c.previous_id=a.record_id) AND c.record_id<>a.record_id "
            +"JOIN records r ON r.id=c.record_id WHERE a.record_id=? AND ABS(c.recorded_at-a.recorded_at)<=? "
            +"ORDER BY c.recorded_at LIMIT 12",new String[]{id,Long.toString(LINK_WINDOW)})){
            while(rows.moveToNext())related.put(new JSONObject().put("id",rows.getString(0)).put("title",rows.getString(1)).put("at",rows.getLong(2)));
        }
        return new JSONObject().put("at",capture.optLong("at")).put("located",capture.optBoolean("located"))
            .put("files",capture.optJSONArray("files")).put("related",related);
    }

    private LifeCaptureStore() {}
}
