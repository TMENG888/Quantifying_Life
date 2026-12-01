package com.insight.quantlife;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONObject;

/** Idempotent upgrade/backup compatibility. Never rewrite document content or its CAS version. */
public final class RecordCollections {
    public static JSONObject normalize(JSONObject r)throws Exception{
        if("creation".equals(r.optString("type"))){
            r.put("type","learning").put("recordCollection","learning");
            if(r.optString("contentType").isEmpty())r.put("contentType","article");
        }else if("learning".equals(r.optString("type"))&&r.optString("recordCollection").isEmpty())r.put("recordCollection","notes");
        if("learning".equals(r.optString("type"))&&!r.optString("recordCollection").matches("notes|learning"))throw new Exception("记录栏目无效");
        return r;
    }
    public static boolean learning(JSONObject r){return "learning".equals(r.optString("type"))&&"learning".equals(r.optString("recordCollection"));}
    public static void migrate(SQLiteDatabase db)throws Exception{
        db.beginTransaction();try{
            try(Cursor c=db.rawQuery("SELECT id,payload FROM records WHERE type IN ('learning','creation')",null)){
                while(c.moveToNext()){
                    String before=c.getString(1);JSONObject r=normalize(new JSONObject(before));
                    if(before.equals(r.toString()))continue;
                    ContentValues v=new ContentValues();v.put("type",r.getString("type"));v.put("payload",r.toString());
                    if(db.update("records",v,"id=?",new String[]{c.getString(0)})!=1)throw new Exception("记录栏目迁移失败");
                }
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    private RecordCollections(){}
}
