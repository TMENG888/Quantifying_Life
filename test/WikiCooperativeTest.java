package com.insight.quantlife.tests;

import android.app.*;
import android.os.*;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.insight.quantlife.*;
import org.json.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Synthetic large library. Measures emulator database reads, not Redmi frame times or cloud inference. */
public final class WikiCooperativeTest extends DocumentEditorTest {
 private static final int RECORDS=300, NOTE_CHARS=12000;
 private SQLiteDatabase db;private File file;private String body;private String benchmark="";
 private String rid(int i){return String.format(Locale.ROOT,"r-%03d",i);}
 private String pid(int i){return String.format(Locale.ROOT,"p-%03d",i);}
 private void put(String table,JSONObject payload)throws Exception{ContentValues values=new ContentValues();values.put("id",payload.getString("id"));values.put("payload",payload.toString());if(table.equals("records")){values.put("type","learning");values.put("date","2026-11-29");}if(db.insertWithOnConflict(table,null,values,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new Exception("Fixture insert failed");}
 private JSONObject row(String table,String id)throws Exception{try(Cursor c=db.rawQuery("SELECT payload FROM "+table+" WHERE id=?",new String[]{id})){return c.moveToFirst()?new JSONObject(c.getString(0)):null;}}
 private long count(String table){try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM "+table,null)){c.moveToFirst();return c.getLong(0);}}
 private JSONObject record(int i,long version)throws Exception{return new JSONObject().put("id",rid(i)).put("title","主题 "+i+" 的长文记录").put("type","learning").put("date","2026-11-29").put("updatedAt",version).put("note",body).put("tags",new JSONArray().put("合成资料")).put("wikiTopics",new JSONArray().put("主题 "+i));}
 private JSONObject page(int i,long version,long sourceVersion)throws Exception{return new JSONObject().put("id",pid(i)).put("topic","主题 "+i).put("updatedAt",version).put("summary","WIKI_DETAIL_ONLY_"+body.substring(0,4000)).put("concepts",new JSONArray().put(new JSONObject().put("title","关键条件").put("description",body.substring(0,1000)).put("sourceIds",new JSONArray().put(rid(i))))).put("aliases",new JSONArray()).put("compilerVersion",2).put("partial",false).put("notesTruncated",false).put("sourceIds",new JSONArray().put(rid(i))).put("indexSourceIds",new JSONArray().put(rid(i))).put("sourceVersions",new JSONObject().put(rid(i),sourceVersion));}
 private JSONObject report(int i,long pageVersion)throws Exception{
  String id="insight-fixture-"+i;JSONObject evidence=new JSONObject().put("recordId",rid(i)).put("quote",body.substring(0,40));JSONObject side=new JSONObject().put("pageId",pid(i)).put("claim","对应主题需要补充实践核对").put("evidence",new JSONArray().put(evidence));
  JSONObject finding=new JSONObject().put("id","finding-fixture-"+i).put("kind","gap").put("title","待核对线索 "+i).put("reason","当前材料没有给出这一步的验证结果。").put("question","是否已有实践结果？").put("nextStep","核对原始记录与后续实践。").put("sides",new JSONArray().put(side));
  return new JSONObject().put("id",id).put("signature","snapshot-"+pageVersion).put("updatedAt",pageVersion).put("pageIds",new JSONArray().put(pid(i))).put("pageVersions",new JSONObject().put(pid(i),pageVersion)).put("findings",new JSONArray().put(finding)).put("coverage",new JSONObject().put("sampledSources",1).put("totalSources",1));
 }
 private void open()throws Exception{
  db=SQLiteDatabase.openOrCreateDatabase(file,null);db.execSQL("CREATE TABLE records(id TEXT PRIMARY KEY,type TEXT,date TEXT,payload TEXT)");db.execSQL("CREATE TABLE wiki_pages(id TEXT PRIMARY KEY,payload TEXT)");WikiInsightStore.create(db);RecordIndex.create(db);WikiReadStore.create(db);WikiRecordCatalog.create(db);WikiWorkPolicy.foreground(false);
 }
 private void refreshAll()throws Exception{for(int i=0;i<200&&WikiReadStore.pending(db);i++)WikiReadStore.refresh(db,12);if(WikiReadStore.pending(db))throw new Exception("Read projection did not drain");}
 private void seed()throws Exception{
  StringBuilder text=new StringBuilder("ORIGINAL_BODY_ONLY_PRIVATE_SENTINEL。这是一段用于验证来源引用与知识整理的合成长文。");while(text.length()<NOTE_CHARS)text.append("后续内容包含独立条件、验证方法和边界信息，后台整理不能阻塞首页分页读取。");body=text.substring(0,NOTE_CHARS);
  db.beginTransaction();try{for(int i=0;i<RECORDS;i++){put("records",record(i,1));put("wiki_pages",page(i,1000+i,1));if(i<50)put("wiki_insights",report(i,1000+i));}db.setTransactionSuccessful();}finally{db.endTransaction();}
  JSONObject initial=WikiReadStore.home(db,new JSONObject().put("limit",20));check(initial.getJSONArray("pages").length()==0&&initial.getBoolean("indexing"),"Opening a new large library returns indexing state without synchronously hydrating page bodies");
  RecordIndex.list(db);check(WikiRecordCatalog.pending(db),"New long records mark only the catalog work queue");WikiRecordCatalog.refresh(db,25);check(count("wiki_record_catalog")==25&&count("wiki_record_dirty")==RECORDS-25,"One catalog quantum processes at most the requested number of long records");while(WikiRecordCatalog.pending(db))WikiRecordCatalog.refresh(db,25);
  long start=SystemClock.elapsedRealtimeNanos();refreshAll();long indexMs=(SystemClock.elapsedRealtimeNanos()-start)/1000000;
  check(count("wiki_page_index")==RECORDS&&!WikiReadStore.pending(db),"Background projection builds the complete topic index in bounded batches");
  benchmark="records="+RECORDS+", totalOriginalCharacters="+(RECORDS*NOTE_CHARS)+", backgroundProjectionMs="+indexMs;
 }
 private void pagingAndMeasurement()throws Exception{
  Set<String> seen=new HashSet<>();int offset=0,requests=0;JSONObject result;
  do{result=WikiReadStore.home(db,new JSONObject().put("offset",offset).put("limit",20));JSONArray pages=result.getJSONArray("pages");check(pages.length()<=20,"Topic page "+requests+" respects the 20-row bound");for(int i=0;i<pages.length();i++)if(!seen.add(pages.getJSONObject(i).getString("id")))throw new Exception("Duplicate topic across pages");offset=result.getInt("nextOffset");requests++;}while(result.getBoolean("hasMore"));
  check(seen.size()==RECORDS&&requests==15&&offset==RECORDS,"Pagination visits every topic exactly once and ends at the correct cursor");
  JSONObject home=WikiReadStore.home(db,new JSONObject().put("limit",20));String payload=home.toString();check(!payload.contains("summary")&&!payload.contains("concepts")&&!payload.contains("sourceVersions")&&!payload.contains("ORIGINAL_BODY_ONLY")&&!payload.contains("WIKI_DETAIL_ONLY")&&!payload.contains("apiKey")&&!payload.contains("embedding"),"Home returns only compact topic metadata, never original body, detailed Wiki content, credentials or vectors");
  check(home.getJSONObject("counts").getInt("gap")==50&&home.getJSONObject("counts").getInt("connection")==0,"Cached finding counters report the actual currently valid categories");
  JSONObject findings=WikiReadStore.findings(db,new JSONObject().put("kind","gap").put("limit",20));check(findings.getJSONArray("items").length()==20&&findings.getBoolean("hasMore")&&findings.getInt("nextOffset")==20,"Finding list is paginated independently of the topic library");
  JSONObject brief=findings.getJSONArray("items").getJSONObject(0);check(!brief.has("sides")&&!findings.toString().contains("ORIGINAL_BODY_ONLY")&&!findings.toString().contains("apiKey")&&!findings.toString().contains("embedding"),"Finding list excludes evidence bodies, credentials and vectors until detail is opened");
  JSONObject detail=WikiReadStore.finding(db,brief.getString("key"));JSONObject ev=detail.getJSONArray("sides").getJSONObject(0).getJSONArray("evidence").getJSONObject(0);check(ev.has("title")&&ev.has("date")&&!ev.getBoolean("deleted"),"Finding detail resolves source title and date only when requested");
  JSONObject topic=WikiReadStore.page(db,pid(0));check(topic.getString("summary").startsWith("WIKI_DETAIL_ONLY")&&topic.getJSONObject("sourceTitles").has(rid(0)),"Opening one topic returns its own detailed content and source titles");
  long revision=WikiReadStore.revision(db);long[] timings=new long[100];for(int i=0;i<timings.length;i++){long start=SystemClock.elapsedRealtimeNanos();WikiReadStore.home(db,new JSONObject().put("limit",20).put("offset",(i%15)*20));timings[i]=SystemClock.elapsedRealtimeNanos()-start;}Arrays.sort(timings);long total=0;for(long duration:timings)total+=duration;
  check(revision==WikiReadStore.revision(db)&&!WikiReadStore.pending(db),"Repeated home reads do not mutate revisions or launch new processing");
  benchmark+=", homePageBytes="+payload.getBytes(StandardCharsets.UTF_8).length+", home100MeanMs="+String.format(Locale.ROOT,"%.3f",total/100.0/1000000)+", homeP95Ms="+String.format(Locale.ROOT,"%.3f",timings[94]/1000000.0)+", homeMaxMs="+String.format(Locale.ROOT,"%.3f",timings[99]/1000000.0);
 }
 private void invalidation()throws Exception{
  long revision=WikiReadStore.revision(db);put("records",record(0,2));check(WikiReadStore.revision(db)>revision&&WikiReadStore.page(db,pid(0)).getBoolean("stale"),"Editing a source immediately invalidates its cached topic before background refresh");
  check(WikiReadStore.counts(db).getInt("gap")==49,"Editing a source immediately excludes the stale finding from visible counts");
  JSONObject all=WikiReadStore.findings(db,new JSONObject().put("kind","gap").put("includeStale",true).put("limit",40).put("offset",40));boolean foundStale=false;for(int i=0;i<all.getJSONArray("items").length();i++){JSONObject item=all.getJSONArray("items").getJSONObject(i);if(item.getString("reportId").equals("insight-fixture-0"))foundStale=item.getBoolean("stale");}check(foundStale,"Include-stale history keeps the previous evidence visible and marked obsolete");
  check(count("wiki_record_dirty")==1,"Editing one record does not enqueue unchanged long records for normalization");WikiRecordCatalog.refresh(db,25);check(!WikiRecordCatalog.pending(db),"Incremental catalog update drains only the changed record");
  put("wiki_pages",page(0,5000,2));refreshAll();check(!WikiReadStore.page(db,pid(0)).getBoolean("stale")&&WikiReadStore.counts(db).getInt("gap")==49,"Recompiled topic becomes fresh while its older discovery stays stale");
  put("wiki_insights",report(0,5000));refreshAll();check(WikiReadStore.counts(db).getInt("gap")==50,"New discovery restores the visible count only after its matching page version is saved");
  db.delete("records","id=?",new String[]{rid(1)});check(WikiReadStore.page(db,pid(1)).getBoolean("stale")&&WikiReadStore.counts(db).getInt("gap")==49,"Deleting a source immediately invalidates its topic and finding");check(count("wiki_record_catalog")==RECORDS-1,"Deleting a record removes its search catalog entry");
  db.delete("wiki_pages","id=?",new String[]{pid(1)});refreshAll();check(count("wiki_page_index")==RECORDS-1,"Background refresh removes a deleted page from the cached topic list");
  put("wiki_pages",page(3,7000,1));check(WikiReadStore.counts(db).getInt("gap")==48,"A page-only recompile immediately marks its older discovery stale before projection refresh");refreshAll();put("wiki_insights",report(3,7000));refreshAll();check(WikiReadStore.counts(db).getInt("gap")==49,"Page-only recompile and corresponding discovery recover without stale count leakage");
 }
 private void cooperation()throws Exception{
  WikiWorkPolicy.foreground(true);WikiWorkPolicy.touch();boolean yielded=false;try{WikiWorkPolicy.checkpoint();}catch(InterruptedException expected){yielded=true;}check(yielded,"A foreground touch prevents new background work from starting");
  put("wiki_pages",page(2,6000,1));long before=count("wiki_view_dirty");yielded=false;try{WikiReadStore.refresh(db,12);}catch(InterruptedException expected){yielded=true;}check(yielded&&count("wiki_view_dirty")==before&&!db.inTransaction(),"Interaction interruption preserves the projection checkpoint and holds no database transaction");
  JSONObject visible=WikiReadStore.home(db,new JSONObject().put("limit",20));check(visible.getJSONArray("pages").length()==20,"Cached page reads remain available while background computation yields");
  WikiWorkPolicy.foreground(false);WikiWorkPolicy.checkpoint();refreshAll();check(!WikiReadStore.pending(db)&&!WikiReadStore.page(db,pid(2)).getBoolean("stale"),"Background work resumes and finishes after the app leaves active interaction");
  Thread.currentThread().interrupt();yielded=false;try{WikiWorkPolicy.checkpoint();}catch(InterruptedException expected){yielded=true;}finally{Thread.interrupted();}check(yielded,"Thread interruption cancels a work quantum without requiring UI participation");
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");file=new File(getTargetContext().getFilesDir(),"wiki-cooperative-qa-"+System.nanoTime()+".db");open();seed();pagingAndMeasurement();invalidation();cooperation();Bundle metric=new Bundle();metric.putString("stream","METRIC emulator SQLite only: "+benchmark+"\n");sendStatus(0,metric);ok=true;out.putString("stream","PASS WikiCooperativeTest: "+passed+" checks\n");}catch(Throwable e){out.putString("stream","FAIL WikiCooperativeTest after "+passed+": "+android.util.Log.getStackTraceString(e));}finally{WikiWorkPolicy.foreground(false);Thread.interrupted();if(db!=null&&db.isOpen())db.close();if(file!=null)SQLiteDatabase.deleteDatabase(file);}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
