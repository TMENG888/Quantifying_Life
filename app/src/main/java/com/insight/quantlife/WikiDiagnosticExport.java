package com.insight.quantlife;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.JsonWriter;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Read-only diagnostic snapshot. Only referenced records, never credentials, vectors or raw model responses. */
public final class WikiDiagnosticExport {
    private WikiDiagnosticExport(){}
    private static boolean table(SQLiteDatabase db,String name){try(Cursor c=db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?",new String[]{name})){return c.moveToFirst();}}
    private static JSONObject pick(JSONObject raw,String... fields)throws Exception{JSONObject out=new JSONObject();for(String key:fields)if(raw.has(key)){Object value=raw.get(key);if(!(value instanceof JSONObject)&&!(value instanceof JSONArray))out.put(key,value);}return out;}
    private static JSONArray objects(JSONArray source,String... fields)throws Exception{JSONArray out=new JSONArray();if(source!=null)for(int i=0;i<source.length();i++){JSONObject obj=source.optJSONObject(i);if(obj!=null)out.put(pick(obj,fields));}return out;}
    private static JSONArray strings(JSONArray source)throws Exception{JSONArray out=new JSONArray();if(source!=null)for(int i=0;i<source.length();i++)if(source.get(i) instanceof String)out.put(source.getString(i));return out;}
    private static JSONObject versions(JSONObject source)throws Exception{JSONObject out=new JSONObject();if(source!=null){Iterator<String> it=source.keys();while(it.hasNext()){String k=it.next();Object v=source.get(k);if(v instanceof Number)out.put(k,v);}}return out;}
    private static JSONObject fingerprints(JSONObject source)throws Exception{JSONObject out=new JSONObject();if(source!=null){Iterator<String> it=source.keys();while(it.hasNext()){String k=it.next();Object v=source.get(k);if(v instanceof String&&((String)v).matches("[a-fA-F0-9]{1,64}"))out.put(k,v);}}return out;}
    private static void refs(JSONArray a,Set<String> target)throws Exception{if(a!=null)for(int i=0;i<a.length();i++)if(a.get(i) instanceof String)target.add(a.getString(i));}
    private static void keys(JSONObject object,Set<String> target){if(object!=null){Iterator<String> it=object.keys();while(it.hasNext())target.add(it.next());}}
    private static JSONObject report(JSONObject raw,Set<String> pageIds,Set<String> recordIds)throws Exception{
        JSONObject out=pick(raw,"id","taskKey","signature","analyzerVersion","updatedAt","nativeAnalysis","nativeDiscoveryVersion","nativeRevision");
        out.put("pageIds",strings(raw.optJSONArray("pageIds"))).put("pageVersions",versions(raw.optJSONObject("pageVersions"))).put("sourceVersions",versions(raw.optJSONObject("sourceVersions")));
        refs(raw.optJSONArray("pageIds"),pageIds);keys(raw.optJSONObject("pageVersions"),pageIds);keys(raw.optJSONObject("sourceVersions"),recordIds);
        JSONObject coverage=raw.optJSONObject("coverage");if(coverage!=null)out.put("coverage",pick(coverage,"mode","totalSources","sampledSources","sampledCharacters","candidateSelection","note"));
        JSONArray fs=new JSONArray(),findings=raw.optJSONArray("findings");if(findings!=null)for(int i=0;i<findings.length();i++){
            JSONObject f=findings.getJSONObject(i),clean=pick(f,"id","kind","title","reason","question","nextStep");JSONArray sides=new JSONArray(),original=f.optJSONArray("sides");
            if(original!=null)for(int j=0;j<original.length();j++){JSONObject side=original.getJSONObject(j),s=pick(side,"pageId","claim");if(side.has("pageId"))pageIds.add(side.getString("pageId"));JSONArray evidence=objects(side.optJSONArray("evidence"),"recordId","quote");for(int k=0;k<evidence.length();k++)if(evidence.getJSONObject(k).has("recordId"))recordIds.add(evidence.getJSONObject(k).getString("recordId"));sides.put(s.put("evidence",evidence));}
            fs.put(clean.put("sides",sides));
        }
        return out.put("findings",fs);
    }
    private static JSONObject page(JSONObject raw,Set<String> records)throws Exception{
        JSONObject out=pick(raw,"id","topic","summary","updatedAt","compilerVersion","compiledFrom","partial","notesTruncated","readChunks","completedBatches");
        for(String key:new String[]{"aliases","sourceIds","indexSourceIds","searchKeywords"})out.put(key,strings(raw.optJSONArray(key)));
        out.put("sourceVersions",versions(raw.optJSONObject("sourceVersions"))).put("fingerprints",fingerprints(raw.optJSONObject("fingerprints")));
        refs(raw.optJSONArray("sourceIds"),records);refs(raw.optJSONArray("indexSourceIds"),records);keys(raw.optJSONObject("sourceVersions"),records);
        JSONArray concepts=new JSONArray(),cs=raw.optJSONArray("concepts");if(cs!=null)for(int i=0;i<cs.length();i++){JSONObject c=cs.getJSONObject(i);refs(c.optJSONArray("sourceIds"),records);concepts.put(pick(c,"title","description").put("sourceIds",strings(c.optJSONArray("sourceIds"))));}
        return out.put("concepts",concepts);
    }
    private static JSONObject record(JSONObject raw)throws Exception{
        JSONObject out=pick(raw,"id","type","recordCollection","title","note","date","createdAt","updatedAt","occurredAt","importedAt","platform","contentType","url","titleOrigin","masteryLevel","evidenceType","evidenceNote","wikiTopicVersion","wikiDomainVersion","wikiClassificationVersion");
        for(String key:new String[]{"tags","wikiTopics","wikiDomains"})out.put(key,strings(raw.optJSONArray(key)));
        if(raw.opt("source") instanceof String)out.put("source",raw.getString("source"));
        for(String key:new String[]{"feishuSource","feishuCopy","linkEvidence"}){JSONObject child=raw.optJSONObject(key);if(child!=null)out.put(key,pick(child,"documentId","url","title","status","readMethod","contentStatus","importedAt","documentCreatedDate","documentCreatedAt"));}
        JSONArray media=raw.optJSONArray("images");out.put("imageCount",media==null?0:media.length());return out;
    }
    private static JSONObject task(JSONObject raw)throws Exception{
        JSONObject out=pick(raw,"id","version","operation","title","stage","status","failures","retryCount","lastAttempt","lastFailure","nextAttempt","updatedAt","pageVersion","model");
        if(raw.has("pageIds"))out.put("pageIds",strings(raw.optJSONArray("pageIds")));
        String code=raw.optString("errorCode");if(!WikiFailure.known(code))code=WikiFailure.code(new Exception(raw.optString("lastError")));if(!raw.optString("lastError").isEmpty())out.put("lastError",WikiFailure.message(code)).put("errorCode",code).put("retryable",WikiFailure.retryable(code));
        return out;
    }
    private static void write(JsonWriter w,Object v)throws Exception{
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("知识诊断导出已中断");
        if(v==null||v==JSONObject.NULL)w.nullValue();else if(v instanceof JSONObject){w.beginObject();Iterator<String> it=((JSONObject)v).keys();while(it.hasNext()){String k=it.next();w.name(k);write(w,((JSONObject)v).get(k));}w.endObject();}else if(v instanceof JSONArray){w.beginArray();JSONArray a=(JSONArray)v;for(int i=0;i<a.length();i++)write(w,a.get(i));w.endArray();}else if(v instanceof Boolean)w.value((Boolean)v);else if(v instanceof Number)w.value((Number)v);else w.value(String.valueOf(v));
    }
    private static JSONObject guide()throws Exception{return new JSONObject()
        .put("purpose","用于核对知识发现是否有原文依据、是否过度推断；不是备份恢复文件，不自动上传。")
        .put("scope","导出全部当前发现、历史发现及用户审核；知识页和记录仅包含这些发现引用或关联的来源。与发现无关的记录不导出。")
        .put("sourceVersions","发现保存的历史来源版本；records是导出时仍存在的当前正文，可能已经修改，不能用当前正文冒充历史版本。")
        .put("coverage","保留原分析使用的抽样范围。知识缺口只表示当时提供材料中的证据缺口，不等于用户不知道或没有实践能力。")
        .put("missingReferences","已删除或无法找到的知识页与记录只列编号，不补造正文。")
        .put("images","图片只保留正文中的原有Markdown占位和图片数量，不导出图片文件或作图像内容推断。")
        .put("excluded",new JSONArray(Arrays.asList("API Key和模型配置","向量数值及向量配置缓存","原始模型响应与处理中提示词","聊天历史","定位与行为记录","不相关记录正文","图片文件")));}
    /** Caller owns DB/output. Streams one row at a time under a consistent read snapshot. */
    public static JSONObject write(SQLiteDatabase db,OutputStream output,String appVersion)throws Exception{return write(db,output,appVersion,new JSONObject());}
    public static JSONObject write(SQLiteDatabase db,OutputStream output,String appVersion,JSONObject metadata)throws Exception{
        if(db.inTransaction())throw new IllegalStateException("请在独立快照中导出知识诊断");
        db.beginTransactionNonExclusive();try{
            JsonWriter w=new JsonWriter(new BufferedWriter(new OutputStreamWriter(output,StandardCharsets.UTF_8),65536));w.setIndent("  ");Set<String> pageIds=new TreeSet<>(),recordIds=new TreeSet<>();JSONObject counts=new JSONObject();long findings=0;
            w.beginObject();w.name("format").value("zhishi-wiki-diagnostics");w.name("schemaVersion").value(1);w.name("appVersion").value(appVersion);w.name("exportedAt").value(System.currentTimeMillis());w.name("timeZone").value(TimeZone.getDefault().getID());w.name("runtime");write(w,pick(metadata,"discoveryEnabled","backgroundPaused"));w.name("fieldGuide");write(w,guide());
            w.name("wikiInsights");w.beginObject();
            String[] names={"reports","history"},tables={"wiki_insights","wiki_insight_history"};
            for(int t=0;t<tables.length;t++){long count=0;w.name(names[t]);w.beginArray();if(table(db,tables[t]))try(Cursor c=db.rawQuery("SELECT id,payload FROM "+tables[t]+" ORDER BY id",null)){while(c.moveToNext()){JSONObject cleaned=report(new JSONObject(c.getString(1)),pageIds,recordIds);if(t==1)cleaned.put("historyEntryId",c.getString(0));findings+=cleaned.getJSONArray("findings").length();write(w,cleaned);count++;}}w.endArray();counts.put(names[t],count);}
            long reviews=0;w.name("reviews");w.beginArray();if(table(db,"wiki_insight_reviews"))try(Cursor c=db.rawQuery("SELECT payload FROM wiki_insight_reviews ORDER BY id",null)){while(c.moveToNext()){write(w,pick(new JSONObject(c.getString(0)),"id","reportId","findingId","signature","state","note","updatedAt"));reviews++;}}w.endArray();w.endObject();counts.put("reviews",reviews).put("findings",findings);
            JSONArray missingPages=new JSONArray(),missingRecords=new JSONArray();long pages=0,records=0;w.name("wikiPages");w.beginArray();for(String id:pageIds){JSONObject p=null;if(table(db,"wiki_pages"))try(Cursor c=db.rawQuery("SELECT payload FROM wiki_pages WHERE id=?",new String[]{id})){if(c.moveToFirst())p=new JSONObject(c.getString(0));}if(p==null)missingPages.put(id);else{write(w,page(p,recordIds));pages++;}}w.endArray();
            w.name("records");w.beginArray();for(String id:recordIds){JSONObject r=null;if(table(db,"records"))try(Cursor c=db.rawQuery("SELECT payload FROM records WHERE id=?",new String[]{id})){if(c.moveToFirst())r=new JSONObject(c.getString(0));}if(r==null)missingRecords.put(id);else{write(w,record(r));records++;}}w.endArray();counts.put("pages",pages).put("records",records);
            w.name("missingReferences");write(w,new JSONObject().put("pageIds",missingPages).put("recordIds",missingRecords));counts.put("missingPages",missingPages.length()).put("missingRecords",missingRecords.length());
            w.name("tasks");w.beginObject();long tasks=0;String[] jobNames={"documents","discovery","embedding"},jobTables={"wiki_background_jobs","wiki_discovery_jobs","wiki_embeddings"};for(int t=0;t<jobTables.length;t++){w.name(jobNames[t]);w.beginArray();if(table(db,jobTables[t]))try(Cursor c=db.rawQuery("SELECT payload FROM "+jobTables[t]+" ORDER BY id",null)){while(c.moveToNext()){write(w,task(new JSONObject(c.getString(0))));tasks++;}}w.endArray();}w.endObject();counts.put("tasks",tasks);
            w.name("summary");write(w,counts);w.endObject();w.flush();db.setTransactionSuccessful();return counts;
        }finally{db.endTransaction();}
    }
}
