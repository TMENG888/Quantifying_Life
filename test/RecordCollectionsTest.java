package com.insight.quantlife.tests;

import android.app.*;import android.os.*;import android.content.ContentValues;import android.database.sqlite.SQLiteDatabase;
import com.insight.quantlife.*;import org.json.*;import java.util.*;

/** Synthetic emulator-only upgrade, restore, editor and import regression. No network/model calls. */
public final class RecordCollectionsTest extends DocumentEditorTest {
 final List<String> ids=new ArrayList<>();
 JSONObject base(String id,String type)throws Exception{return new JSONObject().put("id",id).put("type",type).put("date","2026-11-25").put("title",id).put("note","正文开头。\n\n## 章节\n\n原文末尾。").put("platform","").put("tags",new JSONArray()).put("durationMinutes",0).put("createdAt",123).put("updatedAt",456);}
 void seed(SQLiteDatabase db,JSONObject r)throws Exception{ids.add(r.getString("id"));ContentValues v=new ContentValues();for(String k:new String[]{"id","type","date","title","platform"})v.put(k,r.optString(k));v.put("payload",r.toString());db.insertOrThrow("records",null,v);}
 void checks()throws Exception{
  h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{}");
  String prefix="collection-qa-"+System.nanoTime();JSONObject note=base(prefix+"-note","learning"),creation=base(prefix+"-creation","creation");
  JSONObject image=(JSONObject)h.call("storeRecordImage",new JSONObject().put("data",image()).put("name","保留配图"));
  creation.put("images",new JSONArray().put(image)).put("note",creation.getString("note")+"\n\n![保留配图](zhishi-media:"+image.getString("id")+")").put("creatorPlatform","公众号").put("source","knowflow-zip").put("knowflowCreationId","legacy-id");
  try(SQLiteDatabase db=SQLiteDatabase.openDatabase(getTargetContext().getDatabasePath("quantlife.db").getPath(),null,SQLiteDatabase.OPEN_READWRITE)){seed(db,note);seed(db,creation);}
  JSONObject legacyDraft=new JSONObject().put("record",new JSONObject(creation.toString()).put("note",creation.getString("note")+"\n草稿内容")).put("expectedVersion",456).put("caret",5);
  h.call("saveDocumentDraft",new JSONObject().put("draft",legacyDraft));
  // Reopening the activity exercises Store.onOpen upgrade rather than calling the helper directly.
  runOnMainSync(()->h.activity.finish());Thread.sleep(350);h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{}");
  JSONObject a=record(note.getString("id")),b=record(creation.getString("id"));
  check(a.getString("recordCollection").equals("notes")&&b.getString("recordCollection").equals("learning")&&b.getString("type").equals("learning"),"Startup migrates old learning to notes and creation to learning");
  for(String k:new String[]{"id","title","date","note","images","createdAt","updatedAt"})check(b.get(k).toString().equals(creation.get(k).toString()),"Creation migration preserves "+k);
  try(SQLiteDatabase db=SQLiteDatabase.openDatabase(getTargetContext().getDatabasePath("quantlife.db").getPath(),null,SQLiteDatabase.OPEN_READWRITE)){RecordCollections.migrate(db);}
  check(record(b.getString("id")).toString().equals(b.toString()),"Repeated migration is idempotent");
  JSONArray drafts=(JSONArray)h.call("getDocumentDraft",new JSONObject());JSONObject restored=null;for(int i=0;i<drafts.length();i++)if(drafts.getJSONObject(i).getJSONObject("record").getString("id").equals(b.getString("id")))restored=drafts.getJSONObject(i);
  check(restored!=null&&restored.getJSONObject("record").getString("recordCollection").equals("learning")&&restored.getLong("expectedVersion")==456,"Old creation draft preserves content and concurrency version");
  h.call("clearDocumentDraft",new JSONObject().put("id",b.getString("id")));
  b.put("note",b.getString("note")+"\n编辑后追加。");h.call("saveDocument",new JSONObject().put("record",b).put("expectedVersion",456).put("allowDuplicate",true));
  check(record(b.getString("id")).getString("note").endsWith("编辑后追加。"),"Migrated creation saves through normal document editor API");
  JSONArray backup=new JSONArray();for(String type:new String[]{"learning","creation"}){JSONObject r=base(prefix+"-restore-"+type,type);ids.add(r.getString("id"));backup.put(r);}
  JSONObject newer=base(prefix+"-new-backup","learning").put("recordCollection","learning");ids.add(newer.getString("id"));backup.put(newer);
  h.call("import",new JSONObject().put("records",backup));check(record(prefix+"-restore-learning").getString("recordCollection").equals("notes")&&record(prefix+"-restore-creation").getString("recordCollection").equals("learning")&&record(newer.getString("id")).getString("recordCollection").equals("learning"),"Old and new backups retain correct collection");
  JSONObject dup=base(prefix+"-parallel","learning").put("recordCollection","learning").put("title",a.getString("title"));ids.add(dup.getString("id"));h.call("saveRecord",new JSONObject().put("record",dup));check(record(dup.getString("id"))!=null,"Matching note title does not block a learning record");
  for(String action:new String[]{"publicationList","publicationGet","publicationPick","exportArticleRevision"}){boolean rejected=false;try{h.call(action,new JSONObject());}catch(Exception ex){rejected=true;}check(rejected,"Retired bridge unavailable: "+action);}
  // Article source already present in notes must still import into the new learning collection.
  String url="https://example.com/"+prefix;a.put("url",url);h.call("saveDocument",new JSONObject().put("record",a).put("expectedVersion",456).put("allowDuplicate",true));
  String html="<article><h1>新学习导入样本</h1><p>这是用于测试的一篇完整文章。正文需要保留自己的标题和段落，并且导入后与笔记栏目分开。已有笔记中的相同链接不应该阻止新的学习资料导入。确认前不保存，确认后保留原文，重复导入不会覆盖我的修改。</p></article>";
  JSONObject parsed=new JSONObject((String)new JSONTokener(h.js("JSON.stringify(ArticleParser.extract("+JSONObject.quote(html)+","+JSONObject.quote(url)+"))")).nextValue());
  JSONObject staged=(JSONObject)h.call("articleStage",new JSONObject().put("snapshot",parsed));JSONObject args=new JSONObject().put("ticket",staged.getString("ticket")).put("date","2001-01-01").put("acknowledge",true);
  JSONObject imported=((JSONObject)h.call("articleCommit",args)).getJSONObject("record");ids.add(imported.getString("id"));check(RecordCollections.learning(imported)&&!imported.getString("id").equals(a.getString("id")),"Article imports into new learning despite same URL in notes");
  check(imported.getString("date").equals(java.time.LocalDate.now().toString())&&imported.has("importedAt")&&imported.getInt("durationMinutes")==0,"Article date comes from actual import, not caller input");check(((JSONObject)h.call("articleCommit",args)).getBoolean("unchanged"),"Repeated article confirmation stays idempotent");
  JSONObject feishu=FeishuImport.stage(getTargetContext(),FeishuImport.parse(new FeishuImportTest().fixture("飞书全文导入新学习，原始段落保留。"),"https://a.feishu.cn/docx/SyntheticFeishuDocumentA"),false);
  JSONObject f=((JSONObject)h.call("feishuCommit",new JSONObject().put("ticket",feishu.getString("ticket")).put("date","2001-01-01").put("durationMinutes",99).put("acknowledge",true).put("copy",true))).getJSONObject("record");ids.add(f.getString("id"));check(RecordCollections.learning(f),"Feishu imports into new learning");check(f.getString("date").equals(java.time.LocalDate.now().toString())&&f.getInt("durationMinutes")==0&&f.has("importedAt"),"Feishu uses automatic import date without study duration");h.js("FeishuUI.preview("+feishu.toString()+")");check(h.js("!document.querySelector('#feishu-date')&&!document.querySelector('#feishu-minutes')&&document.querySelector('#feishu-dialog').textContent.includes('导入日期')").equals("true"),"Feishu UI has only import date");h.screenshot("import-date.png");FeishuImport.clear(getTargetContext(),feishu.getString("ticket"));h.js("FeishuUI.close()");
  h.js("location.reload()");Thread.sleep(900);until("!!document.querySelector('.today-workspace')");h.tap("[data-page=records]",false);until("!!document.querySelector('#main .record-tabs')");
  check(h.js("JSON.stringify([...document.querySelectorAll('[data-record-tab]')].map(n=>n.textContent))").contains("笔记")&&!h.js("document.querySelector('.record-tabs').textContent").contains("创作"),"Navigation offers notes and learning without creation");
  check(h.js("!!document.querySelector('[data-record=\""+a.getString("id")+"\"]')&&!document.querySelector('[data-record=\""+b.getString("id")+"\"]')").equals("true"),"Notes list isolates legacy learning");h.screenshot("collections-notes.png");
  h.tap("[data-record-tab=learning]",false);Thread.sleep(350);check(h.js("!!document.querySelector('[data-record=\""+b.getString("id")+"\"]')&&!document.querySelector('[data-record=\""+a.getString("id")+"\"]')").equals("true"),"Learning list includes migrated creation and excludes notes");h.screenshot("collections-learning.png");
  click("[data-record=\""+b.getString("id")+"\"]");until("!!document.querySelector('#doc-flow')");check(h.js("document.querySelector('.document-kind').textContent==='学习'&&!!document.querySelector('#doc-flow img')").equals("true"),"Migrated creation opens shared reader with local image");
  click("#doc-mode");check(h.js("!!document.querySelector('#doc-body')&&!document.querySelector('#doc-export-revision')").equals("true"),"Shared editor has no workflow revision action");h.screenshot("collections-editor.png");close();
  for(String tab:new String[]{"notes","learning"}){click("[data-record-tab="+tab+"]");click("[data-action=add-"+(tab.equals("notes")?"notes":"learning")+"]");until("!!document.querySelector('#doc-body')");check(h.js("document.querySelector('.document-kind').textContent==="+JSONObject.quote(tab.equals("notes")?"笔记":"学习")).equals("true"),"New editor belongs to "+tab);input(prefix+"-ui-"+tab,"新建内容，归属当前栏目。");saveUI();JSONArray all=records();boolean found=false;for(int i=0;i<all.length();i++){JSONObject r=all.getJSONObject(i);if(r.optString("title").equals(prefix+"-ui-"+tab)){ids.add(r.getString("id"));found=r.optString("recordCollection").equals(tab);}}check(found,"Saved new document remains in "+tab);}
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");checks();ok=true;out.putString("stream","PASS RecordCollectionsTest: "+passed+" checks\n");}catch(Throwable ex){out.putString("stream","FAIL RecordCollectionsTest after "+passed+": "+android.util.Log.getStackTraceString(ex));}finally{if(h!=null){for(String id:ids)try{h.call("clearDocumentDraft",new JSONObject().put("id",id));h.call("deleteRecord",new JSONObject().put("id",id));}catch(Exception ignored){}runOnMainSync(()->h.activity.finish());}}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
