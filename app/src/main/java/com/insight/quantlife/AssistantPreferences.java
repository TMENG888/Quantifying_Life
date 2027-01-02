package com.insight.quantlife;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;

/** User-owned preferences, with unconfirmed suggestions kept out of answer context. */
final class AssistantPreferences {
    private AssistantPreferences() {}

    static void create(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS assistant_preferences (id TEXT PRIMARY KEY, fingerprint TEXT UNIQUE NOT NULL, state TEXT NOT NULL, updated INTEGER NOT NULL, payload TEXT NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS assistant_preference_sources (preference TEXT NOT NULL, message TEXT NOT NULL, day TEXT NOT NULL, excerpt TEXT NOT NULL, explicit INTEGER NOT NULL, PRIMARY KEY(preference,message))");
        db.execSQL("CREATE TABLE IF NOT EXISTS assistant_preference_ignored (fingerprint TEXT PRIMARY KEY)");
        db.execSQL("CREATE INDEX IF NOT EXISTS assistant_preference_message ON assistant_preference_sources(message)");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS assistant_preference_remove_message AFTER DELETE ON messages BEGIN "
                + "DELETE FROM assistant_preferences WHERE state='candidate' AND id IN (SELECT preference FROM assistant_preference_sources WHERE message=OLD.id) AND id NOT IN (SELECT preference FROM assistant_preference_sources WHERE message<>OLD.id); "
                + "DELETE FROM assistant_preference_sources WHERE message=OLD.id; END");
    }

    static Object execute(SQLiteDatabase db, JSONObject request) throws Exception {
        String command = request.optString("command");
        if ("list".equals(command)) return list(db, false);
        if ("active".equals(command)) return list(db, true);
        db.beginTransaction();
        try {
            Object result;
            switch (command) {
                case "observe": result = observe(db, request); break;
                case "save": result = save(db, request); break;
                case "delete": result = delete(db, request); break;
                default: throw new Exception("偏好操作无效");
            }
            db.setTransactionSuccessful();
            return result;
        } finally {
            db.endTransaction();
        }
    }

    static void removeMessageSource(SQLiteDatabase db,String id){
        db.execSQL("DELETE FROM assistant_preferences WHERE state='candidate' "
            +"AND id IN (SELECT preference FROM assistant_preference_sources WHERE message=?) "
            +"AND id NOT IN (SELECT preference FROM assistant_preference_sources WHERE message<>?)",new Object[]{id,id});
        db.delete("assistant_preference_sources","message=?",new String[]{id});
    }

    private static JSONObject fields(JSONObject raw) throws Exception {
        String topic = field(raw, "topic", 40, true);
        String value = field(raw, "value", 160, true);
        String scope = field(raw, "scope", 120, false);
        return new JSONObject().put("topic", topic).put("value", value).put("scope", scope);
    }

    private static String field(JSONObject raw, String name, int limit, boolean required) throws Exception {
        Object input = raw.opt(name);
        String text = input instanceof String ? ((String)input).trim() : "";
        if (required && text.isEmpty() || text.length() > limit || text.codePoints().anyMatch(Character::isISOControl))
            throw new Exception("请检查偏好主题、内容或适用场景的长度");
        if (text.matches("(?isu).*(?:密码|验证码|私钥|银行卡号|身份证号|\\bPIN\\b|\\bpassword\\b|\\bapi[ _-]?key\\b|[A-Fa-f0-9]{32,}|[0-9]{12,}|[-+]?\\d{1,3}\\.\\d{3,}[,，]\\s*[-+]?\\d{1,3}\\.\\d{3,}).*"))
            throw new Exception("偏好中不能保存凭据、证件号码或精确坐标");
        return text;
    }

