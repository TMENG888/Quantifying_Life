package com.insight.quantlife;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.*;

/** Read-only, bounded Wiki browsing tools. The model chooses every scope and next read. */
public final class WikiBrowseTools {
    private static final int MAX_ITEMS=20,MAX_TEXT=6000;
    private static final Set<String> TYPES=new HashSet<>(Arrays.asList("learning","work","work_note","idea","experience"));
    private WikiBrowseTools(){}

    public static JSONObject execute(SQLiteDatabase db,JSONObject args)throws Exception {
        String command=string(args,"command","",32);
        switch(command){
            case "catalog":fields(args,"command","query","offset","limit");return catalog(db,args);
            case "page":fields(args,"command","id","offset","limit");return page(db,args);
            case "records":fields(args,"command","query","dateStart","dateEnd","collection","offset","limit");return records(db,args);
            case "read":fields(args,"command","id","offset","limit","version");return read(db,args);
            default:throw new Exception("未知知识阅读工具，请使用 catalog、page、records 或 read");
        }
    }
    private static void fields(JSONObject args,String... allowed)throws Exception {
        Set<String> names=new HashSet<>(Arrays.asList(allowed));Iterator<String> it=args.keys();while(it.hasNext())if(!names.contains(it.next()))throw new Exception("知识工具包含不支持的参数");
    }
    private static String string(JSONObject args,String key,String fallback,int max)throws Exception {
        if(!args.has(key))return fallback;Object value=args.get(key);if(!(value instanceof String)||((String)value).length()>max)throw new Exception(key+" 必须是至多 "+max+" 字符的字符串");return (String)value;
    }
    private static int integer(JSONObject args,String key,int fallback,int min,int max)throws Exception {
        if(!args.has(key))return fallback;Object value=args.get(key);if(!(value instanceof Number))throw new Exception(key+" 必须为整数");double number=((Number)value).doubleValue();if(Double.isNaN(number)||Double.isInfinite(number)||number!=Math.floor(number)||number<min||number>max)throw new Exception(key+" 超出允许范围 "+min+".."+max);return (int)number;
    }
    private static long version(JSONObject args)throws Exception {
        Object value=args.get("version");if(!(value instanceof Number))throw new Exception("version 必须为原文返回的版本号");double number=((Number)value).doubleValue();if(Double.isNaN(number)||Double.isInfinite(number)||number!=Math.floor(number)||number<0||number>9007199254740991d)throw new Exception("version 无效");return ((Number)value).longValue();
    }
    private static boolean table(SQLiteDatabase db,String name){try(Cursor c=db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?",new String[]{name})){return c.moveToFirst();}}
    private static JSONObject row(SQLiteDatabase db,String table,String id)throws Exception {try(Cursor c=db.rawQuery("SELECT payload FROM "+table+" WHERE id=?",new String[]{id})){return c.moveToFirst()?new JSONObject(c.getString(0)):null;}}
    private static String id(JSONObject args)throws Exception {String id=string(args,"id","",200);if(id.trim().isEmpty())throw new Exception("请提供目录返回的真实 id");return id;}
    private static String shortText(String value,int limit){int end=Math.min(value.length(),limit);if(end>0&&end<value.length()&&Character.isHighSurrogate(value.charAt(end-1)))end--;return value.substring(0,end);}
    private static JSONObject pagination(JSONArray items,int total,int offset)throws Exception {return new JSONObject().put("items",items).put("total",total).put("offset",offset).put("nextOffset",offset+items.length()).put("hasMore",offset+items.length()<total);}
    private static boolean fresh(SQLiteDatabase db,JSONObject page)throws Exception {return WikiReadStore.fresh(db,page);}
    private static List<String> sourceIds(JSONObject page)throws Exception {
        LinkedHashSet<String> ids=new LinkedHashSet<>();for(String name:new String[]{"sourceIds","indexSourceIds"}){JSONArray a=page.optJSONArray(name);if(a!=null)for(int i=0;i<a.length();i++)if(a.opt(i) instanceof String)ids.add(a.getString(i));}return new ArrayList<>(ids);
    }
    private static JSONObject pageMetadata(SQLiteDatabase db,JSONObject p,boolean includeBody)throws Exception {
        boolean stale=!fresh(db,p);String summary=stale?"":p.optString("summary");
        JSONObject out=new JSONObject().put("id",p.getString("id")).put("topic",p.optString("topic")).put("updatedAt",p.optLong("updatedAt")).put("stale",stale).put("partial",p.optBoolean("partial")).put("sourceCount",sourceIds(p).size()).put("evidenceRole","navigation_only_not_original_evidence");
        out.put("summary",includeBody?summary:shortText(summary,180)).put("summaryTruncated",!includeBody&&summary.length()>180);
        if(includeBody){
            out.put("aliases",p.optJSONArray("aliases")==null?new JSONArray():p.getJSONArray("aliases"));JSONArray concepts=new JSONArray(),raw=p.optJSONArray("concepts");
            if(!stale&&raw!=null)for(int i=0;i<raw.length();i++){JSONObject c=raw.optJSONObject(i);if(c!=null)concepts.put(new JSONObject().put("title",c.optString("title")).put("description",c.optString("description")));}
            out.put("concepts",concepts).put("sourcePaging","关联原始记录在 items 中分页返回；知识页及概念只提供导航，必须阅读原文才能作为证据。");
        }
        if(stale)out.put("notice","知识页来源已变化或整理未完成，旧摘要不返回；可继续读取关联的当前原文。");return out;
    }
    private static JSONObject catalog(SQLiteDatabase db,JSONObject args)throws Exception {
        int offset=integer(args,"offset",0,0,1000000),limit=integer(args,"limit",MAX_ITEMS,1,MAX_ITEMS);String query=string(args,"query","",120).trim().toLowerCase(Locale.ROOT);JSONArray items=new JSONArray();if(!table(db,"wiki_pages"))return pagination(items,0,offset).put("structure","flat_topics");
        // This is an actual flat topic catalog. Never invent parent topics or a directory tree.
        String where=query.isEmpty()?"":" WHERE instr(lower(payload),?)>0";String[] filters=query.isEmpty()?new String[0]:new String[]{query};int total;
        try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM wiki_pages"+where,filters)){c.moveToFirst();total=c.getInt(0);}
        List<String> params=new ArrayList<>(Arrays.asList(filters));params.add(Integer.toString(limit));params.add(Integer.toString(offset));
        try(Cursor c=db.rawQuery("SELECT payload FROM wiki_pages"+where+" ORDER BY id LIMIT ? OFFSET ?",params.toArray(new String[0]))){while(c.moveToNext())items.put(pageMetadata(db,new JSONObject(c.getString(0)),false));}
        return pagination(items,total,offset).put("structure","flat_topics").put("scope","当前实际知识主题目录；无虚构父子层级。query 为模型提供的字面筛选词，不解释用户意图。");
    }
    private static String collection(JSONObject r){String t=r.optString("type");return t.equals("learning")?(r.optString("recordCollection","notes").equals("learning")?"learning":"notes"):t.equals("work_note")?"work_log":t.equals("work")?"attendance":"thoughts";}
    private static JSONObject recordMetadata(JSONObject r)throws Exception {
        JSONObject out=new JSONObject();for(String k:new String[]{"id","type","title","date","recordCollection","updatedAt","createdAt","occurredAt","importedAt","platform","url"})if(r.has(k))out.put(k,r.get(k));
        if(r.optString("type").equals("learning"))out.put("recordCollection",collection(r));
        return out.put("collection",collection(r)).put("version",r.optLong("updatedAt")).put("bodyCharacters",r.optString("note").length()).put("sourceRole",collection(r).equals("learning")?"external_learning_material":"personal_record").put("dateMeaning",collection(r).equals("learning")?"导入或记录日期，不代表用户完成学习或文章发布日期":"记录日期，事件时间以原文为准");
    }
    private static JSONObject matchPreview(JSONObject record,String query)throws Exception {
        // Literal match context only: no summarization or inference, and no evidence ID.
        // regionMatches preserves offsets in the original UTF-16 text when casing differs.
        if(query.isEmpty())return null;
        for(String field:new String[]{"note","title"}){
            String text=record.optString(field);int hit=-1;
            for(int at=0;at<=text.length()-query.length();at++)if(text.regionMatches(true,at,query,0,query.length())){hit=at;break;}
            if(hit<0)continue;
            int start=Math.max(0,hit-60);
            if(start>0&&Character.isLowSurrogate(text.charAt(start))&&Character.isHighSurrogate(text.charAt(start-1)))start--;
            int end=Math.min(text.length(),start+240);
            if(end>start&&end<text.length()&&Character.isHighSurrogate(text.charAt(end-1))&&Character.isLowSurrogate(text.charAt(end)))end--;
            return new JSONObject().put("text",text.substring(start,end)).put("field",field).put("start",start).put("end",end).put("matchStart",hit-start).put("matchEnd",hit-start+query.length()).put("truncatedBefore",start>0).put("truncatedAfter",end<text.length()).put("evidenceRole","navigation_only").put("notice","仅供判断候选相关性，需调用 read 读取原文后才能引用。");
        }
        return null;
    }
    private static JSONObject page(SQLiteDatabase db,JSONObject args)throws Exception {
        String id=id(args);int offset=integer(args,"offset",0,0,1000000),limit=integer(args,"limit",MAX_ITEMS,1,MAX_ITEMS);
        JSONObject p=table(db,"wiki_pages")?row(db,"wiki_pages",id):null;if(p==null)throw new Exception("知识页不存在或已删除，请重新查看目录");
        List<String> ids=sourceIds(p);JSONArray items=new JSONArray();int end=Math.min(ids.size(),offset+limit);
        for(int at=Math.min(offset,ids.size());at<end;at++){String ref=ids.get(at);JSONObject r=table(db,"records")?row(db,"records",ref):null;if(r==null||!TYPES.contains(r.optString("type")))items.put(new JSONObject().put("id",ref).put("available",false).put("notice","原始记录已删除或不属于知识记录范围"));else items.put(recordMetadata(r).put("available",true));}
        return pagination(items,ids.size(),offset).put("page",pageMetadata(db,p,true));
    }
    private static String date(JSONObject args,String key)throws Exception {
        String value=string(args,key,"",10);if(value.isEmpty())return value;if(!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))throw new Exception(key+" 必须是 yyyy-MM-dd");SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd",Locale.ROOT);f.setLenient(false);try{if(!f.format(f.parse(value)).equals(value))throw new Exception();}catch(Exception invalid){throw new Exception(key+" 不是有效日期");}return value;
    }
    private static JSONObject records(SQLiteDatabase db,JSONObject args)throws Exception {
        int offset=integer(args,"offset",0,0,1000000),limit=integer(args,"limit",MAX_ITEMS,1,MAX_ITEMS);String query=string(args,"query","",120).trim().toLowerCase(Locale.ROOT),start=date(args,"dateStart"),end=date(args,"dateEnd"),collection=string(args,"collection","",20);if(!start.isEmpty()&&!end.isEmpty()&&start.compareTo(end)>0)throw new Exception("日期起点不能晚于终点");
        if(!Arrays.asList("","notes","learning","thoughts","work_log","attendance").contains(collection))throw new Exception("collection 必须为 notes、learning、thoughts、work_log、attendance 或空字符串");JSONArray items=new JSONArray();if(!table(db,"records"))return pagination(items,0,offset);
        List<String> params=new ArrayList<>();StringBuilder where=new StringBuilder(" WHERE r.type IN ('learning','work','work_note','idea','experience')");
        if(!start.isEmpty()){where.append(" AND r.date>=?");params.add(start);}if(!end.isEmpty()){where.append(" AND r.date<=?");params.add(end);}
        if(collection.equals("notes")||collection.equals("learning")){where.append(" AND r.type='learning' AND instr(r.payload,?)").append(collection.equals("notes")?"=0":">0");params.add("\"recordCollection\":\"learning\"");}
        else if(collection.equals("thoughts"))where.append(" AND r.type IN ('idea','experience')");else if(collection.equals("work_log"))where.append(" AND r.type='work_note'");else if(collection.equals("attendance"))where.append(" AND r.type='work'");
        String from=" FROM records r";
        if(!query.isEmpty()){
            // Reuse a current full-text projection without mutating it. A just-saved record
            // may still be dirty, so only those missing/outdated projections use its payload.
            String corpus="lower(r.payload)";
            if(table(db,"record_list_index")&&table(db,"record_list_dirty")){from+=" LEFT JOIN record_list_index i ON i.id=r.id";corpus="CASE WHEN i.id IS NOT NULL AND NOT EXISTS(SELECT 1 FROM record_list_dirty d WHERE d.id=r.id) THEN i.search_text ELSE lower(r.payload) END";}
            where.append(" AND instr(").append(corpus).append(",?)>0");params.add(query);
        }
        int total;try(Cursor c=db.rawQuery("SELECT COUNT(*)"+from+where,params.toArray(new String[0]))){c.moveToFirst();total=c.getInt(0);}params.add(Integer.toString(limit));params.add(Integer.toString(offset));
        try(Cursor c=db.rawQuery("SELECT r.payload"+from+where+" ORDER BY r.date DESC,r.id LIMIT ? OFFSET ?",params.toArray(new String[0]))){while(c.moveToNext()){JSONObject record=new JSONObject(c.getString(0)),metadata=recordMetadata(record),preview=matchPreview(record,query);if(preview!=null)metadata.put("matchPreview",preview);items.put(metadata);}}
        return pagination(items,total,offset).put("scope",new JSONObject().put("query",query).put("dateStart",start).put("dateEnd",end).put("collection",collection)).put("notice","总数是符合筛选的记录条数，不是学习成果或工作天数；matchPreview 仅是限长关键词上下文，不能直接作证据，需调用 read 阅读原文。");
    }
    private static JSONObject read(SQLiteDatabase db,JSONObject args)throws Exception {
        String id=id(args);int offset=integer(args,"offset",0,0,100000000),limit=integer(args,"limit",MAX_TEXT,1,MAX_TEXT);JSONObject r=table(db,"records")?row(db,"records",id):null;if(r==null||!TYPES.contains(r.optString("type")))throw new Exception("原始记录不存在、已删除或不属于知识记录范围");
        long current=r.optLong("updatedAt");if(args.has("version")&&version(args)!=current)throw new Exception("原文版本已变化，请从 offset=0 重新读取，不能拼接新旧正文");String text=r.optString("note");if(offset>text.length())throw new Exception("offset 超出原文长度，请使用上次返回的 nextOffset");if(offset>0&&offset<text.length()&&Character.isLowSurrogate(text.charAt(offset))&&Character.isHighSurrogate(text.charAt(offset-1)))throw new Exception("offset 位于字符中间，请使用上次返回的 nextOffset");
        int end=Math.min(text.length(),offset+limit);if(end>offset&&end<text.length()&&Character.isHighSurrogate(text.charAt(end-1))&&Character.isLowSurrogate(text.charAt(end)))end--;if(end==offset&&offset<text.length())throw new Exception("limit 太小，无法返回完整字符，请至少读取2个字符");
        return recordMetadata(r).put("updatedAt",current).put("version",current).put("start",offset).put("end",end).put("text",text.substring(offset,end)).put("hasMore",end<text.length()).put("nextOffset",end).put("evidenceRole","original_record_excerpt").put("offsetUnit","UTF-16 code units; JavaScript slice-compatible");
    }
}
