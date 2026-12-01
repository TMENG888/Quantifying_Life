package com.insight.quantlife;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Small, durable topic vectors. Text, credentials and vectors never enter status responses. */
public final class WikiEmbedding {
    // Actual request activity only; process death clears this without orphaning persisted jobs.
    private static final class Flight {final String config,descriptor;Flight(String config,JSONObject descriptor){this.config=config;this.descriptor=descriptor.toString();}}
    private static volatile Flight flight;

    public static final String MODEL="qwen3.7-text-embedding-flash";
    public static final int DIMENSIONS=512;
    private static final String DEFAULT_BASE="https://dashscope.aliyuncs.com/compatible-mode/v1";
    private static final int BATCH=4, TEXT_LIMIT=8000;
    private static final ScheduledExecutorService DEADLINES=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"wiki-embedding-deadline");t.setDaemon(true);return t;});
    public interface Transport { JSONObject ask(JSONObject profile,JSONObject body)throws Exception; }
    private WikiEmbedding(){}

    public static JSONObject configure(JSONObject old,JSONObject incoming)throws Exception {
        JSONObject out=old==null?new JSONObject():new JSONObject(old.toString());
        if(incoming.has("apiKey")){String k=incoming.optString("apiKey").trim();if(!k.isEmpty())out.put("apiKey",k);}
        if(incoming.optBoolean("clearKey"))out.remove("apiKey");
        String key=out.optString("apiKey");if(key.length()>1024||key.matches("(?s).*[\\r\\n].*"))throw new Exception("向量模型 Key 格式无效");
        if(incoming.has("baseUrl")){String base=incoming.optString("baseUrl").trim().replaceAll("/+$","");if(base.isEmpty())out.remove("baseUrl");else out.put("baseUrl",validateBase(base));}
        if(incoming.has("enabled"))out.put("enabled",incoming.getBoolean("enabled"));
        return out.put("model",MODEL).put("dimensions",DIMENSIONS).put("updatedAt",System.currentTimeMillis());
    }

    /** Resolve a key only from the dedicated settings or an explicitly Aliyun endpoint. */
    public static JSONObject profile(JSONObject settings)throws Exception {
        JSONObject own=settings.optJSONObject("wikiEmbedding");if(own==null)own=new JSONObject();
        String key=own.optString("apiKey"),base=own.optString("baseUrl"),source="专用配置";
        if(key.isEmpty()){
            JSONObject image=settings.optJSONObject("imageGeneration");
            if(image!=null&&!image.optString("apiKey").isEmpty()){
                key=image.optString("apiKey");source="复用阿里云生图 Key";
                String workspace=image.optString("workspaceId");
                if(base.isEmpty()&&!workspace.isEmpty()&&workspace.matches("[a-zA-Z0-9_-]{1,100}"))base="https://"+workspace+".cn-beijing.maas.aliyuncs.com/compatible-mode/v1";
            }else{
                JSONObject profiles=settings.optJSONObject("profiles");List<String> names=new ArrayList<>();
                if(profiles!=null){java.util.Iterator<String> it=profiles.keys();while(it.hasNext())names.add(it.next());Collections.sort(names);String active=settings.optString("activeProfile");if(names.remove(active))names.add(0,active);}
                for(String name:names){JSONObject p=profiles.optJSONObject(name);if(p==null||p.optString("apiKey").isEmpty())continue;String candidate=p.optString("baseUrl").replaceAll("/+$","");try{validateBase(candidate);}catch(Exception notAliyun){continue;}key=p.optString("apiKey");source="复用阿里云模型 Key";if(base.isEmpty())base=candidate;break;}
            }
        }
        if(base.isEmpty())base=DEFAULT_BASE;validateBase(base);
        return new JSONObject().put("enabled",own.optBoolean("enabled",true)).put("baseUrl",base).put("apiKey",key).put("model",MODEL).put("dimensions",DIMENSIONS).put("keySource",key.isEmpty()?"待配置阿里云 Key":source);
    }
    public static JSONObject publicConfig(JSONObject settings)throws Exception {
        JSONObject p=profile(settings);p.put("keyConfigured",!p.optString("apiKey").isEmpty());p.remove("apiKey");return p;
    }
    public static String validateBase(String base)throws Exception {
        URL u=new URL(base);String host=u.getHost().toLowerCase(Locale.ROOT);
        boolean hostOk=host.equals("dashscope.aliyuncs.com")||host.equals("cn-beijing.maas.qianwenaiapi.com")||host.matches("[a-z0-9_-]+\\.cn-beijing\\.maas\\.aliyuncs\\.com");
        if(!u.getProtocol().equals("https")||!hostOk||u.getUserInfo()!=null||u.getQuery()!=null||u.getRef()!=null||(u.getPort()!=-1&&u.getPort()!=443)||!u.getPath().equals("/compatible-mode/v1"))throw new Exception("请填写阿里云北京地域的 HTTPS OpenAI 兼容基础地址（以 /compatible-mode/v1 结尾）");
        return base;
    }
    private static String digest(String s)throws Exception {byte[] bytes=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));StringBuilder b=new StringBuilder();for(byte x:bytes)b.append(String.format(Locale.ROOT,"%02x",x&255));return b.toString();}
    private static String configKey(JSONObject p)throws Exception{return digest(p.optString("baseUrl")+"|"+MODEL+"|"+DIMENSIONS+"|"+p.optString("apiKey")+"|"+p.optBoolean("enabled"));}

    public static void create(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS wiki_embeddings(id TEXT PRIMARY KEY,page_version INTEGER NOT NULL,config_key TEXT NOT NULL,text_key TEXT NOT NULL,status TEXT NOT NULL,next_attempt INTEGER NOT NULL,updated_at INTEGER NOT NULL,vector BLOB,payload TEXT NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS wiki_embedding_due ON wiki_embeddings(status,next_attempt)");
        db.execSQL("CREATE TABLE IF NOT EXISTS wiki_embedding_dirty(id TEXT PRIMARY KEY)");
        db.execSQL("CREATE TABLE IF NOT EXISTS wiki_embedding_meta(id TEXT PRIMARY KEY,value TEXT NOT NULL)");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS wiki_embedding_insert AFTER INSERT ON wiki_pages BEGIN INSERT OR IGNORE INTO wiki_embedding_dirty(id) VALUES(NEW.id); UPDATE wiki_embeddings SET vector=NULL,status='pending',next_attempt=0 WHERE id=NEW.id; END");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS wiki_embedding_update AFTER UPDATE OF payload ON wiki_pages BEGIN INSERT OR IGNORE INTO wiki_embedding_dirty(id) VALUES(NEW.id); UPDATE wiki_embeddings SET vector=NULL,status='pending',next_attempt=0 WHERE id=NEW.id; END");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS wiki_embedding_delete AFTER DELETE ON wiki_pages BEGIN DELETE FROM wiki_embeddings WHERE id=OLD.id; DELETE FROM wiki_embedding_dirty WHERE id=OLD.id; END");
    }
    private static String meta(SQLiteDatabase db,String id){try(Cursor c=db.rawQuery("SELECT value FROM wiki_embedding_meta WHERE id=?",new String[]{id})){return c.moveToFirst()?c.getString(0):"";}}
    private static void meta(SQLiteDatabase db,String id,String value){ContentValues v=new ContentValues();v.put("id",id);v.put("value",value);db.insertWithOnConflict("wiki_embedding_meta",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
    private static JSONObject page(SQLiteDatabase db,String id)throws Exception{return WikiInsightStore.row(db,"wiki_pages",id);}
    private static String text(JSONObject p){StringBuilder b=new StringBuilder(p.optString("topic"));b.append('\n').append(p.optString("summary"));JSONArray aliases=p.optJSONArray("aliases");if(aliases!=null)b.append('\n').append(aliases);JSONArray cs=p.optJSONArray("concepts");if(cs!=null)for(int i=0;i<cs.length();i++){JSONObject c=cs.optJSONObject(i);if(c!=null)b.append('\n').append(c.optString("title")).append(": ").append(c.optString("description"));}int end=Math.min(TEXT_LIMIT,b.length());if(end<b.length()&&end>0&&Character.isHighSurrogate(b.charAt(end-1)))end--;return b.substring(0,end);}
    /** Cheap configuration invalidation; page text reconciliation is bounded and performed only by step(). */
    public static void sync(SQLiteDatabase db,JSONObject settings)throws Exception {
        create(db);String key=configKey(profile(settings));if(key.equals(meta(db,"config")))return;
        db.beginTransaction();try{meta(db,"config",key);db.execSQL("UPDATE wiki_embeddings SET vector=NULL,status='pending',next_attempt=0");db.execSQL("INSERT OR IGNORE INTO wiki_embedding_dirty(id) SELECT id FROM wiki_pages");try(Cursor c=db.rawQuery("SELECT id FROM wiki_embeddings",null)){while(c.moveToNext())WikiDiscovery.invalidate(db,c.getString(0));}db.setTransactionSuccessful();}finally{db.endTransaction();}
    }
    private static void reconcile(SQLiteDatabase db,JSONObject p)throws Exception {
        WikiWorkPolicy.checkpoint();String config=configKey(p);List<String> ids=new ArrayList<>();try(Cursor c=db.rawQuery("SELECT id FROM wiki_embedding_dirty ORDER BY rowid LIMIT 12",null)){while(c.moveToNext())ids.add(c.getString(0));}
        for(String id:ids){WikiWorkPolicy.checkpoint();JSONObject page=page(db,id);if(page==null){db.delete("wiki_embedding_dirty","id=?",new String[]{id});continue;}
            if(page.optBoolean("partial")||page.optInt("compilerVersion")!=2) {db.delete("wiki_embeddings","id=?",new String[]{id});db.delete("wiki_embedding_dirty","id=?",new String[]{id});continue;}
            String tk=digest(text(page));boolean current=false;try(Cursor c=db.rawQuery("SELECT page_version,config_key,text_key FROM wiki_embeddings WHERE id=?",new String[]{id})){current=c.moveToFirst()&&c.getLong(0)==page.optLong("updatedAt")&&c.getString(1).equals(config)&&c.getString(2).equals(tk);}
            if(!current){JSONObject j=new JSONObject().put("id",id).put("title",page.optString("topic")).put("failures",0).put("lastError","").put("lastAttempt",0).put("lastFailure",0);put(db,id,page.optLong("updatedAt"),config,tk,"pending",0,null,j);WikiDiscovery.invalidate(db,id);}
            db.delete("wiki_embedding_dirty","id=?",new String[]{id});
        }
    }
    private static void put(SQLiteDatabase db,String id,long version,String config,String textKey,String status,long next,byte[] vector,JSONObject payload)throws Exception {
        ContentValues v=new ContentValues();v.put("id",id);v.put("page_version",version);v.put("config_key",config);v.put("text_key",textKey);v.put("status",status);v.put("next_attempt",next);v.put("updated_at",System.currentTimeMillis());if(vector==null)v.putNull("vector");else v.put("vector",vector);v.put("payload",payload.toString());if(db.insertWithOnConflict("wiki_embeddings",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new Exception("向量索引保存失败");
    }
    public static float[] vector(SQLiteDatabase db,String id)throws Exception {
        try(Cursor c=db.rawQuery("SELECT e.page_version,e.vector,p.payload FROM wiki_embeddings e JOIN wiki_pages p ON p.id=e.id WHERE e.id=? AND e.status='completed' AND e.config_key=(SELECT value FROM wiki_embedding_meta WHERE id='config') AND e.id NOT IN (SELECT id FROM wiki_embedding_dirty)",new String[]{id})){
            if(!c.moveToFirst()||c.isNull(1)||new JSONObject(c.getString(2)).optLong("updatedAt")!=c.getLong(0))return null;byte[] blob=c.getBlob(1);if(blob.length!=DIMENSIONS*4)return null;float[] v=new float[DIMENSIONS];ByteBuffer b=ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN);for(int i=0;i<v.length;i++){v[i]=b.getFloat();if(!Float.isFinite(v[i]))return null;}return v;
        }
    }
    public static boolean step(SQLiteDatabase db,Context c)throws Exception{return step(db,ModelRequests.settings(c),WikiEmbedding::request);}
    public static boolean step(SQLiteDatabase db,JSONObject settings,Transport transport)throws Exception {
        sync(db,settings);JSONObject p=profile(settings);if(!p.optBoolean("enabled")||p.optString("apiKey").isEmpty())return false;reconcile(db,p);WikiWorkPolicy.checkpoint();String config=configKey(p);
        JSONArray jobs=new JSONArray(),input=new JSONArray();
        try(Cursor c=db.rawQuery("SELECT id,page_version,text_key,payload FROM wiki_embeddings WHERE status IN ('pending','retry') AND config_key=? AND next_attempt<=? ORDER BY next_attempt,updated_at,id LIMIT 16",new String[]{config,Long.toString(System.currentTimeMillis())})){
            while(c.moveToNext()&&jobs.length()<BATCH){WikiWorkPolicy.checkpoint();JSONObject page=page(db,c.getString(0));if(page==null||page.optLong("updatedAt")!=c.getLong(1)||!WikiReadStore.fresh(db,page)){db.execSQL("UPDATE wiki_embeddings SET next_attempt=? WHERE id=?",new Object[]{System.currentTimeMillis()+60000,c.getString(0)});continue;}JSONObject j=new JSONObject(c.getString(3));j.put("version",c.getLong(1)).put("textKey",c.getString(2)).put("lastAttempt",System.currentTimeMillis());jobs.put(j);input.put(text(page));}
        }
        if(jobs.length()==0)return false;
        JSONObject body=new JSONObject().put("model",MODEL).put("input",input).put("dimensions",DIMENSIONS).put("encoding_format","float");
        try{
            WikiWorkPolicy.checkpoint();long started=System.currentTimeMillis();flight=new Flight(config,new JSONObject().put("title",jobs.getJSONObject(0).optString("title","知识主题")+(jobs.length()>1?" 等 "+jobs.length()+" 个主题":"")).put("stage","建立语义索引").put("startedAt",started).put("updatedAt",started).put("items",jobs.length()));JSONObject response=transport.ask(p,body);float[][] vectors=parse(response,jobs.length());
            db.beginTransaction();try{for(int i=0;i<jobs.length();i++){JSONObject j=jobs.getJSONObject(i);String id=j.getString("id");JSONObject page=page(db,id);if(page==null||page.optLong("updatedAt")!=j.getLong("version")||!digest(text(page)).equals(j.getString("textKey"))||!config.equals(meta(db,"config")))continue;ByteBuffer b=ByteBuffer.allocate(DIMENSIONS*4).order(ByteOrder.LITTLE_ENDIAN);for(float v:vectors[i])b.putFloat(v);j.put("failures",0).put("lastError","").put("errorCode","");put(db,id,j.getLong("version"),config,j.getString("textKey"),"completed",0,b.array(),j);WikiDiscovery.invalidate(db,id);}db.setTransactionSuccessful();}finally{db.endTransaction();}
        }catch(InterruptedException cancelled){throw cancelled;}catch(Exception error){
            for(int i=0;i<jobs.length();i++){JSONObject j=jobs.getJSONObject(i);JSONObject page=page(db,j.getString("id"));if(page==null||page.optLong("updatedAt")!=j.optLong("version")||!config.equals(meta(db,"config")))continue;int n=j.optInt("failures")+1;String code=WikiFailure.code(error);boolean retryable=WikiFailure.retryable(code),stopped=!retryable||n>=3;j.put("failures",n).put("lastFailure",System.currentTimeMillis()).put("lastError",WikiFailure.message(code)).put("errorCode",code).put("retryable",retryable);long retry=stopped?0:System.currentTimeMillis()+30000L*(1L<<Math.min(7,n-1));put(db,j.getString("id"),j.getLong("version"),config,j.getString("textKey"),stopped?"failed":"retry",retry,null,j);}
        }finally{flight=null;}
        return true;
    }
    public static float[][] parse(JSONObject response,int expected)throws Exception {
        JSONArray rows=response.getJSONArray("data");if(rows.length()!=expected)throw new WikiFailure("SCHEMA_INVALID");float[][] out=new float[expected][];
        for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);int index=row.getInt("index");if(index<0||index>=expected||out[index]!=null)throw new WikiFailure("SCHEMA_INVALID");JSONArray values=row.getJSONArray("embedding");if(values.length()!=DIMENSIONS)throw new WikiFailure("SCHEMA_INVALID");double norm=0;double[] raw=new double[DIMENSIONS];for(int j=0;j<raw.length;j++){Object val=values.get(j);if(!(val instanceof Number))throw new WikiFailure("SCHEMA_INVALID");raw[j]=((Number)val).doubleValue();if(!Double.isFinite(raw[j])||Math.abs(raw[j])>1e10)throw new WikiFailure("SCHEMA_INVALID");norm+=raw[j]*raw[j];}if(!Double.isFinite(norm)||norm<1e-30)throw new WikiFailure("SCHEMA_INVALID");norm=Math.sqrt(norm);float[] v=new float[DIMENSIONS];for(int j=0;j<v.length;j++)v[j]=(float)(raw[j]/norm);out[index]=v;}
        return out;
    }
    private static JSONObject request(JSONObject profile,JSONObject body)throws Exception {
        return request(profile,body,45);
    }
    private static JSONObject request(JSONObject profile,JSONObject body,int seconds)throws Exception {
        URL url=new URL(validateBase(profile.getString("baseUrl"))+"/embeddings");HttpURLConnection conn=(HttpURLConnection)url.openConnection();conn.setConnectTimeout(Math.min(10000,seconds*1000));conn.setReadTimeout(Math.min(25000,seconds*1000));conn.setInstanceFollowRedirects(false);conn.setRequestMethod("POST");conn.setDoOutput(true);conn.setRequestProperty("Authorization","Bearer "+profile.getString("apiKey"));conn.setRequestProperty("Content-Type","application/json; charset=utf-8");byte[] payload=body.toString().getBytes(StandardCharsets.UTF_8);conn.setFixedLengthStreamingMode(payload.length);ScheduledFuture<?> deadline=DEADLINES.schedule(conn::disconnect,seconds,TimeUnit.SECONDS);
        try{try(OutputStream out=conn.getOutputStream()){out.write(payload);}int code=conn.getResponseCode();if(code<200||code>=300)throw new WikiFailure(code==401||code==403?"AUTH":code==402?"QUOTA":code==429?"RATE_LIMIT":code==400||code==404||code==422?"CONFIG":"PROVIDER");try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] block=new byte[8192];int n;while((n=in.read(block))!=-1){if(out.size()+n>1024*1024)throw new Exception("向量返回过大");out.write(block,0,n);}return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));}}finally{deadline.cancel(false);conn.disconnect();}
    }
    /** Foreground query only. It never syncs, repairs, or rebuilds the library index. */
    public static float[] query(JSONObject settings,String question)throws Exception{return query(settings,question,(p,b)->request(p,b,6));}
    public static float[] query(JSONObject settings,String question,Transport transport)throws Exception {
        JSONObject p=profile(settings);if(!p.optBoolean("enabled")||p.optString("apiKey").isEmpty())throw new Exception("语义检索未配置");String text=question.trim();if(text.isEmpty())throw new Exception("检索问题为空");int end=Math.min(text.length(),2000);if(end<text.length()&&end>0&&Character.isHighSurrogate(text.charAt(end-1)))end--;text=text.substring(0,end);
        return parse(transport.ask(p,new JSONObject().put("model",MODEL).put("input",new JSONArray().put(text)).put("dimensions",DIMENSIONS).put("encoding_format","float")),1)[0];
    }
    public static boolean hasVectors(SQLiteDatabase db,JSONObject settings)throws Exception {
        JSONObject p=profile(settings);if(!p.optBoolean("enabled")||p.optString("apiKey").isEmpty())return false;
        try(Cursor c=db.rawQuery("SELECT 1 FROM wiki_embeddings e JOIN wiki_page_index p ON p.id=e.id WHERE e.status='completed' AND e.config_key=? AND e.vector IS NOT NULL AND p.stale=0 AND p.partial=0 AND p.version=e.page_version AND e.id NOT IN(SELECT id FROM wiki_embedding_dirty) LIMIT 1",new String[]{configKey(p)})){return c.moveToFirst();}
    }
    public static JSONArray nearest(SQLiteDatabase db,JSONObject settings,float[] query,int limit)throws Exception {
        List<JSONObject> found=new ArrayList<>();if(query==null||query.length!=DIMENSIONS)return new JSONArray();String key=configKey(profile(settings));
        try(Cursor c=db.rawQuery("SELECT e.id,e.vector FROM wiki_embeddings e JOIN wiki_page_index p ON p.id=e.id WHERE e.status='completed' AND e.config_key=? AND e.vector IS NOT NULL AND p.stale=0 AND p.partial=0 AND p.version=e.page_version AND e.id NOT IN(SELECT id FROM wiki_embedding_dirty)",new String[]{key})){while(c.moveToNext()){byte[] blob=c.getBlob(1);if(blob.length!=DIMENSIONS*4)continue;ByteBuffer b=ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN);double dot=0;boolean valid=true;for(int i=0;i<query.length;i++){float v=b.getFloat();if(!Float.isFinite(v)||!Float.isFinite(query[i])){valid=false;break;}dot+=v*query[i];}if(valid&&dot>=0.42)found.add(new JSONObject().put("id",c.getString(0)).put("score",Math.min(1,dot)));}}
        found.sort((a,b)->Double.compare(b.optDouble("score"),a.optDouble("score")));JSONArray out=new JSONArray();for(int i=0;i<Math.min(Math.max(1,Math.min(12,limit)),found.size());i++)out.put(found.get(i));return out;
    }
    public static long delay(SQLiteDatabase db,Context context)throws Exception {
        JSONObject p=profile(ModelRequests.settings(context));if(!p.optBoolean("enabled")||p.optString("apiKey").isEmpty())return -1;
        if(!configKey(p).equals(meta(db,"config")))return 1000;try(Cursor c=db.rawQuery("SELECT 1 FROM wiki_embedding_dirty LIMIT 1",null)){if(c.moveToFirst())return 1000;}try(Cursor c=db.rawQuery("SELECT MIN(next_attempt) FROM wiki_embeddings WHERE status IN ('pending','retry')",null)){return c.moveToFirst()&&!c.isNull(0)?Math.max(1000,c.getLong(0)-System.currentTimeMillis()):-1;}
    }
    public static JSONObject status(SQLiteDatabase db,Context c)throws Exception{return status(db,ModelRequests.settings(c));}
    public static JSONObject status(SQLiteDatabase db,JSONObject settings)throws Exception {
        JSONObject out=publicConfig(settings),counts=new JSONObject().put("pending",0).put("retry",0).put("failed",0).put("completed",0);JSONArray items=new JSONArray();try(Cursor c=db.rawQuery("SELECT status,COUNT(*) FROM wiki_embeddings GROUP BY status",null)){while(c.moveToNext())counts.put(c.getString(0),c.getInt(1));}int dirty;try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM wiki_embedding_dirty",null)){c.moveToFirst();dirty=c.getInt(0);}try(Cursor c=db.rawQuery("SELECT payload,status,next_attempt FROM wiki_embeddings WHERE status IN ('retry','failed') ORDER BY updated_at DESC LIMIT 10",null)){while(c.moveToNext()){JSONObject j=new JSONObject(c.getString(0));j.remove("textKey");j.put("status",c.getString(1)).put("nextAttempt",c.getLong(2));items.put(j);}}
        String message=!out.optBoolean("enabled")?"向量检索已暂停":!out.optBoolean("keyConfigured")?"待配置阿里云 Embedding Key；关键词和来源关联仍可使用":counts.optInt("failed")>0?"部分向量生成失败，可重试":counts.optInt("retry")>0?"向量索引等待重试":dirty+counts.optInt("pending")>0?"正在分批建立语义索引":"语义索引已更新";
        out.put("configurationCurrent",configKey(profile(settings)).equals(meta(db,"config")));Flight active=flight;out.put("current",active!=null&&active.config.equals(configKey(profile(settings)))?new JSONObject(active.descriptor):JSONObject.NULL);return out.put("counts",counts).put("dirty",dirty).put("items",items).put("message",message).put("error",items.length()>0?items.getJSONObject(0).optString("lastError"):"");
    }
    public static void retry(SQLiteDatabase db,String id)throws Exception {List<JSONObject> rows=new ArrayList<>();try(Cursor c=db.rawQuery("SELECT payload FROM wiki_embeddings WHERE status IN ('failed','retry')"+(id==null||id.isEmpty()?"":" AND id=?"),id==null||id.isEmpty()?null:new String[]{id})){while(c.moveToNext())rows.add(new JSONObject(c.getString(0)));}for(JSONObject row:rows){row.put("failures",0);ContentValues values=new ContentValues();values.put("next_attempt",0);values.put("status","pending");values.put("payload",row.toString());values.put("updated_at",System.currentTimeMillis());db.update("wiki_embeddings",values,"id=?",new String[]{row.getString("id")});}}
}
