package com.insight.quantlife;

import android.content.Context;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.util.*;

/** Replaces one chat turn and reverses its attributable local writes in the same transaction. */
final class ChatEdits {
    interface Records {
        void restore(JSONObject record) throws Exception;
        void delete(String id) throws Exception;
    }

    private static void create(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS chat_record_effects("
            + "seq INTEGER PRIMARY KEY AUTOINCREMENT,message_id TEXT NOT NULL,record_id TEXT NOT NULL,"
            + "before_payload TEXT,after_version INTEGER,source_ids TEXT NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS chat_effects_source ON chat_record_effects(message_id,seq)");
        db.execSQL("CREATE TABLE IF NOT EXISTS chat_goal_effects("
            +"seq INTEGER PRIMARY KEY AUTOINCREMENT,message_id TEXT NOT NULL,task_id TEXT NOT NULL,version INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS chat_goal_effects_source ON chat_goal_effects(message_id,seq)");
    }

    static JSONArray recordSources(SQLiteDatabase db, String id) {
        JSONArray out = new JSONArray();
        try (Cursor row=db.rawQuery("SELECT message_id FROM memory_record_messages WHERE record_id=?",new String[]{id})) {
            while(row.moveToNext()) out.put(row.getString(0));
        }
        return out;
    }

    static void remember(SQLiteDatabase db, String source, JSONObject before, JSONObject after, JSONArray sourceIds) throws Exception {
        if(source.isEmpty())return;
        create(db);
        ContentValues row=new ContentValues();
        row.put("message_id",source);
        row.put("record_id",(before==null?after:before).getString("id"));
        if(before!=null)row.put("before_payload",before.toString());else row.putNull("before_payload");
        if(after!=null)row.put("after_version",after.getLong("updatedAt"));else row.putNull("after_version");
        row.put("source_ids",sourceIds.toString());
        db.insertOrThrow("chat_record_effects",null,row);
    }

    static String sourceForReply(SQLiteDatabase db, String session, String reply) throws Exception {
        JSONArray rows=ChatStore.messages(db,session);
        String source="";
        for(int i=0;i<rows.length();i++){
            JSONObject message=rows.getJSONObject(i);
            if("user".equals(message.optString("role")))source=message.getString("id");
            if(reply.equals(message.optString("id")))return source;
        }
        return "";
    }

    static void rememberGoals(SQLiteDatabase db,String source,JSONArray commands) throws Exception {
        create(db);
        for(int i=0;i<commands.length();i++){
            String id=commands.getJSONObject(i).getJSONObject("item").getString("id");
            ContentValues row=new ContentValues();
            row.put("message_id",source);
            row.put("task_id",id);
            row.put("version",goalVersion(db,id));
            db.insertOrThrow("chat_goal_effects",null,row);
        }
    }

    private static long goalVersion(SQLiteDatabase db,String id) {
        try(Cursor row=db.rawQuery("SELECT updated FROM goal_tasks WHERE id=?",new String[]{id})){
            return row.moveToFirst()?row.getLong(0):-1;
        }
    }

    private static List<String> reversibleGoals(SQLiteDatabase db,String source) throws Exception {
        List<String> ids=new ArrayList<>();
        try(Cursor rows=db.rawQuery("SELECT task_id,version FROM chat_goal_effects WHERE message_id=? ORDER BY seq DESC",new String[]{source})){
            while(rows.moveToNext()){
                String id=rows.getString(0);
                if(goalVersion(db,id)!=rows.getLong(1))throw changed();
                try(Cursor progress=db.rawQuery("SELECT 1 FROM goal_task_entries WHERE task_id=? LIMIT 1",new String[]{id})){
                    if(progress.moveToFirst())throw changed();
                }
                ids.add(id);
            }
        }
        for(String id:ids){
            try(Cursor children=db.rawQuery("SELECT id FROM goal_tasks WHERE parent_id=?",new String[]{id})){
                while(children.moveToNext())if(!ids.contains(children.getString(0)))throw changed();
            }
        }
        return ids;
    }

    private static final class Change {
        final JSONObject before;
        final Long version;
        final JSONArray sources;
        Change(JSONObject before,Long version,JSONArray sources){this.before=before;this.version=version;this.sources=sources;}
    }

    private static Map<String,Change> recordChanges(SQLiteDatabase db,String id,List<JSONObject> replies) throws Exception {
        Map<String,Change> changes=new LinkedHashMap<>();
        try(Cursor row=db.rawQuery("SELECT record_id,before_payload,after_version,source_ids FROM chat_record_effects WHERE message_id=? ORDER BY seq",new String[]{id})){
            while(row.moveToNext()){
                String key=row.getString(0);
                Change first=changes.get(key);
                JSONObject before=row.isNull(1)?null:new JSONObject(row.getString(1));
                if(first!=null&&(first.version==null?before!=null:before==null||before.optLong("updatedAt")!=first.version))throw changed();
                changes.put(key,new Change(first==null?before:first.before,
                    row.isNull(2)?null:row.getLong(2),first==null?new JSONArray(row.getString(3)):first.sources));
            }
        }
        for(JSONObject reply:replies){
            JSONObject receipt=reply.optJSONObject("recordEvent");
            if(receipt==null)continue;
            String key=receipt.optString("recordId");
            if(key.isEmpty()||changes.containsKey(key))continue;
            JSONObject record=RecordMount.record(db,key);
            if(record==null){
                if("deleted".equals(receipt.optString("kind")))throw new Exception("这条旧指令缺少删除前的备份，无法安全回撤");
                continue;
            }
            JSONObject capture=record.optJSONObject("capture");
            if(!"saved".equals(receipt.optString("kind"))||
                !(capture!=null&&id.equals(capture.optString("sourceId"))||contains(recordSources(db,key),id)))
                throw new Exception("这条旧指令关联的记录缺少可核对的创建或修改回执");
            long version=receipt.optLong("version");
            if(version<=0||record.optLong("updatedAt")!=version)throw changed();
            changes.put(key,new Change(null,version,new JSONArray()));
        }
        return changes;
    }

