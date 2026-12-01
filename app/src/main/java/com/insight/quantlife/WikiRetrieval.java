package com.insight.quantlife;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.util.*;

/** Grounded record retrieval. Wiki summaries navigate to evidence; they are never original evidence themselves. */
public final class WikiRetrieval {
    private static final int MAX_RECORDS=8,MAX_CHARS=24000,PER_RECORD=4000,MAX_HYDRATE=24;
    private static final Set<String> ALLOWED=new HashSet<>(Arrays.asList("learning","work","work_note","idea","experience"));
    private static final Set<String> STOP=new HashSet<>(Arrays.asList("关于","记录","笔记","学习","工作","随笔","总结","整理","什么","怎么","如何","一下","告诉","帮我","我的","之前","是否","哪些","这个","那个","相关","我在","我有","the","and","what","how","with","from","this","that","have","about"));
    private WikiRetrieval(){}
    private static final class Scope {
        final String start,end,collection;final Set<String> types=new LinkedHashSet<>();
        Scope(JSONObject p)throws Exception{collection=p.optString("recordCollection");if(!collection.isEmpty()&&!collection.equals("learning")&&!collection.equals("notes"))throw new Exception("检索栏目无效");start=date(p.optString("dateStart"));end=date(p.optString("dateEnd"));if(!start.isEmpty()&&!end.isEmpty()&&start.compareTo(end)>0)throw new Exception("检索日期范围无效");JSONArray a=p.optJSONArray("recordTypes");if(a!=null)for(int i=0;i<a.length();i++){String t=a.getString(i);if(!ALLOWED.contains(t))throw new Exception("检索记录类型无效");types.add(t);}}
        boolean filtered(){return !collection.isEmpty()||!start.isEmpty()||!end.isEmpty()||!types.isEmpty();}
        String where(List<String> args){StringBuilder out=new StringBuilder("r.type IN ('learning','work','work_note','idea','experience')");if(!start.isEmpty()){out.append(" AND r.date>=?");args.add(start);}if(!end.isEmpty()){out.append(" AND r.date<=?");args.add(end);}if(!types.isEmpty()){out.append(" AND r.type IN (");for(String t:types){if(out.charAt(out.length()-1)!='(')out.append(',');out.append('?');args.add(t);}out.append(')');}if(!collection.isEmpty()){out.append(" AND r.type='learning' AND "+(collection.equals("notes")?"NOT ":"")+"EXISTS(SELECT 1 FROM record_list_index ci WHERE ci.id=r.id AND instr(ci.summary,?)>0)");args.add("\"recordCollection\":\"learning\"");}return out.toString();}
        boolean accepts(JSONObject r){String date=r.optString("date");return (collection.isEmpty()||r.optString("type").equals("learning")&&collection.equals(r.optString("recordCollection","notes")))&&ALLOWED.contains(r.optString("type"))&&(types.isEmpty()||types.contains(r.optString("type")))&&(start.isEmpty()||date.compareTo(start)>=0)&&(end.isEmpty()||date.compareTo(end)<=0);}
    }
    private static String date(String value)throws Exception{if(value.isEmpty())return value;if(!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))throw new Exception("检索日期格式无效");java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.ROOT);f.setLenient(false);try{f.parse(value);}catch(Exception e){throw new Exception("检索日期无效");}return value;}
    private static List<String> tokens(JSONObject p){LinkedHashSet<String> out=new LinkedHashSet<>();JSONArray keys=p.optJSONArray("keywords");if(keys!=null)for(int i=0;i<Math.min(keys.length(),12);i++)add(out,keys.optString(i));add(out,p.optString("topic"));String text=p.optString("question").toLowerCase(Locale.ROOT);for(String part:text.split("[^\\p{L}\\p{N}]+")){if(part.length()<=40)add(out,part);if(part.matches(".*[\\u3400-\\u9fff].*"))for(int i=0;i+1<part.length()&&out.size()<32;i++)add(out,part.substring(i,i+2));if(out.size()>=32)break;}List<String> result=new ArrayList<>(out);return result.subList(0,Math.min(16,result.size()));}
    private static void add(Set<String> tokens,String value){String s=value.trim().toLowerCase(Locale.ROOT);if(s.length()>=2&&s.length()<=80&&!STOP.contains(s))tokens.add(s);}
    private static boolean table(SQLiteDatabase db,String name){try(Cursor c=db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?",new String[]{name})){return c.moveToFirst();}}
    private static void score(Map<String,Double> candidates,String id,double value){candidates.put(id,candidates.getOrDefault(id,0.0)+value);}
    public static JSONObject search(SQLiteDatabase db,Context context,JSONObject p)throws Exception{return search(db,ModelRequests.settings(context),p,null);}
    /** Injection is for offline tests; a null transport uses the bounded real query request. */
    public static JSONObject search(SQLiteDatabase db,JSONObject settings,JSONObject p,WikiEmbedding.Transport transport)throws Exception {
        String question=p.optString("question").trim();if(question.length()>12000)throw new Exception("检索问题过长，请缩小问题范围");Scope scope=new Scope(p);List<String> tokens=tokens(p);Map<String,Double> candidates=new LinkedHashMap<>(),pageScores=new LinkedHashMap<>();List<JSONObject> pages=new ArrayList<>();String semantic="not_configured";boolean semanticUsed=false;int vectorMatches=0;
        if(p.optString("retrievalMode").equals("scope")||(p.optString("intent").equals("history")&&p.optString("topic").isEmpty()&&!scope.start.isEmpty()&&!scope.end.isEmpty()))return scopeSearch(db,scope);
        if(table(db,"wiki_embeddings")&&table(db,"wiki_page_index")&&!question.isEmpty()){
            try{JSONObject config=WikiEmbedding.publicConfig(settings);semantic=!config.optBoolean("enabled")?"disabled":!config.optBoolean("keyConfigured")?"not_configured":"index_pending";
                if(WikiEmbedding.hasVectors(db,settings)){float[] q=transport==null?WikiEmbedding.query(settings,question):WikiEmbedding.query(settings,question,transport);JSONArray matches=WikiEmbedding.nearest(db,settings,q,5);semantic="used";semanticUsed=true;vectorMatches=matches.length();for(int i=0;i<matches.length();i++){JSONObject match=matches.getJSONObject(i);pageScores.put(match.getString("id"),match.getDouble("score")*6);}}
            }catch(Exception unavailable){semantic="unavailable_keyword_fallback";}
        }
        // All lexical searching uses a local search index. Only selected original records are hydrated below.
        if(table(db,"record_list_index")){
            List<String> args=new ArrayList<>();StringBuilder rank=new StringBuilder("0");for(String token:tokens){rank.append(" + CASE WHEN instr(i.search_text,?)>0 THEN ").append(Math.min(12,token.length())).append(" ELSE 0 END");args.add(token);}String where=scope.where(args);
            if(!tokens.isEmpty()){StringBuilder any=new StringBuilder();for(String token:tokens){if(any.length()>0)any.append(" OR ");any.append("instr(i.search_text,?)>0");args.add(token);}where+=" AND ("+any+")";}
            if(!tokens.isEmpty()||scope.filtered())try(Cursor c=db.rawQuery("SELECT r.id,("+rank+") AS relevance FROM records r JOIN record_list_index i ON i.id=r.id WHERE "+where+" ORDER BY relevance DESC,r.date DESC,r.id LIMIT 40",args.toArray(new String[0]))){while(c.moveToNext())score(candidates,c.getString(0),Math.max(1,c.getDouble(1)));}
        }
        if(table(db,"wiki_page_index")&&!tokens.isEmpty()){
            List<String> args=new ArrayList<>();StringBuilder where=new StringBuilder();for(String token:tokens){if(where.length()>0)where.append(" OR ");where.append("instr(lower(topic),?)>0");args.add(token);}try(Cursor c=db.rawQuery("SELECT id FROM wiki_page_index WHERE stale=0 AND partial=0 AND ("+where+") ORDER BY version DESC,id LIMIT 5",args.toArray(new String[0]))){while(c.moveToNext()){String id=c.getString(0);pageScores.put(id,pageScores.getOrDefault(id,0.0)+3);}}
        }
        List<Map.Entry<String,Double>> rankedPages=new ArrayList<>(pageScores.entrySet());rankedPages.sort((a,b)->Double.compare(b.getValue(),a.getValue()));
        for(int index=0;index<Math.min(6,rankedPages.size());index++){
            Map.Entry<String,Double> ranked=rankedPages.get(index);JSONObject page=WikiInsightStore.row(db,"wiki_pages",ranked.getKey());if(!WikiReadStore.fresh(db,page))continue;pages.add(page);JSONArray refs=page.optJSONArray("sourceIds");if(refs==null)continue;
            Set<String> ids=new LinkedHashSet<>();for(int i=0;i<refs.length();i++)ids.add(refs.getString(i));if(ids.isEmpty())continue;
            // Source links are cheap indexed metadata. At most 24 candidates per selected topic.
            List<String> args=new ArrayList<>();String where=scope.where(args);StringBuilder placeholders=new StringBuilder();for(String id:ids){if(placeholders.length()>0)placeholders.append(',');placeholders.append('?');args.add(id);if(args.size()>800)break;}
            try(Cursor c=db.rawQuery("SELECT r.id FROM records r WHERE "+where+" AND r.id IN ("+placeholders+") ORDER BY r.date DESC,r.id LIMIT 24",args.toArray(new String[0]))){while(c.moveToNext())score(candidates,c.getString(0),ranked.getValue());}
        }
        List<Map.Entry<String,Double>> ranking=new ArrayList<>(candidates.entrySet());ranking.sort((a,b)->{int cmp=Double.compare(b.getValue(),a.getValue());return cmp==0?a.getKey().compareTo(b.getKey()):cmp;});
        JSONArray records=new JSONArray(),citationIds=new JSONArray(),versions=new JSONArray();Set<String> selectedIds=new HashSet<>();int characters=0,hydrated=0;boolean truncated=false;
        for(Map.Entry<String,Double> candidate:ranking){if(records.length()>=MAX_RECORDS||characters>=MAX_CHARS||hydrated>=MAX_HYDRATE){truncated=true;break;}JSONObject original=WikiInsightStore.row(db,"records",candidate.getKey());hydrated++;if(original==null||!scope.accepts(original))continue;String note=original.optString("note");if(note.trim().isEmpty())continue;
            int budget=Math.min(PER_RECORD,MAX_CHARS-characters);JSONArray ranges=excerpts(note,tokens,budget),evidence=new JSONArray();StringBuilder extracted=new StringBuilder();for(int i=0;i<ranges.length();i++){JSONObject range=ranges.getJSONObject(i);String segment=note.substring(range.getInt("start"),range.getInt("end"));evidence.put(new JSONObject().put("start",range.getInt("start")).put("end",range.getInt("end")).put("text",segment));if(i>0)extracted.append("\n[…原文中间部分未提供…]\n");extracted.append(segment);}
            JSONObject result=new JSONObject();for(String field:new String[]{"id","title","date","type","recordCollection","updatedAt","createdAt","url","tags","platform","contentType","occurredAt"})if(original.has(field))result.put(field,original.get(field));boolean excerpted=ranges.length()!=1||ranges.getJSONObject(0).getInt("start")!=0||ranges.getJSONObject(0).getInt("end")!=note.length();result.put("note",extracted.toString()).put("excerpts",evidence).put("excerptRanges",ranges).put("bodyCharacters",note.length()).put("excerpted",excerpted).put("evidenceRole","original_record_excerpt");records.put(result);citationIds.put(original.getString("id"));selectedIds.add(original.getString("id"));versions.put(new JSONObject().put("id",original.getString("id")).put("updatedAt",original.optLong("updatedAt")));characters+=extracted.length();truncated|=excerpted;
        }
        JSONArray wiki=new JSONArray();for(JSONObject page:pages){JSONArray ids=new JSONArray();JSONArray sourceIds=page.getJSONArray("sourceIds");for(int i=0;i<sourceIds.length();i++)if(selectedIds.contains(sourceIds.getString(i)))ids.put(sourceIds.getString(i));if(ids.length()==0)continue;String summary=page.optString("summary");boolean scoped=scope.filtered()&&ids.length()!=sourceIds.length();if(scoped)summary="";else if(summary.length()>1200)summary=summary.substring(0,1200);wiki.put(new JSONObject().put("id",page.getString("id")).put("topic",page.optString("topic")).put("summary",summary).put("sourceIds",ids).put("updatedAt",page.optLong("updatedAt")).put("stale",false).put("scopeFiltered",scoped).put("evidenceRole","navigation_only_not_original_evidence"));}
        boolean indexPending=false;if(table(db,"record_list_dirty"))try(Cursor c=db.rawQuery("SELECT 1 FROM record_list_dirty LIMIT 1",null)){indexPending=c.moveToFirst();}
        JSONObject coverage=new JSONObject().put("mode",semanticUsed?"hybrid":"keyword_and_source_links").put("semanticStatus",semantic).put("semanticCandidates",vectorMatches).put("indexedCandidates",candidates.size()).put("hydratedRecords",hydrated).put("returnedSourceRecords",records.length()).put("characters",characters).put("truncated",truncated).put("hasEvidence",records.length()>0).put("fullLibraryRead",false).put("indexPending",indexPending).put("dateStart",scope.start).put("dateEnd",scope.end);
        String note="仅本次 records 中的原始记录片段可作为‘你曾记录’的证据；wikiPages 仅为检索导航，不能代替原文。检索与片段有范围限制，未命中不代表全库不存在。问题所需信息不足时明确说明，并询问是否补充记录；不能把模型常识、旧聊天或AI推断冒充用户记录。";
        if(!semanticUsed)note+="本次未使用向量召回，采用关键词和来源关联检索。";
        return new JSONObject().put("records",records).put("availableCitationIds",citationIds).put("sourceVersions",versions).put("wikiPages",wiki).put("coverage",coverage).put("retrievalNote",note);
    }
    /** Date/type overviews are database queries, not semantic searches for words like “recently”. */
    private static JSONObject scopeSearch(SQLiteDatabase db,Scope scope)throws Exception{
        if(scope.start.isEmpty()||scope.end.isEmpty())throw new Exception("范围回顾需要明确日期范围");
        List<String> args=new ArrayList<>();String where=scope.where(args);String[] params=args.toArray(new String[0]);
        JSONObject typeCounts=new JSONObject(),collectionCounts=new JSONObject();int total=0;try(Cursor c=db.rawQuery("SELECT r.type,COUNT(*) FROM records r WHERE "+where+" GROUP BY r.type",params)){while(c.moveToNext()){typeCounts.put(c.getString(0),c.getInt(1));total+=c.getInt(1);}}
        // RecordIndex serializes compact JSON with JSONObject.toString; quoted text
        // inside notes is escaped and cannot impersonate the top-level collection field.
        try(Cursor c=db.rawQuery("SELECT CASE WHEN r.type='learning' THEN CASE WHEN EXISTS(SELECT 1 FROM record_list_index ci WHERE ci.id=r.id AND instr(ci.summary,'\"recordCollection\":\"learning\"')>0) THEN 'learning_material' ELSE 'notes' END WHEN r.type IN ('idea','experience') THEN 'thoughts' ELSE r.type END AS collection,COUNT(*) FROM records r WHERE "+where+" GROUP BY collection",params)){while(c.moveToNext())collectionCounts.put(c.getString(0),c.getInt(1));}
        JSONArray records=new JSONArray(),ids=new JSONArray(),versions=new JSONArray();int characters=0,hydrated=0,emptyBodies=0;boolean excerpted=false;
        // A fixed source budget keeps large months bounded, while a typical week
        // (including six reflections alongside six articles) fits in one response.
        int limit=16,budget=Math.min(PER_RECORD,MAX_CHARS/Math.max(1,Math.min(limit,total)));
        try(Cursor c=db.rawQuery("SELECT r.payload FROM records r WHERE "+where+" ORDER BY r.date DESC,r.rowid DESC LIMIT "+limit,params)){
            while(c.moveToNext()){
                JSONObject original=new JSONObject(c.getString(0));hydrated++;String note=original.optString("note");
                if(note.trim().isEmpty()){emptyBodies++;continue;}
                JSONArray ranges=excerpts(note,Collections.emptyList(),budget),evidence=new JSONArray();StringBuilder extracted=new StringBuilder();
                for(int i=0;i<ranges.length();i++){JSONObject range=ranges.getJSONObject(i);String segment=note.substring(range.getInt("start"),range.getInt("end"));evidence.put(new JSONObject().put("start",range.getInt("start")).put("end",range.getInt("end")).put("text",segment));if(i>0)extracted.append("\n[…原文中间部分未提供…]\n");extracted.append(segment);}
                JSONObject row=new JSONObject();for(String field:new String[]{"id","title","date","type","recordCollection","updatedAt","createdAt","url","tags","platform","contentType","occurredAt"})if(original.has(field))row.put(field,original.get(field));
                boolean partial=ranges.length()!=1||ranges.getJSONObject(0).getInt("start")!=0||ranges.getJSONObject(0).getInt("end")!=note.length();excerpted|=partial;
                row.put("note",extracted.toString()).put("excerpts",evidence).put("excerptRanges",ranges).put("bodyCharacters",note.length()).put("excerpted",partial).put("evidenceRole","original_record_excerpt");records.put(row);ids.put(original.getString("id"));versions.put(new JSONObject().put("id",original.getString("id")).put("updatedAt",original.optLong("updatedAt")));characters+=extracted.length();
            }
        }
        JSONObject coverage=new JSONObject().put("mode","date_type_scope").put("semanticStatus","not_needed").put("dateStart",scope.start).put("dateEnd",scope.end).put("recordTypes",new JSONArray(scope.types)).put("recordCollection",scope.collection).put("matchedRecords",total).put("hydratedRecords",hydrated).put("returnedSourceRecords",records.length()).put("unreadRecords",Math.max(0,total-hydrated)).put("emptyBodyRecords",emptyBodies).put("characters",characters).put("truncated",total>hydrated||excerpted).put("hasEvidence",records.length()>0).put("fullLibraryRead",false);
        JSONObject summary=new JSONObject().put("dateStart",scope.start).put("dateEnd",scope.end).put("matchedRecords",total).put("recordTypeCounts",typeCounts).put("collectionCounts",collectionCounts).put("countsMeaning","该日期范围与类型的原始记录条数，learning合并笔记与学习资料；条数不是已完成活动、独立文章数或学习成果。");
        return new JSONObject().put("records",records).put("availableCitationIds",ids).put("sourceVersions",versions).put("wikiPages",new JSONArray()).put("coverage",coverage).put("scopeSummary",summary).put("retrievalNote","按明确日期与记录类型查询原始库，不用问题中的口语词过滤正文。数量覆盖该范围；原文最多展开最近16条，每条按相同预算提供连续片段。未返回的记录、未提供的正文部分不能假装已读。学习资料只是导入，不等于用户已学习或实践；记录没有提到不等于用户没有做过。");
    }
    /** Sentence-ish windows around matched terms; gaps remain explicitly marked rather than silently concatenated. */
    public static JSONArray excerpts(String text,List<String> tokens,int budget)throws Exception {
        int allowance=Math.max(1,budget-60);if(text.length()<=allowance)return new JSONArray().put(new JSONObject().put("start",0).put("end",text.length()));
        String lower=text.toLowerCase(Locale.ROOT);List<Integer> hits=new ArrayList<>();for(String token:tokens){int at=lower.indexOf(token);if(at>=0)hits.add(at);}Collections.sort(hits);List<int[]> windows=new ArrayList<>();
        if(hits.isEmpty()){windows.add(new int[]{0,Math.min(text.length(),allowance/2)});int tail=Math.max(0,text.length()-allowance/2);windows.add(new int[]{tail,text.length()});}
        else{int width=Math.max(400,Math.min(1800,allowance/Math.min(3,hits.size())));for(int hit:hits){int start=Math.max(0,hit-width/3),end=Math.min(text.length(),start+width);boolean merged=false;for(int[] w:windows)if(start<=w[1]&&end>=w[0]){w[0]=Math.min(w[0],start);w[1]=Math.max(w[1],end);merged=true;break;}if(!merged)windows.add(new int[]{start,end});if(windows.size()>=3)break;}}
        windows.sort(Comparator.comparingInt(a->a[0]));JSONArray out=new JSONArray();int remaining=allowance;for(int[] w:windows){if(remaining<=0)break;int start=w[0],end=Math.min(w[1],start+remaining);if(start>0&&Character.isLowSurrogate(text.charAt(start)))start--;if(end<text.length()&&end>start&&Character.isHighSurrogate(text.charAt(end-1)))end--;if(end>start){out.put(new JSONObject().put("start",start).put("end",end));remaining-=end-start;}}return out;
    }
    public static boolean current(SQLiteDatabase db,JSONArray versions)throws Exception {
        if(versions==null||versions.length()>16)return false;Set<String> ids=new HashSet<>();for(int i=0;i<versions.length();i++){JSONObject version=versions.getJSONObject(i);String id=version.getString("id");if(!ids.add(id))return false;JSONObject row=WikiInsightStore.row(db,"records",id);if(row==null||row.optLong("updatedAt")!=version.getLong("updatedAt"))return false;}return true;
    }
}
