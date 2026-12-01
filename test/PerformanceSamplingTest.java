package com.insight.quantlife.tests;
import android.app.Activity;import android.os.*;import android.webkit.WebView;import android.content.ContentValues;import android.database.sqlite.*;import org.json.*;import java.io.*;import java.lang.reflect.*;
/** Emulator-only performance lab. No production hook and no real model requests. */
public class PerformanceSamplingTest extends DocumentEditorTest {
 File dir;SQLiteDatabase db;String settings;JSONArray rows=new JSONArray();
 void write(String name,String value)throws Exception{try(FileOutputStream o=new FileOutputStream(new File(dir,name))){o.write(value.getBytes("UTF-8"));}}
 void seed(int n)throws Exception{
  db.beginTransaction();try{db.delete("records","id LIKE ?",new String[]{"sampling-record-%"});String body=String.join("",java.util.Collections.nCopies(120,"知识来自实践，也需要不断验证。这里是合成性能样本，不属于真实学习记录。观察现象，记录条件，再判断结果。\n\n"));
   for(int i=0;i<n;i++){String id="sampling-record-"+i;JSONObject r=new JSONObject().put("id",id).put("type","learning").put("recordCollection","notes").put("title","采样笔记 "+i).put("date","2026-11-27").put("note",body).put("tags",new JSONArray()).put("createdAt",i+1).put("updatedAt",i+1);ContentValues v=new ContentValues();for(String k:new String[]{"id","type","title","date"})v.put(k,r.getString(k));v.put("platform","");v.put("payload",r.toString());db.insertOrThrow("records",null,v);}db.setTransactionSuccessful();
  }finally{db.endTransaction();}
  for(boolean full:new boolean[]{false,true})for(int j=0;j<6;j++){long t=System.nanoTime();JSONArray data=(JSONArray)h.call("getRecords",new JSONObject().put("full",full));double query=(System.nanoTime()-t)/1e6;t=System.nanoTime();String encoded=data.toString();rows.put(new JSONObject().put("seedCount",n).put("full",full).put("iteration",j).put("rows",data.length()).put("queryParseMs",query).put("serializeMs",(System.nanoTime()-t)/1e6).put("jsonChars",encoded.length()));}
  write("native-samples.json",rows.toString(2));
 }
 @Override public void onStart(){Bundle result=new Bundle();boolean ok=false;try{
  if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");dir=new File(getTargetContext().getFilesDir(),"qa");dir.mkdirs();settings=getTargetContext().getSharedPreferences("secure",0).getString("settings",null);
  h=new MainHost(this);h.open();Field f=h.activity.getClass().getDeclaredField("store");f.setAccessible(true);db=((SQLiteOpenHelper)f.get(h.activity)).getWritableDatabase();
  runOnMainSync(()->WebView.setWebContentsDebuggingEnabled(true));
  h.call("saveSettings",new JSONObject().put("settings",new JSONObject().put("profile",new JSONObject().put("id","custom").put("label","Offline performance sampling").put("baseUrl","https://127.0.0.1:9/v1").put("model","synthetic").put("protocol","chat").put("apiKey","synthetic-not-a-real-key"))));
  File command=new File(dir,"perf-command.txt");command.delete();write("perf-ready.txt","ready");long stop=System.currentTimeMillis()+1800000;
  while(System.currentTimeMillis()<stop){if(command.exists()){String cmd=new String(java.nio.file.Files.readAllBytes(command.toPath()),"UTF-8").trim();command.delete();if(cmd.equals("finish")){ok=true;break;}if(cmd.startsWith("seed")){seed(Integer.parseInt(cmd.substring(4)));write("perf-done.txt",cmd);}}Thread.sleep(200);}
 }catch(Throwable error){result.putString("stream","FAIL sampling: "+android.util.Log.getStackTraceString(error));}finally{try{if(db!=null)db.delete("records","id LIKE ?",new String[]{"sampling-record-%"});if(h!=null){runOnMainSync(()->{WebView.setWebContentsDebuggingEnabled(false);h.activity.finish();});}android.content.SharedPreferences.Editor ed=getTargetContext().getSharedPreferences("secure",0).edit();if(settings==null)ed.remove("settings");else ed.putString("settings",settings);ed.commit();}catch(Exception ignored){}}if(ok)result.putString("stream","PASS performance samples exported; synthetic records removed\n");finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);}
}