    private static boolean contains(JSONArray rows,String id){
        for(int i=0;i<rows.length();i++)if(id.equals(rows.optString(i)))return true;
        return false;
    }

    private static Exception changed(){return new Exception("旧指令影响的记录后来有过改动，已保留当前数据和修改草稿");}

    static void forget(SQLiteDatabase db,String source){
        create(db);
        db.delete("chat_record_effects","message_id=?",new String[]{source});
        db.delete("chat_goal_effects","message_id=?",new String[]{source});
    }

    static JSONObject replace(SQLiteDatabase db,Context context,JSONObject request,Records records) throws Exception {
        db.beginTransaction();
        try {
            create(db);
            LifeMemoryStore.create(db);
            AssistantPreferences.create(db);
            String sid=request.getString("sessionId"),id=request.getString("messageId"),text=request.getString("text");
            JSONObject session=ChatStore.session(db,sid);
            JSONArray messages=ChatStore.messages(db,sid);
            JSONObject original=null;
            List<JSONObject> replies=new ArrayList<>();
            for(int i=0;i<messages.length();i++){
                JSONObject m=messages.getJSONObject(i);
                if("user".equals(m.optString("role"))){
                    if(original!=null)break;
                    if(id.equals(m.optString("id")))original=m;
                }else if(original!=null)replies.add(m);
            }
            if(original==null||original.optLong("editVersion")!=request.getLong("expectedVersion"))
                throw new Exception("原消息已变化，请重新打开后修改");
            if(text.length()>100000||text.trim().isEmpty()&&!original.optBoolean("hasAttachment")
                &&!original.has("chatImages")&&!original.has("chatImage")&&!original.has("chatAttachments"))
                throw new Exception("请填写要发送的内容");
            Map<String,Change> changes=recordChanges(db,id,replies);
            List<String> goals=reversibleGoals(db,id);
            for(JSONObject reply:replies) {
                JSONObject decision=reply.optJSONObject("intentDecision"), plan=reply.optJSONObject("goalPlan"), mount=reply.optJSONObject("recordUpdate");
                if(decision!=null&&"memory_review".equals(decision.optString("action"))
                    ||plan!=null&&"applied".equals(plan.optString("status"))&&goals.isEmpty()
                    ||mount!=null&&"applied".equals(mount.optString("status"))&&!changes.containsKey(mount.optString("recordId")))
                    throw new Exception("这条指令包含无法安全回撤的已确认操作，已保留原消息和当前数据");
            }
            for(Map.Entry<String,Change> effect:changes.entrySet()){
                JSONObject current=RecordMount.record(db,effect.getKey());
                Long version=effect.getValue().version;
                if(version==null?current!=null:current==null||current.optLong("updatedAt")!=version)throw changed();
            }
            for(Map.Entry<String,Change> effect:changes.entrySet()){
                String key=effect.getKey();Change change=effect.getValue();
                if(change.before==null)records.delete(key);
                else{
                    records.restore(change.before);
                    for(int i=0;i<change.sources.length();i++)LifeMemoryStore.linkMessage(db,key,change.sources.getString(i));
                }
            }
            for(String goal:goals){
                GoalTaskStore.execute(db,new JSONObject().put("command","delete").put("id",goal)
                    .put("expectedVersion",goalVersion(db,goal)),MeditationStore.clock(context));
            }
            JSONObject mount=session.optJSONObject("recordMount");
            if(mount!=null&&changes.containsKey(mount.optString("recordId"))&&changes.get(mount.optString("recordId")).before==null){
                session.remove("recordMount");session.put("mountRevision",session.optLong("mountRevision")+1);
            }
            List<String> clarifications=new ArrayList<>();
            try(Cursor rows=db.rawQuery("SELECT reply_id FROM memory_relationship_replies WHERE original_id=?",new String[]{id})){
                while(rows.moveToNext())clarifications.add(rows.getString(0));
            }
            for(String dependent:clarifications)LifeMemoryStore.deleteForMessage(db,dependent);
            LifeMemoryStore.deleteForMessage(db,id);
            AssistantPreferences.removeMessageSource(db,id);
            for(JSONObject reply:replies){
                String replyId=reply.getString("id");
                LifeMemoryStore.deleteForMessage(db,replyId);
                db.delete("messages","id=? AND session=?",new String[]{replyId,sid});
            }
            forget(db,id);
            String extracted=original.optString("attachmentText");
            original.put("text",text).put("promptText",text)
                .put("contextText",text+(extracted.isEmpty()?"":"\n附件文本（对话资料）：\n"+extracted))
                .put("editVersion",original.optLong("editVersion")+1)
                .put("editedAt",Math.max(System.currentTimeMillis(),original.optLong("editedAt")+1));
            ChatStore.message(db,context,original);
            session.remove("memory");
            session.put("revision",session.optLong("revision")+1);
            ChatStore.save(db,session);
            JSONObject result=new JSONObject().put("session",session).put("message",original)
                .put("messages",ChatStore.messages(db,sid)).put("retractedRecords",changes.size());
            db.setTransactionSuccessful();
            return result;
        } finally {db.endTransaction();}
    }
}
