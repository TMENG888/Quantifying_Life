package com.insight.quantlife.tests;

import android.app.Activity;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.os.Bundle;
import com.insight.quantlife.*;
import org.json.*;
import java.lang.reflect.*;

/** Disposable-emulator contract: explicit document commits, intact cast snapshots, no evidence jobs. */
public final class XinyiStoreTest extends DocumentEditorTest {
 final String ID="qa-xinyi-native-record";
 JSONObject base()throws Exception{return new JSONObject().put("id",ID).put("type","xinyi").put("date","2026-11-17").put("occurredAt","2026-11-17T09:30:00").put("title","出行 · 风天小畜").put("note","# 起卦问题\n\n今天出行需要注意什么？\n\n## 起卦依据\n\n叶子落在头上，巽上乾下。\n\n## 解读\n\n结合问题整理实际可核实的行动建议。").put("tags",new JSONArray().put("心易")).put("durationMinutes",0).put("meihuaSnapshot",new JSONObject().put("version",1).put("question","今天出行需要注意什么？").put("method",new JSONObject().put("method","image").put("upper",5).put("lower",1)).put("result",new JSONObject().put("base",new JSONObject().put("name","风天小畜")).put("moving",6)).put("status","complete"));}
 JSONObject commit(JSONObject r,Long version)throws Exception{return (JSONObject)h.call("saveDocument",new JSONObject().put("record",new JSONObject(r.toString())).put("allowDuplicate",true).put("expectedVersion",version==null?JSONObject.NULL:version));}
 void reject(JSONObject r,Long version,String label)throws Exception{boolean denied=false;try{commit(r,version);}catch(InvocationTargetException expected){denied=true;}check(denied,label);}
 void isolatedQueues()throws Exception{
  try(SQLiteDatabase db=SQLiteDatabase.create(null)){
   db.execSQL("CREATE TABLE records(id TEXT PRIMARY KEY,type TEXT,payload TEXT)");db.execSQL("CREATE TABLE wiki_queue(id TEXT PRIMARY KEY,version INTEGER,operation TEXT)");
   JSONObject x=base().put("updatedAt",100),control=base().put("id","learning-control").put("type","learning").put("updatedAt",100);
   db.execSQL("INSERT INTO records VALUES(?,?,?)",new Object[]{ID,"xinyi",x.toString()});db.execSQL("INSERT INTO records VALUES(?,?,?)",new Object[]{"learning-control","learning",control.toString()});
   for(String method:new String[]{"backfill","repairUnclassified"}){Method m=WikiAutomation.class.getDeclaredMethod(method,SQLiteDatabase.class);m.setAccessible(true);m.invoke(null,db);try(Cursor rows=db.rawQuery("SELECT id FROM wiki_queue WHERE id=?",new String[]{ID})){check(!rows.moveToFirst(),method+" excludes xinyi from Wiki jobs");}}
   check(!InformationUnits.eligible(x)&&!QwenLabels.eligible(x)&&!WikiClassificationService.needs(x),"Xinyi is not learning evidence, information-unit input or classification input");
   Method assign=WikiAutomation.class.getDeclaredMethod("assign",SQLiteDatabase.class,JSONArray.class);assign.setAccessible(true);boolean denied=false;try{assign.invoke(null,db,new JSONArray().put(new JSONObject().put("id",ID).put("version",100).put("topics",new JSONArray().put("不可混入主题"))));}catch(InvocationTargetException expected){denied=true;}check(denied,"Native Wiki assignment rejects xinyi");
  }
 }
 void checks()throws Exception{
  isolatedQueues();h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{}");h.call("deleteRecord",new JSONObject().put("id",ID));
  JSONObject r=base(),media=(JSONObject)h.call("storeRecordImage",new JSONObject().put("data",image()).put("name","本互变三卦.png"));String mediaId=media.getString("id");
  r.put("note",r.getString("note")+"\n\n![本互变三卦](zhishi-media:"+mediaId+")").put("images",new JSONArray().put(media));String body=r.getString("note"),snapshot=r.getJSONObject("meihuaSnapshot").toString();
  h.call("saveDocumentDraft",new JSONObject().put("draft",new JSONObject().put("record",r).put("expectedVersion",JSONObject.NULL).put("caret",0).put("savedAt",System.currentTimeMillis())));
  JSONArray drafts=(JSONArray)h.call("getDocumentDraft",new JSONObject());boolean found=false;for(int i=0;i<drafts.length();i++){JSONObject d=drafts.getJSONObject(i).getJSONObject("record");if(d.optString("id").equals(ID))found=d.getJSONObject("meihuaSnapshot").toString().equals(snapshot)&&d.getString("note").equals(body);}check(found,"Xinyi draft preserves full note, image and cast snapshot");
  boolean exists=false;for(int i=0;i<records().length();i++)if(records().getJSONObject(i).optString("id").equals(ID))exists=true;check(!exists,"Draft save does not commit a heart-divination record");
  JSONObject saved=commit(r,null);check(saved.getString("type").equals("xinyi")&&saved.getDouble("durationMinutes")==0&&saved.getString("note").equals(body)&&saved.getJSONObject("meihuaSnapshot").toString().equals(snapshot),"Explicit document commit keeps xinyi type, zero minutes, text and cast snapshot");
  reject(new JSONObject(saved.toString()).put("title","不得覆盖"),null,"Repeated new-record commit cannot overwrite saved xinyi");
  JSONObject old=new JSONObject(saved.toString());saved=commit(new JSONObject(saved.toString()).put("title","已修改心易标题"),saved.getLong("updatedAt"));
  check(saved.getString("note").equals(body)&&saved.getJSONObject("meihuaSnapshot").toString().equals(snapshot)&&saved.getJSONArray("images").getJSONObject(0).getString("id").equals(mediaId),"Editing title preserves original cast data and image order");
  reject(old,old.getLong("updatedAt"),"Stale edit cannot overwrite a newer xinyi record");
  for(JSONObject invalid:new JSONObject[]{new JSONObject(saved.toString()).put("durationMinutes",10),new JSONObject(saved.toString()).put("workStart","2026-11-17T09:00:00"),new JSONObject(saved.toString()).put("studyTiming",new JSONObject()),new JSONObject(saved.toString()).put("note","![only](zhishi-media:"+mediaId+")"),new JSONObject(saved.toString()).put("meihuaSnapshot","not-an-object"),new JSONObject(saved.toString()).put("masteryLevel","proficient"),new JSONObject(saved.toString()).put("type","learning")})reject(invalid,saved.getLong("updatedAt"),"Invalid time, snapshot, blank content or type change is rejected");
  check(record(ID).getString("title").equals("已修改心易标题")&&record(ID).getString("note").equals(body),"Rejected writes leave stored xinyi intact");
  try(SQLiteDatabase db=SQLiteDatabase.openDatabase(getTargetContext().getDatabasePath("quantlife.db").getPath(),null,SQLiteDatabase.OPEN_READONLY);Cursor c=db.rawQuery("SELECT id FROM wiki_queue WHERE id=?",new String[]{ID})){check(!c.moveToFirst(),"Committed xinyi does not enqueue Wiki maintenance");}
  JSONArray mediaBackup=RecordMedia.exportImages(getTargetContext(),new JSONArray().put(saved));check(mediaBackup.length()==1,"Standard backup includes xinyi hexagram images");
  h.call("deleteRecord",new JSONObject().put("id",ID));JSONObject restored=(JSONObject)h.call("import",new JSONObject().put("records",new JSONArray().put(saved)).put("recordMedia",mediaBackup));
  check(restored.getInt("inserted")==1&&record(ID).getJSONObject("meihuaSnapshot").toString().equals(snapshot)&&record(ID).getString("note").equals(body)&&record(ID).getString("type").equals("xinyi"),"Standard restore preserves xinyi, full explanation and original cast snapshot");
  JSONObject repeated=(JSONObject)h.call("import",new JSONObject().put("records",new JSONArray().put(saved)));check(repeated.getInt("skipped")==1,"Repeated restore skips the existing local xinyi record");
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Disposable emulator required");checks();ok=true;out.putString("stream","PASS XinyiStoreTest: "+passed+" checks\n");}catch(Throwable error){out.putString("stream","FAIL XinyiStoreTest after "+passed+": "+android.util.Log.getStackTraceString(error));}finally{try{if(h!=null){h.call("deleteRecord",new JSONObject().put("id",ID));h.call("clearDocumentDraft",new JSONObject().put("id",ID));runOnMainSync(()->h.activity.finish());}}catch(Exception ignored){}}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
