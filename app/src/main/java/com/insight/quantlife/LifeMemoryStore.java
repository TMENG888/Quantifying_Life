package com.insight.quantlife;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Normalized, evidence-backed life memory. Raw records remain the authoritative source. */
public final class LifeMemoryStore {
    public static void create(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_entities("
            + "id TEXT PRIMARY KEY,kind TEXT NOT NULL,name TEXT NOT NULL,normalized_name TEXT NOT NULL,"
            + "status TEXT NOT NULL,created_at INTEGER NOT NULL,updated_at INTEGER NOT NULL,payload TEXT NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS memory_entity_name ON memory_entities(normalized_name,kind)");
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_entity_aliases("
            + "entity_id TEXT NOT NULL,normalized_alias TEXT NOT NULL,alias TEXT NOT NULL,"
            + "PRIMARY KEY(entity_id,normalized_alias))");
        db.execSQL("CREATE INDEX IF NOT EXISTS memory_alias_lookup ON memory_entity_aliases(normalized_alias)");
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_relations("
            + "id TEXT PRIMARY KEY,from_entity_id TEXT NOT NULL,to_entity_id TEXT NOT NULL,predicate TEXT NOT NULL,"
            + "modality TEXT NOT NULL,confirmation TEXT NOT NULL,lifecycle TEXT NOT NULL,"
            + "valid_from INTEGER,valid_to INTEGER,local_from TEXT,local_to TEXT,time_precision TEXT,"
            + "raw_time_text TEXT,canonical_key TEXT NOT NULL UNIQUE,created_at INTEGER NOT NULL,updated_at INTEGER NOT NULL,payload TEXT NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS memory_relation_entities ON memory_relations(from_entity_id,to_entity_id)");
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_events("
            + "id TEXT PRIMARY KEY,event_key TEXT NOT NULL UNIQUE,kind TEXT NOT NULL,title TEXT NOT NULL,description TEXT NOT NULL,"
            + "start_at INTEGER,end_at INTEGER,local_date TEXT,local_end_date TEXT,time_precision TEXT,time_basis TEXT,"
            + "raw_time_text TEXT,status TEXT NOT NULL,modality TEXT NOT NULL,confirmation TEXT NOT NULL,"
            + "created_at INTEGER NOT NULL,updated_at INTEGER NOT NULL,payload TEXT NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS memory_event_time ON memory_events(start_at,end_at)");
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_event_participants("
            + "event_id TEXT NOT NULL,entity_id TEXT NOT NULL,role TEXT NOT NULL,PRIMARY KEY(event_id,entity_id,role))");
        db.execSQL("CREATE INDEX IF NOT EXISTS memory_event_person ON memory_event_participants(entity_id,event_id)");
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_facts("
            + "id TEXT PRIMARY KEY,canonical_key TEXT NOT NULL UNIQUE,subject_kind TEXT NOT NULL,subject_entity_id TEXT NOT NULL,"
            + "predicate TEXT NOT NULL,object_text TEXT NOT NULL,object_entity_id TEXT NOT NULL,"
            + "lifecycle TEXT NOT NULL,confirmation TEXT NOT NULL,valid_from INTEGER,valid_to INTEGER,local_from TEXT,local_to TEXT,"
            + "time_precision TEXT,created_at INTEGER NOT NULL,updated_at INTEGER NOT NULL,payload TEXT NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS memory_fact_subject ON memory_facts(subject_entity_id,predicate)");
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_fact_assertions("
            + "id TEXT PRIMARY KEY,fact_id TEXT NOT NULL,evidence_id TEXT NOT NULL,assertion_kind TEXT NOT NULL,"
            + "modality TEXT NOT NULL,content TEXT NOT NULL,valid_from INTEGER,valid_to INTEGER,"
            + "source_record_id TEXT NOT NULL,source_version INTEGER NOT NULL,fingerprint TEXT NOT NULL UNIQUE,created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS memory_fact_assertion_record ON memory_fact_assertions(source_record_id,fact_id)");
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_observations("
            + "id TEXT PRIMARY KEY,fingerprint TEXT NOT NULL UNIQUE,subject_entity_id TEXT NOT NULL,category TEXT NOT NULL,label TEXT NOT NULL,"
            + "start_at INTEGER,end_at INTEGER,local_from TEXT,local_to TEXT,time_precision TEXT,"
            + "modality TEXT NOT NULL,confirmation TEXT NOT NULL,lifecycle TEXT NOT NULL,created_at INTEGER NOT NULL,updated_at INTEGER NOT NULL,payload TEXT NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_evidence("
            + "id TEXT PRIMARY KEY,source_kind TEXT NOT NULL,source_id TEXT NOT NULL,record_id TEXT NOT NULL DEFAULT '',"
            + "message_id TEXT NOT NULL DEFAULT '',source_version INTEGER NOT NULL,field TEXT NOT NULL,"
            + "start_offset INTEGER NOT NULL,end_offset INTEGER NOT NULL,quote_hash TEXT NOT NULL,created_at INTEGER NOT NULL,"
            + "UNIQUE(source_kind,source_id,field,start_offset,end_offset,source_version))");
        db.execSQL("CREATE INDEX IF NOT EXISTS memory_evidence_record ON memory_evidence(record_id)");
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_evidence_links("
            + "id TEXT PRIMARY KEY,evidence_id TEXT NOT NULL,target_type TEXT NOT NULL,target_id TEXT NOT NULL,role TEXT NOT NULL,"
            + "modality TEXT NOT NULL,confirmation TEXT NOT NULL,created_at INTEGER NOT NULL,revoked INTEGER NOT NULL DEFAULT 0,"
            + "revoke_reason TEXT NOT NULL DEFAULT '')");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS memory_evidence_active_link "
            + "ON memory_evidence_links(evidence_id,target_type,target_id,role) WHERE revoked=0");
        db.execSQL("CREATE INDEX IF NOT EXISTS memory_evidence_target ON memory_evidence_links(target_type,target_id,revoked)");
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_jobs("
            + "id TEXT PRIMARY KEY,record_id TEXT NOT NULL,record_version INTEGER NOT NULL,source_hash TEXT NOT NULL,"
            + "extractor_version INTEGER NOT NULL,status TEXT NOT NULL,attempts INTEGER NOT NULL DEFAULT 0,"
            + "next_attempt INTEGER NOT NULL DEFAULT 0,payload TEXT NOT NULL DEFAULT '{}',error TEXT NOT NULL DEFAULT '',"
            + "created_at INTEGER NOT NULL,updated_at INTEGER NOT NULL,"
            + "UNIQUE(record_id,record_version,extractor_version))");
        db.execSQL("CREATE INDEX IF NOT EXISTS memory_jobs_due ON memory_jobs(status,next_attempt)");
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_overrides("
            + "id TEXT PRIMARY KEY,target_type TEXT NOT NULL,target_id TEXT NOT NULL,action TEXT NOT NULL,"
            + "value TEXT NOT NULL,created_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_record_messages("
            + "record_id TEXT PRIMARY KEY,message_id TEXT NOT NULL,created_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_relationship_replies("
            + "reply_id TEXT PRIMARY KEY,original_id TEXT NOT NULL,question_id TEXT NOT NULL UNIQUE)");
        db.execSQL("CREATE VIEW IF NOT EXISTS memory_record_chat_sources AS "
            + "SELECT record_id,message_id FROM memory_record_messages UNION ALL "
            + "SELECT m.record_id,r.reply_id FROM memory_record_messages m "
            + "JOIN memory_relationship_replies r ON r.original_id=m.message_id");
        LifeEventDeduplication.create(db);
        LifeCaptureStore.create(db);
        LifeKnowledgeIndex.create(db);
    }

    public static void linkMessage(SQLiteDatabase db, String recordId, String messageId) throws Exception {
        create(db);
        if (recordId == null || recordId.isEmpty() || messageId == null || messageId.isEmpty()) return;
        ContentValues values = new ContentValues();
        values.put("record_id", recordId);
        values.put("message_id", messageId);
        values.put("created_at", System.currentTimeMillis());
        db.insertWithOnConflict("memory_record_messages", null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    static boolean isSharedActivity(String predicate) {
        String value = LifeKnowledgeIndex.normalize(predicate).replaceAll("[ _-]", "");
        return Arrays.asList("samedinnercompanion", "dinnercompanion", "mealdiningcompanion",
            "coparticipant", "eventcoparticipant", "同桌吃饭", "一同吃饭", "一起吃饭", "共同参加活动").contains(value);
    }

    static boolean eligible(JSONObject r) {
        if (r == null || r.optString("note").trim().isEmpty()) return false;
        if ("learning".equals(r.optString("type")) && !"notes".equals(r.optString("recordCollection"))) return false;
        String source = r.optString("source");
        return !Arrays.asList("article-import", "feishu", "knowflow-zip").contains(source);
    }

    public static void deleteForRecord(SQLiteDatabase db, String recordId) throws Exception {
        deleteForRecord(db, recordId, true);
    }

    static void deleteForRecord(SQLiteDatabase db, String recordId, boolean pruneEntities) throws Exception {
        clearRecordEvidence(db,recordId,pruneEntities,true);
    }

    static void clearRecordEvidence(SQLiteDatabase db,String recordId,boolean pruneEntities) throws Exception {
        clearRecordEvidence(db,recordId,pruneEntities,false);
    }

    private static void clearRecordEvidence(SQLiteDatabase db,String recordId,boolean pruneEntities,boolean deleteJobs) throws Exception {
        create(db);
        List<String> evidenceIds = new ArrayList<>();
        try (Cursor rows = db.rawQuery("SELECT id FROM memory_evidence WHERE record_id=?", new String[]{recordId})) {
            while (rows.moveToNext()) evidenceIds.add(rows.getString(0));
        }
        int own = !db.inTransaction() ? 1 : 0;
        if (own == 1) db.beginTransaction();
        try {
            for (String evidenceId : evidenceIds) db.delete("memory_evidence_links", "evidence_id=?", new String[]{evidenceId});
            db.delete("memory_evidence", "record_id=?", new String[]{recordId});
            db.delete("memory_fact_assertions", "source_record_id=?", new String[]{recordId});
            if(deleteJobs)db.delete("memory_jobs", "record_id=?", new String[]{recordId});
            if (pruneEntities) db.delete("memory_record_messages", "record_id=?", new String[]{recordId});
            recompute(db, pruneEntities);
            if (own == 1) db.setTransactionSuccessful();
        } finally {
            if (own == 1) db.endTransaction();
        }
    }

    public static void deleteForMessage(SQLiteDatabase db, String messageId) throws Exception {
        create(db);
        String sourceKey = "message:" + messageId;
        List<String> evidenceIds = new ArrayList<>();
        try (Cursor rows = db.rawQuery("SELECT id FROM memory_evidence WHERE message_id=?", new String[]{messageId})) {
            while (rows.moveToNext()) evidenceIds.add(rows.getString(0));
        }
        boolean own = !db.inTransaction();
        if (own) db.beginTransaction();
        try {
            for (String evidenceId : evidenceIds) db.delete("memory_evidence_links", "evidence_id=?", new String[]{evidenceId});
            db.delete("memory_evidence", "message_id=?", new String[]{messageId});
            db.delete("memory_fact_assertions", "source_record_id=?", new String[]{sourceKey});
            db.delete("memory_jobs", "record_id=?", new String[]{sourceKey});
            db.delete("memory_record_messages", "message_id=?", new String[]{messageId});
            db.delete("life_capture_fixes","message_id=? AND NOT EXISTS(SELECT 1 FROM life_capture_records WHERE source_id=?)",new String[]{messageId,messageId});
            db.delete("memory_relationship_replies", "reply_id=? OR original_id=? OR question_id=?",
                new String[]{messageId,messageId,messageId});
            recompute(db, true);
            if (own) db.setTransactionSuccessful();
        } finally {
            if (own) db.endTransaction();
        }
    }

    private static void recompute(SQLiteDatabase db) throws Exception {
        recompute(db, true);
    }

    private static void recompute(SQLiteDatabase db, boolean pruneEntities) throws Exception {
        db.execSQL("DELETE FROM memory_events WHERE NOT EXISTS("
            + "SELECT 1 FROM memory_evidence_links l WHERE l.target_type='event' AND l.target_id=memory_events.id AND l.revoked=0)");
        db.execSQL("DELETE FROM memory_event_participants WHERE NOT EXISTS(SELECT 1 FROM memory_events e WHERE e.id=event_id)");
        db.execSQL("DELETE FROM memory_event_aliases WHERE NOT EXISTS(SELECT 1 FROM memory_events e WHERE e.id=event_id)");
        db.execSQL("DELETE FROM memory_event_comparisons WHERE NOT EXISTS(SELECT 1 FROM memory_events e WHERE e.id=first_id)"
            + " OR NOT EXISTS(SELECT 1 FROM memory_events e WHERE e.id=second_id)");
        db.execSQL("DELETE FROM memory_relations WHERE NOT EXISTS("
            + "SELECT 1 FROM memory_evidence_links l WHERE l.target_type='relation' AND l.target_id=memory_relations.id AND l.revoked=0)");
        db.execSQL("DELETE FROM memory_observations WHERE NOT EXISTS("
            + "SELECT 1 FROM memory_evidence_links l WHERE l.target_type='observation' AND l.target_id=memory_observations.id AND l.revoked=0)");
        db.execSQL("DELETE FROM memory_facts WHERE NOT EXISTS("
            + "SELECT 1 FROM memory_fact_assertions a WHERE a.fact_id=memory_facts.id) AND confirmation!='user_confirmed'");
        if (pruneEntities) {
            db.execSQL("DELETE FROM memory_entities WHERE NOT EXISTS("
                + "SELECT 1 FROM memory_evidence_links l WHERE l.target_type='entity' AND l.target_id=memory_entities.id AND l.revoked=0) "
                + "AND NOT EXISTS(SELECT 1 FROM memory_event_participants p WHERE p.entity_id=memory_entities.id) "
                + "AND NOT EXISTS(SELECT 1 FROM memory_relations r WHERE r.from_entity_id=memory_entities.id OR r.to_entity_id=memory_entities.id) "
                + "AND NOT EXISTS(SELECT 1 FROM memory_facts f WHERE f.subject_entity_id=memory_entities.id OR f.object_entity_id=memory_entities.id)");
        }
    }

    static JSONObject status(SQLiteDatabase db, String recordId) throws Exception {
        create(db);
        try (Cursor row = db.rawQuery(
            "SELECT status,attempts,error,updated_at FROM memory_jobs WHERE record_id=? ORDER BY updated_at DESC LIMIT 1",
            new String[]{recordId}
        )) {
            if (!row.moveToFirst()) return new JSONObject().put("status", "not_queued").put("attempts", 0);
            return new JSONObject().put("status", row.getString(0)).put("attempts", row.getInt(1))
                .put("error", row.getString(2)).put("updatedAt", row.getLong(3));
        }
    }

    public static JSONObject recordDetails(SQLiteDatabase db, String recordId) throws Exception {
        create(db);
        JSONObject out = new JSONObject().put("recordId", recordId).put("status", status(db, recordId))
            .put("entities", new JSONArray()).put("events", new JSONArray()).put("facts", new JSONArray())
            .put("observations", new JSONArray()).put("relations", new JSONArray()).put("evidence", new JSONArray())
            .put("sourceMessages", sourceMessages(db, recordId));
        for (String type : Arrays.asList("entity", "event", "fact", "observation", "relation")) {
            String field = type.equals("entity") ? "entities" : type + "s";
            out.put(field, readByType(db, tableForType(type), type, targetIds(db, recordId, type)));
        }
        out.put("evidence", evidenceForRecord(db, recordId));
        out.put("capture",LifeCaptureStore.details(db,recordId));
        return out;
    }

    private static JSONArray sourceMessages(SQLiteDatabase db, String recordId) throws Exception {
        JSONArray out = new JSONArray();
        try (Cursor rows = db.rawQuery("SELECT message_id FROM memory_record_chat_sources WHERE record_id=?", new String[]{recordId})) {
            while (rows.moveToNext()) out.put(rows.getString(0));
        }
        return out;
    }

    private static String tableForType(String type) {
        if ("entity".equals(type)) return "memory_entities";
        if ("fact".equals(type)) return "memory_facts";
        return "memory_" + type + "s";
    }

    private static List<String> targetIds(SQLiteDatabase db, String recordId, String type) throws Exception {
        List<String> ids = new ArrayList<>();
        try (Cursor rows = db.rawQuery(
            "SELECT DISTINCT l.target_id FROM memory_evidence_links l JOIN memory_evidence e ON e.id=l.evidence_id "
                + "WHERE (e.record_id=? OR e.message_id IN(SELECT message_id FROM memory_record_chat_sources WHERE record_id=?)) "
                + "AND l.target_type=? AND l.revoked=0 ORDER BY l.created_at DESC",
            new String[]{recordId, recordId, type}
        )) {
            while (rows.moveToNext()) ids.add(rows.getString(0));
        }
        return ids;
    }

    private static JSONArray readByType(SQLiteDatabase db, String table, String type, List<String> ids) throws Exception {
        JSONArray out = new JSONArray();
        for (String id : ids) {
            JSONObject item = readItem(db, table, type, id);
            if (item != null) out.put(item);
        }
        return out;
    }

    private static JSONObject readItem(SQLiteDatabase db, String table, String type, String id) throws Exception {
        try (Cursor row = db.rawQuery("SELECT payload FROM " + table + " WHERE id=?", new String[]{id})) {
            if (!row.moveToFirst()) return null;
            JSONObject item = new JSONObject(row.getString(0));
            if ("relation".equals(type) && (isPendingRelation(item) || isSharedActivity(item.optString("predicate")))) return null;
            item.put("targetType", type);
            item.put("targetId", id);
            if ("event".equals(type)) item.put("participants", participants(db, id));
            if ("relation".equals(type)) {
                item.put("fromName", entityName(db, item.optString("fromEntityId")));
                item.put("toName", entityName(db, item.optString("toEntityId")));
            }
            if ("fact".equals(type)) {
                String subject = item.optString("subjectEntityId");
                item.put("subjectName", subject.isEmpty() ? "我" : entityName(db, subject));
            }
            if ("observation".equals(type)) {
                String subject = item.optString("subjectEntityId");
                item.put("subjectName", subject.isEmpty() ? "我" : entityName(db, subject));
            }
            item.put("evidence", evidenceForTarget(db, type, id));
            return item;
        }
    }

    static JSONArray participants(SQLiteDatabase db, String eventId) throws Exception {
        JSONArray out = new JSONArray();
        try (Cursor rows = db.rawQuery(
            "SELECT p.entity_id,MIN(p.role),e.name FROM memory_event_participants p LEFT JOIN memory_entities e ON e.id=p.entity_id WHERE p.event_id=? GROUP BY p.entity_id,e.name",
            new String[]{eventId}
        )) {
            while (rows.moveToNext()) out.put(new JSONObject().put("entityId", rows.getString(0))
                .put("role", rows.getString(1)).put("name", rows.getString(2) == null ? "" : rows.getString(2)));
        }
        return out;
    }

    private static String entityName(SQLiteDatabase db, String id) {
        try (Cursor row = db.rawQuery("SELECT name FROM memory_entities WHERE id=?", new String[]{id})) {
            return row.moveToFirst() ? row.getString(0) : "";
        }
    }

    private static JSONArray evidenceForTarget(SQLiteDatabase db, String type, String id) throws Exception {
        JSONArray out = new JSONArray();
        try (Cursor rows = db.rawQuery(
            "SELECT l.id,l.role,l.modality,l.confirmation,e.id,e.source_kind,e.record_id,e.message_id,"
                + "e.source_version,e.field,e.start_offset,e.end_offset FROM memory_evidence_links l "
                + "JOIN memory_evidence e ON e.id=l.evidence_id WHERE l.target_type=? AND l.target_id=? AND l.revoked=0",
            new String[]{type, id}
        )) {
            while (rows.moveToNext()) out.put(evidenceJson(db, rows, true).put("targetType", type).put("targetId", id));
        }
        return out;
    }

    private static JSONArray evidenceForRecord(SQLiteDatabase db, String recordId) throws Exception {
        JSONArray out = new JSONArray();
        try (Cursor rows = db.rawQuery(
            "SELECT l.id,l.role,l.modality,l.confirmation,e.id,e.source_kind,e.record_id,e.message_id,"
                + "e.source_version,e.field,e.start_offset,e.end_offset FROM memory_evidence e "
                + "LEFT JOIN memory_evidence_links l ON l.evidence_id=e.id AND l.revoked=0 "
                + "WHERE e.record_id=? OR e.message_id IN(SELECT message_id FROM memory_record_chat_sources WHERE record_id=?)",
            new String[]{recordId, recordId}
        )) {
            while (rows.moveToNext()) out.put(evidenceJson(db, rows, true));
        }
        return out;
    }

    private static JSONObject evidenceJson(SQLiteDatabase db, Cursor row, boolean withLink) throws Exception {
        String quote = quote(db, row.getString(6), row.getString(7), row.getString(9), row.getInt(10), row.getInt(11));
        JSONObject out = new JSONObject().put("evidenceId", row.getString(4)).put("sourceKind", row.getString(5))
            .put("recordId", row.getString(6)).put("messageId", row.getString(7)).put("sourceVersion", row.getLong(8))
            .put("field", row.getString(9)).put("start", row.getInt(10)).put("end", row.getInt(11)).put("text", quote);
        if (withLink) out.put("linkId", row.getString(0) == null ? "" : row.getString(0))
            .put("role", row.getString(1) == null ? "" : row.getString(1))
            .put("modality", row.getString(2) == null ? "" : row.getString(2))
            .put("confirmation", row.getString(3) == null ? "" : row.getString(3));
        return out;
    }

    private static String quote(SQLiteDatabase db, String recordId, String messageId, String field, int start, int end) {
        String source = "";
        if (recordId != null && !recordId.isEmpty() && !"capture_reply_text".equals(field)) {
            try (Cursor row = db.rawQuery("SELECT payload FROM records WHERE id=?", new String[]{recordId})) {
                if (row.moveToFirst()) source = new JSONObject(row.getString(0)).optString(field, "");
            } catch (Exception ignored) {}
        } else if (messageId != null && !messageId.isEmpty()) {
            try (Cursor row = db.rawQuery("SELECT payload FROM messages WHERE id=?", new String[]{messageId})) {
                if (row.moveToFirst()) source = new JSONObject(row.getString(0)).optString("text", "");
            } catch (Exception ignored) {}
        }
        if (start < 0 || end > source.length() || start >= end) return "";
        return source.substring(start, end);
    }

    public static JSONObject personProfile(SQLiteDatabase db, String entityId) throws Exception {
        create(db);
        LifePeople people=LifePeople.load(db);
        String personId=people.id(entityId);
        if(personId.isEmpty())throw new Exception("此线索没有明确指向某位人物，请查看原记录");
        try (Cursor row = db.rawQuery("SELECT payload FROM memory_entities WHERE id=?",new String[]{personId})) {
            if (!row.moveToFirst()) throw new Exception("人物不存在");
            JSONObject out=new JSONObject(row.getString(0)).put("id",personId).put("kind","person");
            Set<String> aliases=new LinkedHashSet<>(),relations=new LinkedHashSet<>(),events=new LinkedHashSet<>(),
                facts=new LinkedHashSet<>(),observations=new LinkedHashSet<>();
            JSONArray evidence=new JSONArray();
            List<String> members=people.members(personId);
            Map<String,JSONObject> records=new LinkedHashMap<>();
            for(String member:members){
                collectIds(db,aliases,"SELECT alias FROM memory_entity_aliases WHERE entity_id=? ORDER BY alias",member);
                collectIds(db,relations,"SELECT id FROM memory_relations WHERE from_entity_id=? OR to_entity_id=? ORDER BY updated_at DESC",member,member);
                collectIds(db,events,"SELECT DISTINCT event_id FROM memory_event_participants WHERE entity_id=? ORDER BY event_id DESC",member);
                collectIds(db,facts,"SELECT id FROM memory_facts WHERE subject_entity_id=? ORDER BY updated_at DESC",member);
                collectIds(db,observations,"SELECT id FROM memory_observations WHERE subject_entity_id=? ORDER BY updated_at DESC",member);
                JSONArray source=evidenceForTarget(db,"entity",member);
                for(int i=0;i<source.length();i++)evidence.put(source.get(i));
                addPersonEvidence(db,records,"entity",member);
            }
            aliases.removeIf(alias->!LifePeople.usable(alias));
            JSONArray visibleRelations=new JSONArray();
            Set<String> relationKeys=new HashSet<>();
            for(String relationId:relations){
                JSONObject edge=readItem(db,"memory_relations","relation",relationId);
                if(edge==null||!projectRelation(people,edge,relationKeys))continue;
                visibleRelations.put(edge);addPersonEvidence(db,records,"relation",relationId);
            }
            for(String id:events)addPersonEvidence(db,records,"event",id);
            for(String id:facts)addPersonEvidence(db,records,"fact",id);
            for(String id:observations)addPersonEvidence(db,records,"observation",id);
            return out.put("aliases",new JSONArray(aliases)).put("evidence",evidence)
                .put("relations",visibleRelations).put("events",readByType(db,"memory_events","event",new ArrayList<>(events)))
                .put("facts",readByType(db,"memory_facts","fact",new ArrayList<>(facts)))
                .put("observations",readByType(db,"memory_observations","observation",new ArrayList<>(observations)))
                .put("records",new JSONArray(records.values()));
        }
    }

    private static void collectIds(SQLiteDatabase db,Set<String> out,String query,String... arguments){
        try(Cursor rows=db.rawQuery(query,arguments)){while(rows.moveToNext())out.add(rows.getString(0));}
    }

    private static boolean projectRelation(LifePeople people,JSONObject edge,Set<String> keys) throws Exception {
        String from=people.id(edge.optString("fromEntityId")),to=people.id(edge.optString("toEntityId"));
        if(from.isEmpty()||to.isEmpty()||from.equals(to)||isSharedActivity(edge.optString("predicate")))return false;
        String key=from+"|"+to+"|"+LifeKnowledgeIndex.normalize(edge.optString("predicate"));
        if(!keys.add(key))return false;
        edge.put("fromEntityId",from).put("toEntityId",to).put("fromName",people.name(from)).put("toName",people.name(to));
        return true;
    }

    private static boolean isPendingRelation(JSONObject relation) {
        return "ai_candidate".equals(relation.optString("confirmation")) || "candidate".equals(relation.optString("lifecycle"));
    }

    private static void addPersonEvidence(SQLiteDatabase db, Map<String, JSONObject> rows, String type, String id) throws Exception {
        try (Cursor cursor = db.rawQuery(
            "SELECT l.id,l.role,l.modality,l.confirmation,e.id,e.source_kind,e.record_id,e.message_id,"
                + "e.source_version,e.field,e.start_offset,e.end_offset,"
                + "CASE WHEN e.record_id!='' THEN e.record_id ELSE (SELECT m.record_id FROM memory_record_chat_sources m WHERE m.message_id=e.message_id LIMIT 1) END "
                + "FROM memory_evidence_links l JOIN memory_evidence e ON e.id=l.evidence_id "
                + "WHERE l.target_type=? AND l.target_id=? AND l.revoked=0 "
                + "AND (e.record_id!='' OR EXISTS(SELECT 1 FROM memory_record_chat_sources m WHERE m.message_id=e.message_id))",
            new String[]{type, id}
        )) {
            while (cursor.moveToNext()) {
                String recordRef = cursor.getString(12);
                JSONObject evidence = evidenceJson(db, cursor, true);
                evidence.put("recordId", recordRef);
                boolean chatSource = evidence.optString("sourceKind").equals("message");
                if (chatSource) evidence.put("sourceVersion", 0).put("start", 0).put("end", 0);
                JSONObject previous = rows.get(recordRef);
                if (previous == null || (!chatSource && previous.optString("sourceKind").equals("message"))) {
                    String title = "";
                    try (Cursor record = db.rawQuery("SELECT title,date FROM records WHERE id=?", new String[]{recordRef})) {
                        if (record.moveToFirst()) title = record.getString(1) + " · " + record.getString(0);
                    }
                    rows.put(recordRef, evidence.put("recordTitle", title));
                }
            }
        }
    }

    public static JSONObject graph(SQLiteDatabase db) throws Exception {
        create(db);
        LifePeople people=LifePeople.load(db);
        Map<String,Integer> counts=new LinkedHashMap<>();
        JSONArray nodes=new JSONArray(),edges=new JSONArray();
        Set<String> relationKeys=new HashSet<>();
        try(Cursor rows=db.rawQuery("SELECT id FROM memory_entities WHERE status='active' AND kind='person' ORDER BY name",null)){
            while(rows.moveToNext()){
                String raw=rows.getString(0),id=people.id(raw);
                if(id.isEmpty())continue;
                int count=evidenceForTarget(db,"entity",raw).length();
                if(count>0)counts.merge(id,count,Integer::sum);
            }
        }
        for(Map.Entry<String,Integer> entry:counts.entrySet())nodes.put(new JSONObject().put("id",entry.getKey())
            .put("kind","person").put("name",people.name(entry.getKey())).put("evidenceCount",entry.getValue()));
        try(Cursor rows=db.rawQuery("SELECT payload FROM memory_relations WHERE lifecycle='active' AND confirmation!='ai_candidate' "
            +"ORDER BY updated_at DESC",null)){
            while(rows.moveToNext()){
                JSONObject edge=new JSONObject(rows.getString(0));
                if(isPendingRelation(edge)||!projectRelation(people,edge,relationKeys))continue;
                String from=edge.getString("fromEntityId"),to=edge.getString("toEntityId");
                if(!counts.containsKey(from)||!counts.containsKey(to))continue;
                edges.put(edge.put("kind","relation").put("evidence",evidenceForTarget(db,"relation",edge.optString("id"))));
            }
        }
        try(Cursor rows=db.rawQuery(
            "SELECT e.id,e.payload FROM memory_events e WHERE e.status='completed' AND e.confirmation!='ai_candidate' AND "
                +"(SELECT COUNT(*) FROM memory_event_participants p WHERE p.event_id=e.id)>=2 "
                +"ORDER BY e.updated_at DESC LIMIT 120",null)){
            while(rows.moveToNext()){
                JSONObject event=new JSONObject(rows.getString(1));
                JSONArray participants=participants(db,event.getString("id"));
                Set<String> matched=new LinkedHashSet<>();
                for(int i=0;i<participants.length();i++){
                    String id=people.id(participants.getJSONObject(i).getString("entityId"));
                    if(counts.containsKey(id))matched.add(id);
                }
                List<String> ids=new ArrayList<>(matched);
                for(int i=0;i<ids.size();i++)for(int j=i+1;j<ids.size();j++){
                    String from=ids.get(i),to=ids.get(j);
                    edges.put(new JSONObject().put("kind","event").put("id","event:"+event.getString("id")+":"+i+":"+j)
                        .put("fromEntityId",from).put("toEntityId",to)
                        .put("fromName",people.name(from)).put("toName",people.name(to))
                        .put("predicate",event.optString("title","共同事件")).put("label",event.optString("title","共同事件"))
                        .put("localDate",event.optString("localDate",""))
                        .put("evidence",evidenceForTarget(db,"event",event.getString("id"))));
                }
            }
        }
        return new JSONObject().put("nodes",nodes).put("edges",edges);
    }

    public static JSONObject search(SQLiteDatabase db, JSONObject p) throws Exception {
        return search(db, p, false);
    }

    private static JSONObject search(SQLiteDatabase db, JSONObject p, boolean forReview) throws Exception {
        create(db);
        String query = p.optString("query").trim();
        int limit = Math.max(1, Math.min(12, p.optInt("limit", 6)));
        String dateStart = p.optString("dateStart", "").trim(), dateEnd = p.optString("dateEnd", "").trim();
        if (!dateStart.isEmpty() && !dateStart.matches("\\d{4}-\\d{2}-\\d{2}")) throw new Exception("开始日期格式无效");
        if (!dateEnd.isEmpty() && !dateEnd.matches("\\d{4}-\\d{2}-\\d{2}")) throw new Exception("结束日期格式无效");
        if (!dateStart.isEmpty() && !dateEnd.isEmpty() && dateStart.compareTo(dateEnd) > 0) throw new Exception("开始日期不能晚于结束日期");
        List<String> terms = new ArrayList<>();
        if (!query.isEmpty()) terms.add(query);
        JSONArray keywords = p.optJSONArray("keywords");
        if (keywords != null) for (int i = 0; i < keywords.length() && i < 8; i++) {
            String value = keywords.optString(i).trim();
            if (!value.isEmpty()) terms.add(value);
        }
        List<String> needles = new ArrayList<>();
        for (String term : terms) {
            String normalized = LifeKnowledgeIndex.normalize(term);
            if (!normalized.isEmpty() && !needles.contains(normalized)) needles.add(normalized);
        }
        String needle = LifeKnowledgeIndex.normalize(query + " " + String.join(" ", terms));
        JSONObject knowledge = LifeKnowledgeIndex.search(db, terms, limit);
        List<JSONObject> memory = new ArrayList<>();
        LifePeople people=LifePeople.load(db);
        Set<String> projectedRelations=new HashSet<>();
        int memoryTotal = 0;
        String[][] memoryTypes = {
            {"memory_entities", "entity"}, {"memory_facts", "fact"}, {"memory_events", "event"},
            {"memory_relations", "relation"}, {"memory_observations", "observation"}
        };
        for (String[] memoryType : memoryTypes) {
            try (Cursor rows = db.rawQuery("SELECT payload FROM " + memoryType[0], null)) {
                while (rows.moveToNext()) {
                    JSONObject item = new JSONObject(rows.getString(0));
                    if ("entity".equals(memoryType[1])&&"person".equals(item.optString("kind"))&&people.id(item.optString("id")).isEmpty())continue;
                    if ("relation".equals(memoryType[1]) && ((!forReview && isPendingRelation(item))
                        || !projectRelation(people,item,projectedRelations))) continue;
                    if (!dateStart.isEmpty() || !dateEnd.isEmpty()) {
                        if (!Arrays.asList("entity", "fact").contains(memoryType[1])
                            && !withinDate(item, memoryType[1], dateStart, dateEnd)) continue;
                    }
                    int score = multiScore(item.toString(), needles);
                    if (score <= 0) continue;
                    memoryTotal++;
                    JSONObject result = new JSONObject().put("sourceType", "memory_" + memoryType[1])
                        .put("sourceId", item.optString("id")).put("kind", memoryType[1])
                        .put("title", item.optString("title", item.optString("name", item.optString("predicate", "人物记录"))))
                        .put("text", item.optString("description", item.optString("label", item.optString("objectText", item.optString("predicate", "")))))
                        .put("confirmation", item.optString("confirmation")).put("modality", item.optString("modality"))
                        .put("lifecycle", item.optString("lifecycle")).put("localDate", item.optString("localDate", item.optString("localFrom", "")))
                        .put("localEndDate", item.optString("localEndDate", item.optString("localTo", "")))
                        .put("score", score);
                    if ("relation".equals(memoryType[1])) {
                        result.put("title", entityName(db, item.optString("fromEntityId")) + " → " + entityName(db, item.optString("toEntityId")))
                            .put("text", item.optString("predicate"));
                    }
                    memory.add(result);
                }
            }
        }
        boolean recency = needle.matches(".*(最近|上次|上一次|最新).*");
        memory.sort((a, b) -> {
            if (recency) {
                int date = b.optString("localDate", "").compareTo(a.optString("localDate", ""));
                if (date != 0) return date;
            }
            int score = Integer.compare(b.optInt("score"), a.optInt("score"));
            return score != 0 ? score : b.optString("localDate", "").compareTo(a.optString("localDate", ""));
        });
        JSONArray memoryItems = new JSONArray();
        for (int i = 0; i < memory.size() && i < limit; i++) memoryItems.put(memory.get(i));
        JSONArray wiki = new JSONArray();
        int wikiTotal = 0;
        try (Cursor rows = db.rawQuery("SELECT id,payload FROM wiki_pages", null)) {
            while (rows.moveToNext()) {
                JSONObject page = new JSONObject(rows.getString(1));
                String text = page.optString("topic") + "\n" + page.optString("summary");
                int score = multiScore(text, needles);
                if (score <= 0) continue;
                wikiTotal++;
                String snippet = page.optString("summary");
                if (snippet.length() > 800) snippet = snippet.substring(0, 800);
                if (wiki.length() < limit) wiki.put(new JSONObject().put("sourceType", "wiki_page")
                    .put("sourceId", rows.getString(0)).put("title", page.optString("topic"))
                    .put("text", snippet).put("score", score));
            }
        }
        JSONArray records = new JSONArray();
        int recordTotal = 0;
        RecordIndex.list(db);
        try (Cursor rows = db.rawQuery("SELECT id,summary,search_text FROM record_list_index", null)) {
            while (rows.moveToNext()) {
                JSONObject record = new JSONObject(rows.getString(1));
                String recordDate = record.optString("date");
                if ((!dateStart.isEmpty() && recordDate.compareTo(dateStart) < 0)
                    || (!dateEnd.isEmpty() && recordDate.compareTo(dateEnd) > 0)) continue;
                int score = multiScore(rows.getString(2), needles);
                if (score <= 0) continue;
                recordTotal++;
                if (records.length() < limit) records.put(new JSONObject().put("sourceType", "record")
                    .put("sourceId", rows.getString(0)).put("title", record.optString("title"))
                    .put("text", record.optString("note")).put("date", record.optString("date")).put("score", score));
            }
        }
        return new JSONObject().put("query", query).put("families", new JSONObject()
                .put("knowledge", knowledge.optInt("total")).put("memory", memoryTotal)
                .put("wiki", wikiTotal).put("records", recordTotal))
            .put("knowledge", knowledge.optJSONArray("items")).put("memory", memoryItems)
            .put("wiki", wiki).put("records", records)
            .put("coverage", new JSONObject().put("knowledgeRevision", knowledge.optInt("revision"))
                .put("dateStart", dateStart).put("dateEnd", dateEnd)
                .put("searched", new JSONArray(Arrays.asList("mindmap", "cards", "knowledge_graph", "sop", "memory", "wiki", "records"))));
    }

    private static int multiScore(String text, List<String> needles) {
        int score = 0;
        for (String needle : needles) score += LifeKnowledgeIndex.score(text, needle);
        return score;
    }

    private static boolean withinDate(JSONObject item, String kind, String start, String end) {
        String from = item.optString("localDate", item.optString("localFrom", item.optString("localStart", "")));
        String to = item.optString("localEndDate", item.optString("localTo", item.optString("localEnd", from)));
        if (from.isEmpty()) return false;
        if (to.isEmpty()) to = from;
        return (start.isEmpty() || to.compareTo(start) >= 0) && (end.isEmpty() || from.compareTo(end) <= 0);
    }

    public static JSONObject readSource(SQLiteDatabase db, String sourceType, String sourceId) throws Exception {
        create(db);
        if (sourceType.startsWith("knowledge_")) {
            JSONObject doc = LifeKnowledgeIndex.read(db, sourceId);
            if (doc == null) throw new Exception("这条知识已经不存在或已经更新");
            return doc;
        }
        if ("wiki_page".equals(sourceType)) {
            try (Cursor row = db.rawQuery("SELECT payload FROM wiki_pages WHERE id=?", new String[]{sourceId})) {
                if (!row.moveToFirst()) throw new Exception("Wiki 页面不存在");
                JSONObject page = new JSONObject(row.getString(0));
                return new JSONObject().put("sourceType", sourceType).put("id", "wiki:" + sourceId)
                    .put("sourceId", sourceId).put("title", page.optString("topic")).put("text", page.optString("summary"))
                    .put("version", 1).put("metadata", page);
            }
        }
        String type = sourceType.substring(7);
        if (!Arrays.asList("entity", "fact", "event", "relation", "observation").contains(type)) throw new Exception("不支持的记忆来源");
        if ("entity".equals(type) && !LifePeople.load(db).id(sourceId).isEmpty()) {
            JSONObject profile = personProfile(db, sourceId);
            StringBuilder summary = new StringBuilder();
            JSONArray facts = profile.optJSONArray("facts"), events = profile.optJSONArray("events");
            JSONArray relations = profile.optJSONArray("relations"), observations = profile.optJSONArray("observations");
            if (facts != null) for (int i = 0; i < facts.length(); i++) summary.append("事实：").append(facts.getJSONObject(i).optString("predicate")).append(' ')
                .append(facts.getJSONObject(i).optString("objectText")).append('\n');
            if (events != null) for (int i = 0; i < events.length(); i++) {
                JSONObject event = events.getJSONObject(i);
                summary.append("事件：").append(event.optString("localDate", "时间未知")).append(' ').append(event.optString("title")).append('\n');
            }
            if (relations != null) for (int i = 0; i < relations.length(); i++) {
                JSONObject relation = relations.getJSONObject(i);
                summary.append("关系：").append(relation.optString("fromName")).append(" → ").append(relation.optString("toName"))
                    .append(' ').append(relation.optString("predicate")).append('\n');
            }
            if (observations != null) for (int i = 0; i < observations.length(); i++) summary.append("观察：")
                .append(observations.getJSONObject(i).optString("label")).append('\n');
            JSONArray records = profile.optJSONArray("records");
            if (records != null) for (int i = 0; i < records.length(); i++) summary.append("相关记录：")
                .append(records.getJSONObject(i).optString("recordTitle")).append('\n');
            profile.put("sourceType", sourceType).put("sourceId", sourceId).put("id", "memory:entity:" + sourceId)
                .put("version", personVersion(db, sourceId)).put("title", profile.optString("name", "人物档案"))
                .put("text", summary.toString());
            return profile;
        }
        if ("event".equals(type)) sourceId = LifeEventDeduplication.canonicalId(db, sourceId);
        JSONObject item = readItem(db, tableForType(type), type, sourceId);
        if (item == null) throw new Exception("这条记忆已经不存在或已经更新");
        String title = item.optString("title");
        if (title.isEmpty() && "fact".equals(type)) title = item.optString("predicate");
        if (title.isEmpty()) title = item.optString("name", item.optString("label", "人物记录"));
        String body = item.optString("description");
        if (body.isEmpty()) body = item.optString("objectText");
        if (body.isEmpty()) body = item.optString("label");
        if (body.isEmpty()) body = item.optString("predicate");
        if("event".equals(type)){
            JSONArray evidence=item.optJSONArray("evidence");
            Map<String,String> related=new LinkedHashMap<>();
            Set<String> sources=new HashSet<>();
            if(evidence!=null)for(int i=0;i<evidence.length();i++){
                String recordId=evidence.getJSONObject(i).optString("recordId");
                if(recordId.isEmpty()||!sources.add(recordId))continue;
                JSONObject capture=LifeCaptureStore.details(db,recordId);
                if(capture==null)continue;
                JSONArray links=capture.getJSONArray("related");
                for(int j=0;j<links.length()&&related.size()<5;j++){
                    JSONObject link=links.getJSONObject(j);related.putIfAbsent(link.optString("id"),link.optString("title"));
                }
            }
            if(!related.isEmpty())body+="\n可能相关的生活记录（用于回看，同行者和经过待核对）："+String.join("、",related.values());
        }
        item.put("sourceType", sourceType).put("sourceId", sourceId).put("id", "memory:" + type + ":" + sourceId)
            .put("version", item.optLong("updatedAt", 0)).put("title", title).put("text", body);
        return item;
    }

    public static JSONObject review(SQLiteDatabase db, JSONObject p) throws Exception {
        create(db);
        String action = p.optString("action"), type = p.optString("targetType"), id = p.optString("targetId");
        if (!Arrays.asList("fact", "relation", "observation", "event").contains(type)) throw new Exception("不支持确认这类记忆");
        if (!Arrays.asList("confirm", "revoke", "correct").contains(action)) throw new Exception("不支持的记忆操作");
        long now = System.currentTimeMillis();
        db.beginTransaction();
        try {
            if ("correct".equals(action)) {
                String value = p.optString("value").trim();
                if (value.isEmpty()) throw new Exception("纠正内容不能为空");
                String table = tableForType(type);
                try (Cursor row = db.rawQuery("SELECT payload FROM " + table + " WHERE id=?", new String[]{id})) {
                    if (!row.moveToFirst()) throw new Exception("目标记忆不存在");
                    JSONObject payload = new JSONObject(row.getString(0)).put("updatedAt", now);
                    ContentValues v = new ContentValues();
                    v.put("payload", payload.toString());
                    v.put("updated_at", now);
                    if ("fact".equals(type)) {
                        payload.put("objectText", value);
                        v.put("object_text", value);
                        String subjectKey = payload.optString("subjectEntityId").isEmpty() ? "self" : payload.optString("subjectEntityId");
                        String key = hash(subjectKey + "|" + payload.optString("predicate") + "|"
                            + LifeKnowledgeIndex.normalize(value) + "|" + payload.optString("polarity", "positive"));
                        payload.put("canonical_key", key);
                        v.put("canonical_key", key); v.put("payload", payload.toString());
                    } else if ("relation".equals(type)) {
                        payload.put("predicate", value);
                        v.put("predicate", value);
                        String key = hash(payload.optString("fromEntityId") + "|" + value + "|" + payload.optString("toEntityId"));
                        payload.put("canonical_key", key);
                        v.put("canonical_key", key); v.put("payload", payload.toString());
                    } else if ("observation".equals(type)) {
                        payload.put("label", value);
                        v.put("label", value); v.put("payload", payload.toString());
                    } else if ("event".equals(type)) {
                        payload.put("title", value);
                        v.put("title", value); v.put("payload", payload.toString());
                    }
                    db.update(table, v, "id=?", new String[]{id});
                }
            } else if ("confirm".equals(action)) {
                String table = tableForType(type);
                try (Cursor row = db.rawQuery("SELECT payload FROM " + table + " WHERE id=?", new String[]{id})) {
                    if (!row.moveToFirst()) throw new Exception("目标记忆不存在");
                    JSONObject payload = new JSONObject(row.getString(0)).put("confirmation", "user_confirmed").put("lifecycle", "active").put("updatedAt", now);
                    ContentValues v = new ContentValues(); v.put("confirmation", "user_confirmed"); v.put("payload", payload.toString()); v.put("updated_at", now);
                    if (!"event".equals(type)) v.put("lifecycle", "active");
                    db.update(table, v, "id=?", new String[]{id});
                }
            } else {
                String linkId = p.optString("linkId");
                ContentValues v = new ContentValues(); v.put("revoked", 1); v.put("revoke_reason", p.optString("reason", "用户撤销"));
                int changed = 0;
                if (!linkId.isEmpty()) {
                    if (db.update("memory_evidence_links", v, "id=? AND target_type=? AND target_id=?", new String[]{linkId, type, id}) != 1)
                        throw new Exception("证据关联不存在或已撤销");
                    changed = 1;
                    if ("fact".equals(type)) {
                        String evidence = "";
                        try (Cursor row = db.rawQuery("SELECT evidence_id FROM memory_evidence_links WHERE id=?", new String[]{linkId})) {
                            if (row.moveToFirst()) evidence = row.getString(0);
                        }
                        if (!evidence.isEmpty()) db.delete("memory_fact_assertions", "fact_id=? AND evidence_id=?", new String[]{id, evidence});
                    }
                } else {
                    List<String> evidenceIds = new ArrayList<>();
                    try (Cursor row = db.rawQuery(
                        "SELECT evidence_id FROM memory_evidence_links WHERE target_type=? AND target_id=? AND revoked=0",
                        new String[]{type, id}
                    )) { while (row.moveToNext()) evidenceIds.add(row.getString(0)); }
                    changed = db.update("memory_evidence_links", v, "target_type=? AND target_id=? AND revoked=0", new String[]{type, id});
                    if ("fact".equals(type)) for (String evidence : evidenceIds)
                        db.delete("memory_fact_assertions", "fact_id=? AND evidence_id=?", new String[]{id, evidence});
                }
                if (changed == 0) throw new Exception("证据关联不存在或已撤销");
                recompute(db);
            }
            ContentValues log = new ContentValues(); log.put("id", "ov-" + UUID.randomUUID()); log.put("target_type", type);
            log.put("target_id", id); log.put("action", action); log.put("value", p.toString()); log.put("created_at", now);
            db.insertOrThrow("memory_overrides", null, log);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        return new JSONObject().put("ok", true);
    }

    public static JSONArray reviewOptions(SQLiteDatabase db, String query) throws Exception {
        JSONObject found = search(db, new JSONObject().put("query", query == null ? "" : query).put("limit", 12), true);
        JSONArray out = new JSONArray(), memory = found.optJSONArray("memory");
        if (memory == null) return out;
        for (int i = 0; i < memory.length(); i++) {
            JSONObject item = memory.getJSONObject(i);
            String kind = item.optString("kind");
            if (!Arrays.asList("fact", "relation", "observation", "event").contains(kind)) continue;
            out.put(new JSONObject().put("id", item.optString("sourceId")).put("type", kind)
                .put("label", item.optString("title")).put("value", item.optString("text"))
                .put("localDate", item.optString("localDate", ""))
                .put("confirmation", item.optString("confirmation", "")));
        }
        return out;
    }

    static boolean verifySources(SQLiteDatabase db, JSONArray sources) throws Exception {
        create(db);
        for (int i = 0; i < sources.length(); i++) {
            JSONObject source = sources.getJSONObject(i);
            String type = source.optString("sourceType"), id = source.optString("sourceId");
            long version = source.optLong("version", -1);
            if (type.startsWith("knowledge_")) {
                JSONObject doc = LifeKnowledgeIndex.read(db, id);
                if (doc == null || doc.optLong("version", -2) != version) return false;
            } else if ("wiki_page".equals(type)) {
                try (Cursor row = db.rawQuery("SELECT id FROM wiki_pages WHERE id=?", new String[]{id})) {
                    if (!row.moveToFirst()) return false;
                }
            } else if (type.startsWith("memory_")) {
                String table = tableForType(type.substring(7));
                if ("memory_entities".equals(table)) {
                    if (personVersion(db, id) != version) return false;
                    continue;
                }
                try (Cursor row = db.rawQuery("SELECT updated_at FROM " + table + " WHERE id=?", new String[]{id})) {
                    if (!row.moveToFirst() || row.getLong(0) != version) return false;
                }
            }
        }
        return true;
    }

    private static long personVersion(SQLiteDatabase db, String id) throws Exception {
        long version = 0;
        String[] queries = {
            "SELECT updated_at FROM memory_entities WHERE id=?",
            "SELECT MAX(updated_at) FROM memory_facts WHERE subject_entity_id=?",
            "SELECT MAX(updated_at) FROM memory_relations WHERE from_entity_id=? OR to_entity_id=?",
            "SELECT MAX(e.updated_at) FROM memory_events e JOIN memory_event_participants p ON p.event_id=e.id WHERE p.entity_id=?",
            "SELECT MAX(updated_at) FROM memory_observations WHERE subject_entity_id=?"
        };
        for (int i = 0; i < queries.length; i++) {
            String[] args = i == 2 ? new String[]{id, id} : new String[]{id};
            try (Cursor row = db.rawQuery(queries[i], args)) {
                if (row.moveToFirst() && !row.isNull(0)) version = Math.max(version, row.getLong(0));
            }
        }
        return version;
    }

    static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(String.valueOf(value).getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte b : digest) out.append(String.format(Locale.ROOT, "%02x", b & 255));
            return out.toString();
        } catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }

    private LifeMemoryStore() {}
}
