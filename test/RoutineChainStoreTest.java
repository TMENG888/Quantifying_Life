package com.insight.quantlife.tests;

import android.app.Activity;
import android.app.Instrumentation;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import com.insight.quantlife.RoutineChainStore;
import org.json.*;
import java.io.File;

/** Synthetic databases only: never opens the app store or makes model/network requests. */
public final class RoutineChainStoreTest extends Instrumentation {
    int passed;interface Action{void run()throws Exception;}
    void check(boolean value,String label)throws Exception{if(!value)throw new Exception(label);passed++;Bundle out=new Bundle();out.putString("stream","PASS "+label+"\n");sendStatus(0,out);}
    JSONObject list(SQLiteDatabase db)throws Exception{return RoutineChainStore.export(db);}
    JSONObject copy(JSONObject value)throws Exception{return new JSONObject(value.toString());}
    JSONObject event(String id,String time,String title)throws Exception{return new JSONObject().put("id",id).put("time",time).put("title",title);}
    JSONObject chain(String id)throws Exception{return new JSONObject().put("id",id).put("name","工作日").put("events",new JSONArray().put(event("night","23:59","休息")).put(event("morning","00:00","开始新一天")).put(event("noon","12:30","午餐")));}
    JSONObject save(SQLiteDatabase db,JSONObject value)throws Exception{return RoutineChainStore.execute(db,new JSONObject().put("command","save").put("chain",value));}
    JSONObject find(SQLiteDatabase db,String id)throws Exception{JSONArray items=list(db).getJSONArray("items");for(int i=0;i<items.length();i++)if(items.getJSONObject(i).getString("id").equals(id))return items.getJSONObject(i);return null;}
    JSONObject setDefault(SQLiteDatabase db,String id)throws Exception{return RoutineChainStore.execute(db,new JSONObject().put("command","default").put("id",id));}
    JSONObject remove(SQLiteDatabase db,String id,Object version)throws Exception{JSONObject request=new JSONObject().put("command","delete").put("id",id);if(version!=null)request.put("expectedVersion",version);return RoutineChainStore.execute(db,request);}
    void rejects(SQLiteDatabase db,Action action,String label)throws Exception{String before=list(db).toString();boolean failed=false;try{action.run();}catch(Exception expected){failed=true;}check(failed&&before.equals(list(db).toString()),label+" (unchanged)");}
    void core()throws Exception{try(SQLiteDatabase db=SQLiteDatabase.create(null)){
        JSONObject empty=list(db);check(empty.getInt("schemaVersion")==1&&empty.getJSONArray("items").length()==0&&empty.getString("defaultId").isEmpty(),"New database has an empty schema-1 state");
        JSONObject original=chain("weekday"),saved=save(db,original),row=find(db,"weekday");check(saved.getString("defaultId").equals("weekday")&&saved.getJSONArray("items").length()==1,"First chain becomes the homepage default");
        check(row.getJSONArray("events").getJSONObject(0).getString("time").equals("00:00")&&row.getJSONArray("events").getJSONObject(2).getString("time").equals("23:59"),"Events persist in chronological order including midnight boundaries");
        check(original.getJSONArray("events").getJSONObject(0).getString("time").equals("23:59")&&!original.has("updatedAt"),"Saving does not mutate the caller payload");
        check(save(db,chain("weekend").put("updatedAt",0)).getString("defaultId").equals("weekday"),"Later chains leave the chosen default unchanged");
        check(setDefault(db,"").getString("defaultId").isEmpty(),"Empty default disables homepage timeline");save(db,chain("travel"));check(list(db).getString("defaultId").isEmpty(),"Adding a later chain never re-enables a disabled default");
        setDefault(db,"weekend");JSONObject updated=copy(row).put("name","修改后的工作日");save(db,updated);check(find(db,"weekday").getLong("updatedAt")>row.getLong("updatedAt")&&list(db).getString("defaultId").equals("weekend"),"Successful edit advances version without changing default");
        rejects(db,()->save(db,row),"Stale edit cannot overwrite a newer saved chain");rejects(db,()->save(db,chain("weekday")),"Existing edit requires its saved version");
        rejects(db,()->remove(db,"weekday",row.getLong("updatedAt")),"Stale deletion cannot remove a newer edit");
        remove(db,"weekday",find(db,"weekday").getLong("updatedAt"));check(find(db,"weekday")==null&&list(db).getString("defaultId").equals("weekend"),"Deleting a nondefault chain preserves default");
        remove(db,"weekend",null);check(list(db).getString("defaultId").isEmpty()&&find(db,"travel")!=null,"Deleting default clears it instead of choosing another chain");
        rejects(db,()->save(db,row),"Deleted chain cannot be recreated by an old positive-version edit");rejects(db,()->setDefault(db,"missing"),"Unknown default is rejected");rejects(db,()->remove(db,"missing",null),"Missing delete is explicit");
        for(String time:new String[]{"24:00","23:60","9:00","12:0","-1:20","12:30:00","１２:３０"," 12:30"})rejects(db,()->save(db,chain("bad-time").put("events",new JSONArray().put(event("a",time,"事项")))),"Invalid clock time "+time);
        rejects(db,()->save(db,chain("bad-duplicate").put("events",new JSONArray().put(event("a","10:00","甲")).put(event("b","10:00","乙")))),"Duplicate times rejected");
        rejects(db,()->save(db,chain("bad-id").put("events",new JSONArray().put(event("a","10:00","甲")).put(event("a","11:00","乙")))),"Duplicate event IDs rejected");
        rejects(db,()->save(db,chain("../bad")),"Unsafe chain ID rejected");rejects(db,()->save(db,chain("bad").put("name","   ")),"Blank name rejected");rejects(db,()->save(db,chain("bad").put("name",repeat("字",41))),"Overlong name rejected");
        rejects(db,()->save(db,chain(" spaced ")),"Whitespace around IDs rejected");
        rejects(db,()->save(db,chain("bad").put("events",new JSONArray().put(event("a","12:30","  ")))),"Blank event title rejected");rejects(db,()->save(db,chain("bad").put("events",new JSONArray().put(event("a","12:30",repeat("字",121))))),"Overlong event title rejected");
        rejects(db,()->save(db,chain("bad").put("events",new JSONArray())),"Empty timeline rejected");rejects(db,()->save(db,chain("bad").put("updatedAt","0")),"String version rejected");rejects(db,()->save(db,chain("bad").put("updatedAt",JSONObject.NULL)),"Null version rejected");rejects(db,()->save(db,chain("bad").put("updatedAt",1.5)),"Fractional version rejected");
        JSONArray maximum=new JSONArray();for(int i=0;i<96;i++)maximum.put(event("e"+i,String.format(java.util.Locale.ROOT,"%02d:%02d",i/4,(i%4)*15),"事项"));
        save(db,chain("max-events").put("name",repeat("字",40)).put("events",maximum));check(find(db,"max-events").getJSONArray("events").length()==96,"Exactly 96 unique events and a 40-character name are accepted");
        maximum.put(event("overflow","23:59","事项"));rejects(db,()->save(db,chain("overflow").put("events",maximum)),"Ninety-seven events rejected");
        for(int i=list(db).getJSONArray("items").length();i<32;i++)save(db,chain("capacity-"+i));check(list(db).getJSONArray("items").length()==32,"Exactly 32 chains can be saved");rejects(db,()->save(db,chain("capacity-overflow")),"Thirty-third chain rejected");
    }}
    String repeat(String text,int count){StringBuilder result=new StringBuilder();for(int i=0;i<count;i++)result.append(text);return result.toString();}
    void backup()throws Exception{try(SQLiteDatabase source=SQLiteDatabase.create(null);SQLiteDatabase target=SQLiteDatabase.create(null)){
        save(source,chain("work"));save(source,chain("rest"));setDefault(source,"rest");JSONObject backup=list(source);
        check(RoutineChainStore.restore(target,backup)==2&&list(target).toString().equals(backup.toString()),"Export and restore preserve every event, version and chosen default");
        JSONObject old=copy(backup);save(target,find(target,"work").put("name","保留本地修改"));setDefault(target,"");save(source,chain("new"));JSONObject additions=list(source);
        check(RoutineChainStore.restore(target,additions)==1&&find(target,"work").getString("name").equals("保留本地修改")&&list(target).getString("defaultId").isEmpty(),"Merge adds only new IDs and keeps local edits and disabled default");
        check(RoutineChainStore.restore(target,additions)==0,"Repeated restore is idempotent");String snapshot=list(target).toString();check(RoutineChainStore.restore(target,null)==0&&list(target).toString().equals(snapshot),"Older backups lacking routines leave local state unchanged");
        rejects(target,()->RoutineChainStore.restore(target,copy(old).put("schemaVersion",2)),"Unsupported backup version rejected");
        rejects(target,()->RoutineChainStore.restore(target,copy(old).put("defaultId","missing")),"Dangling backup default rejected");
        JSONArray malformed=new JSONArray().put(chain("would-add").put("updatedAt",1)).put(chain("invalid").put("updatedAt",1).put("events",new JSONArray()));
        rejects(target,()->RoutineChainStore.restore(target,new JSONObject().put("schemaVersion",1).put("defaultId","").put("items",malformed)),"Malformed later item rolls back the entire merge");
        rejects(target,()->RoutineChainStore.restore(target,copy(old).put("items",new JSONArray().put(old.getJSONArray("items").getJSONObject(0)).put(old.getJSONArray("items").getJSONObject(0)))),"Duplicate incoming chain IDs rejected");
        JSONObject nested=new JSONObject().put("schemaVersion",1).put("defaultId","").put("items",new JSONArray().put(chain("nested").put("updatedAt",1)));target.beginTransaction();try{RoutineChainStore.restore(target,nested);}finally{target.endTransaction();}check(find(target,"nested")==null,"Outer import rollback also rolls back a successful nested routine restore");
        for(int i=list(target).getJSONArray("items").length();i<32;i++)save(target,chain("full-"+i));rejects(target,()->RoutineChainStore.restore(target,nested),"Overcapacity backup merge is atomic");
        try(SQLiteDatabase disabled=SQLiteDatabase.create(null)){setDefault(source,"");RoutineChainStore.restore(disabled,list(source));check(list(disabled).getString("defaultId").isEmpty(),"Fresh restore respects backup with default explicitly disabled");}
    }}
    void durable()throws Exception{
        File cache=getTargetContext().getCacheDir();if(!cache.isDirectory()&&!cache.mkdirs())throw new Exception("Cannot create synthetic database cache");
        File file=File.createTempFile("routine-chain-test-",".db",cache);try{String original;
            try(SQLiteDatabase db=SQLiteDatabase.openOrCreateDatabase(file,null)){save(db,chain("persistent"));save(db,daily());RoutineChainStore.execute(db,mark("check","wake","2026-12-10"),wall("2026-12-10T09:00:00"));original=list(db).toString();}
            try(SQLiteDatabase reopened=SQLiteDatabase.openOrCreateDatabase(file,null)){check(list(reopened).toString().equals(original),"SQLite file reopen preserves full timeline, default and actual check-in history");}
        }finally{SQLiteDatabase.deleteDatabase(file);}
    }
    long wall(String local){return java.time.LocalDateTime.parse(local).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();}
    JSONObject mark(String command,String event,String date)throws Exception{return new JSONObject().put("command",command).put("id","daily").put("eventId",event).put("date",date);}
    JSONObject history(SQLiteDatabase db,String month)throws Exception{return RoutineChainStore.execute(db,new JSONObject().put("command","history").put("month",month));}
    JSONObject daily()throws Exception{return new JSONObject().put("id","daily").put("name","原始工作日").put("events",new JSONArray().put(event("wake","09:00","起床")).put(event("work","09:30","工作")).put(event("sleep","22:00","睡觉")));}
    void checkins()throws Exception{try(SQLiteDatabase db=SQLiteDatabase.create(null);SQLiteDatabase restored=SQLiteDatabase.create(null)){
        save(db,daily());long morning=wall("2026-12-10T09:00:00"),late=wall("2026-12-10T11:12:34");
        JSONObject none=RoutineChainStore.execute(db,mark("uncheck","wake","2026-12-10"),morning).getJSONObject("day");check(none.getJSONArray("events").getJSONObject(0).isNull("checkedAt")&&history(db,"2026-12").getJSONArray("days").length()==0,"Cancelling a never-checked day returns a transient snapshot without storing history");
        rejects(db,()->RoutineChainStore.execute(db,mark("check","work","2026-12-10"),morning),"Future node cannot be checked early");
        rejects(db,()->RoutineChainStore.execute(db,mark("check","wake","2026-12-11"),morning),"Future date cannot be checked");
        rejects(db,()->RoutineChainStore.execute(db,mark("check","wake","2026-12-08"),morning),"Older historical dates cannot be modified");
        JSONObject first=RoutineChainStore.execute(db,mark("check","wake","2026-12-10").put("checkedAt",1).put("now",1),late).getJSONObject("day");
        check(first.getJSONArray("events").length()==3&&first.getJSONArray("events").getJSONObject(0).getLong("checkedAt")==late&&first.getJSONArray("events").getJSONObject(1).isNull("checkedAt"),"First mark freezes every node and uses authoritative execution time, ignoring payload timestamps");
        JSONObject repeat=RoutineChainStore.execute(db,mark("check","wake","2026-12-10"),late+60000).getJSONObject("day");check(repeat.toString().equals(first.toString()),"Repeated check is idempotent and keeps the actual first checked time");
        check(!RoutineChainStore.execute(db,new JSONObject()).has("days"),"Ordinary list never loads all historical days");
        check(RoutineChainStore.execute(db,new JSONObject().put("command","export")).toString().equals(RoutineChainStore.export(db).toString()),"Explicit export command returns the same bounded backup schema including days");
        JSONObject modified=find(db,"daily");modified.put("name","后来修改的名称").put("events",new JSONArray().put(event("new","08:00","新增节点")).put(event("sleep","20:00","新睡觉名称")));save(db,modified);
        JSONObject oldNode=RoutineChainStore.execute(db,mark("check","work","2026-12-10"),late).getJSONObject("day");check(oldNode.getString("chainName").equals("原始工作日")&&oldNode.getJSONArray("events").getJSONObject(1).getString("time").equals("09:30"),"Editing a plan leaves today's frozen name, time and removed nodes intact");
        rejects(db,()->RoutineChainStore.execute(db,mark("check","new","2026-12-10"),late),"New plan event cannot be inserted into an already frozen day");
        JSONObject undone=RoutineChainStore.execute(db,mark("uncheck","wake","2026-12-10"),late).getJSONObject("day");check(undone.getJSONArray("events").getJSONObject(0).isNull("checkedAt")&&undone.getJSONArray("events").getJSONObject(1).getLong("checkedAt")==late,"Uncheck clears only the selected event and preserves other actual times");
        RoutineChainStore.execute(db,mark("check","sleep","2026-12-10"),wall("2026-12-11T08:59:59"));check(history(db,"2026-12").getJSONArray("days").getJSONObject(0).getJSONArray("events").getJSONObject(2).getLong("checkedAt")==wall("2026-12-11T08:59:59"),"Yesterday's final node remains checkable until frozen first node begins");
        rejects(db,()->RoutineChainStore.execute(db,mark("uncheck","sleep","2026-12-10"),wall("2026-12-11T09:00:00")),"Prior-night edit window closes exactly at the next first node");
        rejects(db,()->RoutineChainStore.execute(db,mark("check","work","2026-12-10"),wall("2026-12-11T01:00:00")),"Only yesterday's final node may continue across midnight");
        JSONObject tomorrow=RoutineChainStore.execute(db,mark("check","new","2026-12-11"),wall("2026-12-11T08:00:00")).getJSONObject("day");check(tomorrow.getString("chainName").equals("后来修改的名称")&&tomorrow.getJSONArray("events").length()==2,"A fresh calendar day adopts the edited plan");
        remove(db,"daily",null);check(history(db,"2026-12").getJSONArray("days").length()==2&&list(db).getJSONArray("items").length()==0,"Deleting a plan preserves its independent daily history");
        RoutineChainStore.execute(db,mark("uncheck","new","2026-12-11"),wall("2026-12-11T10:00:00"));check(history(db,"2026-12").getJSONArray("days").getJSONObject(1).getJSONArray("events").getJSONObject(0).isNull("checkedAt"),"Existing snapshot remains addressable after plan deletion within its permitted day");
        JSONObject backup=RoutineChainStore.export(db);RoutineChainStore.restore(restored,backup);check(RoutineChainStore.export(restored).toString().equals(backup.toString()),"Backup restores orphan daily snapshots including cancelled and cross-midnight actual times");
        RoutineChainStore.execute(restored,mark("check","new","2026-12-11"),wall("2026-12-11T12:00:00"));String local=RoutineChainStore.export(restored).toString();RoutineChainStore.restore(restored,backup);check(RoutineChainStore.export(restored).toString().equals(local),"Repeated backup merge never overwrites a locally edited day snapshot");
        JSONObject legacy=copy(backup);legacy.remove("days");RoutineChainStore.restore(restored,legacy);check(RoutineChainStore.export(restored).toString().equals(local),"Legacy backup without days leaves current check-in history intact");
        JSONObject bad=copy(backup);bad.getJSONArray("days").getJSONObject(0).getJSONArray("events").getJSONObject(0).put("checkedAt","123");rejects(restored,()->RoutineChainStore.restore(restored,bad),"Backup with string check time is rejected atomically");
        for(Object invalid:new Object[]{-1,0.5,9007199254740992d}){JSONObject broken=copy(backup);broken.getJSONArray("days").getJSONObject(0).getJSONArray("events").getJSONObject(0).put("checkedAt",invalid);rejects(restored,()->RoutineChainStore.restore(restored,broken),"Invalid check timestamp "+invalid);}
        JSONObject missing=copy(backup);missing.getJSONArray("days").getJSONObject(0).getJSONArray("events").getJSONObject(0).remove("checkedAt");rejects(restored,()->RoutineChainStore.restore(restored,missing),"Backup requires explicit null or numeric check time");
        JSONObject duplicate=copy(backup);duplicate.getJSONArray("days").put(duplicate.getJSONArray("days").getJSONObject(0));rejects(restored,()->RoutineChainStore.restore(restored,duplicate),"Duplicate chain/day backup keys are rejected");
        JSONObject invalidDate=copy(backup);invalidDate.getJSONArray("days").getJSONObject(0).put("date","2026-02-30");rejects(restored,()->RoutineChainStore.restore(restored,invalidDate),"Impossible snapshot date is rejected");
        for(String month:new String[]{"2026-13","2026-2","2026-02-01","0000-12"})rejects(db,()->history(db,month),"Invalid history month "+month);
        check(history(db,"2026-11").getJSONArray("days").length()==0,"History query is strictly limited to its requested month");
    }
    try(SQLiteDatabase db=SQLiteDatabase.create(null)){
        save(db,daily());JSONObject carry=RoutineChainStore.execute(db,mark("check","sleep","2026-11-30"),wall("2026-12-01T08:00:00")).getJSONObject("day");check(carry.getString("date").equals("2026-11-30")&&history(db,"2026-11").getJSONArray("days").length()==1&&history(db,"2026-12").getJSONArray("days").length()==0,"First-ever cross-month carry is stored under the planned prior date");
        JSONObject only=daily().put("events",new JSONArray().put(event("sleep","22:00","全天节点"))).put("updatedAt",find(db,"daily").getLong("updatedAt"));save(db,only);RoutineChainStore.execute(db,mark("check","sleep","2026-12-01"),wall("2026-12-02T21:59:59"));rejects(db,()->RoutineChainStore.execute(db,mark("uncheck","sleep","2026-12-01"),wall("2026-12-02T22:00:00")),"Single-node daily interval lasts until exactly the next day's same time");
    }}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;try{core();backup();durable();checkins();ok=true;out.putString("stream","PASS RoutineChainStoreTest: "+passed+" checks\n");}catch(Throwable error){out.putString("stream","FAIL RoutineChainStoreTest after "+passed+": "+android.util.Log.getStackTraceString(error));}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
