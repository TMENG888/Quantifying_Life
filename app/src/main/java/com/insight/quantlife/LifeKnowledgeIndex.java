package com.insight.quantlife;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Base64;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Rebuildable lexical projection of the user's revisioned personal knowledge document. */
final class LifeKnowledgeIndex {
    static void create(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS life_knowledge_docs("
            + "doc_id TEXT PRIMARY KEY,revision INTEGER NOT NULL,kind TEXT NOT NULL,source_id TEXT NOT NULL,"
            + "title TEXT NOT NULL,body TEXT NOT NULL,search_text TEXT NOT NULL,metadata TEXT NOT NULL,updated_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS life_knowledge_docs_revision ON life_knowledge_docs(revision)");
        db.execSQL("CREATE TABLE IF NOT EXISTS life_knowledge_state(id INTEGER PRIMARY KEY,revision INTEGER NOT NULL,updated_at INTEGER NOT NULL)");
    }

    static void sync(SQLiteDatabase db, JSONObject data, int revision) throws Exception {
        create(db);
        long now = System.currentTimeMillis();
        List<ContentValues> docs = build(data, revision, now);
        boolean own = !db.inTransaction();
        if (own) db.beginTransaction();
        try {
            db.delete("life_knowledge_docs", null, null);
            for (ContentValues values : docs) db.insertOrThrow("life_knowledge_docs", null, values);
            ContentValues state = new ContentValues();
            state.put("id", 1);
            state.put("revision", revision);
            state.put("updated_at", now);
            db.insertWithOnConflict("life_knowledge_state", null, state, SQLiteDatabase.CONFLICT_REPLACE);
            if (own) db.setTransactionSuccessful();
        } finally {
            if (own) db.endTransaction();
        }
    }

    static int ensureCurrent(SQLiteDatabase db) throws Exception {
        create(db);
        JSONObject stored = PersonalKnowledgeStore.read(db);
        int revision = stored.optInt("revision");
        JSONObject data = stored.optJSONObject("data");
        int indexed = -1;
        try (Cursor row = db.rawQuery("SELECT revision FROM life_knowledge_state WHERE id=1", null)) {
            if (row.moveToFirst()) indexed = row.getInt(0);
        }
        if (revision != indexed) {
            if (data == null) sync(db, new JSONObject("{\"schemaVersion\":1,\"themes\":[],\"cards\":[],\"edges\":[],\"sops\":[]}"), revision);
            else sync(db, data, revision);
        }
        return revision;
    }

    static JSONObject search(SQLiteDatabase db, String query, int max) throws Exception {
        return search(db, Collections.singletonList(query), max);
    }

    static JSONObject search(SQLiteDatabase db, List<String> terms, int max) throws Exception {
        int revision = ensureCurrent(db);
        LinkedHashSet<String> needles = new LinkedHashSet<>();
        for (String term : terms) {
            String normalized = normalize(term);
            if (!normalized.isEmpty()) needles.add(normalized);
        }
        if (needles.isEmpty()) return new JSONObject().put("revision", revision).put("total", 0).put("items", new JSONArray());
        List<JSONObject> hits = new ArrayList<>();
        int total = 0;
        try (Cursor rows = db.rawQuery("SELECT doc_id,kind,source_id,title,body,metadata FROM life_knowledge_docs", null)) {
            while (rows.moveToNext()) {
                String searchable = rows.getString(3) + "\n" + rows.getString(4);
                int score = 0;
                for (String needle : needles) score += score(searchable, needle);
                if (score <= 0) continue;
                total++;
                String body = rows.getString(4);
                if (body.length() > 800) body = body.substring(0, 800);
                JSONObject item = new JSONObject()
                    .put("sourceType", "knowledge_" + rows.getString(1))
                    .put("sourceId", rows.getString(0))
                    .put("kind", rows.getString(1))
                    .put("title", rows.getString(3))
                    .put("text", body)
                    .put("score", score)
                    .put("revision", revision)
                    .put("metadata", new JSONObject(rows.getString(5)));
                hits.add(item);
            }
        }
        hits.sort((a, b) -> {
            int diff = Integer.compare(b.optInt("score"), a.optInt("score"));
            return diff != 0 ? diff : a.optString("title").compareTo(b.optString("title"));
        });
        JSONArray items = new JSONArray();
        for (int i = 0; i < hits.size() && i < max; i++) items.put(hits.get(i));
        return new JSONObject().put("revision", revision).put("total", total).put("items", items);
    }

