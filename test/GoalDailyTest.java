package com.insight.quantlife.tests;

import android.app.Activity;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import com.insight.quantlife.GoalTaskStore;
import com.insight.quantlife.GoalDaily;
import com.insight.quantlife.MeditationStore;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Isolated daily-task ledger tests with an injected local clock. */
public final class GoalDailyTest extends DocumentEditorTest {
    static final class Clock implements MeditationStore.Clock {
        long wall;public long wall(){return wall;}public long elapsed(){return 1000;}public int boot(){return 1;}
        void at(String time)throws Exception{wall=new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.ROOT).parse(time).getTime();}
    }
    interface Action {void run()throws Exception;}
    void rejects(Action action,String message)throws Exception{boolean rejected=false;try{action.run();}catch(Exception expected){rejected=true;}check(rejected,message);}
    JSONObject item(String id,double amount,boolean daily)throws Exception{return new JSONObject().put("id",id).put("kind","task").put("title",id).put("parentId","").put("area","life").put("targetAmount",amount).put("targetUnit",amount>0?"个":"").put("plannedMinutes",0).put("deadline","").put("scheduledStart","").put("scheduledEnd","").put("repeatDaily",daily);}
    JSONObject run(SQLiteDatabase db,Clock c,JSONObject p)throws Exception{return GoalTaskStore.execute(db,p,c);}
    JSONObject get(SQLiteDatabase db,Clock c,String id)throws Exception{JSONArray rows=run(db,c,new JSONObject()).getJSONArray("items");for(int i=0;i<rows.length();i++)if(rows.getJSONObject(i).getString("id").equals(id))return rows.getJSONObject(i);throw new Exception("Missing task");}
    JSONObject save(SQLiteDatabase db,Clock c,JSONObject next,JSONObject prior)throws Exception{return run(db,c,new JSONObject().put("command","save").put("item",next).put("expectedVersion",prior==null?JSONObject.NULL:prior.getLong("updatedAt"))).getJSONObject("saved");}
    JSONObject command(String name,JSONObject r)throws Exception{return new JSONObject().put("command",name).put("id",r.getString("id")).put("expectedVersion",r.getLong("updatedAt")).put("routineDate",r.optString("routineDate"));}
    JSONObject progress(JSONObject r,String id,double amount)throws Exception{return command("progress",r).put("entryId",id).put("amount",amount).put("minutes",0).put("note","");}
    void verify()throws Exception{
        Clock c=new Clock();c.at("2026-11-30 23:59");try(SQLiteDatabase db=SQLiteDatabase.create(null)){
            JSONObject r=save(db,c,item("routine-main",15,false),null);r=run(db,c,progress(r,"yesterday-seven",7)).getJSONObject("saved");
            c.at("2026-12-01 00:00");r=save(db,c,new JSONObject(r.toString()).put("repeatDaily",true),r);
            check(r.getDouble("actualAmount")==0&&r.getDouble("ownLifetimeAmount")==7&&r.getJSONArray("entries").length()==1,"Enabling routine keeps yesterday seven but today starts at zero");
            check(r.getJSONArray("routinePeriods").getJSONObject(0).getString("start").equals("2026-11-30")&&r.getString("routineDate").equals("2026-12-01"),"First routine period includes dated legacy evidence");
            check(r.getDouble("targetAmount")==15&&r.getString("targetUnit").equals("个"),"Daily views retain configured quantity and unit");
            JSONObject first=progress(r,"today-fifteen",15);r=run(db,c,first).getJSONObject("saved");check(r.getDouble("actualAmount")==15&&r.getString("status").equals("completed"),"Today's quantity automatically completes today's task");
            JSONObject stale=new JSONObject(r.toString());c.at("2026-12-02 00:00");
            rejects(()->run(db,c,progress(stale,"stale-midnight",2)),"A form held over midnight cannot silently record into the next day");
            r=get(db,c,"routine-main");check(r.getDouble("actualAmount")==0&&r.getString("status").equals("active")&&r.getJSONArray("entries").length()==2,"Midnight resets projection without erasing either day's entries");
            long version=r.getLong("updatedAt");check(get(db,c,"routine-main").getLong("updatedAt")==version,"Repeated daily reads do not repeatedly bump versions");
            check(run(db,c,first).getJSONObject("saved").getDouble("actualAmount")==0,"Delayed retry of prior day's progress is idempotent");
            JSONObject edit=command("updateProgress",r).put("entryId","yesterday-seven").put("editId","edit-legacy-seven").put("amount",6).put("minutes",0).put("note","");r=run(db,c,edit).getJSONObject("saved");check(r.getDouble("actualAmount")==0&&r.getDouble("ownLifetimeAmount")==21,"Editing historical progress does not alter today's quantity");
            r=save(db,c,new JSONObject(r.toString()).put("targetAmount",20),r);check(r.getJSONArray("routineTargets").length()==2&&r.getJSONArray("routineTargets").getJSONObject(0).getDouble("targetAmount")==15,"Changing target leaves previous daily target unchanged");
            c.at("2027-01-03 09:00");r=get(db,c,"routine-main");check(r.getDouble("actualAmount")==0&&r.getString("routineDate").equals("2027-01-03")&&r.getJSONArray("entries").length()==2,"Opening after weeks and year boundary does not fabricate or lose entries");
            r=run(db,c,progress(r,"january-two",2)).getJSONObject("saved");r=save(db,c,new JSONObject(r.toString()).put("repeatDaily",false),r);check(!r.getBoolean("dailyEffective")&&r.getDouble("actualAmount")==2,"Disabling recurrence keeps current day's progress");
            c.at("2027-01-04 09:00");r=get(db,c,"routine-main");r=run(db,c,progress(r,"ordinary-one",1)).getJSONObject("saved");check(r.getDouble("actualAmount")==3,"Disabled routine accumulates as an ordinary task from its stopped day");
            r=save(db,c,new JSONObject(r.toString()).put("repeatDaily",true),r);check(r.getDouble("actualAmount")==1&&r.getJSONArray("routinePeriods").length()==2,"Reenabling creates a new period and uses today's amount");
            JSONObject parent=save(db,c,item("ordinary-parent",100,false),null),child=save(db,c,item("daily-child",10,true).put("parentId",parent.getString("id")),null);
            child=run(db,c,progress(child,"child-four",4)).getJSONObject("saved");c.at("2027-01-05 00:00");child=get(db,c,"daily-child");check(child.getDouble("actualAmount")==0&&get(db,c,"ordinary-parent").getDouble("actualAmount")==4,"Ordinary parent keeps lifetime contribution while daily child resets");
            child=run(db,c,progress(child,"child-three",3)).getJSONObject("saved");child=save(db,c,new JSONObject(child.toString()).put("repeatDaily",false),child);check(get(db,c,"ordinary-parent").getDouble("actualAmount")==7,"Disabling daily child never subtracts historical parent progress");
            JSONObject dailyParent=save(db,c,item("daily-parent",10,true),null),inherited=save(db,c,item("inherited-child",10,false).put("parentId","daily-parent"),null);
            check(inherited.getBoolean("dailyEffective")&&!inherited.getBoolean("repeatDaily"),"Child inherits daily scope but keeps own preference");
            inherited=run(db,c,progress(inherited,"inherited-five",5)).getJSONObject("saved");check(get(db,c,"daily-parent").getDouble("actualAmount")==5,"Daily parent sums today's child progress");c.at("2027-01-06 00:00");check(get(db,c,"daily-parent").getDouble("actualAmount")==0&&get(db,c,"inherited-child").getDouble("actualAmount")==0&&get(db,c,"inherited-child").getDouble("ownLifetimeAmount")==5,"Both reset without losing lifetime progress");
            JSONObject plain=save(db,c,item("plain-routine",0,true),null);plain=run(db,c,command("complete",plain)).getJSONObject("saved");check(plain.getString("status").equals("completed")&&plain.getJSONArray("routineCompletions").length()==1&&plain.getJSONArray("entries").length()==0,"Nonquantified routine records completion date without inventing units");
            plain=run(db,c,command("reopen",plain)).getJSONObject("saved");check(plain.getString("status").equals("active")&&plain.getJSONArray("routineCompletions").length()==0,"Reopen only removes the current daily completion");plain=run(db,c,command("complete",plain)).getJSONObject("saved");c.at("2027-01-07 00:00");plain=get(db,c,"plain-routine");check(plain.getString("status").equals("active")&&plain.getJSONArray("routineCompletions").getString(0).equals("2027-01-06"),"Yesterday's unquantified completion remains in history, not today's status");
            plain=save(db,c,new JSONObject(plain.toString()).put("repeatDaily",false),plain);check(plain.getString("status").equals("active"),"Disabling a fresh day does not revive yesterday's unquantified completion");
            plain=run(db,c,command("complete",plain)).getJSONObject("saved");plain=save(db,c,new JSONObject(plain.toString()).put("repeatDaily",true),plain);check(plain.getString("status").equals("completed")&&plain.getJSONArray("routineCompletions").length()==2,"Reenabling preserves a manual completion made today while recurrence was disabled");
            JSONArray backup=GoalTaskStore.export(db,c);try(SQLiteDatabase restored=SQLiteDatabase.create(null)){check(GoalTaskStore.restore(restored,backup)==backup.length(),"Routine ledger, settings and periods round-trip through backup");JSONObject round=get(restored,c,"routine-main");check(round.getJSONArray("entries").length()==4&&round.getJSONArray("routineTargets").length()==2&&round.getJSONArray("routinePeriods").length()==2&&round.getDouble("actualAmount")==0,"Restored routine preserves full history and projects current day");}
            JSONObject invalid=new JSONObject(backup.getJSONObject(0).toString()).put("id","invalid-routine").put("routinePeriods",new JSONArray().put(new JSONObject().put("start","2026-02-30").put("end","")));
            try(SQLiteDatabase other=SQLiteDatabase.create(null)){rejects(()->GoalTaskStore.restore(other,new JSONArray().put(invalid)),"Invalid routine dates reject the entire backup import");}
            JSONObject badOverlap=new JSONObject().put("routinePeriods",new JSONArray().put(new JSONObject().put("start","2026-11-01").put("end","2026-11-20")).put(new JSONObject().put("start","2026-11-10").put("end","")));rejects(()->GoalDaily.restore(badOverlap,new JSONObject()),"Overlapping routine periods are rejected");
            JSONObject noDaily=save(db,c,item("ordinary-still",10,false),null);noDaily=run(db,c,progress(noDaily,"ordinary-seven",7)).getJSONObject("saved");c.at("2027-01-08 00:00");check(get(db,c,"ordinary-still").getDouble("actualAmount")==7,"Ordinary task behavior remains cumulative");
            JSONObject legacy=get(db,c,"inherited-child");legacy.put("dailyEffective",true).put("routinePeriods",new JSONArray().put(new JSONObject().put("start","2027-01-05").put("end","")));legacy.remove("routineIndependent");
            db.execSQL("UPDATE goal_tasks SET payload=? WHERE id=?",new Object[]{legacy.toString(),legacy.getString("id")});
            legacy=get(db,c,"inherited-child");check(legacy.getBoolean("dailyEffective")&&legacy.getDouble("actualAmount")==0&&legacy.getJSONArray("entries").length()==1&&!legacy.has("routineStoppedOn"),"Legacy child keeps dated progress");
            long migratedVersion=legacy.getLong("updatedAt");check(get(db,c,"inherited-child").getLong("updatedAt")==migratedVersion,"Legacy migration is idempotent");
            legacy=save(db,c,new JSONObject(legacy.toString()).put("repeatDaily",true),legacy);check(legacy.getBoolean("dailyEffective")&&legacy.getDouble("actualAmount")==0,"Child can independently enable daily repetition");
            legacy=save(db,c,new JSONObject(legacy.toString()).put("repeatDaily",false),legacy);check(legacy.getBoolean("dailyEffective"),"Child still follows its daily parent");
            legacy=save(db,c,new JSONObject(legacy.toString()).put("parentId",""),legacy);
            check(!legacy.getBoolean("dailyEffective"),"Detached task regains its own repeat setting");
            legacy=save(db,c,new JSONObject(legacy.toString()).put("parentId","daily-parent"),legacy);
            check(legacy.getBoolean("dailyEffective")&&legacy.getJSONArray("entries").length()==1,"Moving an existing task restores inheritance and preserves progress");
            JSONObject plainParent=save(db,c,item("plain-parent",0,true),null),plainChild=save(db,c,item("plain-child",0,false).put("parentId","plain-parent"),null);
            plainChild=run(db,c,command("complete",plainChild)).getJSONObject("saved");check(get(db,c,"plain-parent").getString("status").equals("completed"),"Daily parent recognizes today's ordinary child completion");
            c.at("2027-01-09 00:00");check(get(db,c,"plain-parent").getString("status").equals("active")&&get(db,c,"plain-child").getString("status").equals("active")&&get(db,c,"plain-child").getJSONArray("routineCompletions").length()==1,"Both daily parent and child reopen at midnight");
            plainChild=get(db,c,"plain-child");plainChild.put("dailyEffective",true).put("routinePeriods",new JSONArray().put(new JSONObject().put("start","2027-01-08").put("end",""))).put("routineCompletions",new JSONArray().put("2027-01-08"));plainChild.remove("manualCompleted");plainChild.remove("routineIndependent");
            db.execSQL("UPDATE goal_tasks SET payload=? WHERE id=?",new Object[]{plainChild.toString(),plainChild.getString("id")});
            check(get(db,c,"plain-child").getString("status").equals("active")&&get(db,c,"plain-child").getJSONArray("routineCompletions").length()==1&&get(db,c,"plain-parent").getString("status").equals("active"),"Legacy unquantified completion survives without falsely completing today's parent");
        }
    }
    void raisedTargets()throws Exception{
        Clock c=new Clock();c.at("2026-12-02 23:59");try(SQLiteDatabase db=SQLiteDatabase.create(null)){
            JSONObject t=save(db,c,item("raised-target",7,true),null);t=run(db,c,progress(t,"nine-units",9)).getJSONObject("saved");
            check(t.getDouble("actualAmount")==9&&t.getDouble("targetAmount")==7,"Overachievement stays 9/7 until the day closes");
            c.at("2026-12-03 00:00");t=get(db,c,"raised-target");check(t.getDouble("actualAmount")==0&&t.getDouble("targetAmount")==9&&t.getString("status").equals("active"),"Midnight promotes yesterday nine to today's target and starts at zero");
            check(t.getJSONArray("routineTargets").length()==2&&t.getJSONArray("routineTargets").getJSONObject(0).getDouble("targetAmount")==7&&t.getJSONArray("routineTargets").getJSONObject(1).getString("date").equals("2026-12-03"),"Historical target seven retained with next-day target snapshot");
            long version=t.getLong("updatedAt");check(get(db,c,"raised-target").getLong("updatedAt")==version,"Repeated reads cannot promote the target twice");
            t=run(db,c,progress(t,"eight-units",8)).getJSONObject("saved");c.at("2026-12-04 00:00");t=get(db,c,"raised-target");check(t.getDouble("targetAmount")==9&&t.getDouble("ownLifetimeAmount")==17,"Underachievement keeps nine; lifetime seventeen is never tomorrow's target");
            t=run(db,c,progress(t,"exact-nine",9)).getJSONObject("saved");c.at("2026-12-05 00:00");t=get(db,c,"raised-target");check(t.getDouble("targetAmount")==9,"Exact completion keeps configured target");
            t=run(db,c,progress(t,"twelve-units",12)).getJSONObject("saved");t=run(db,c,command("updateProgress",t).put("entryId","twelve-units").put("editId","final-eleven").put("amount",11).put("minutes",0).put("note","")).getJSONObject("saved");
            c.at("2027-01-03 08:00");t=get(db,c,"raised-target");check(t.getDouble("targetAmount")==11&&t.getDouble("actualAmount")==0,"Late reopening uses final edited daily amount across month and year");
            check(t.getJSONArray("routineTargets").getJSONObject(2).getString("date").equals("2026-12-06"),"Late opening records actual next-day effective date instead of opening date");
            JSONArray backup=GoalTaskStore.export(db,c);try(SQLiteDatabase restored=SQLiteDatabase.create(null)){GoalTaskStore.restore(restored,backup);JSONObject copy=get(restored,c,"raised-target");check(copy.getDouble("targetAmount")==11&&copy.getJSONArray("routineTargets").getJSONObject(0).getDouble("targetAmount")==7,"Backup preserves raised target and original target history");}
            t=save(db,c,new JSONObject(t.toString()).put("targetAmount",6),t);c.at("2027-01-04 00:00");check(get(db,c,"raised-target").getDouble("targetAmount")==6,"Explicit lower target is not raised again by old settled evidence");
            JSONObject ordinary=save(db,c,item("ordinary-over",7,false),null);run(db,c,progress(ordinary,"ordinary-nine",9));JSONObject parent=save(db,c,item("daily-over-parent",7,true),null),child=save(db,c,item("ordinary-over-child",20,false).put("parentId",parent.getString("id")),null);
            run(db,c,progress(child,"child-over-nine",9));c.at("2027-01-05 00:00");check(get(db,c,"ordinary-over").getDouble("targetAmount")==7,"Ordinary task targets remain unchanged after overachievement");
            check(get(db,c,"daily-over-parent").getDouble("targetAmount")==9&&get(db,c,"ordinary-over-child").getDouble("targetAmount")==20&&!get(db,c,"ordinary-over-child").getBoolean("repeatDaily"),"Daily parent promotes same-unit child effort without enabling recurrence on child");
        }
    }
    @Override public void onStart(){Bundle result=new Bundle();boolean ok=false;TimeZone previous=TimeZone.getDefault();try{TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));verify();raisedTargets();ok=true;result.putString("stream","PASS GoalDailyTest: "+passed+" checks\n");}catch(Throwable e){result.putString("stream","FAIL GoalDailyTest: "+android.util.Log.getStackTraceString(e));}finally{TimeZone.setDefault(previous);}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);}
}
