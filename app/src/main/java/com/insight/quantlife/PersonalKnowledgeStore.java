package com.insight.quantlife;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONObject;

/** One revision covers cards, graph edges, maps and SOP references together. */
final class PersonalKnowledgeStore {
    private static final int CHUNK = 64 * 1024;

    private static void ensure(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS personal_knowledge (part INTEGER PRIMARY KEY, revision INTEGER NOT NULL, body TEXT NOT NULL)");
    }

    static JSONObject read(SQLiteDatabase db) throws Exception {
        ensure(db);
        StringBuilder text = new StringBuilder();
        int revision = 0;
        try (Cursor rows = db.rawQuery("SELECT revision,body FROM personal_knowledge ORDER BY part", null)) {
            while (rows.moveToNext()) {
                revision = rows.getInt(0);
                text.append(rows.getString(1));
            }
        }
        return new JSONObject().put("revision", revision)
            .put("data", text.length() == 0 ? JSONObject.NULL : new JSONObject(text.toString()));
    }

    static JSONObject write(SQLiteDatabase db, JSONObject request) throws Exception {
        JSONObject data = request.getJSONObject("data");
        if (data.getInt("schemaVersion") != 1) throw new Exception("不支持的知识库版本");
        for (String key : new String[]{"themes", "cards", "edges", "sops"}) data.getJSONArray(key);
        String text = data.toString();
        db.beginTransaction();
        try {
            ensure(db);
            int revision = 0;
            try (Cursor rows = db.rawQuery("SELECT revision FROM personal_knowledge WHERE part=0", null)) {
                if (rows.moveToFirst()) revision = rows.getInt(0);
            }
            if (revision != request.getInt("revision")) throw new Exception("知识库已更新，请重新打开后再保存");
            db.delete("personal_knowledge", null, null);
            int part = 0;
            for (int start = 0; start < text.length();) {
                int end = Math.min(text.length(), start + CHUNK);
                if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) end--;
                ContentValues values = new ContentValues();
                values.put("part", part++);
                values.put("revision", revision + 1);
                values.put("body", text.substring(start, end));
                db.insertOrThrow("personal_knowledge", null, values);
                start = end;
            }
            LifeKnowledgeIndex.sync(db, data, revision + 1);
            db.setTransactionSuccessful();
            return new JSONObject().put("revision", revision + 1);
        } finally {
            db.endTransaction();
        }
    }

    private PersonalKnowledgeStore() {}
}
