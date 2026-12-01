package com.insight.quantlife;
import android.database.Cursor;import android.database.sqlite.SQLiteDatabase;import android.content.ContentValues;import org.json.*;import java.util.*;
/** A record's child conversation is independent of the main assistant and all other records. */
public final class ReaderChatStore {
 public static void create(SQLiteDatabase db){db.execSQL("CREATE TABLE IF NOT EXISTS reader_turns(id TEXT PRIMARY KEY,record TEXT NOT NULL,created INTEGER NOT NULL,payload TEXT NOT NULL)");db.execSQL("CREATE INDEX IF NOT EXISTS reader_turn_record ON reader_turns(record,created,id)");db.execSQL("CREATE TABLE IF NOT EXISTS reader_chat_ui(record TEXT PRIMARY KEY,draft TEXT NOT NULL DEFAULT '')");}
 private static String record(SQLiteDatabase db,String id)throws Exception{if(id==null||id.isEmpty()||id.length()>160)throw new Exception("记录编号无效");try(Cursor c=db.rawQuery("SELECT id FROM records WHERE id=?",new String[]{id})){if(!c.moveToFirst())throw new Exception("记录不存在，请先保存这篇记录");}return id;}
 private static JSONObject get(SQLiteDatabase db,String id,String record)throws Exception{try(Cursor c=db.rawQuery("SELECT payload FROM reader_turns WHERE id=? AND record=?",new String[]{id,record})){if(!c.moveToFirst())throw new Exception("解惑对话不存在");return new JSONObject(c.getString(0));}}
 private static void write(SQLiteDatabase db,JSONObject turn)throws Exception{ContentValues v=new ContentValues();v.put("id",turn.getString("id"));v.put("record",turn.getString("recordId"));v.put("created",turn.getLong("createdAt"));v.put("payload",turn.toString());if(db.insertWithOnConflict("reader_turns",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new Exception("解惑历史保存失败");}
 public static boolean running(JSONObject t){return t.optString("status").matches("pending|streaming");}
 public static JSONObject visible(JSONObject turn)throws Exception{JSONObject out=new JSONObject(turn.toString()),target=out.getJSONObject("target");if(target.optString("scope").equals("full")){target.put("characters",target.optString("text").length());target.remove("text");}target.remove("context");return out;}
 public static synchronized void recover(SQLiteDatabase db)throws Exception{try(Cursor c=db.rawQuery("SELECT payload FROM reader_turns",null)){while(c.moveToNext()){JSONObject t=new JSONObject(c.getString(0));if(running(t)&&!ReaderExplain.active(t.optString("requestId"))){t.put("status","interrupted").put("error","上次生成已中断，可重试继续");write(db,t);}}}}
 public static synchronized JSONObject list(SQLiteDatabase db,JSONObject p)throws Exception{
  String record=record(db,p.getString("recordId"));int limit=Math.max(1,Math.min(40,p.optInt("limit",30)));String before=p.optString("before"),where="record=?";ArrayList<String> args=new ArrayList<>();args.add(record);
  if(!before.isEmpty()){JSONObject anchor=get(db,before,record);where+=" AND (created<? OR (created=? AND id<?))";args.add(String.valueOf(anchor.getLong("createdAt")));args.add(String.valueOf(anchor.getLong("createdAt")));args.add(before);}
  ArrayList<JSONObject> rows=new ArrayList<>();try(Cursor c=db.rawQuery("SELECT payload FROM reader_turns WHERE "+where+" ORDER BY created DESC,id DESC LIMIT "+(limit+1),args.toArray(new String[0]))){while(c.moveToNext())rows.add(visible(new JSONObject(c.getString(0))));}
  boolean more=rows.size()>limit;if(more)rows.remove(rows.size()-1);Collections.reverse(rows);JSONArray turns=new JSONArray();for(JSONObject row:rows)turns.put(row);String draft="";try(Cursor c=db.rawQuery("SELECT draft FROM reader_chat_ui WHERE record=?",new String[]{record})){if(c.moveToFirst())draft=c.getString(0);}
  return new JSONObject().put("recordId",record).put("turns",turns).put("hasMore",more).put("before",rows.isEmpty()?"":rows.get(0).getString("id")).put("draft",draft);
 }
 public static synchronized boolean draft(SQLiteDatabase db,JSONObject p)throws Exception{String id=record(db,p.getString("recordId")),draft=p.optString("draft");if(draft.length()>2000)throw new Exception("问题最多2000字");ContentValues v=new ContentValues();v.put("record",id);v.put("draft",draft);if(db.insertWithOnConflict("reader_chat_ui",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new Exception("问题草稿保存失败");return true;}
 public static synchronized JSONObject begin(SQLiteDatabase db,JSONObject p)throws Exception{
  String id=record(db,p.getString("recordId")),request=p.getString("requestId");if(!request.matches("[a-zA-Z0-9_-]{8,100}"))throw new Exception("解惑请求编号无效");
  try(Cursor c=db.rawQuery("SELECT payload FROM reader_turns WHERE record=?",new String[]{id})){while(c.moveToNext())if(running(new JSONObject(c.getString(0))))throw new Exception("这篇记录还有回答正在生成，请先停止或等待完成");}
  JSONObject turn;String retry=p.optString("retryTurnId");if(!retry.isEmpty()){turn=get(db,retry,id);if(!turn.optString("status").matches("failed|stopped|interrupted"))throw new Exception("这条回答不需要重试");}
  else{try(Cursor existing=db.rawQuery("SELECT id FROM reader_turns WHERE id=?",new String[]{request})){if(existing.moveToFirst())throw new Exception("请勿重复提交同一解惑请求");}ReaderExplain.body(p);JSONObject target=new JSONObject();for(String k:new String[]{"scope","title","text","context"})target.put(k,p.optString(k,k.equals("scope")?"selection":""));turn=new JSONObject().put("id",request).put("recordId",id).put("createdAt",System.currentTimeMillis()).put("question",p.getString("question")).put("target",target);}
  turn.put("requestId",request).put("attemptAt",System.currentTimeMillis()).put("status","pending").put("result",new JSONObject().put("text","")).put("seq",0).put("error","");db.beginTransaction();try{write(db,turn);draft(db,new JSONObject().put("recordId",id).put("draft",""));db.setTransactionSuccessful();}finally{db.endTransaction();}return turn;
 }
 public static synchronized JSONObject checkpoint(SQLiteDatabase db,JSONObject turn,JSONObject result,String status,String error,long seq)throws Exception{
  String id=turn.getString("id"),record=turn.getString("recordId");JSONObject latest;try{latest=get(db,id,record);}catch(Exception missing){return null;}
  if(!latest.optString("requestId").equals(turn.getString("requestId")))return visible(latest);
  latest.put("result",result).put("status",status).put("seq",seq).put("error",error==null?"":error);write(db,latest);return visible(latest);
 }
 public static synchronized JSONArray history(SQLiteDatabase db,String record,String exclude)throws Exception{
  ArrayList<JSONObject> rows=new ArrayList<>();int size=0;
  try(Cursor c=db.rawQuery("SELECT payload FROM reader_turns WHERE record=? AND id<>? ORDER BY created DESC,id DESC LIMIT 40",new String[]{record,exclude})){while(c.moveToNext()){JSONObject t=new JSONObject(c.getString(0));if(!t.optString("status").equals("complete"))continue;String question=t.getString("question"),answer=t.getJSONObject("result").optString("text");JSONObject target=t.getJSONObject("target");if(target.optString("scope").equals("selection"))question="当时选文："+target.optString("text")+"\n问题："+question;
    if(answer.isEmpty())continue;if(size+question.length()+answer.length()>120000)break;size+=question.length()+answer.length();rows.add(new JSONObject().put("role","assistant").put("text",answer));rows.add(new JSONObject().put("role","user").put("text",question));}}
  Collections.reverse(rows);JSONArray history=new JSONArray();for(JSONObject row:rows)history.put(row);return history;
 }
 public static JSONObject request(JSONObject turn,JSONArray history)throws Exception{JSONObject target=new JSONObject(turn.getJSONObject("target").toString());return target.put("recordId",turn.getString("recordId")).put("requestId",turn.getString("requestId")).put("question",turn.getString("question")).put("history",history);}
 public static synchronized String requestId(SQLiteDatabase db,JSONObject p)throws Exception{String record=record(db,p.getString("recordId"));return get(db,p.getString("turnId"),record).getString("requestId");}
 public static void delete(SQLiteDatabase db,String record){db.delete("reader_turns","record=?",new String[]{record});db.delete("reader_chat_ui","record=?",new String[]{record});}
}
