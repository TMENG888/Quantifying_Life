package com.insight.quantlife;

import android.app.job.*;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.util.*;

/** Retired dashboard analysis worker. Keeps old bridge/job entry points harmless after upgrade. */
public final class QwenLabelingService extends JobService {
 private static final int JOB=7305;
 public static void disable(Context context){
  JobScheduler scheduler=context.getSystemService(JobScheduler.class);
  if(scheduler!=null)scheduler.cancel(JOB);
  context.stopService(new Intent(context,QwenLabelingService.class));
  context.getSharedPreferences("qwen-labeling",Context.MODE_PRIVATE).edit()
   .putString("status","disabled").remove("error").remove("blocked").remove("cooldown").apply();
 }
 public static boolean configured(Context context){return false;}
 public static void schedule(Context context){disable(context);}
 // Legacy diagnostic helpers retain their signatures for old exports/tests, but never enqueue work.
 static JSONObject checkpoint(SQLiteDatabase db,JSONObject record)throws Exception{return QwenLabels.checkpoint(db,record);}
 static List<JSONObject> pending(SQLiteDatabase db,long now,boolean ready){return Collections.emptyList();}
 public static JSONObject status(Context context,SQLiteDatabase db)throws Exception{
  return new JSONObject().put("model","").put("provider","").put("configured",false).put("state","disabled")
   .put("total",0).put("done",0).put("pending",0).put("informationTotal",0).put("informationDone",0)
   .put("informationPending",0).put("failed",0).put("retryAt",0).put("error","").put("parallel",0);
 }
 public static JSONObject retry(Context context,SQLiteDatabase db)throws Exception{disable(context);return status(context,db);}
 @Override public boolean onStartJob(JobParameters params){disable(this);return false;}
 @Override public boolean onStopJob(JobParameters params){return false;}
}
