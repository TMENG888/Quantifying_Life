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
            check(secondDetails.getJSONArray("relations").length() == 1, "A relation may exist when the source text supports it");
            check(secondDetails.getJSONArray("relations").getJSONObject(0).getString("confirmation").equals("ai_candidate"), "Inferred relationship stays pending");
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
            LifeMemoryStore.deleteForMessage(db, messagePayload.getString("id"));
            try (Cursor evidence = db.rawQuery("SELECT COUNT(*) FROM memory_evidence WHERE message_id=?", new String[]{messagePayload.getString("id")})) {
                check(evidence.moveToFirst() && evidence.getInt(0) == 0, "Deleting source message removes message evidence");
            }
            LifeMemoryStore.deleteForRecord(db, record1.getString("id"));
            check(LifeMemoryStore.recordDetails(db, record1.getString("id")).getJSONArray("events").length() == 0, "Deleting source removes its derived event");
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
