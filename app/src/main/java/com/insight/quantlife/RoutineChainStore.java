package com.insight.quantlife;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;
import java.time.*;

/** Local daily timelines. Every mutation is atomic; editing uses the saved chain version. */
public final class RoutineChainStore {
    private static final int MAX_CHAINS=32,MAX_EVENTS=96,MAX_ARCHIVED_EVENTS=4096,MAX_DAYS=50000;
    private static final long MAX_VERSION=9007199254740991L;
    private RoutineChainStore(){}
    public static void create(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS routine_chains(id TEXT PRIMARY KEY,payload TEXT NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS routine_chain_settings(id INTEGER PRIMARY KEY,default_id TEXT NOT NULL)");
        db.execSQL("INSERT OR IGNORE INTO routine_chain_settings(id,default_id) VALUES(1,'')");
        db.execSQL("CREATE TABLE IF NOT EXISTS routine_days(chain_id TEXT NOT NULL,date TEXT NOT NULL,payload TEXT NOT NULL,PRIMARY KEY(chain_id,date))");
        db.execSQL("CREATE INDEX IF NOT EXISTS routine_days_date ON routine_days(date)");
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
    private static LocalDate date(JSONObject input,String key)throws Exception{
        Object raw=input.opt(key);if(!(raw instanceof String)||!((String)raw).matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))throw new Exception("作息日期须为 YYYY-MM-DD");
        try{LocalDate result=LocalDate.parse((String)raw);if(result.getYear()<1)throw new Exception();return result;}catch(Exception error){throw new Exception("作息日期无效");}
    }
    private static JSONObject day(SQLiteDatabase db,String chain,String date)throws Exception{
        try(Cursor c=db.rawQuery("SELECT payload FROM routine_days WHERE chain_id=? AND date=?",new String[]{chain,date})){return c.moveToFirst()?new JSONObject(c.getString(0)):null;}
    }
    private static JSONObject freeze(JSONObject chain,String date)throws Exception{
        JSONArray events=new JSONArray();for(int i=0;i<chain.getJSONArray("events").length();i++){JSONObject event=new JSONObject(chain.getJSONArray("events").getJSONObject(i).toString());event.put("checkedAt",JSONObject.NULL);events.put(event);}
        return new JSONObject().put("chainId",chain.getString("id")).put("chainName",chain.getString("name")).put("date",date).put("events",events);
    }
    private static JSONObject canonicalDay(JSONObject raw)throws Exception{
        if(raw==null)throw new Exception("作息打卡历史格式无效");String key=id(raw,"chainId",false),day=date(raw,"date").toString();JSONObject canonical=canonical(new JSONObject().put("id",key).put("name",raw.opt("chainName")).put("events",raw.opt("events")));
        Map<String,Object> checks=new HashMap<>();JSONArray source=raw.getJSONArray("events");for(int i=0;i<source.length();i++){JSONObject event=source.getJSONObject(i);if(!event.has("checkedAt"))throw new Exception("打卡记录缺少实际时间");Object value=event.isNull("checkedAt")?JSONObject.NULL:version(event,"checkedAt");checks.put(event.getString("id"),value);}
        JSONArray events=canonical.getJSONArray("events");for(int i=0;i<events.length();i++){JSONObject event=events.getJSONObject(i);event.put("checkedAt",checks.get(event.getString("id")));}
        Set<String> ids=new HashSet<>();for(int i=0;i<events.length();i++)ids.add(events.getJSONObject(i).getString("id"));
        JSONArray archived=raw.has("archivedEvents")?raw.optJSONArray("archivedEvents"):new JSONArray();
        if(archived==null||archived.length()>MAX_ARCHIVED_EVENTS)throw new Exception("作息归档事项格式或数量无效");
        List<JSONObject> sorted=new ArrayList<>();
        for(int i=0;i<archived.length();i++){
            JSONObject old=archived.optJSONObject(i);if(old==null)throw new Exception("作息归档事项格式无效");
            String eventId=id(old,"id",false),time=text(old,"time",5),title=text(old,"title",120);
            if(!time.equals(old.opt("time"))||!time.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")||title.isEmpty())throw new Exception("作息归档事项内容无效");
            if(!ids.add(eventId))throw new Exception("作息事项编号不能跨计划或归档重复");
            if(!old.has("checkedAt")||old.isNull("checkedAt"))throw new Exception("归档事项必须已有实际打卡时间");
            sorted.add(new JSONObject().put("id",eventId).put("time",time).put("title",title).put("checkedAt",version(old,"checkedAt")));
        }
        Collections.sort(sorted,(a,b)->{int cmp=a.optString("time").compareTo(b.optString("time"));return cmp!=0?cmp:a.optString("id").compareTo(b.optString("id"));});
        JSONArray archive=new JSONArray();for(JSONObject event:sorted)archive.put(event);
        JSONObject result=new JSONObject().put("chainId",key).put("chainName",canonical.getString("name")).put("date",day).put("events",events);if(archive.length()>0)result.put("archivedEvents",archive);return result;
    }
    private static JSONObject syncToday(SQLiteDatabase db,JSONObject chain,long now)throws Exception{
        String today=Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString();
        JSONObject old=day(db,chain.getString("id"),today);if(old==null)return null;
        old=canonicalDay(old);Map<String,JSONObject> prior=new LinkedHashMap<>();
        for(String field:new String[]{"events","archivedEvents"}){JSONArray source=old.optJSONArray(field);if(source==null)continue;for(int i=0;i<source.length();i++){JSONObject event=source.getJSONObject(i);prior.put(event.getString("id"),event);}}
        JSONObject merged=freeze(chain,today);JSONArray events=merged.getJSONArray("events"),archived=new JSONArray();
        for(int i=0;i<events.length();i++){JSONObject event=events.getJSONObject(i),previous=prior.remove(event.getString("id"));if(previous!=null)event.put("checkedAt",previous.get("checkedAt"));}
        for(JSONObject event:prior.values())if(!event.isNull("checkedAt"))archived.put(event);
        merged.put("archivedEvents",archived);merged=canonicalDay(merged);writeDay(db,merged,true);return merged;
    }
    private static JSONArray days(SQLiteDatabase db,String start,String end)throws Exception{
        JSONArray result=new JSONArray();String filter=start==null?"":" WHERE date>=? AND date<=?";String[] args=start==null?null:new String[]{start,end};
        try(Cursor c=db.rawQuery("SELECT payload FROM routine_days"+filter+" ORDER BY date,chain_id",args)){while(c.moveToNext())result.put(new JSONObject(c.getString(0)));}return result;
    }
    private static int dayCount(SQLiteDatabase db){try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM routine_days",null)){c.moveToFirst();return c.getInt(0);}}
    private static void writeDay(SQLiteDatabase db,JSONObject value,boolean exists)throws Exception{
        ContentValues row=new ContentValues();String key=value.getString("chainId"),date=value.getString("date");row.put("chain_id",key);row.put("date",date);row.put("payload",value.toString());
        if(exists)db.update("routine_days",row,"chain_id=? AND date=?",new String[]{key,date});else db.insertOrThrow("routine_days",null,row);
    }
    private static long makeupTime(JSONObject request, LocalDate requested, LocalDate today, ZoneId zone, long now)throws Exception{
        LocalDate actual=date(request,"actualDate");
        if(!actual.equals(requested)&&!actual.equals(today))throw new Exception("请选择该节点所属的日期");
        Object time=request.opt("actualTime");
        if(!(time instanceof String)||!((String)time).matches("([01][0-9]|2[0-3]):[0-5][0-9]"))throw new Exception("请选择实际打卡时间");
        LocalDateTime local=actual.atTime(LocalTime.parse((String)time));
        ZonedDateTime zoned=local.atZone(zone);
        if(!zoned.toLocalDateTime().equals(local))throw new Exception("所选时间不存在");
        long at=zoned.toInstant().toEpochMilli();
        if(at>now)throw new Exception("补卡时间不能晚于现在");
        return at;
    }
    private static JSONObject check(SQLiteDatabase db,JSONObject request,long now,String command)throws Exception{
        String key=id(request,"id",false),eventId=id(request,"eventId",false);LocalDate requested=date(request,"date");ZoneId zone=ZoneId.systemDefault();LocalDate today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        if(!requested.equals(today)&&!requested.equals(today.minusDays(1)))throw new Exception("仅能修改今天或昨晚仍在进行中的作息打卡");
        JSONObject snapshot=day(db,key,requested.toString());boolean exists=snapshot!=null;
        if(!exists){JSONObject chain=rows(db).get(key);if(chain==null)throw new Exception("作息方案已不存在");snapshot=freeze(chain,requested.toString());}
        JSONArray events=snapshot.getJSONArray("events");int selected=-1;for(int i=0;i<events.length();i++)if(events.getJSONObject(i).getString("id").equals(eventId)){selected=i;break;}if(selected<0)throw new Exception("当天作息快照中没有该事项");
        JSONObject event=events.getJSONObject(selected);long scheduled=requested.atTime(LocalTime.parse(event.getString("time"))).atZone(zone).toInstant().toEpochMilli();
        if(event.isNull("checkedAt")&&now<scheduled)throw new Exception("尚未到该事项的计划时间");
        if(!requested.equals(today)){
            JSONObject current=rows(db).get(key),todaySnapshot=current==null?null:day(db,key,today.toString());
            JSONArray boundary=todaySnapshot!=null?todaySnapshot.getJSONArray("events"):current!=null?current.getJSONArray("events"):events;
            long until=today.atTime(LocalTime.parse(boundary.getJSONObject(0).getString("time"))).atZone(zone).toInstant().toEpochMilli();
            if(selected!=events.length()-1||now>=until)throw new Exception("昨日事项已经结束，不能再修改打卡");
        }
        if(command.equals("uncheck")){
            if(!event.isNull("checkedAt")){event.put("checkedAt",JSONObject.NULL);writeDay(db,snapshot,true);}
        }else if(event.isNull("checkedAt")){
            if(!exists&&dayCount(db)>=MAX_DAYS)throw new Exception("作息历史已达到保存上限");
            long at=command.equals("makeup")?makeupTime(request,requested,today,zone,now):now;
            event.put("checkedAt",at);writeDay(db,snapshot,exists);
        }
        return new JSONObject().put("day",snapshot);
    }
    public static JSONObject execute(SQLiteDatabase db,JSONObject request)throws Exception{
        return execute(db,request,System.currentTimeMillis());
    }
    public static JSONObject execute(SQLiteDatabase db,JSONObject request,long now)throws Exception{
        if(now<0||now>MAX_VERSION)throw new Exception("当前时间无效");
        create(db);db.beginTransaction();try{
            String command=request.has("command")?text(request,"command",20):"list";
            if(command.equals("list")){JSONObject result=snapshot(db);db.setTransactionSuccessful();return result;}
            if(command.equals("export")){JSONObject result=snapshot(db).put("days",days(db,null,null));db.setTransactionSuccessful();return result;}
            if(command.equals("history")){
                Object month=request.opt("month");if(!(month instanceof String)||!((String)month).matches("[0-9]{4}-[0-9]{2}"))throw new Exception("历史月份须为 YYYY-MM");YearMonth parsed;try{parsed=YearMonth.parse((String)month);if(parsed.getYear()<1)throw new Exception();}catch(Exception invalid){throw new Exception("历史月份无效");}
                JSONObject result=new JSONObject().put("days",days(db,parsed.atDay(1).toString(),parsed.atEndOfMonth().toString()));db.setTransactionSuccessful();return result;
            }
            if(command.equals("check")||command.equals("makeup")||command.equals("uncheck")){JSONObject result=check(db,request,now,command);db.setTransactionSuccessful();return result;}
            LinkedHashMap<String,JSONObject> items=rows(db);JSONObject savedDay=null;
            if(command.equals("save")){
                JSONObject input=request.optJSONObject("chain");if(input==null)throw new Exception("缺少作息方案");JSONObject item=canonical(input);String key=item.getString("id");JSONObject prior=items.get(key);long previous=prior==null?0:prior.getLong("updatedAt");
                if(prior!=null&&(!input.has("updatedAt")||version(input,"updatedAt")!=previous))throw new Exception("作息方案已更新，请重新打开后再保存");
                if(prior==null&&input.has("updatedAt")&&version(input,"updatedAt")!=0)throw new Exception("作息方案已删除，请重新创建");
                if(prior==null&&items.size()>=MAX_CHAINS)throw new Exception("最多保存 32 个作息方案");if(previous>=MAX_VERSION)throw new Exception("作息版本超出范围");
                item.put("updatedAt",Math.max(now,previous+1));write(db,item,prior!=null);if(items.isEmpty())defaultId(db,key);
                savedDay=syncToday(db,item,now);
            }else if(command.equals("default")){
                String key=id(request,"id",true);if(!key.isEmpty()&&!items.containsKey(key))throw new Exception("作息方案已不存在");defaultId(db,key);
            }else if(command.equals("delete")){
                String key=id(request,"id",false);JSONObject prior=items.get(key);if(prior==null)throw new Exception("作息方案已不存在");
                if(request.has("expectedVersion")&&version(request,"expectedVersion")!=prior.getLong("updatedAt"))throw new Exception("作息方案已更新，请重新打开后再删除");
                db.delete("routine_chains","id=?",new String[]{key});if(defaultId(db).equals(key))defaultId(db,"");
            }else throw new Exception("未知作息方案操作");
            JSONObject result=snapshot(db);if(command.equals("save"))result.put("day",savedDay==null?JSONObject.NULL:savedDay);db.setTransactionSuccessful();return result;
        }finally{db.endTransaction();}
    }
    public static JSONObject export(SQLiteDatabase db)throws Exception{create(db);db.beginTransaction();try{JSONObject result=snapshot(db).put("days",days(db,null,null));db.setTransactionSuccessful();return result;}finally{db.endTransaction();}}
    public static int restore(SQLiteDatabase db,JSONObject backup)throws Exception{
        if(backup==null)return 0;create(db);db.beginTransaction();try{
            if(version(backup,"schemaVersion")!=1)throw new Exception("作息备份版本不受支持");JSONArray incoming=backup.optJSONArray("items");if(incoming==null||incoming.length()>MAX_CHAINS)throw new Exception("作息备份方案数量无效");
            String wanted=id(backup,"defaultId",true);LinkedHashMap<String,JSONObject> local=rows(db);boolean wasEmpty=local.isEmpty();Set<String> seen=new HashSet<>();List<JSONObject> additions=new ArrayList<>();
            for(int i=0;i<incoming.length();i++){
                JSONObject raw=incoming.optJSONObject(i);if(raw==null)throw new Exception("作息备份方案格式无效");JSONObject item=canonical(raw);String key=item.getString("id");item.put("updatedAt",version(raw,"updatedAt"));
                if(!seen.add(key))throw new Exception("作息备份包含重复方案编号");if(!local.containsKey(key))additions.add(item);
            }
            if(!wanted.isEmpty()&&!seen.contains(wanted))throw new Exception("作息备份默认方案不存在");if(local.size()+additions.size()>MAX_CHAINS)throw new Exception("合并后作息方案超过 32 个，未导入");
            JSONArray incomingDays=backup.has("days")?backup.optJSONArray("days"):new JSONArray();if(incomingDays==null||incomingDays.length()>MAX_DAYS)throw new Exception("作息历史备份数量无效");
            List<JSONObject> addedDays=new ArrayList<>();Set<String> dayKeys=new HashSet<>();
            for(int i=0;i<incomingDays.length();i++){JSONObject value=canonicalDay(incomingDays.optJSONObject(i));String key=value.getString("chainId"),date=value.getString("date");if(!dayKeys.add(key+"/"+date))throw new Exception("作息历史备份存在重复日期");if(day(db,key,date)==null)addedDays.add(value);}
            if(dayCount(db)+addedDays.size()>MAX_DAYS)throw new Exception("合并后的作息历史超过保存上限");
            for(JSONObject item:additions)write(db,item,false);if(wasEmpty)defaultId(db,wanted);
            for(JSONObject value:addedDays)writeDay(db,value,false);
            db.setTransactionSuccessful();return additions.size();
        }finally{db.endTransaction();}
    }
}
