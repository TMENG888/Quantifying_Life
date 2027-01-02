package com.insight.quantlife;
import android.content.Context;import android.database.Cursor;import android.database.sqlite.SQLiteDatabase;import org.json.*;import java.util.*;import java.util.regex.*;
/** Session-scoped record binding and atomic, version-checked confirmation. */
public final class RecordMount {
 public interface Saver {JSONObject save(JSONObject record,Long version)throws Exception;}
 static boolean eligible(JSONObject r){return r!=null&&r.optString("type").matches("learning|work_note|idea|experience");}
 static JSONObject record(SQLiteDatabase db,String id)throws Exception{try(Cursor c=db.rawQuery("SELECT payload FROM records WHERE id=?",new String[]{id})){return c.moveToFirst()?new JSONObject(c.getString(0)):null;}}
 static JSONObject message(SQLiteDatabase db,String sid,String id)throws Exception{try(Cursor c=db.rawQuery("SELECT payload FROM messages WHERE id=? AND session=?",new String[]{id,sid})){if(!c.moveToFirst())throw new Exception("续写方案不存在于本会话");return new JSONObject(c.getString(0));}}
 public static JSONObject run(SQLiteDatabase db,Context ctx,JSONObject p,Saver saver)throws Exception{
  db.beginTransaction();try{String sid=p.getString("sessionId"),command=p.getString("command");JSONObject s=ChatStore.session(db,sid);JSONObject result;
   if(command.equals("configure")){
    if(s.optLong("mountRevision")!=p.getLong("expectedRevision"))throw new Exception("挂载已变化，请重新打开选择器");String id=p.optString("recordId");JSONObject draft=p.optJSONObject("draft"),mount=null;
    if(draft!=null){if(!eligible(draft)||!draft.getString("id").matches("[a-zA-Z0-9_-]{8,100}")||record(db,draft.getString("id"))!=null||draft.optString("title").length()>300||!draft.optString("note").isEmpty())throw new Exception("新建挂载记录无效");id=draft.getString("id");mount=new JSONObject().put("recordId",id).put("draft",draft);}
    else if(!id.isEmpty()){if(!eligible(record(db,id)))throw new Exception("记录已删除或不支持挂载");mount=new JSONObject().put("recordId",id);}
    s.put("mountRevision",s.optLong("mountRevision")+1);if(mount==null)s.remove("recordMount");else s.put("recordMount",mount);ChatStore.save(db,s);result=new JSONObject().put("session",s);
   }else{
    JSONObject m=message(db,sid,p.getString("messageId")),proposal=m.getJSONObject("recordUpdate");
    if(command.equals("dismiss")){if(proposal.optString("status").equals("pending"))proposal.put("status","dismissed");ChatStore.message(db,ctx,m);result=new JSONObject().put("message",m).put("session",s);}
    else if(command.equals("apply")){
     if(proposal.optString("status").equals("applied")){result=new JSONObject().put("message",m).put("session",s).put("record",record(db,proposal.getString("recordId")));}
     else{
      if(!proposal.optString("contentPolicy").equals("source-only-v1"))throw new Exception("旧方案需要重新整理，仅保留用户提供的内容");
      if(!proposal.optString("status").equals("pending")||s.optJSONObject("recordMount")==null||!s.getJSONObject("recordMount").getString("recordId").equals(proposal.getString("recordId"))||s.optLong("mountRevision")!=proposal.getLong("mountRevision"))throw new Exception("挂载已切换或方案已取消，请针对当前记录重新整理");
      String id=proposal.getString("recordId");JSONObject current=record(db,id),base=current;Long expected=proposal.isNull("expectedVersion")?null:proposal.getLong("expectedVersion");if(expected==null?current!=null:current==null||current.optLong("updatedAt")!=expected)throw new Exception("记录已被修改或删除，请点击重新整理；不会覆盖新内容");
      if(base==null)base=s.getJSONObject("recordMount").optJSONObject("draft");if(!eligible(base))throw new Exception("找不到挂载记录");JSONObject after=new JSONObject(base.toString());String note=base.optString("note");JSONArray edits=proposal.getJSONArray("edits");for(int i=0;i<edits.length();i++)if(edits.getJSONObject(i).getInt("start")!=edits.getJSONObject(i).getInt("end"))throw new Exception("仅整理用户补充内容，不能改写原记录");after.put("note",merge(note,edits));if(current==null)after.put("title",proposal.getString("title"));
      Map<String,JSONObject> allowed=new LinkedHashMap<>();JSONArray ms=ChatStore.messages(db,sid);for(int i=0;i<ms.length();i++){
          JSONObject message=ms.getJSONObject(i),legacy=message.optJSONObject("chatImage");
          if(legacy!=null)allowed.put(legacy.getString("id"),legacy);
          JSONArray messageImages=message.optJSONArray("chatImages");
          if(messageImages!=null)for(int j=0;j<messageImages.length();j++){
              JSONObject image=messageImages.getJSONObject(j);
              allowed.put(image.getString("id"),image);
          }
      }Map<String,JSONObject> images=new LinkedHashMap<>();JSONArray original=base.optJSONArray("images");if(original!=null)for(int i=0;i<original.length();i++)images.put(original.getJSONObject(i).getString("id"),original.getJSONObject(i));
      Matcher refs=Pattern.compile("!\\[[^\\]\\n]*\\]\\(zhishi-media:([a-f0-9]{64})\\)").matcher(after.getString("note"));while(refs.find()){String imageId=refs.group(1);if(!images.containsKey(imageId)){if(!allowed.containsKey(imageId))throw new Exception("追加图片不属于本会话");images.put(imageId,allowed.get(imageId));}}
      JSONArray out=new JSONArray();for(JSONObject image:images.values())out.put(image);after.put("images",out);RecordMedia.validate(ctx,after);JSONObject saved=saver.save(after,expected);
      proposal.put("status","applied").put("appliedVersion",saved.optLong("updatedAt"));m.put("contextText","用户已确认续写记录「"+saved.getString("title")+"」，recordId="+id+"，版本="+saved.optLong("updatedAt"));ChatStore.message(db,ctx,m);s.getJSONObject("recordMount").remove("draft");ChatStore.save(db,s);result=new JSONObject().put("message",m).put("record",saved).put("session",s);
     }
    }else throw new Exception("不支持的挂载操作");
   }db.setTransactionSuccessful();return result;
  }finally{db.endTransaction();}
 }
 public static String merge(String note,JSONArray edits)throws Exception{if(edits.length()<1||edits.length()>23)throw new Exception("续写修改数量无效");int at=0,refinements=0;StringBuilder out=new StringBuilder();for(int i=0;i<edits.length();i++){JSONObject edit=edits.getJSONObject(i);int start=edit.getInt("start"),end=edit.getInt("end");String before=edit.getString("before"),text=edit.getString("text");if(start<at||end<start||end>note.length()||!note.substring(start,end).equals(before)||text.isEmpty()||text.length()>50000)throw new Exception("续写位置已变化或内容无效");if(end>start&&(++refinements>3||before.length()>12||text.length()>12||Pattern.compile("[\\d\\n\\[\\]<>`]").matcher(before+text).find()))throw new Exception("续写微调范围过大");out.append(note,at,start).append(text);at=end;}out.append(note.substring(at));if(out.length()>240000)throw new Exception("合并正文过长");return out.toString();}
 private RecordMount(){}
}
