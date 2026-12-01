package com.insight.quantlife;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.content.ContentValues;
import org.json.*;

/** Local article-bound exams. Immutable source, rubric and submitted answers; optimistic writes. */
public final class StudyAssessmentStore {
 public static void create(SQLiteDatabase db){db.execSQL("CREATE TABLE IF NOT EXISTS study_exams(id TEXT PRIMARY KEY,record TEXT NOT NULL,created INTEGER NOT NULL,payload TEXT NOT NULL)");db.execSQL("CREATE INDEX IF NOT EXISTS study_exam_record ON study_exams(record,created,id)");}
 private static String id(String s)throws Exception{if(s==null||!s.matches("[a-zA-Z0-9_-]{8,160}"))throw new Exception("考核编号无效");return s;}
 private static JSONObject record(SQLiteDatabase db,String id)throws Exception{try(Cursor c=db.rawQuery("SELECT payload FROM records WHERE id=?",new String[]{id})){if(!c.moveToFirst())throw new Exception("原记录已删除，不能继续考核");JSONObject r=new JSONObject(c.getString(0));if(!"learning".equals(r.optString("type"))||!"learning".equals(r.optString("recordCollection")))throw new Exception("考核仅用于学习栏目中的文章");return r;}}
 private static JSONObject get(SQLiteDatabase db,String id,String record)throws Exception{try(Cursor c=db.rawQuery("SELECT payload FROM study_exams WHERE id=? AND record=?",new String[]{id,record})){if(!c.moveToFirst())throw new Exception("考核已删除或不存在");return new JSONObject(c.getString(0));}}
 private static void write(SQLiteDatabase db,JSONObject e)throws Exception{if(e.toString().length()>1400000)throw new Exception("考核内容过大，未保存");ContentValues v=new ContentValues();v.put("id",e.getString("id"));v.put("record",e.getString("recordId"));v.put("created",e.getLong("createdAt"));v.put("payload",e.toString());if(db.insertWithOnConflict("study_exams",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new Exception("考核保存失败，请检查存储空间");}
 private static JSONObject summary(JSONObject e)throws Exception{return new JSONObject().put("id",e.getString("id")).put("recordId",e.getString("recordId")).put("createdAt",e.getLong("createdAt")).put("status",e.getString("status")).put("title",e.getJSONObject("source").optString("title")).put("questionCount",e.optJSONObject("paper")==null?0:e.getJSONObject("paper").getJSONArray("questions").length()).put("revision",e.getInt("revision")).put("percent",e.optJSONArray("grades")!=null&&e.getJSONArray("grades").length()>0?e.getJSONArray("grades").getJSONObject(e.getJSONArray("grades").length()-1).optInt("percent"):JSONObject.NULL);}
 public static synchronized Object execute(SQLiteDatabase db,JSONObject p)throws Exception{
  String rid=p.getString("recordId");JSONObject r=record(db,rid);String command=p.optString("command","list");
  if(command.equals("list")){
   int offset=Math.max(0,Math.min(100000,p.optInt("offset",0)));JSONArray rows=new JSONArray();try(Cursor c=db.rawQuery("SELECT payload FROM study_exams WHERE record=? ORDER BY created DESC,id DESC LIMIT 21 OFFSET "+offset,new String[]{rid})){while(c.moveToNext())rows.put(summary(new JSONObject(c.getString(0))));}
   boolean more=rows.length()>20;if(more)rows.remove(20);return new JSONObject().put("items",rows).put("hasMore",more);
  }
  if(command.equals("create")){
   String eid=id(p.getString("id"));try(Cursor c=db.rawQuery("SELECT id FROM study_exams WHERE id=?",new String[]{eid})){if(c.moveToFirst())return get(db,eid,rid);}
   String note=r.optString("note");if(note.length()>160000)throw new Exception("正文过长，请按章节拆分后考核");
   JSONObject e=new JSONObject().put("id",eid).put("recordId",rid).put("createdAt",System.currentTimeMillis()).put("revision",1).put("status","generating").put("stage","generate").put("source",new JSONObject().put("title",r.optString("title")).put("note",note).put("version",r.optLong("updatedAt")).put("hasImages",note.contains("![")||r.optJSONArray("images")!=null&&r.getJSONArray("images").length()>0)).put("answers",new JSONObject()).put("grades",new JSONArray());
   if(p.has("parentId")){JSONObject parent=get(db,id(p.getString("parentId")),rid);e.put("parentId",parent.getString("id"));JSONArray previous=new JSONArray(),previousTypes=new JSONArray(),focus=new JSONArray();JSONObject paper=parent.optJSONObject("paper");if(paper!=null){JSONArray qs=paper.getJSONArray("questions");for(int i=0;i<qs.length();i++){previous.put(qs.getJSONObject(i).getString("prompt"));previousTypes.put(qs.getJSONObject(i).getString("type"));}JSONArray gs=parent.optJSONArray("grades");if(gs!=null&&gs.length()>0){JSONArray os=gs.getJSONObject(gs.length()-1).getJSONArray("objectives"),objectives=paper.getJSONArray("objectives");for(int i=0;i<os.length();i++)if(!os.getJSONObject(i).optString("status").equals("本次已答对"))for(int j=0;j<objectives.length();j++)if(os.getJSONObject(i).getString("id").equals(objectives.getJSONObject(j).getString("id")))focus.put(objectives.getJSONObject(j).getString("description"));}}e.put("focus",focus).put("previousQuestions",previous).put("previousTypes",previousTypes);}
   write(db,e);return e;
  }
  JSONObject old=get(db,id(p.getString("id")),rid);
  if(command.equals("get"))return old;
  if(p.optInt("expectedRevision",-1)!=old.getInt("revision"))throw new Exception("考核已更新，请重新打开；未覆盖已保存内容");
  if(command.equals("delete")){db.delete("study_exams","id=? AND record=?",new String[]{old.getString("id"),rid});return true;}
  if(!command.equals("save"))throw new Exception("不支持的考核操作");
  JSONObject next=new JSONObject(p.getJSONObject("exam").toString());String status=next.optString("status");if(!status.matches("generating|ready|grading|complete|failed"))throw new Exception("考核状态无效");
  for(String field:new String[]{"id","recordId","source","createdAt","parentId","focus","previousQuestions","previousTypes"}){if(old.has(field))next.put(field,old.get(field));else next.remove(field);}
  if(old.has("paper")){if(!old.getJSONObject("paper").toString().equals(next.optJSONObject("paper")==null?"":next.getJSONObject("paper").toString()))throw new Exception("试题和评分标准已固定，不可修改");}
  if(old.has("submittedAt")){next.put("submittedAt",old.getLong("submittedAt"));if(!old.getJSONObject("answers").toString().equals(next.getJSONObject("answers").toString()))throw new Exception("已提交的答案不能覆盖，请换题再测");}
  JSONArray before=old.getJSONArray("grades"),after=next.getJSONArray("grades");if(after.length()<before.length()||after.length()>before.length()+1||after.length()>30)throw new Exception("评卷版本无效或超过30次，请换题再测");for(int i=0;i<before.length();i++)if(!before.getJSONObject(i).toString().equals(after.getJSONObject(i).toString()))throw new Exception("历史评卷不可覆盖");
  if(status.matches("ready|grading|complete")&&next.optJSONObject("paper")==null)throw new Exception("试卷尚未生成完整");
  if(status.equals("complete")&&after.length()==0)throw new Exception("评卷尚未完成");
  if(next.getJSONObject("answers").toString().length()>80000)throw new Exception("作答内容过长");
  next.put("revision",old.getInt("revision")+1).put("updatedAt",System.currentTimeMillis());write(db,next);return next;
 }
 public static void delete(SQLiteDatabase db,String record){db.delete("study_exams","record=?",new String[]{record});}
 public static JSONArray export(SQLiteDatabase db)throws Exception{JSONArray rows=new JSONArray();try(Cursor c=db.rawQuery("SELECT payload FROM study_exams ORDER BY created,id",null)){while(c.moveToNext())rows.put(new JSONObject(c.getString(0)));}return rows;}
 public static int restore(SQLiteDatabase db,JSONArray rows)throws Exception{if(rows==null)return 0;if(rows.length()>10000)throw new Exception("考核备份过大");int count=0;for(int i=0;i<rows.length();i++){JSONObject e=new JSONObject(rows.getJSONObject(i).toString());id(e.getString("id"));try{record(db,e.getString("recordId"));}catch(Exception missing){continue;}try(Cursor c=db.rawQuery("SELECT id FROM study_exams WHERE id=?",new String[]{e.getString("id")})){if(c.moveToFirst())continue;}e.getJSONObject("source").getString("note");e.getJSONObject("answers");e.getJSONArray("grades");if(e.optString("status").matches("generating|grading")){e.put("status","failed").put("error","备份中的操作未完成，可重试");}e.put("revision",Math.max(1,e.optInt("revision",1)));write(db,e);count++;}return count;}
}
