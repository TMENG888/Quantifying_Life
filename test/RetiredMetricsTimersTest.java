package com.insight.quantlife.tests;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.job.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import com.insight.quantlife.*;
import org.json.*;

/** Retirement migration preserves original records and cancels the former statistics worker. */
public final class RetiredMetricsTimersTest extends Instrumentation {
 int passed;
 void check(boolean ok,String text)throws Exception{if(!ok)throw new Exception(text);passed++;Bundle b=new Bundle();b.putString("stream","PASS "+text+"\n");sendStatus(0,b);}
 static class Clock implements MeditationStore.Clock {long wall=1795000000000L,elapsed=120000;public long wall(){return wall;}public long elapsed(){return elapsed;}public int boot(){return 1;}}
 JSONObject timer(SQLiteDatabase db,String id)throws Exception{try(Cursor c=db.rawQuery("SELECT payload FROM study_timers WHERE id=?",new String[]{id})){if(!c.moveToFirst())throw new Exception("missing legacy stopwatch");return new JSONObject(c.getString(0));}}
 void checks()throws Exception{
  try(SQLiteDatabase db=SQLiteDatabase.create(null)){
   StudyTimerStore.create(db);Clock c=new Clock();JSONObject legacy=new JSONObject().put("id","legacy-study-timer").put("state","running").put("startedAt",c.wall-120000).put("segmentElapsed",60000).put("boot",1).put("accumulatedMs",30000).put("title","未结束学习内容");
   db.execSQL("INSERT INTO study_timers(id,finished,payload) VALUES(?,0,?)",new Object[]{"legacy-study-timer",legacy.toString()});
   StudyTimerStore.retire(db,c);JSONObject parked=timer(db,"legacy-study-timer");check(parked.getString("state").equals("paused")&&parked.getLong("accumulatedMs")==90000&&parked.getString("title").equals("未结束学习内容"),"Retiring learning timer freezes elapsed time and keeps original input");
   c.elapsed+=600000;c.wall+=600000;StudyTimerStore.retire(db,c);check(timer(db,"legacy-study-timer").getLong("accumulatedMs")==90000,"Repeated launches never accumulate retired learning time");
   check(StudyTimerStore.execute(db,new JSONObject(),c).isNull("active"),"Legacy status cannot revive a removed stopwatch");
   for(String command:new String[]{"start","resume","finish"}){boolean refused=false;try{StudyTimerStore.execute(db,new JSONObject().put("command",command).put("id","legacy-study-timer"),c);}catch(Exception expected){refused=expected.getMessage().contains("已移除");}check(refused,"Removed learning action "+command+" is refused without writing a record");}
   JobScheduler scheduler=getTargetContext().getSystemService(JobScheduler.class);scheduler.schedule(new JobInfo.Builder(7305,new ComponentName(getTargetContext(),QwenLabelingService.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(3600000).build());check(scheduler.getPendingJob(7305)!=null,"Former dashboard background job is present before cancellation");
   QwenLabelingService.disable(getTargetContext());check(scheduler.getPendingJob(7305)==null,"Upgrade cancellation removes the old persisted dashboard job");QwenLabelingService.schedule(getTargetContext());check(scheduler.getPendingJob(7305)==null,"Legacy scheduling entry point cannot restart dashboard analysis");check(QwenLabelingService.retry(getTargetContext(),db).getString("state").equals("disabled"),"Legacy retry remains disabled and performs no model request");
  }
 }
 @Override public void onCreate(Bundle b){super.onCreate(b);start();}
 @Override public void onStart(){Bundle result=new Bundle();boolean ok=false;try{checks();ok=true;result.putString("stream","PASS RetiredMetricsTimersTest: "+passed+" checks\n");}catch(Throwable error){result.putString("stream","FAIL RetiredMetricsTimersTest after "+passed+": "+android.util.Log.getStackTraceString(error));}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);}
}