    static JSONObject read(SQLiteDatabase db, String docId) throws Exception {
        ensureCurrent(db);
        try (Cursor row = db.rawQuery(
            "SELECT doc_id,revision,kind,source_id,title,body,metadata FROM life_knowledge_docs WHERE doc_id=?",
            new String[]{docId}
        )) {
            if (!row.moveToFirst()) return null;
            return new JSONObject()
                .put("sourceType", "knowledge_" + row.getString(2))
                .put("sourceId", row.getString(0))
                .put("id", "knowledge:" + row.getString(0))
                .put("kind", row.getString(2))
                .put("sourceRef", row.getString(3))
                .put("title", row.getString(4))
                .put("text", row.getString(5))
                .put("version", row.getInt(1))
                .put("metadata", new JSONObject(row.getString(6)));
        }
    }

    private static List<ContentValues> build(JSONObject data, int revision, long now) throws Exception {
        List<ContentValues> out = new ArrayList<>();
        JSONArray cards = data.optJSONArray("cards");
        if (cards == null) cards = new JSONArray();
        Map<String, JSONObject> cardsById = new HashMap<>();
        for (int i = 0; i < cards.length(); i++) {
            JSONObject card = cards.getJSONObject(i);
            if (card.optBoolean("deleted")) continue;
            cardsById.put(card.optString("id"), card);
            add(out, "card:" + card.optString("id"), revision, "card", card.optString("id"),
                card.optString("name"), card.optString("body"), now,
                new JSONObject().put("category", card.optString("category")).put("sources", card.optJSONArray("sources") == null ? new JSONArray() : card.optJSONArray("sources")));
        }
        JSONArray themes = data.optJSONArray("themes");
        if (themes == null) themes = new JSONArray();
        for (int i = 0; i < themes.length(); i++) {
            JSONObject theme = themes.getJSONObject(i);
            String themeId = theme.optString("id");
            JSONArray branches = theme.optJSONArray("branches");
            JSONArray links = theme.optJSONArray("links");
            JSONArray sources = theme.optJSONArray("sources");
            if (branches == null) branches = new JSONArray();
            StringBuilder themeBody = new StringBuilder();
            for (int j = 0; j < branches.length(); j++) {
                String branch = branches.optString(j);
                if (themeBody.length() > 0) themeBody.append('\n');
                themeBody.append(branch);
                JSONArray cardIds = new JSONArray();
                if (links != null && j < links.length()) {
                    JSONArray linked = links.optJSONArray(j);
                    if (linked != null) for (int k = 0; k < linked.length(); k++) {
                        JSONObject card = cards.optJSONObject(linked.optInt(k, -1));
                        if (card == null) card = cardsById.get(String.valueOf(linked.opt(k)));
                        if (card != null) {
                            cardIds.put(card.optString("id"));
                            themeBody.append(" · ").append(card.optString("name")).append("：").append(card.optString("body"));
                        }
                    }
                }
                String docId = "mind:" + themeId + ":" + shortHash(branch + "|" + j);
                add(out, docId, revision, "mindmap_branch", themeId + "#" + j,
                    theme.optString("title") + " · " + branch,
                    branch + (cardIds.length() > 0 ? "\n关联知识卡：" + cardIds : ""), now,
                    new JSONObject().put("themeId", themeId).put("themeTitle", theme.optString("title"))
                        .put("branch", branch).put("branchIndex", j).put("cardIds", cardIds));
            }
            add(out, "mindmap:" + themeId, revision, "mindmap", themeId, theme.optString("title"),
                themeBody.toString(), now, new JSONObject().put("sources", sources == null ? new JSONArray() : sources));
        }
        JSONArray edges = data.optJSONArray("edges");
        if (edges == null) edges = new JSONArray();
        for (int i = 0; i < edges.length(); i++) {
            JSONObject edge = edges.getJSONObject(i);
            JSONObject from = cards.optJSONObject(edge.optInt("from"));
            JSONObject to = cards.optJSONObject(edge.optInt("to"));
            String fromId = from == null ? "card-" + edge.optInt("from") : from.optString("id");
            String toId = to == null ? "card-" + edge.optInt("to") : to.optString("id");
            String fromName = from == null ? fromId : from.optString("name");
            String toName = to == null ? toId : to.optString("name");
            String label = edge.optString("label");
            String docId = "edge:" + fromId + ":" + toId + ":" + shortHash(label + "|" + edge.optString("note"));
            add(out, docId, revision, "graph_edge", docId,
                fromName + " —" + label + "→ " + toName,
                edge.optString("note") + "\n" + fromName + " → " + toName, now,
                new JSONObject().put("from", fromId).put("to", toId).put("label", label));
        }
        JSONArray sops = data.optJSONArray("sops");
        if (sops == null) sops = new JSONArray();
        for (int i = 0; i < sops.length(); i++) {
            JSONObject sop = sops.getJSONObject(i);
            JSONArray versions = sop.optJSONArray("versions");
            if (versions == null) continue;
            JSONObject active = null;
            for (int j = 0; j < versions.length(); j++)
                if (versions.getJSONObject(j).optInt("number") == sop.optInt("active")) active = versions.getJSONObject(j);
            if (active == null) continue;
            StringBuilder full = new StringBuilder(active.optString("goal"));
            JSONArray steps = active.optJSONArray("steps");
            if (steps == null) steps = new JSONArray();
            for (int j = 0; j < steps.length(); j++) {
                JSONObject step = steps.getJSONObject(j);
                String text = step.optString("title") + "\n" + step.optString("input") + "\n" + step.optString("standard")
                    + "\n" + step.optString("product") + "\n" + step.optString("evaluation");
                full.append("\n\n").append(j + 1).append(". ").append(text);
                add(out, "sop:" + sop.optString("id") + ":" + active.optInt("number") + ":" + step.optString("id"),
                    revision, "sop_step", step.optString("id"), sop.optString("title") + " · " + step.optString("title"), text, now,
                    new JSONObject().put("sopId", sop.optString("id")).put("version", active.optInt("number"))
                        .put("stepId", step.optString("id")).put("cardIds", step.optJSONArray("cardIds") == null ? new JSONArray() : step.optJSONArray("cardIds")));
            }
            add(out, "sop:" + sop.optString("id"), revision, "sop", sop.optString("id"), sop.optString("title"),
                full.toString(), now, new JSONObject().put("version", active.optInt("number"))
                    .put("activeVersionId", active.optString("id")));
        }
        return out;
    }

