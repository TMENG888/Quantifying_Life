package com.insight.quantlife.tests;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.os.Bundle;
import com.insight.quantlife.WikiBrowseTools;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Isolated SQLite only. An optional asset fixture is imported into this test DB, never app data. */
public final class WikiBrowseToolsTest extends Instrumentation {
    SQLiteDatabase db;int passed;String fixture;
    @Override public void onCreate(Bundle options){super.onCreate(options);fixture=options==null?"":options.getString("fixture","");start();}
    void check(boolean ok,String label)throws Exception{if(!ok)throw new Exception(label);passed++;Bundle b=new Bundle();b.putString("stream","PASS "+label+"\n");sendStatus(0,b);}
    static void tables(SQLiteDatabase db){db.execSQL("CREATE TABLE records(id TEXT PRIMARY KEY,type TEXT,date TEXT,payload TEXT)");db.execSQL("CREATE TABLE wiki_pages(id TEXT PRIMARY KEY,payload TEXT)");}
    static void put(SQLiteDatabase db,String table,JSONObject value)throws Exception{ContentValues v=new ContentValues();v.put("id",value.getString("id"));v.put("payload",value.toString());if(table.equals("records")){v.put("type",value.optString("type"));v.put("date",value.optString("date"));}db.insertOrThrow(table,null,v);}
    static JSONObject record(String id,String collection,String body)throws Exception{return new JSONObject().put("id",id).put("type","learning").put("recordCollection",collection).put("date","2026-12-01").put("title","记录 "+id).put("note",body).put("updatedAt",7);}
    static JSONObject page(String id,JSONArray refs,JSONObject versions)throws Exception{return new JSONObject().put("id",id).put("topic","LangGraph "+id).put("summary","状态在节点之间传递；页面仅是导航。").put("compilerVersion",2).put("partial",false).put("updatedAt",11).put("sourceIds",refs).put("indexSourceIds",refs).put("sourceVersions",versions).put("concepts",new JSONArray().put(new JSONObject().put("title","状态").put("description","知识页概念说明").put("sourceIds",refs)));}
    JSONObject run(String command)throws Exception{return WikiBrowseTools.execute(db,new JSONObject(command));}
    java.util.Set<String> schema(){java.util.Set<String> objects=new java.util.TreeSet<>();try(Cursor c=db.rawQuery("SELECT type,name,tbl_name,sql FROM sqlite_master ORDER BY type,name",null)){while(c.moveToNext())objects.add(c.getString(0)+"|"+c.getString(1)+"|"+c.getString(2)+"|"+c.getString(3));}return objects;}
    void invalid(String command)throws Exception{boolean threw=false;try{run(command);}catch(Exception expected){threw=true;}check(threw,"Reject invalid input "+command);}
    void synthetic()throws Exception{
        db=SQLiteDatabase.create(null);tables(db);java.util.Set<String> schemaBefore=schema();
        StringBuilder longText=new StringBuilder();for(int i=0;i<7500;i++)longText.append((char)('a'+i%26));longText.insert(5999,"😀");
        for(int i=0;i<25;i++)put(db,"records",record("r"+String.format("%02d",i),i%2==0?"notes":"learning",i==0?longText.toString():"原始知识内容 "+i));
        put(db,"records",record("log","notes","今天完成了接口联调").put("type","work_note"));put(db,"records",record("idea","notes","今天的一条感悟").put("type","idea"));put(db,"records",record("old-thought","notes","历史经验").put("type","experience"));put(db,"records",record("attendance","notes","").put("type","work"));put(db,"records",record("excluded","notes","不得作为知识内容").put("type","xinyi"));
        JSONArray refs=new JSONArray();JSONObject versions=new JSONObject();for(int i=0;i<25;i++){String id="r"+String.format("%02d",i);refs.put(id);versions.put(id,7);}put(db,"wiki_pages",page("page00",refs,versions));
        for(int i=1;i<23;i++)put(db,"wiki_pages",page("page"+String.format("%02d",i),new JSONArray().put("r00"),new JSONObject().put("r00",7)));
        JSONObject a=run("{\"command\":\"catalog\"}");check(a.getInt("total")==23&&a.getJSONArray("items").length()==20&&a.getBoolean("hasMore")&&a.getInt("nextOffset")==20,"Catalog paginates every actual topic");check(a.getString("structure").equals("flat_topics")&&!a.toString().contains("parentId"),"Catalog does not invent a hierarchy");
        a=run("{\"command\":\"catalog\",\"offset\":20}");check(a.getJSONArray("items").length()==3&&!a.getBoolean("hasMore"),"Catalog continuation reaches final topics");
        check(run("{\"command\":\"catalog\",\"offset\":100}").getJSONArray("items").length()==0,"Directory offsets past end return empty items");
        check(run("{\"command\":\"catalog\",\"query\":\"not-in-any-topic\"}").getInt("total")==0,"Catalog query is literal rather than intent inference");
        a=run("{\"command\":\"page\",\"id\":\"page00\"}");check(a.getJSONArray("items").length()==20&&a.getBoolean("hasMore")&&a.getJSONObject("page").getString("summary").contains("状态"),"Knowledge page returns summary and paginated original source directory");
        a=run("{\"command\":\"page\",\"id\":\"page00\",\"offset\":20}");check(a.getJSONArray("items").length()==5&&!a.getBoolean("hasMore"),"Knowledge source continuation is explicit");
        check(!a.toString().contains(longText.toString()),"Directory tools never return whole original bodies");
        a=run("{\"command\":\"records\",\"collection\":\"notes\"}");check(a.getInt("total")==13&&a.getJSONArray("items").getJSONObject(0).getString("sourceRole").equals("personal_record"),"Personal notes remain separate from imported learning materials");
        a=run("{\"command\":\"records\",\"collection\":\"learning\"}");check(a.getInt("total")==12&&a.getJSONArray("items").getJSONObject(0).getString("sourceRole").equals("external_learning_material"),"Imported materials retain source identity");
        check(run("{\"command\":\"records\",\"collection\":\"thoughts\"}").getInt("total")==2,"Thoughts include both current and legacy types");
        check(run("{\"command\":\"records\",\"collection\":\"work_log\"}").getInt("total")==1,"Work logs exclude attendance");
        check(run("{\"command\":\"records\",\"collection\":\"attendance\"}").getInt("total")==1,"Attendance remains a separate collection");
        check(run("{\"command\":\"records\",\"dateStart\":\"2026-12-02\",\"dateEnd\":\"2026-12-06\"}").getInt("total")==0,"Explicit date restrictions do not widen when no records match");
        check(run("{\"command\":\"records\",\"query\":\"接口联调\"}").getInt("total")==1,"Literal body search can find a record absent from Wiki directory");
        JSONObject candidate=run("{\"command\":\"records\",\"query\":\"接口联调\"}").getJSONArray("items").getJSONObject(0),preview=candidate.getJSONObject("matchPreview");
        check(!candidate.getString("title").contains("接口联调")&&preview.getString("field").equals("note")&&preview.getString("text").contains("今天完成了接口联调"),"Body-only keyword hits expose relevant context despite unrelated titles");
        check(preview.getString("evidenceRole").equals("navigation_only")&&preview.getString("notice").contains("read")&&!candidate.has("text")&&!candidate.has("evidenceId"),"Match previews require a separate original read and carry no evidence ID");
        check(!run("{\"command\":\"records\",\"collection\":\"work_log\"}").getJSONArray("items").getJSONObject(0).has("matchPreview"),"Unfiltered record directory never includes body previews");
        preview=run("{\"command\":\"records\",\"query\":\"😀\"}").getJSONArray("items").getJSONObject(0).getJSONObject("matchPreview");String previewText=preview.getString("text");
        check(previewText.length()<=240&&previewText.equals(longText.substring(preview.getInt("start"),preview.getInt("end")))&&previewText.substring(preview.getInt("matchStart"),preview.getInt("matchEnd")).equals("😀")&&!Character.isLowSurrogate(previewText.charAt(0))&&!Character.isHighSurrogate(previewText.charAt(previewText.length()-1)),"Long-body preview is bounded, exact, highlights the literal match and preserves UTF-16 pairs");
        preview=run("{\"command\":\"records\",\"query\":\"记录 log\"}").getJSONArray("items").getJSONObject(0).getJSONObject("matchPreview");check(preview.getString("field").equals("title")&&preview.getString("text").equals("记录 log"),"Title-only matches use a bounded title preview");
        a=run("{\"command\":\"read\",\"id\":\"r00\"}");int end=a.getInt("end");check(end==5999&&a.getString("text").equals(longText.substring(0,end))&&a.getBoolean("hasMore"),"Read returns exact bounded UTF-16 original without cutting a surrogate pair");
        JSONObject b=run("{\"command\":\"read\",\"id\":\"r00\",\"offset\":"+end+",\"version\":7}");check((a.getString("text")+b.getString("text")).equals(longText.toString())&&!b.getBoolean("hasMore"),"Continuation reconstructs the exact long original");
        invalid("{\"command\":\"read\",\"id\":\"r00\",\"offset\":6000}");invalid("{\"command\":\"read\",\"id\":\"r00\",\"version\":6}");invalid("{\"command\":\"read\",\"id\":\"excluded\"}");invalid("{\"command\":\"read\",\"id\":\"missing\"}");invalid("{\"command\":\"page\",\"id\":\"missing\"}");invalid("{\"command\":\"records\",\"dateStart\":\"2026-02-30\"}");invalid("{\"command\":\"records\",\"dateStart\":\"2026-12-02\",\"dateEnd\":\"2026-12-01\"}");invalid("{\"command\":\"catalog\",\"limit\":21}");invalid("{\"command\":\"read\",\"id\":\"r00\",\"limit\":6001}");invalid("{\"command\":\"catalog\",\"offset\":1.2}");invalid("{\"command\":\"catalog\",\"offset\":\"1\"}");invalid("{\"command\":\"delete\"}");invalid("{\"command\":\"records\",\"extra\":true}");
        db.delete("records","id=?",new String[]{"r00"});a=run("{\"command\":\"page\",\"id\":\"page00\"}");check(a.getJSONObject("page").getBoolean("stale")&&a.getJSONObject("page").getString("summary").isEmpty()&&a.getJSONObject("page").getJSONArray("concepts").length()==0,"Changed source makes old Wiki content unavailable as evidence");check(!a.getJSONArray("items").getJSONObject(0).getBoolean("available"),"Deleted source remains an explicit unavailable directory entry");
        check(schemaBefore.equals(schema()),"Browse commands leave schema tables and indexes unchanged");
        db.execSQL("CREATE TABLE record_list_index(id TEXT PRIMARY KEY,summary TEXT,search_text TEXT)");db.execSQL("CREATE TABLE record_list_dirty(id TEXT PRIMARY KEY)");db.execSQL("INSERT INTO record_list_index VALUES('log','{}','obsolete text')");db.execSQL("INSERT INTO record_list_dirty VALUES('log')");
        check(run("{\"command\":\"records\",\"query\":\"接口联调\"}").getInt("total")==1,"Dirty search projection cannot hide newly saved original content");
        try(Cursor c=db.rawQuery("SELECT search_text,(SELECT COUNT(*) FROM record_list_dirty) FROM record_list_index WHERE id='log'",null)){c.moveToFirst();check(c.getString(0).equals("obsolete text")&&c.getInt(1)==1,"Reading leaves old indexes and pending work unchanged");}
        db.close();db=null;
    }
    /** Build tests with -FixtureDir <E-folder> containing a backup JSON, then pass -e fixture filename.json. */
    public static JSONObject importFixture(SQLiteDatabase db,InputStream input)throws Exception {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=input){byte[] block=new byte[65536];int n;while((n=in.read(block))!=-1){if(bytes.size()+n>128*1024*1024)throw new IOException("Fixture exceeds 128 MB");bytes.write(block,0,n);}}
        JSONObject backup=new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));tables(db);JSONArray records=backup.optJSONArray("records"),pages=backup.optJSONArray("wikiPages");db.beginTransaction();try{if(records!=null)for(int i=0;i<records.length();i++)put(db,"records",records.getJSONObject(i));if(pages!=null)for(int i=0;i<pages.length();i++)put(db,"wiki_pages",pages.getJSONObject(i));db.setTransactionSuccessful();}finally{db.endTransaction();}return new JSONObject().put("records",records==null?0:records.length()).put("pages",pages==null?0:pages.length());
    }
    void fixture()throws Exception {
        if(fixture.isEmpty())return;if(!fixture.matches("[A-Za-z0-9_.-]+\\.json"))throw new Exception("Use a simple JSON asset filename");db=SQLiteDatabase.create(null);JSONObject imported=importFixture(db,getContext().getAssets().open(fixture));int pages=0,offset=0;JSONObject batch;do{batch=run("{\"command\":\"catalog\",\"offset\":"+offset+"}");pages+=batch.getJSONArray("items").length();offset=batch.getInt("nextOffset");}while(batch.getBoolean("hasMore"));check(pages==imported.getInt("pages"),"Private fixture topic catalog is completely pageable");
        JSONObject result=new JSONObject().put("fixtureCounts",imported).put("catalog",run("{\"command\":\"catalog\"}")).put("records",run("{\"command\":\"records\"}"));File folder=getTargetContext().getExternalFilesDir("qa");if(folder==null)throw new IOException("External QA folder unavailable");folder.mkdirs();try(OutputStream out=new FileOutputStream(new File(folder,"wiki-browse-fixture-results.json"))){out.write(result.toString(2).getBytes(StandardCharsets.UTF_8));}db.close();db=null;
    }
    @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");synthetic();fixture();ok=true;out.putString("stream","PASS WikiBrowseToolsTest: "+passed+" checks\n");}catch(Throwable error){out.putString("stream","FAIL WikiBrowseToolsTest after "+passed+": "+android.util.Log.getStackTraceString(error));}finally{if(db!=null&&db.isOpen())db.close();}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
