package com.insight.quantlife;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;

/** Local daily timelines. Every mutation is atomic; editing uses the saved chain version. */
public final class RoutineChainStore {
    private static final int MAX_CHAINS=32,MAX_EVENTS=96;
    private static final long MAX_VERSION=9007199254740991L;
    private RoutineChainStore(){}
    public static void create(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS routine_chains(id TEXT PRIMARY KEY,payload TEXT NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS routine_chain_settings(id INTEGER PRIMARY KEY,default_id TEXT NOT NULL)");
        db.execSQL("INSERT OR IGNORE INTO routine_chain_settings(id,default_id) VALUES(1,'')");
    }
    private static String text(JSONObject value,String key,int max)throws Exception{
        Object raw=value.opt(key);if(!(raw instanceof String))throw new Exception("作息字段格式无效："+key);
        String result=((String)raw).trim();if(result.length()>max)throw new Exception("作息字段过长："+key);return result;
    }
    private static String id(JSONObject value,String key,boolean empty)throws Exception{
        Object raw=value.opt(key);if(!(raw instanceof String))throw new Exception("作息方案或事项编号无效");String result=(String)raw;if(empty&&result.isEmpty())return result;
        if(!result.matches("[A-Za-z0-9_-]{1,100}"))throw new Exception("作息方案或事项编号无效");return result;
    }
    private static long version(JSONObject value,String key)throws Exception{
        Object raw=value.opt(key);if(!(raw instanceof Number))throw new Exception("作息版本格式无效");
        double number=((Number)raw).doubleValue();if(Double.isNaN(number)||Double.isInfinite(number)||number<0||number>MAX_VERSION||number!=Math.floor(number))throw new Exception("作息版本无效");return ((Number)raw).longValue();
    }
    private static JSONObject canonical(JSONObject input)throws Exception{
        String key=id(input,"id",false),name=text(input,"name",40);if(name.isEmpty())throw new Exception("请填写作息方案名称");
        JSONArray events=input.optJSONArray("events");if(events==null||events.length()<1||events.length()>MAX_EVENTS)throw new Exception("每个作息方案需要 1 至 96 个事项");
        Set<String> times=new HashSet<>(),ids=new HashSet<>();List<JSONObject> sorted=new ArrayList<>();
        for(int i=0;i<events.length();i++){
            JSONObject event=events.optJSONObject(i);if(event==null)throw new Exception("作息事项格式无效");String eventId=id(event,"id",false),time=text(event,"time",5),title=text(event,"title",120);
            if(!time.equals(event.opt("time")))throw new Exception("作息时间须为有效的 HH:mm");
            if(!time.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]"))throw new Exception("作息时间须为有效的 HH:mm");if(title.isEmpty())throw new Exception("请填写作息事项");
            if(!times.add(time))throw new Exception("同一方案内不能设置重复时间");if(!ids.add(eventId))throw new Exception("同一方案内事项编号不能重复");
            sorted.add(new JSONObject().put("id",eventId).put("time",time).put("title",title));
        }
        Collections.sort(sorted,(a,b)->a.optString("time").compareTo(b.optString("time")));JSONArray output=new JSONArray();for(JSONObject event:sorted)output.put(event);
        return new JSONObject().put("id",key).put("name",name).put("events",output);
    }
    private static LinkedHashMap<String,JSONObject> rows(SQLiteDatabase db)throws Exception{
        LinkedHashMap<String,JSONObject> result=new LinkedHashMap<>();try(Cursor c=db.rawQuery("SELECT id,payload FROM routine_chains ORDER BY rowid",null)){while(c.moveToNext())result.put(c.getString(0),new JSONObject(c.getString(1)));}return result;
    }
    private static String defaultId(SQLiteDatabase db){try(Cursor c=db.rawQuery("SELECT default_id FROM routine_chain_settings WHERE id=1",null)){return c.moveToFirst()?c.getString(0):"";}}
    private static void defaultId(SQLiteDatabase db,String value){ContentValues update=new ContentValues();update.put("default_id",value);db.update("routine_chain_settings",update,"id=1",null);}
    private static JSONObject snapshot(SQLiteDatabase db)throws Exception{
        JSONArray items=new JSONArray();for(JSONObject row:rows(db).values())items.put(row);return new JSONObject().put("schemaVersion",1).put("defaultId",defaultId(db)).put("items",items);
    }
    private static void write(SQLiteDatabase db,JSONObject row,boolean exists)throws Exception{
        ContentValues values=new ContentValues();values.put("id",row.getString("id"));values.put("payload",row.toString());
        if(exists)db.update("routine_chains",values,"id=?",new String[]{row.getString("id")});else db.insertOrThrow("routine_chains",null,values);
    }
    public static JSONObject execute(SQLiteDatabase db,JSONObject request)throws Exception{
        create(db);db.beginTransaction();try{
            String command=request.has("command")?text(request,"command",20):"list";
            if(command.equals("list")){JSONObject result=snapshot(db);db.setTransactionSuccessful();return result;}
            LinkedHashMap<String,JSONObject> items=rows(db);
            if(command.equals("save")){
                JSONObject input=request.optJSONObject("chain");if(input==null)throw new Exception("缺少作息方案");JSONObject item=canonical(input);String key=item.getString("id");JSONObject prior=items.get(key);long previous=prior==null?0:prior.getLong("updatedAt");
                if(prior!=null&&(!input.has("updatedAt")||version(input,"updatedAt")!=previous))throw new Exception("作息方案已更新，请重新打开后再保存");
                if(prior==null&&input.has("updatedAt")&&version(input,"updatedAt")!=0)throw new Exception("作息方案已删除，请重新创建");
                if(prior==null&&items.size()>=MAX_CHAINS)throw new Exception("最多保存 32 个作息方案");if(previous>=MAX_VERSION)throw new Exception("作息版本超出范围");
                item.put("updatedAt",Math.max(System.currentTimeMillis(),previous+1));write(db,item,prior!=null);if(items.isEmpty())defaultId(db,key);
            }else if(command.equals("default")){
                String key=id(request,"id",true);if(!key.isEmpty()&&!items.containsKey(key))throw new Exception("作息方案已不存在");defaultId(db,key);
            }else if(command.equals("delete")){
                String key=id(request,"id",false);JSONObject prior=items.get(key);if(prior==null)throw new Exception("作息方案已不存在");
                if(request.has("expectedVersion")&&version(request,"expectedVersion")!=prior.getLong("updatedAt"))throw new Exception("作息方案已更新，请重新打开后再删除");
                db.delete("routine_chains","id=?",new String[]{key});if(defaultId(db).equals(key))defaultId(db,"");
            }else throw new Exception("未知作息方案操作");
            JSONObject result=snapshot(db);db.setTransactionSuccessful();return result;
        }finally{db.endTransaction();}
    }
    public static JSONObject export(SQLiteDatabase db)throws Exception{return execute(db,new JSONObject().put("command","list"));}
    public static int restore(SQLiteDatabase db,JSONObject backup)throws Exception{
        if(backup==null)return 0;create(db);db.beginTransaction();try{
            if(version(backup,"schemaVersion")!=1)throw new Exception("作息备份版本不受支持");JSONArray incoming=backup.optJSONArray("items");if(incoming==null||incoming.length()>MAX_CHAINS)throw new Exception("作息备份方案数量无效");
            String wanted=id(backup,"defaultId",true);LinkedHashMap<String,JSONObject> local=rows(db);boolean wasEmpty=local.isEmpty();Set<String> seen=new HashSet<>();List<JSONObject> additions=new ArrayList<>();
            for(int i=0;i<incoming.length();i++){
                JSONObject raw=incoming.optJSONObject(i);if(raw==null)throw new Exception("作息备份方案格式无效");JSONObject item=canonical(raw);String key=item.getString("id");item.put("updatedAt",version(raw,"updatedAt"));
                if(!seen.add(key))throw new Exception("作息备份包含重复方案编号");if(!local.containsKey(key))additions.add(item);
            }
            if(!wanted.isEmpty()&&!seen.contains(wanted))throw new Exception("作息备份默认方案不存在");if(local.size()+additions.size()>MAX_CHAINS)throw new Exception("合并后作息方案超过 32 个，未导入");
            for(JSONObject item:additions)write(db,item,false);if(wasEmpty)defaultId(db,wanted);
            db.setTransactionSuccessful();return additions.size();
        }finally{db.endTransaction();}
    }
}