    private static void add(List<ContentValues> out, String docId, int revision, String kind, String sourceId,
                            String title, String body, long now, JSONObject metadata) {
        String safeTitle = title == null ? "" : title.trim();
        String safeBody = body == null ? "" : body;
        ContentValues values = new ContentValues();
        values.put("doc_id", docId);
        values.put("revision", revision);
        values.put("kind", kind);
        values.put("source_id", sourceId == null ? "" : sourceId);
        values.put("title", safeTitle);
        values.put("body", safeBody);
        values.put("search_text", normalize(safeTitle + "\n" + safeBody));
        values.put("metadata", metadata.toString());
        values.put("updated_at", now);
        out.add(values);
    }

    static int score(String text, String needle) {
        if (needle.isEmpty()) return 0;
        String normalized = normalize(text);
        if (normalized.isEmpty()) return 0;
        int score = 0;
        int at = normalized.indexOf(needle);
        while (at >= 0) {
            score += 100;
            at = normalized.indexOf(needle, at + Math.max(1, needle.length()));
        }
        if (score > 0) return score;
        int matched = 0;
        if (needle.length() >= 2) {
            for (int i = 0; i + 1 < needle.length(); i++) {
                String gram = needle.substring(i, i + 2);
                if (!gram.matches("[\\p{L}\\p{N}]{2}")) continue;
                if (normalized.contains(gram)) matched++;
            }
        }
        if (matched > 0) score += matched * 8;
        for (String token : needle.split("\\s+")) {
            if (token.length() >= 2 && normalized.contains(token)) score += 12;
        }
        return score;
    }

    static String normalize(String value) {
        return java.text.Normalizer.normalize(String.valueOf(value == null ? "" : value), java.text.Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}\\p{S}]+", "");
    }

    static String shortHash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(String.valueOf(value).getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(Arrays.copyOf(digest, 8), Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private LifeKnowledgeIndex() {}
}
