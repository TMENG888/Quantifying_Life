package com.insight.quantlife.tests;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.insight.quantlife.*;
import org.json.*;
import java.io.File;
import java.net.URL;

/** Offline structured-output and failure-scheduling tests; never accesses settings or a model endpoint. */
public final class WikiStructuredOutputTest extends DocumentEditorTest {
 private static final String SECRET="SYNTHETIC_SECRET_NOT_FOR_DIAGNOSTICS_719";
 private SQLiteDatabase db;private File file;
 interface Throwing {void run()throws Exception;}
 void rejects(String code,Throwing action,String label)throws Exception{boolean rejected=false;try{action.run();}catch(WikiFailure error){rejected=code.equals(error.code)&&!error.getMessage().contains(SECRET);}check(rejected,label);}
 JSONObject schema()throws Exception{return new JSONObject("{\"type\":\"object\",\"additionalProperties\":false,\"required\":[\"summary\",\"kind\",\"count\",\"sources\",\"supported\"],\"properties\":{\"summary\":{\"type\":\"string\",\"minLength\":1,\"maxLength\":30},\"kind\":{\"type\":\"string\",\"enum\":[\"article\",\"note\"]},\"count\":{\"type\":\"integer\"},\"supported\":{\"type\":\"boolean\"},\"sources\":{\"type\":\"array\",\"minItems\":1,\"maxItems\":2,\"items\":{\"type\":\"object\",\"required\":[\"id\",\"quote\"],\"properties\":{\"id\":{\"type\":\"string\"},\"quote\":{\"type\":\"string\"}}}}}}");}
 JSONObject valid()throws Exception{return new JSONObject("{\"summary\":\"依据文章的原文归纳\",\"kind\":\"article\",\"count\":1,\"supported\":true,\"sources\":[{\"id\":\"source-1\",\"quote\":\"真实的合成来源片段\"}]}");}
 JSONObject request()throws Exception{return new JSONObject().put("automaticWiki",true).put("tool",new JSONObject().put("name","compile_learning_wiki").put("parameters",schema())).put("messages",new JSONArray().put(new JSONObject().put("role","system").put("content","只整理资料。")).put(new JSONObject().put("role","user").put("content","原文：保持来源条件。")));}
 void capability()throws Exception{
  check(WikiModelOutput.jsonMode(new URL("https://api.deepseek.com/chat/completions"),"chat","deepseek-flash"),"Official DeepSeek chat enables JSON mode");
  check(!WikiModelOutput.jsonMode(new URL("https://api.deepseek.com/responses"),"responses","deepseek-flash"),"Responses protocol does not inherit chat JSON capability");
  check(!WikiModelOutput.jsonMode(new URL("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions"),"chat","deepseek-flash"),"Aliyun-hosted DeepSeek retains tool-mode compatibility");
  check(!WikiModelOutput.jsonMode(new URL("https://api.deepseek.com.example.invalid/v1"),"chat","deepseek-flash"),"Host substring is insufficient to enable official JSON mode");
  check(!WikiModelOutput.jsonMode(new URL("https://api.deepseek.com/v1/chat/completions"),"chat","other-model"),"Unrecognized models do not inherit DeepSeek capability");
  JSONObject input=request();String original=input.toString();check(WikiModelOutput.applies(input),"Wiki compiler opts into structured handling");
  check(!WikiModelOutput.applies(new JSONObject(input.toString()).put("automaticWiki",false)),"Ordinary chat is not changed by Wiki output handling");
  JSONObject unrelated=new JSONObject(input.toString());unrelated.getJSONObject("tool").put("name","plan_record_layout");check(!WikiModelOutput.applies(unrelated),"Other structured tools retain their original transport");
  JSONObject prepared=WikiModelOutput.prepare(input,true);String system=prepared.getJSONArray("messages").getJSONObject(0).getString("content");
  check(system.contains("JSON Schema")&&system.contains("JSON 格式样例")&&system.contains("source")&&system.contains("仅作为资料"),"JSON prompt includes schema, example and untrusted-material boundary");
  check(input.toString().equals(original)&&prepared.getJSONArray("messages").getJSONObject(1).getString("content").equals("原文：保持来源条件。"),"Preparation preserves caller request and exact source text");
  check(WikiModelOutput.prepare(input,false).getJSONArray("messages").getJSONObject(0).getString("content").contains("使用工具 compile_learning_wiki"),"Other endpoint preparation explicitly requests the named tool");
  JSONObject noSystem=request();noSystem.getJSONArray("messages").remove(0);JSONObject inserted=WikiModelOutput.prepare(noSystem,true);check(inserted.getJSONArray("messages").length()==2&&inserted.getJSONArray("messages").getJSONObject(0).getString("role").equals("system")&&noSystem.getJSONArray("messages").length()==1,"Missing system message is inserted without mutating original messages");
 }
 void parsing()throws Exception{
  check(new JSONObject(WikiModelOutput.validate(" \n"+valid()+" \t",schema())).getString("summary").equals("依据文章的原文归纳"),"Valid structured result survives whitespace normalization");
  rejects("EMPTY_OUTPUT",()->WikiModelOutput.parse(" \n\t "),"Whitespace-only stop response is an explicit empty-output failure");
  rejects("EMPTY_OUTPUT",()->WikiModelOutput.parse(null),"Absent output is an explicit empty-output failure");
  rejects("INVALID_JSON",()->WikiModelOutput.parse("{\"summary\":\""+SECRET),"Truncated JSON is rejected without leaking partial source text");
  rejects("INVALID_JSON",()->WikiModelOutput.parse(valid()+" extra "+SECRET),"Trailing prose cannot masquerade as a structured result");
  rejects("INVALID_JSON",()->WikiModelOutput.parse(valid()+"{}"),"Multiple concatenated JSON objects are rejected");
  rejects("INVALID_JSON",()->WikiModelOutput.parse("[]"),"Top-level arrays are rejected when object output is required");
  rejects("INVALID_JSON",()->WikiModelOutput.parse("{'summary':'text'}"),"Single-quoted strings are rejected under strict JSON syntax");
  rejects("INVALID_JSON",()->WikiModelOutput.parse("{summary:\"text\"}"),"Unquoted object keys are rejected under strict JSON syntax");
  rejects("INVALID_JSON",()->WikiModelOutput.parse("{\"summary\":\"first\",\"summary\":\"replacement\"}"),"Duplicate keys cannot silently replace an earlier source-backed field");
  rejects("INVALID_JSON",()->WikiModelOutput.parse("{\"count\":NaN}"),"Non-finite JavaScript numeric literals are not JSON");
  JSONObject missing=valid();missing.remove("summary");rejects("SCHEMA_INVALID",()->WikiModelOutput.validate(missing.toString(),schema()),"Missing required field is not a parse error");
  rejects("SCHEMA_INVALID",()->WikiModelOutput.validate(valid().put("summary",7).toString(),schema()),"String fields reject numeric coercion");
  rejects("SCHEMA_INVALID",()->WikiModelOutput.validate(valid().put("kind","invented").toString(),schema()),"Unexpected enum values are rejected");
  rejects("SCHEMA_INVALID",()->WikiModelOutput.validate(valid().put("count",1.5).toString(),schema()),"Fractional count is rejected for integer schema");
  rejects("SCHEMA_INVALID",()->WikiModelOutput.validate(valid().put("supported","true").toString(),schema()),"Boolean fields reject string coercion");
  rejects("SCHEMA_INVALID",()->WikiModelOutput.validate(valid().put("sources",new JSONArray()).toString(),schema()),"Required source array cannot be empty");
  JSONObject nested=valid();nested.getJSONArray("sources").getJSONObject(0).remove("quote");rejects("SCHEMA_INVALID",()->WikiModelOutput.validate(nested.toString(),schema()),"Nested evidence fields are validated");
  rejects("SCHEMA_INVALID",()->WikiModelOutput.validate(valid().put("unsolicited",SECRET).toString(),schema()),"Additional forbidden fields are rejected without retaining their values");
 }
 void safeFailures()throws Exception{
  Throwable[] errors={new WikiFailure("EMPTY_OUTPUT"),new WikiFailure("OUTPUT_TRUNCATED"),new JSONException("Invalid JSON: "+SECRET),new Exception("HTTP 401 "+SECRET),new Exception("HTTP 404 "+SECRET),new java.net.SocketTimeoutException(SECRET),new java.io.IOException(SECRET),new Exception("模型引用不在来源中 "+SECRET),new Exception("来源版本变化 "+SECRET),new Exception("unclassified "+SECRET)};
  String[] codes={"EMPTY_OUTPUT","OUTPUT_TRUNCATED","INVALID_JSON","AUTH","CONFIG","TIMEOUT","NETWORK","SOURCE_INVALID","SOURCE_CHANGED","PROCESSING"};
  for(int i=0;i<errors.length;i++)check(WikiFailure.code(errors[i]).equals(codes[i])&&!WikiBackgroundStore.reason(errors[i]).contains(SECRET),"Safe diagnostic distinguishes "+codes[i]);
  check(new WikiFailure(SECRET).code.equals("PROCESSING")&&!new WikiFailure(SECRET).getMessage().contains(SECRET),"Unknown diagnostic code never becomes a stored message");
  check(!WikiFailure.retryable("AUTH")&&!WikiFailure.retryable("CONFIG")&&!WikiFailure.retryable("QUOTA")&&WikiFailure.retryable("TIMEOUT"),"Configuration failures stop while transient errors can retry");
 }
 void openDb()throws Exception{db=SQLiteDatabase.openOrCreateDatabase(file,null);db.execSQL("CREATE TABLE records(id TEXT PRIMARY KEY,type TEXT NOT NULL,date TEXT NOT NULL,payload TEXT NOT NULL)");db.execSQL("CREATE TABLE wiki_queue(id TEXT PRIMARY KEY,version INTEGER NOT NULL,operation TEXT NOT NULL)");WikiBackgroundStore.create(db);}
 JSONObject enqueue(String id)throws Exception{JSONObject source=new JSONObject().put("id",id).put("type","idea").put("date","2026-11-29").put("title","合成来源 "+id).put("note","原文不因模型故障被改写。").put("updatedAt",1);db.execSQL("INSERT INTO records(id,type,date,payload) VALUES(?,?,?,?)",new Object[]{id,"idea","2026-11-29",source.toString()});db.execSQL("INSERT INTO wiki_queue(id,version,operation) VALUES(?,1,'upsert')",new Object[]{id});WikiBackgroundStore.sync(db);return WikiBackgroundStore.get(db,id);}
 String source(String id){try(Cursor c=db.rawQuery("SELECT payload FROM records WHERE id=?",new String[]{id})){return c.moveToFirst()?c.getString(0):"";}}
 void scheduling()throws Exception{
  JSONObject bad=enqueue("bad");String original=source("bad");WikiBackgroundStore.fail(db,bad,new WikiFailure("INVALID_JSON"));JSONObject first=WikiBackgroundStore.get(db,"bad");check(first.getString("status").equals("retry")&&first.getLong("nextAttempt")>System.currentTimeMillis()&&WikiBackgroundStore.next(db,System.currentTimeMillis())==null,"First malformed output backs off instead of immediately repeating");
  JSONObject healthy=enqueue("healthy");check(WikiBackgroundStore.next(db,System.currentTimeMillis()).getString("id").equals("healthy"),"Backoff does not prevent another record from being processed");WikiBackgroundStore.complete(db,healthy);
  WikiBackgroundStore.fail(db,WikiBackgroundStore.get(db,"bad"),new WikiFailure("INVALID_JSON"));WikiBackgroundStore.fail(db,WikiBackgroundStore.get(db,"bad"),new WikiFailure("INVALID_JSON"));JSONObject stopped=WikiBackgroundStore.get(db,"bad");
  check(stopped.getString("status").equals("failed")&&stopped.getInt("failures")==3&&stopped.getLong("nextAttempt")==0,"Three invalid results stop automatic retries");
  check(WikiBackgroundStore.next(db,Long.MAX_VALUE)==null&&WikiBackgroundStore.delay(db)==-1,"Stopped jobs cannot be selected even by a far-future scheduler");
  check(WikiBackgroundStore.status(db,new JSONObject()).getInt("noticeCount")==1,"Exhausted output failure remains visible to the user");
  JSONObject auth=enqueue("auth");WikiBackgroundStore.fail(db,auth,new Exception("HTTP 401 "+SECRET));auth=WikiBackgroundStore.get(db,"auth");check(auth.getString("status").equals("failed")&&auth.getInt("failures")==1&&!auth.getBoolean("retryable")&&auth.getLong("nextAttempt")==0,"Authentication failure stops on first attempt without spending retries");
  check(!auth.toString().contains(SECRET)&&WikiBackgroundStore.status(db,new JSONObject()).getInt("noticeCount")==2,"First-attempt authorization error is both safe and visible");
  JSONObject config=enqueue("config");WikiBackgroundStore.fail(db,config,new WikiFailure("CONFIG"));JSONObject quota=enqueue("quota");WikiBackgroundStore.fail(db,quota,new WikiFailure("QUOTA"));
  WikiBackgroundStore.settingsChanged(db);check(WikiBackgroundStore.get(db,"auth").getString("status").equals("pending")&&WikiBackgroundStore.get(db,"config").getString("status").equals("pending")&&WikiBackgroundStore.get(db,"quota").getString("status").equals("pending"),"Settings changes release authentication, endpoint and quota failures");
  check(WikiBackgroundStore.get(db,"bad").getString("status").equals("failed")&&WikiBackgroundStore.get(db,"healthy").getString("status").equals("completed"),"Settings changes do not restart exhausted output jobs or completed work");
  check(WikiBackgroundStore.get(db,"auth").getInt("failures")==0&&WikiBackgroundStore.get(db,"auth").getLong("nextAttempt")==0,"Released configuration job gets a fresh bounded retry cycle");
  WikiBackgroundStore.retry(db,"bad",1);check(WikiBackgroundStore.get(db,"bad").getString("status").equals("pending"),"User can explicitly retry a stopped malformed-output job");
  check(source("bad").equals(original)&&new JSONObject(source("healthy")).getString("note").equals("原文不因模型故障被改写。"),"Retries, settings changes and completion leave original records unchanged");
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");capability();parsing();safeFailures();file=new File(getTargetContext().getFilesDir(),"wiki-structured-qa-"+System.nanoTime()+".db");openDb();scheduling();ok=true;out.putString("stream","PASS WikiStructuredOutputTest: "+passed+" checks\n");}catch(Throwable error){out.putString("stream","FAIL WikiStructuredOutputTest after "+passed+": "+android.util.Log.getStackTraceString(error));}finally{if(db!=null&&db.isOpen())db.close();if(file!=null)SQLiteDatabase.deleteDatabase(file);}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
