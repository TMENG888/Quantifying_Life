package com.insight.quantlife.tests;

import android.app.Activity;import android.os.*;import android.database.sqlite.SQLiteDatabase;
import com.insight.quantlife.*;import org.json.*;import java.io.*;import java.net.*;import java.nio.charset.StandardCharsets;

/** Disposable SQLite regression. Live phase is explicit and uses a local relay without storing API keys. */
public final class WikiTopicOnlyTest extends WikiBackgroundTest {
 JSONObject topics(JSONObject request)throws Exception{
  JSONObject schema=request.getJSONObject("tool").getJSONObject("parameters");
  check(!schema.getJSONObject("properties").has("domains")&&!schema.getJSONArray("required").toString().contains("domains"),"Topic request never requires dashboard domains");
  String prompt=request.getJSONArray("messages").getJSONObject(0).getString("content");
  check(!prompt.contains("健康与生活")&&!prompt.contains("人文与生活"),"No obsolete taxonomy examples in prompt");
  JSONObject input=new JSONObject(request.getJSONArray("messages").getJSONObject(1).getString("content"));
  String text=new JSONObject().put("recordId",input.getString("recordId")).put("topics",new JSONArray().put("正手攻球").put("逆旋发球")).toString();
  return new JSONObject().put("text",WikiModelOutput.validate(text,schema));
 }
 void topicOnly()throws Exception{
  reset();JSONObject r=row("sports","打球心得","拍球相对位置影响撞边；逆旋发球需要快速摩擦送球。",8,false).put("type","idea");save(r);
  WikiClassificationService.step(db,r,this::topics);JSONObject saved=get("records",r.getString("id"));
  check(!saved.has("wikiDomains")&&!saved.has("wikiDomainVersion")&&!WikiClassificationService.needs(saved),"Essay completes with topics alone");
  check(saved.getString("note").equals(r.getString("note"))&&saved.getLong("updatedAt")==8,"Source text and version preserved");
  JSONObject legacy=new JSONObject(saved.toString()).put("wikiClassificationVersion",4).put("wikiDomains",new JSONArray().put("健康与生活")).put("wikiDomainVersion",0);
  check(!WikiClassificationService.needs(legacy),"Valid old topics reused even with obsolete invalid domain metadata");
  legacy.put("updatedAt",9);check(WikiClassificationService.needs(legacy),"Actual source edits still invalidate topics");
  reset();StringBuilder note=new StringBuilder();for(int i=0;i<24005;i++)note.append('文');note.append("末尾");r=row("long-topics","长文",note.toString(),10,false);save(r);StringBuilder seen=new StringBuilder();
  while(WikiClassificationService.needs(get("records","long-topics"))){WikiClassificationService.step(db,r,p->{seen.append(new JSONObject(p.getJSONArray("messages").getJSONObject(1).getString("content")).getString("note"));return topics(p);});}
  check(seen.toString().equals(note.toString()),"Topic extraction covers every long-note chunk");
  reset();r=row("invalid-topic","无效主题","必须保留原文。",11,false);save(r);boolean rejected=false;try{WikiClassificationService.step(db,r,p->new JSONObject().put("text","{\"recordId\":\"invalid-topic\",\"topics\":[]}"));}catch(Exception expected){rejected=true;}
  check(rejected&&WikiClassificationService.needs(get("records","invalid-topic")),"Empty topics remain invalid after removing domains");
 }
 void failed(String id,String stage,String code)throws Exception{
  save(row(id,"回归主题","测试原文。",20,false));JSONObject j=due(id);for(int i=0;i<3;i++){WikiBackgroundStore.running(db,j,stage);WikiBackgroundStore.fail(db,j,new WikiFailure(code));}
 }
 void migration()throws Exception{
  reset();failed("old-schema","主题分类","SCHEMA_INVALID");failed("compile-schema","编译知识页","SCHEMA_INVALID");failed("auth","主题分类","AUTH");
  WikiBackgroundStore.resumeLegacyClassification(db);
  check(WikiBackgroundStore.get(db,"old-schema").optString("status").equals("pending"),"Upgrade releases old classification schema failure");
  check(WikiBackgroundStore.get(db,"compile-schema").optString("status").equals("failed")&&WikiBackgroundStore.get(db,"auth").optString("status").equals("failed"),"Upgrade leaves unrelated compilation and authorization failures unchanged");
  JSONObject j=due("old-schema");for(int i=0;i<3;i++){WikiBackgroundStore.running(db,j,"主题分类");WikiBackgroundStore.fail(db,j,new WikiFailure("SCHEMA_INVALID"));}WikiBackgroundStore.resumeLegacyClassification(db);
  check(WikiBackgroundStore.get(db,"old-schema").optString("status").equals("failed"),"Migration cannot create an endless retry loop");
  WikiBackgroundStore.retry(db,"old-schema",20);drain("old-schema",new Model());check(WikiBackgroundStore.get(db,"old-schema").optString("status").equals("completed"),"Recovered record compiles Wiki pages and acknowledges durable queue");
 }
 String read(InputStream in)throws Exception{try(InputStream stream=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buffer=new byte[8192];for(int n;(n=stream.read(buffer))>=0;)out.write(buffer,0,n);return new String(out.toByteArray(),StandardCharsets.UTF_8);}}
 JSONObject liveModel(JSONObject request)throws Exception{
  JSONObject prepared=WikiModelOutput.prepare(request,false);HttpURLConnection c=(HttpURLConnection)new URL("http://10.0.2.2:18764/model").openConnection();
  try{c.setRequestMethod("POST");c.setDoOutput(true);c.setConnectTimeout(10000);c.setReadTimeout(120000);c.setRequestProperty("Content-Type","application/json");try(OutputStream out=c.getOutputStream()){out.write(prepared.toString().getBytes(StandardCharsets.UTF_8));}if(c.getResponseCode()!=200)throw new Exception("Local relay HTTP "+c.getResponseCode());JSONObject result=new JSONObject(read(c.getInputStream()));String text=WikiModelOutput.validate(result.getString("text"),request.getJSONObject("tool").getJSONObject("parameters"));return new JSONObject().put("text",text);}finally{c.disconnect();}
 }
 void live()throws Exception{
  JSONObject source=new JSONObject(read(new FileInputStream("/data/local/tmp/wiki-topic-record.json")));
  for(int trial=0;trial<3;trial++){
   reset();JSONObject r=new JSONObject(source.toString());save(r);JSONObject j=due(r.getString("id"));for(int n=0;n<3;n++){WikiBackgroundStore.running(db,j,"主题分类");WikiBackgroundStore.fail(db,j,new WikiFailure("SCHEMA_INVALID"));}
   WikiBackgroundStore.resumeLegacyClassification(db);drain(r.getString("id"),this::liveModel);JSONObject saved=get("records",r.getString("id"));
   check(WikiBackgroundStore.get(db,r.getString("id")).optString("status").equals("completed")&&count("wiki_queue")==0&&count("wiki_pages")>0,"Live trial "+(trial+1)+": failed record recovers through topic extraction and Wiki compilation");
   check(!saved.has("wikiDomains")&&saved.getString("note").equals(source.getString("note"))&&saved.getLong("updatedAt")==source.getLong("updatedAt"),"Live trial "+(trial+1)+": original source preserved, no dashboard domains produced");
  }
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");file=new File(getTargetContext().getFilesDir(),"wiki-topic-qa-"+System.nanoTime()+".db");openDb();if("live".equals(phase))live();else{topicOnly();migration();}ok=true;out.putString("stream","PASS WikiTopicOnlyTest "+phase+": "+passed+" checks\n");}catch(Throwable error){out.putString("stream","FAIL WikiTopicOnlyTest after "+passed+": "+android.util.Log.getStackTraceString(error));}finally{if(db!=null&&db.isOpen())db.close();if(file!=null)SQLiteDatabase.deleteDatabase(file);}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