    private static String fingerprint(JSONObject p) throws Exception {
        String normalized = Normalizer.normalize(p.getString("topic") + "|" + p.getString("value") + "|" + p.getString("scope"), Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{P}&&[^|]]+", "");
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8));
        return android.util.Base64.encodeToString(digest, android.util.Base64.NO_WRAP);
    }

    private static String lookup(SQLiteDatabase db, String sql, String key) {
        try (Cursor rows = db.rawQuery(sql, new String[]{key})) {
            return rows.moveToFirst() ? rows.getString(0) : "";
        }
    }

    private static void write(SQLiteDatabase db, String id, String key, String state, JSONObject p, long version) {
        ContentValues values = new ContentValues();
        values.put("id", id);
        values.put("fingerprint", key);
        values.put("state", state);
        values.put("updated", version);
        values.put("payload", p.toString());
        if (db.update("assistant_preferences", values, "id=?", new String[]{id}) == 0)
            db.insertOrThrow("assistant_preferences", null, values);
    }

    private static long version(SQLiteDatabase db, String id) {
        String found = lookup(db, "SELECT updated FROM assistant_preferences WHERE id=?", id);
        return found.isEmpty() ? 0 : Long.parseLong(found);
    }

    private static void ignore(SQLiteDatabase db, String key) {
        ContentValues values = new ContentValues();
        values.put("fingerprint", key);
        db.insertWithOnConflict("assistant_preference_ignored", null, values, SQLiteDatabase.CONFLICT_IGNORE);
    }

    private static boolean save(SQLiteDatabase db, JSONObject request) throws Exception {
        JSONObject item = fields(request.getJSONObject("item"));
        String id = request.optString("id"), key = fingerprint(item);
        String matching = lookup(db, "SELECT id FROM assistant_preferences WHERE fingerprint=?", key);
        long previous = version(db, id);
        if (!id.isEmpty() && (previous == 0 || previous != request.optLong("version", -1)))
            throw new Exception("偏好已变化，请重新打开后再编辑");
        if (!matching.isEmpty() && !matching.equals(id)) throw new Exception("已有相同偏好，请在列表里编辑或确认");
        if (id.isEmpty()) id = UUID.randomUUID().toString();
        else {
            String old = lookup(db, "SELECT fingerprint FROM assistant_preferences WHERE id=?", id);
            if (!old.equals(key)) {
                ignore(db, old);
                db.delete("assistant_preference_sources", "preference=?", new String[]{id});
            }
        }
        write(db, id, key, "active", item, Math.max(System.currentTimeMillis(), previous + 1));
        return true;
    }

    private static boolean delete(SQLiteDatabase db, JSONObject request) throws Exception {
        String id = request.getString("id");
        long version = version(db, id);
        if (version == 0) return true;
        if (version != request.optLong("version", -1)) throw new Exception("偏好已变化，请重新打开后再删除");
        ignore(db, lookup(db, "SELECT fingerprint FROM assistant_preferences WHERE id=?", id));
        db.delete("assistant_preference_sources", "preference=?", new String[]{id});
        db.delete("assistant_preferences", "id=?", new String[]{id});
        return true;
    }

    private static boolean observe(SQLiteDatabase db, JSONObject request) throws Exception {
        JSONObject input = request.getJSONObject("item"), item = fields(input);
        String message = request.getString("messageId"), excerpt = field(input, "quote", 180, true);
        String day;
        try (Cursor rows = db.rawQuery("SELECT payload,created FROM messages WHERE id=? AND session=?",
                new String[]{message,request.getString("sessionId")})) {
            if (!rows.moveToFirst()) return false;
            JSONObject original = new JSONObject(rows.getString(0));
            if (!"user".equals(original.optString("role")) || !original.optString("promptText", original.optString("text")).contains(excerpt))
                return false;
            day = Instant.ofEpochMilli(rows.getLong(1)).atZone(ZoneId.systemDefault()).toLocalDate().toString();
        }
        String key = fingerprint(item);
        if (!lookup(db,"SELECT fingerprint FROM assistant_preference_ignored WHERE fingerprint=?",key).isEmpty()) return false;
        String id = lookup(db,"SELECT id FROM assistant_preferences WHERE fingerprint=?",key);
        if (id.isEmpty()) {
            id = UUID.randomUUID().toString();
            write(db,id,key,"candidate",item,System.currentTimeMillis());
        } else if ("active".equals(lookup(db,"SELECT state FROM assistant_preferences WHERE id=?",id))) return false;
        ContentValues source = new ContentValues();
        source.put("preference",id);source.put("message",message);source.put("day",day);source.put("excerpt",excerpt);
        source.put("explicit",input.optBoolean("explicit") ? 1 : 0);
        db.insertWithOnConflict("assistant_preference_sources",null,source,SQLiteDatabase.CONFLICT_IGNORE);
        return true;
    }

    private static JSONArray list(SQLiteDatabase db, boolean activeOnly) throws Exception {
        JSONArray result = new JSONArray();
        String sql = "SELECT id,state,updated,payload FROM assistant_preferences"
                + (activeOnly ? " WHERE state='active'" : "") + " ORDER BY updated DESC,id";
        try (Cursor rows = db.rawQuery(sql,null)) {
            while (rows.moveToNext()) {
                JSONObject item = new JSONObject(rows.getString(3));
                String id = rows.getString(0), state = rows.getString(1);
                if (!activeOnly) {
                    JSONArray evidence = new JSONArray();
                    int days = 0;
                    try (Cursor sources = db.rawQuery("SELECT max(s.excerpt),s.day FROM assistant_preference_sources s JOIN messages m ON m.id=s.message WHERE s.preference=? GROUP BY s.day ORDER BY s.day DESC LIMIT 5",new String[]{id})) {
                        while (sources.moveToNext()) {
                            days++;
                            evidence.put(new JSONObject().put("quote",sources.getString(0)).put("date",sources.getString(1)));
                        }
                    }
                    if ("candidate".equals(state) && days < 3
                            && lookup(db,"SELECT s.message FROM assistant_preference_sources s JOIN messages m ON m.id=s.message WHERE s.preference=? AND s.explicit=1 LIMIT 1",id).isEmpty()) continue;
                    item.put("evidence",evidence);
                }
                result.put(item.put("id", id).put("state", state).put("version", rows.getLong(2)));
            }
        }
        return result;
    }
}
