package com.insight.quantlife.tests;
import android.app.*;import android.os.*;import android.content.ContentValues;import android.database.Cursor;import android.database.sqlite.SQLiteDatabase;import com.insight.quantlife.*;import org.json.*;import java.io.File;
/** Disposable database only; exercises the native pipeline without an Activity, WebView or real API key. */
public final class WikiBackgroundTest extends DocumentEditorTest {
 SQLiteDatabase db;File file;
 void openDb()throws Exception{db=SQLiteDatabase.openOrCreateDatabase(file,null);db.execSQL("CREATE TABLE IF NOT EXISTS records(id TEXT PRIMARY KEY,type TEXT NOT NULL,date TEXT NOT NULL,payload TEXT NOT NULL)");db.execSQL("CREATE TABLE IF NOT EXISTS wiki_pages(id TEXT PRIMARY KEY,payload TEXT NOT NULL)");db.execSQL("CREATE TABLE IF NOT EXISTS wiki_queue(id TEXT PRIMARY KEY,version INTEGER NOT NULL,operation TEXT NOT NULL)");db.execSQL("CREATE TABLE IF NOT EXISTS wiki_classification_jobs(id TEXT PRIMARY KEY,payload TEXT NOT NULL)");WikiBackgroundStore.create(db);}
 JSONObject row(String id,String topic,String note,long version,boolean classified)throws Exception{
  JSONObject r=new JSONObject().put("id",id).put("type","learning").put("date","2026-11-28").put("title",topic).put("note",note).put("updatedAt",version).put("durationMinutes",0).put("platform","").put("contentType","article").put("tags",new JSONArray()).put("workStart","").put("workEnd","").put("breaks",new JSONArray()).put("masteryLevel","unspecified").put("evidenceType","none").put("evidenceNote","").put("occurredAt","");
  if(classified)r.put("wikiTopics",new JSONArray().put(topic)).put("wikiDomains",new JSONArray().put("AI 与技术")).put("wikiTopicVersion",version).put("wikiDomainVersion",version).put("wikiClassificationVersion",WikiClassificationService.currentVersion());return r;
 }
 void save(JSONObject r)throws Exception{ContentValues v=new ContentValues();v.put("id",r.getString("id"));v.put("type",r.getString("type"));v.put("date",r.getString("date"));v.put("payload",r.toString());db.insertWithOnConflict("records",null,v,SQLiteDatabase.CONFLICT_REPLACE);queue(r.getString("id"),r.getLong("updatedAt"),"upsert");}
 void queue(String id,long version,String operation)throws Exception{ContentValues v=new ContentValues();v.put("id",id);v.put("version",version);v.put("operation",operation);db.insertWithOnConflict("wiki_queue",null,v,SQLiteDatabase.CONFLICT_REPLACE);WikiBackgroundStore.sync(db);}
 JSONObject get(String table,String id)throws Exception{try(Cursor c=db.rawQuery("SELECT payload FROM "+table+" WHERE id=?",new String[]{id})){return c.moveToFirst()?new JSONObject(c.getString(0)):null;}}
 int count(String table)throws Exception{try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM "+table,null)){c.moveToFirst();return c.getInt(0);}}
 JSONObject firstPage()throws Exception{try(Cursor c=db.rawQuery("SELECT payload FROM wiki_pages ORDER BY rowid DESC LIMIT 1",null)){return c.moveToFirst()?new JSONObject(c.getString(0)):null;}}
 void reset()throws Exception{for(String table:new String[]{"records","wiki_pages","wiki_queue","wiki_classification_jobs","wiki_background_jobs","wiki_native_jobs"})db.delete(table,null,null);}
 JSONObject due(String id)throws Exception{JSONObject j=WikiBackgroundStore.get(db,id);j.put("nextAttempt",0);ContentValues v=new ContentValues();v.put("next_attempt",0);v.put("payload",j.toString());db.update("wiki_background_jobs",v,"id=?",new String[]{id});return j;}
 void drain(String id,WikiNativeCompiler.Model model)throws Exception{for(int n=0;n<50;n++){JSONObject j=WikiBackgroundStore.get(db,id);if(j==null||j.optString("status").equals("completed"))return;WikiBackgroundService.process(db,due(id),model);}throw new Exception("Pipeline failed to drain: "+id);}
 final class Model implements WikiNativeCompiler.Model {
  int classifyCalls,readCalls,mergeCalls;StringBuilder read=new StringBuilder();
  public JSONObject ask(JSONObject request)throws Exception{
   String name=request.getJSONObject("tool").getString("name");JSONObject input=new JSONObject(request.getJSONArray("messages").getJSONObject(1).getString("content"));
   if(name.equals("classify_knowledge")){classifyCalls++;return new JSONObject().put("text",new JSONObject().put("recordId",input.getString("recordId")).put("topics",new JSONArray().put(input.getString("title"))).put("domains",new JSONArray().put("AI 与技术")).toString());}
   if(!name.equals("compile_learning_wiki"))throw new Exception("Unexpected model route "+name);
   boolean tail=false;JSONArray records=input.optJSONArray("records");if(records!=null){readCalls++;for(int i=0;i<records.length();i++){String note=records.getJSONObject(i).getString("note");read.append(note);tail|=note.contains("末尾证据");}}
   else{mergeCalls++;JSONArray parts=input.getJSONArray("partialPages");for(int i=0;i<parts.length();i++)tail|=parts.getJSONObject(i).getString("summary").contains("末尾证据");}
   String summary=tail?"合成摘要保留末尾证据":"合成摘要";JSONArray ids=input.getJSONArray("sourceIds");JSONObject answer=new JSONObject().put("summary",summary).put("aliases",new JSONArray()).put("concepts",new JSONArray().put(new JSONObject().put("title","来源要点").put("description",summary).put("sourceIds",ids))).put("sourceIds",ids);return new JSONObject().put("text",answer.toString());
  }
 }
 void basic()throws Exception{
  reset();JSONObject original=row("basic-1","原生整理","这篇笔记用于核对后台分类与编译流程。",1,false);save(original);Model m=new Model();
  WikiBackgroundService.process(db,due("basic-1"),m);check(m.classifyCalls==1&&count("wiki_pages")==0&&count("wiki_queue")==1,"Classification alone never claims the Wiki document is complete");
  drain("basic-1",m);JSONObject page=firstPage(),saved=get("records","basic-1");check(page!=null&&m.readCalls==1&&count("wiki_queue")==0&&WikiBackgroundStore.get(db,"basic-1").getString("status").equals("completed"),"Native pipeline classifies, compiles and acknowledges without an Activity or WebView");
  check(saved.getString("note").equals(original.getString("note"))&&saved.getLong("updatedAt")==1&&page.getJSONArray("sourceIds").getString(0).equals("basic-1")&&WikiNativeCompiler.fresh(db,page),"Compiled page cites the original version without rewriting its note");
  int calls=m.readCalls;WikiBackgroundService.process(db,WikiBackgroundStore.get(db,"basic-1"),m);check(m.readCalls==calls&&count("wiki_pages")==1,"Duplicate processing of a completed task is idempotent");
  JSONObject status=WikiBackgroundStore.status(db,new JSONObject());check(status.getJSONObject("counts").getInt("completed")==1&&status.getJSONObject("counts").getInt("pending")==0,"Completed count reflects committed records only");
 }
 void longRestart()throws Exception{
  reset();StringBuilder content=new StringBuilder();for(int i=0;i<65000;i++)content.append((char)('a'+i%20));content.append("末尾证据");String note=content.toString();save(row("long-1","断点主题",note,2,true));Model m=new Model();WikiBackgroundService.process(db,due("long-1"),m);
  check(count("wiki_native_jobs")==1&&m.readCalls==1&&count("wiki_pages")==0,"Long-note progress is persisted before the document is complete");
  WikiBackgroundStore.running(db,WikiBackgroundStore.get(db,"long-1"),"编译Wiki文档");db.close();openDb();WikiBackgroundStore.recover(db);check(WikiBackgroundStore.get(db,"long-1").getString("status").equals("pending"),"Process interruption recovers a running task as resumable work");
  drain("long-1",m);check(m.read.toString().equals(note)&&m.mergeCalls>0,"Resumed compilation reads all source characters exactly once, including the tail");
  check(firstPage().getString("summary").contains("末尾证据")&&count("wiki_native_jobs")==0&&count("wiki_queue")==0,"Merged final page retains tail evidence and clears checkpoints only on completion");
 }
 void failures()throws Exception{
  reset();save(row("a-bad","失败记录","原文保持完整。",3,false));save(row("b-good","正常记录","可以正常处理的内容。",4,false));JSONObject bad=due("a-bad");WikiBackgroundStore.running(db,bad,"主题分类");WikiBackgroundStore.fail(db,bad,new Exception("HTTP 429 private-key-should-never-appear"));JSONObject next=WikiBackgroundStore.next(db,System.currentTimeMillis());check(next!=null&&next.getString("id").equals("b-good"),"Failed task yields to another due record instead of blocking the queue");
  Model model=new Model();drain("b-good",model);check(WikiBackgroundStore.get(db,"b-good").getString("status").equals("completed")&&count("wiki_queue")==1,"Healthy record completes while failed work remains queued");
  for(int i=0;i<2;i++){bad=due("a-bad");WikiBackgroundStore.running(db,bad,"主题分类");WikiBackgroundStore.fail(db,bad,new Exception("HTTP 429 private-key-should-never-appear"));}
  bad=WikiBackgroundStore.get(db,"a-bad");check(bad.getString("status").equals("failed")&&bad.getInt("failures")==3&&bad.getInt("retryCount")==3&&bad.getLong("lastAttempt")>0&&bad.getLong("nextAttempt")==0&&WikiBackgroundStore.next(db,Long.MAX_VALUE)==null&&WikiBackgroundStore.delay(db)==-1,"Repeated failure exposes counts and stops further automatic requests");
  check(bad.getString("lastError").contains("限流")&&!bad.toString().contains("private-key"),"Failure explanation is meaningful and excludes raw response secrets");
  JSONObject status=WikiBackgroundStore.status(db,new JSONObject().put("filter","failed"));check(status.getInt("noticeCount")==1&&status.getJSONArray("items").length()==1&&status.getJSONObject("counts").getInt("completed")==1,"Failure details and one outstanding notification remain visible alongside completed work");
  JSONObject inFlightBeforeNotice=new JSONObject(bad.toString());WikiBackgroundStore.notices(db,new JSONArray().put("a-bad"));db.close();openDb();check(WikiBackgroundStore.status(db,new JSONObject()).getInt("noticeCount")==0,"Acknowledged failure notification does not repeat after process restart");
  WikiBackgroundStore.fail(db,inFlightBeforeNotice,new Exception("HTTP 429"));check(WikiBackgroundStore.status(db,new JSONObject()).getInt("noticeCount")==0,"A late failing response cannot undo an already acknowledged notification");
  boolean stale=false;try{WikiBackgroundStore.retry(db,"a-bad",99);}catch(Exception expected){stale=true;}check(stale,"Manual retry cannot act on a stale record version");
  WikiBackgroundStore.retry(db,"a-bad",3);check(WikiBackgroundStore.get(db,"a-bad").getString("status").equals("pending")&&WikiBackgroundStore.get(db,"a-bad").getLong("nextAttempt")==0,"Manual retry immediately releases the backoff delay");
  drain("a-bad",model);check(count("wiki_queue")==0&&get("records","a-bad").getString("note").equals("原文保持完整。")&&WikiBackgroundStore.status(db,new JSONObject()).getJSONObject("counts").getInt("completed")==2,"Recovered task completes without modifying its source or duplicating records");
 }
 void concurrentEdit()throws Exception{
  reset();save(row("edit-1","版本主题","旧版本正文。",10,true));Model model=new Model();boolean rejected=false;
  try{WikiBackgroundService.process(db,due("edit-1"),request->{save(row("edit-1","版本主题","用户编辑后的新版本正文。",11,true));return model.ask(request);});}catch(Exception expected){rejected=true;}
  check(rejected&&count("wiki_pages")==0&&get("records","edit-1").getLong("updatedAt")==11,"In-flight compilation cannot publish a stale source snapshot");
  JSONObject current=WikiBackgroundStore.get(db,"edit-1");check(current.getLong("version")==11&&current.getString("status").equals("pending"),"Concurrent record edit preserves its newer queue item");
  drain("edit-1",model);check(firstPage().getJSONObject("sourceVersions").getLong("edit-1")==11&&WikiNativeCompiler.fresh(db,firstPage()),"Retry compiles and acknowledges the latest version");
 }
 void deletion()throws Exception{
  reset();save(row("delete-1","共享主题","第一份原文。",20,true));save(row("delete-2","共享主题","第二份原文。",21,true));Model m=new Model();drain("delete-1",m);drain("delete-2",m);check(firstPage().getJSONArray("sourceIds").length()==2,"Shared topic includes both records before deletion");
  db.delete("records","id=?",new String[]{"delete-2"});queue("delete-2",22,"delete");drain("delete-2",m);check(firstPage().getJSONArray("sourceIds").length()==1&&firstPage().getJSONArray("sourceIds").getString(0).equals("delete-1")&&count("wiki_queue")==0,"Deleting a source rebuilds its topic before acknowledging deletion");
  db.delete("records","id=?",new String[]{"delete-1"});queue("delete-1",23,"delete");drain("delete-1",m);check(count("wiki_pages")==0&&count("wiki_queue")==0,"Deleting the last source removes the empty page and completes its task");
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");file=new File(getTargetContext().getFilesDir(),"wiki-background-qa-"+System.nanoTime()+".db");openDb();basic();longRestart();failures();concurrentEdit();deletion();ok=true;out.putString("stream","PASS WikiBackgroundTest: "+passed+" checks\n");}catch(Throwable error){out.putString("stream","FAIL WikiBackgroundTest after "+passed+": "+android.util.Log.getStackTraceString(error));}finally{if(db!=null&&db.isOpen())db.close();if(file!=null)SQLiteDatabase.deleteDatabase(file);}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
