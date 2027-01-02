package com.insight.quantlife.tests;

import android.app.Instrumentation;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import com.insight.quantlife.LifeMemoryExtraction;
import com.insight.quantlife.LifeMemoryStore;
import org.json.*;

/** Offline synthetic SQLite test. No personal record, API key or network is used. */
public final class LifeMemoryTest extends Instrumentation {
    void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    void insertRecord(SQLiteDatabase db, JSONObject record) throws Exception {
        ContentValues values = new ContentValues();
        values.put("id", record.getString("id"));
        values.put("type", record.getString("type"));
        values.put("date", record.getString("date"));
        values.put("title", record.getString("title"));
        values.put("platform", record.optString("platform", ""));
        values.put("payload", record.toString());
        db.insertWithOnConflict("records", null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    JSONObject extractionOne() throws Exception {
        JSONObject time = new JSONObject().put("raw", "昨天").put("start", "").put("end", "").put("precision", "day");
        return new JSONObject()
            .put("entities", new JSONArray()
                .put(new JSONObject().put("ref", "e1").put("existingId", "").put("kind", "person").put("name", "小林").put("aliases", new JSONArray()).put("evidence", new JSONArray().put("s0")))
                .put(new JSONObject().put("ref", "e2").put("existingId", "").put("kind", "person").put("name", "小王").put("aliases", new JSONArray()).put("evidence", new JSONArray().put("s0"))))
            .put("relationships", new JSONArray())
            .put("events", new JSONArray().put(new JSONObject()
                .put("kind", "meal").put("title", "和小林吃饭").put("description", "和小林一起吃饭")
                .put("time", time).put("status", "completed").put("modality", "user_explicit")
                .put("participants", new JSONArray().put(new JSONObject().put("ref", "e1").put("role", "participant")))
                .put("evidence", new JSONArray().put("s0"))))
            .put("facts", new JSONArray().put(new JSONObject()
                .put("subjectRef", "e1").put("predicate", "在甲公司工作").put("objectText", "甲公司")
                .put("objectRef", "").put("polarity", "positive").put("change", "assert")
                .put("time", new JSONObject().put("raw", "最近").put("start", "").put("end", "").put("precision", "unknown"))
                .put("modality", "ai_inference").put("evidence", new JSONArray().put("s0"))))
            .put("observations", new JSONArray().put(new JSONObject()
                .put("subjectRef", "e1").put("category", "emotion").put("label", "看起来很高兴")
                .put("time", time).put("modality", "user_observation").put("evidence", new JSONArray().put("s0"))));
    }

    JSONObject extractionTwo() throws Exception {
        return new JSONObject()
            .put("entities", new JSONArray()
                .put(new JSONObject().put("ref", "a").put("existingId", "").put("kind", "person").put("name", "小王").put("aliases", new JSONArray()).put("evidence", new JSONArray().put("s0")))
                .put(new JSONObject().put("ref", "b").put("existingId", "").put("kind", "person").put("name", "小林").put("aliases", new JSONArray()).put("evidence", new JSONArray().put("s0"))))
            .put("relationships", new JSONArray().put(new JSONObject()
                .put("from", "a").put("to", "b").put("predicate", "可能关系不错")
                .put("modality", "ai_inference")
                .put("time", new JSONObject().put("raw", "").put("start", "").put("end", "").put("precision", "unknown"))
                .put("evidence", new JSONArray().put("s0"))))
            .put("events", new JSONArray()).put("facts", new JSONArray()).put("observations", new JSONArray());
    }

    void insertMessage(SQLiteDatabase db, String id, String role, String text, long at, JSONObject question) throws Exception {
        JSONObject message = new JSONObject().put("id",id).put("sessionId","memory-session").put("role",role)
            .put("text",text).put("createdAt",at);
        if (question != null) message.put("relationshipQuestion",question);
        insertMessage(db,message);
    }

    void insertMessage(SQLiteDatabase db,JSONObject message) throws Exception {
        ContentValues values = new ContentValues();
        values.put("id",message.getString("id")); values.put("created",message.getLong("createdAt")); values.put("session",message.getString("sessionId")); values.put("payload",message.toString());
        db.insertOrThrow("messages",null,values);
    }

    void checkSavedSupplement(SQLiteDatabase db) throws Exception {
        String original="之前聊到我的社团学姐。",answer="我刚才说的学姐是沈明棠。",second="我们都是辩论社的成员。",ai="观察里的名字不能当关系证据";
        JSONObject capture=new JSONObject().put("sourceId","old-capture-input").put("statement",original+"\n\n"+second)
            .put("observations",new JSONArray().put(new JSONObject().put("text",ai)));
        JSONObject note=new JSONObject().put("id","old-capture-record").put("date","2027-01-01").put("createdAt",1798772400000L)
            .put("updatedAt",123L).put("type","idea").put("title","社团关系")
            .put("note",original+"\n\n## 附件观察（AI）\n\n- 附件 1 · "+ai+"\n\n"+second).put("capture",capture);
        insertRecord(db,note);
        insertMessage(db,new JSONObject().put("id","old-capture-input").put("role","user").put("sessionId","memory-session")
            .put("text",original).put("createdAt",1).put("attachmentText","作者:你好\n\n沈明棠(社团):在\n\n作者:有空吗\n\n沈明棠(社团):有"));
        insertMessage(db,"old-capture-answer","user",answer,2L,null);
        JSONObject oldDraft=new JSONObject().put("id",note.getString("id")).put("capture",new JSONObject()
            .put("sourceId","old-capture-input").put("replyId","old-capture-answer").put("statement",original+"\n\n"+answer));
        insertMessage(db,new JSONObject().put("id","old-capture-draft").put("role","assistant").put("sessionId","memory-session")
            .put("text","补进随笔").put("createdAt",3).put("lifeCaptureDraft",oldDraft));
        insertMessage(db,new JSONObject().put("id","old-capture-receipt").put("role","assistant").put("sessionId","memory-session")
            .put("text","已确认保存").put("createdAt",4).put("recordEvent",new JSONObject().put("recordId",note.getString("id")).put("kind","saved")));
        LifeMemoryExtraction.onRecordSaved(db,note,false);
        check(LifeMemoryExtraction.stepNext(db,request->{
            JSONObject input=new JSONObject(request.getJSONArray("messages").getJSONObject(1).getString("content"));
            check(input.getJSONArray("transcriptSpeakerLabels").toString().contains("沈明棠(社团)"),"Chat participants come from actual message headers");
            JSONArray spans=input.getJSONArray("sources");
            String answerId="",originalId="";
            boolean intactSecond=false,markedAi=false;
            for(int i=0;i<spans.length();i++){
                JSONObject span=spans.getJSONObject(i);
                if(!"user_statement".equals(span.optString("origin")))markedAi|=span.optString("text").contains(ai);
                else{
                    if(span.getString("text").contains(answer))answerId=span.getString("id");
                    if(span.getString("text").contains(original))originalId=span.getString("id");
                    intactSecond|=span.getString("text").contains(second);
                }
            }
            check(!answerId.isEmpty()&&!originalId.isEmpty()&&markedAi&&intactSecond,"An archived reply and a paragraph after AI observations retain their provenance");
            JSONObject output=extractionTwo();
            JSONObject person=output.getJSONArray("entities").getJSONObject(1).put("name","沈明棠").put("evidence",new JSONArray().put(answerId));
            output.put("entities",new JSONArray().put(person));
            output.getJSONArray("relationships").getJSONObject(0).put("from","b").put("to","self")
                .put("predicate","社团学姐").put("modality","user_explicit").put("evidence",new JSONArray().put(originalId).put(answerId));
            return new JSONObject().put("text",output.toString());
        }),"The saved capture can be re-extracted with its explicit chat supplement");
        JSONObject details=LifeMemoryStore.recordDetails(db,note.getString("id"));
        check(details.getJSONArray("relations").toString().contains("沈明棠"),"The confirmed person and relation reach the graph read model");
        check(details.getJSONArray("evidence").toString().contains(answer),"The quote links to the actual supplement text");
    }

    void seedLegacyNode(SQLiteDatabase db,String id,String name,String kind,String source) throws Exception {
        ContentValues values=new ContentValues();
        values.put("id",id);values.put("kind",kind);values.put("name",name);values.put("normalized_name",name);
        values.put("status","active");values.put("created_at",System.currentTimeMillis()+1000);values.put("updated_at",System.currentTimeMillis()+1000);
        values.put("payload",new JSONObject().put("id",id).put("name",name).put("kind",kind).toString());
        db.insertOrThrow("memory_entities",null,values);
        db.execSQL("INSERT INTO memory_evidence_links(id,evidence_id,target_type,target_id,role,modality,confirmation,created_at) "
            +"SELECT ?,evidence_id,target_type,?,role,modality,confirmation,created_at FROM memory_evidence_links "
            +"WHERE target_type='entity' AND target_id=? LIMIT 1",new Object[]{"legacy-link-"+id,id,source});
    }

    @Override public void onStart() {
        Bundle out = new Bundle();
        SQLiteDatabase db = null;
        boolean ok = false;
        try {
            android.content.Context context = getTargetContext();
            android.database.sqlite.SQLiteDatabase.deleteDatabase(context.getDatabasePath("life-memory-test.db"));
            db = context.openOrCreateDatabase("life-memory-test.db", android.content.Context.MODE_PRIVATE, null);
            db.execSQL("CREATE TABLE records(id TEXT PRIMARY KEY,type TEXT NOT NULL,date TEXT NOT NULL,title TEXT NOT NULL,platform TEXT NOT NULL,payload TEXT NOT NULL)");
            db.execSQL("CREATE TABLE messages(id TEXT PRIMARY KEY,created INTEGER NOT NULL,session TEXT NOT NULL,payload TEXT NOT NULL)");
            LifeMemoryStore.create(db);
            String note1 = "昨天和小林一起吃饭，他看起来很高兴。聊到他在甲公司工作。";
            JSONObject record1 = new JSONObject().put("id", "memory-synthetic-1").put("type", "experience")
                .put("recordCollection", "notes").put("title", "与朋友吃饭").put("date", "2027-01-01")
                .put("occurredAt", "2027-01-01T20:00:00").put("createdAt", 1798736700000L)
                .put("updatedAt", 10L).put("note", note1).put("tags", new JSONArray());
            insertRecord(db, record1);
            LifeMemoryExtraction.onRecordSaved(db, record1, false);
            LifeMemoryExtraction.Model first = request -> new JSONObject().put("text", extractionOne().toString()).put("model", "synthetic");
            check(LifeMemoryExtraction.stepNext(db, first), "Durable extraction job should run one bounded step");
            JSONObject details = LifeMemoryStore.recordDetails(db, record1.getString("id"));
            check(details.getJSONObject("status").getString("status").equals("completed"), "Extraction status is completed");
            check(details.getJSONArray("entities").length() == 2, "People are extracted once per mention");
            check(details.getJSONArray("events").length() == 1, "Event is stored");
            check(details.getJSONArray("events").getJSONObject(0).getString("localDate").equals("2026-12-31"), "Yesterday resolves against record time, not later query time");
            check(details.getJSONArray("facts").getJSONObject(0).getString("confirmation").equals("ai_candidate"), "AI inference never becomes a confirmed fact");
            check(details.getJSONArray("observations").getJSONObject(0).getString("confirmation").equals("observed"), "User observation keeps its own provenance");
            check(details.getJSONArray("relations").length() == 0, "A record without interpersonal content creates no relationship");
            check(details.getJSONArray("evidence").length() > 0 && details.getJSONArray("evidence").getJSONObject(0).getString("text").equals(note1), "Evidence returns the exact source text");
            JSONObject graph = LifeMemoryStore.graph(db);
            check(graph.getJSONArray("nodes").length() == 2 && graph.getJSONArray("edges").length() == 0, "Graph excludes forced relationships");
            String factId = details.getJSONArray("facts").getJSONObject(0).getString("id");
            LifeMemoryStore.review(db, new JSONObject().put("action", "confirm").put("targetType", "fact").put("targetId", factId));
            check(LifeMemoryStore.recordDetails(db, record1.getString("id")).getJSONArray("facts").getJSONObject(0).getString("confirmation").equals("user_confirmed"), "User confirmation promotes an inference");
            check(!LifeMemoryExtraction.stepNext(db, first), "Completed job is not executed twice");

            String note2 = "小王和小林可能关系不错。";
            JSONObject record2 = new JSONObject(record1.toString()).put("id", "memory-synthetic-2").put("title", "关系推测")
                .put("date", "2027-01-02").put("occurredAt", "2027-01-02T12:00:00").put("updatedAt", 20L).put("note", note2);
            insertRecord(db, record2);
            LifeMemoryExtraction.onRecordSaved(db, record2, false);
            LifeMemoryExtraction.Model second = request -> new JSONObject().put("text", extractionTwo().toString()).put("model", "synthetic");
            check(LifeMemoryExtraction.stepNext(db, second), "Second record extraction runs");
            JSONObject secondDetails = LifeMemoryStore.recordDetails(db, record2.getString("id"));
            check(secondDetails.getJSONArray("relations").length() == 0, "An inferred relationship is not saved");
            check(LifeMemoryStore.graph(db).getJSONArray("edges").length() == 0, "An inferred relationship creates no graph edge");
            try (Cursor rows = db.rawQuery("SELECT id FROM memory_entities WHERE name='小林'", null)) {
                check(rows.getCount() == 1, "Person entity is reused across records by alias");
            }
            String messageText = "我在实验室认识了一个同学叫小林，后来很少联系了。";
            JSONObject messagePayload = new JSONObject().put("id", "memory-message-1").put("sessionId", "memory-session")
                .put("role", "user").put("text", messageText).put("createdAt", 1798848000000L);
            ContentValues messageValues = new ContentValues();
            messageValues.put("id", messagePayload.getString("id")); messageValues.put("created", messagePayload.getLong("createdAt"));
            messageValues.put("session", messagePayload.getString("sessionId")); messageValues.put("payload", messagePayload.toString());
            db.insertOrThrow("messages", null, messageValues);
            LifeMemoryExtraction.onMessageSaved(db, messagePayload.getString("id"));
            check(LifeMemoryExtraction.stepNext(db, second), "User chat disclosure is extracted without waiting for a saved record");
            try (Cursor evidence = db.rawQuery("SELECT source_kind,record_id,message_id FROM memory_evidence WHERE message_id=?", new String[]{messagePayload.getString("id")})) {
                check(evidence.getCount() > 0, "Chat memory retains a message evidence link");
                while (evidence.moveToNext()) {
                    check("message".equals(evidence.getString(0)) && evidence.getString(1).isEmpty()
                        && messagePayload.getString("id").equals(evidence.getString(2)), "Message evidence stores message id and no record id");
                }
            }
            LifeMemoryStore.linkMessage(db, "memory-message-wrapper", messagePayload.getString("id"));
            check(LifeMemoryStore.recordDetails(db, "memory-message-wrapper").getJSONArray("evidence").length() > 0, "Saved record can surface linked chat evidence");
            insertMessage(db,"memory-question", "assistant", "小林是同学吗？",1798848000010L,
                new JSONObject().put("sourceMessageId",messagePayload.getString("id")).put("question","小林是同学吗？"));
            insertMessage(db,"memory-answer","user","对，是同班同学。",1798848000020L,null);
            LifeMemoryExtraction.queueRelationshipReply(db,"memory-question","memory-answer");
            check(LifeMemoryExtraction.stepNext(db, request -> {
                JSONObject input = new JSONObject(request.getJSONArray("messages").getJSONObject(1).getString("content"));
                check(input.getJSONObject("relationshipContext").getString("original").equals(messageText),"Short reply receives linked context");
                JSONObject output = extractionTwo();
                output.getJSONArray("relationships").getJSONObject(0).put("from","self").put("to","b")
                    .put("predicate","同班同学").put("modality","user_explicit");
                return new JSONObject().put("text",output.toString());
            }),"A short contextual reply is extracted");
            JSONArray confirmed = LifeMemoryStore.recordDetails(db,"memory-message-wrapper").getJSONArray("relations");
            boolean linked = false;
            for (int i=0;i<confirmed.length();i++) {
                JSONObject relation = confirmed.getJSONObject(i);
                if (relation.optString("predicate").equals("同班同学")) {
                    linked = relation.getString("fromName").equals("我") && "memory-answer".equals(relation.getJSONArray("evidence").getJSONObject(0).optString("messageId"));
                }
            }
            check(linked,"Clarification is traced to the reply and the original record");
            String firstEventId = details.getJSONArray("events").getJSONObject(0).getString("id");
            JSONObject duplicateRecord = new JSONObject(record1.toString()).put("id","renamed-event").put("title","另一种写法")
                .put("note","昨天又记了一遍那次与小林吃饭的经过。") .put("updatedAt",30L);
            insertRecord(db,duplicateRecord);
            LifeMemoryExtraction.onRecordSaved(db,duplicateRecord,false);
            check(LifeMemoryExtraction.stepNext(db, request -> {
                JSONObject output = extractionOne();
                output.getJSONArray("events").getJSONObject(0).put("title","小林和我一起用餐");
                return new JSONObject().put("text",output.toString());
            }),"A separately worded event is initially queued for comparison");
            String secondEventId = LifeMemoryStore.recordDetails(db,"renamed-event").getJSONArray("events").getJSONObject(0).getString("id");
            check(!firstEventId.equals(secondEventId),"Different wording has a different original event ID");
            check(LifeMemoryExtraction.stepNext(db, request -> {
                check(request.getJSONObject("tool").getString("name").equals("compare_life_events"),"Same-day people are compared by the model");
                return new JSONObject().put("text",new JSONObject().put("sameEvent",true).put("title","和小林吃饭")
                    .put("description","与小林一起用餐").toString());
            }),"The model can consolidate the two events");
            JSONObject canonical = LifeMemoryStore.readSource(db,"memory_event",secondEventId);
            check(canonical.getJSONArray("evidence").length()==2,"The original citation and both evidence links survive deduplication");
            check(LifeMemoryStore.recordDetails(db,"renamed-event").getJSONArray("events").getJSONObject(0).getString("id")
                .equals(LifeMemoryStore.recordDetails(db,record1.getString("id")).getJSONArray("events").getJSONObject(0).getString("id")),"Both records point to one event");
            String actualPerson;
            try(Cursor rows=db.rawQuery("SELECT id FROM memory_entities WHERE name='小林'",null)){
                check(rows.moveToFirst(),"The named person exists");actualPerson=rows.getString(0);
            }
            seedLegacyNode(db,"legacy-honorific","小林老师","person",actualPerson);
            seedLegacyNode(db,"legacy-teacher","老师","person",actualPerson);
            seedLegacyNode(db,"legacy-caption","老师聊天记录截图","person",actualPerson);
            seedLegacyNode(db,"legacy-place","城东地铁站","place",actualPerson);
            JSONArray graphPeople=LifeMemoryStore.graph(db).getJSONArray("nodes");
            check(!graphPeople.toString().contains("legacy-"),"The graph omits generic people, filenames, places and duplicate honorific nodes");
            check(LifeMemoryStore.personProfile(db,"legacy-honorific").getString("id").equals(actualPerson),"Old profile links open the same named person");
            LifeMemoryStore.deleteForMessage(db, messagePayload.getString("id"));
            try (Cursor evidence = db.rawQuery("SELECT COUNT(*) FROM memory_evidence WHERE message_id=?", new String[]{messagePayload.getString("id")})) {
                check(evidence.moveToFirst() && evidence.getInt(0) == 0, "Deleting source message removes message evidence");
            }
            LifeMemoryStore.deleteForRecord(db, record1.getString("id"));
            check(LifeMemoryStore.recordDetails(db, record1.getString("id")).getJSONArray("events").length() == 0, "Deleting source removes its derived event");
            checkSavedSupplement(db);
            ok = true;
            out.putString("stream", "PASS LifeMemoryTest: extraction, evidence, time, inference, idempotency and cleanup\n");
        } catch (Throwable error) {
            out.putString("stream", "FAIL LifeMemoryTest: " + android.util.Log.getStackTraceString(error) + "\n");
        } finally {
            if (db != null) db.close();
            finish(ok ? android.app.Activity.RESULT_OK : android.app.Activity.RESULT_CANCELED, out);
        }
    }
}
