package com.insight.quantlife;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Locale;

/** Compact list index. Body payloads remain authoritative and never enter list/save flows. */
public final class RecordIndex {
    private RecordIndex(){}
    public static void migrate(SQLiteDatabase db)throws Exception{
        db.execSQL("CREATE TABLE IF NOT EXISTS record_data_migrations(id TEXT PRIMARY KEY)");
        try(Cursor c=db.rawQuery("SELECT id FROM record_data_migrations WHERE id='collections-and-work-v1'",null)){if(c.moveToFirst())return;}
        db.beginTransaction();try{
            WorkLogMigration.run(db);RecordCollections.migrate(db);
            db.execSQL("INSERT OR IGNORE INTO record_data_migrations(id) VALUES('collections-and-work-v1')");
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    public static void create(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS record_list_index(id TEXT PRIMARY KEY,summary TEXT NOT NULL,search_text TEXT NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS record_list_dirty(id TEXT PRIMARY KEY)");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS record_index_insert AFTER INSERT ON records BEGIN INSERT OR REPLACE INTO record_list_dirty(id) VALUES(NEW.id); END");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS record_index_update AFTER UPDATE OF payload ON records BEGIN INSERT OR REPLACE INTO record_list_dirty(id) VALUES(NEW.id); END");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS record_index_delete AFTER DELETE ON records BEGIN DELETE FROM record_list_index WHERE id=OLD.id; DELETE FROM record_list_dirty WHERE id=OLD.id; END");
        db.execSQL("INSERT OR IGNORE INTO record_list_dirty(id) SELECT r.id FROM records r LEFT JOIN record_list_index i ON i.id=r.id WHERE i.id IS NULL");
    }
    public static JSONObject summary(JSONObject r)throws Exception{
        JSONObject s=new JSONObject();
        for(String k:new String[]{"id","type","recordCollection","date","title","platform","contentType","url","tags","durationMinutes","createdAt","updatedAt","occurredAt","importedAt","source","status","attendance","workStart","workEnd","breaks","masteryLevel","evidenceType","evidenceNote","wikiTopics","wikiTopicVersion","wikiDomains","wikiDomainVersion","wikiClassificationVersion","studyTiming"})if(r.has(k))s.put(k,r.get(k));
        String note=r.optString("note");int end=Math.min(220,note.length());if(end>0&&Character.isHighSurrogate(note.charAt(end-1)))end--;
        s.put("note",note.substring(0,end)).put("bodyCharacters",note.length()).put("_summary",true).put("_wikiFingerprint",fingerprint(r));
        JSONObject cast=r.optJSONObject("meihuaSnapshot");if(cast!=null){JSONObject compact=new JSONObject();for(String k:new String[]{"question","time","method"})if(cast.has(k))compact.put(k,cast.get(k));s.put("meihuaSnapshot",compact);}
        return s;
    }
    private static String fingerprint(JSONObject r)throws Exception{
        JSONArray values=new JSONArray();for(String k:new String[]{"id","type","date","title","platform","contentType","tags","note","durationMinutes","workStart","workEnd","breaks","masteryLevel","evidenceType","evidenceNote","occurredAt","wikiTopics"})values.put(r.opt(k));
        String raw=values.toString().replace("\\/","/");int hash=(int)2166136261L;for(int i=0;i<raw.length();i++)hash=(hash^raw.charAt(i))*16777619;return Integer.toHexString(hash);
    }
    private static void sync(SQLiteDatabase db)throws Exception{
        db.beginTransaction();try{
            try(Cursor c=db.rawQuery("SELECT r.id,r.payload FROM records r INNER JOIN record_list_dirty d ON d.id=r.id",null)){
                while(c.moveToNext()){JSONObject r=new JSONObject(c.getString(1));ContentValues v=new ContentValues();v.put("id",c.getString(0));v.put("summary",summary(r).toString());v.put("search_text",(r.optString("title")+'\n'+r.optString("note")+'\n'+r.optString("platform")+'\n'+r.optString("date")+'\n'+r.optJSONArray("tags")).toLowerCase(Locale.ROOT));db.insertWithOnConflict("record_list_index",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
            }
            db.delete("record_list_dirty",null,null);db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    public static JSONArray list(SQLiteDatabase db)throws Exception{
        sync(db);JSONArray out=new JSONArray();try(Cursor c=db.rawQuery("SELECT i.summary FROM records r INNER JOIN record_list_index i ON i.id=r.id ORDER BY r.date DESC,r.rowid DESC",null)){while(c.moveToNext())out.put(new JSONObject(c.getString(0)));}return out;
    }
    public static JSONArray search(SQLiteDatabase db,String query)throws Exception{
        if(query.length()>300)throw new Exception("搜索文字过长");sync(db);JSONArray out=new JSONArray();try(Cursor c=db.rawQuery("SELECT id FROM record_list_index WHERE instr(search_text,?)>0",new String[]{query.trim().toLowerCase(Locale.ROOT)})){while(c.moveToNext())out.put(c.getString(0));}return out;
    }
    /** Mount selection reads only one page of summaries. Search remains over the indexed full text. */
    public static JSONObject page(SQLiteDatabase db,JSONObject p)throws Exception{
        String query=p.optString("query").trim().toLowerCase(Locale.ROOT);if(query.length()>300)throw new Exception("搜索文字过长");
        int limit=Math.max(1,Math.min(60,p.optInt("limit",30))),offset=Math.max(0,Math.min(10000000,p.optInt("offset",0)));
        sync(db);JSONArray items=new JSONArray();boolean more=false;
        String sql="SELECT i.summary FROM records r INNER JOIN record_list_index i ON i.id=r.id WHERE r.type IN ('learning','work_note','idea','experience')"+(query.isEmpty()?"":" AND instr(i.search_text,?)>0")+" ORDER BY r.date DESC,r.rowid DESC LIMIT "+(limit+1)+" OFFSET "+offset;
        try(Cursor c=db.rawQuery(sql,query.isEmpty()?null:new String[]{query})){while(c.moveToNext()){if(items.length()==limit){more=true;break;}items.put(new JSONObject(c.getString(0)));}}
        return new JSONObject().put("items",items).put("hasMore",more).put("nextOffset",offset+items.length());
    }
    public static void requireFull(JSONObject r)throws Exception{if(r.optBoolean("_summary"))throw new Exception("记录正文尚未加载，请重新打开记录，摘要不能覆盖正文");}
}
