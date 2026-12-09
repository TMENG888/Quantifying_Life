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
            try(SQLiteDatabase db=SQLiteDatabase.openOrCreateDatabase(file,null)){save(db,chain("persistent"));original=list(db).toString();}
            try(SQLiteDatabase reopened=SQLiteDatabase.openOrCreateDatabase(file,null)){check(list(reopened).toString().equals(original),"SQLite file reopen preserves full timeline and default");}
        }finally{SQLiteDatabase.deleteDatabase(file);}
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;try{core();backup();durable();ok=true;out.putString("stream","PASS RoutineChainStoreTest: "+passed+" checks\n");}catch(Throwable error){out.putString("stream","FAIL RoutineChainStoreTest after "+passed+": "+android.util.Log.getStackTraceString(error));}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
