package com.insight.quantlife;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.Normalizer;
import java.util.*;

/** An ability hierarchy and references to the authoritative goal/task ledger. No proficiency scores. */
public final class AbilityGrowthStore {
    private static final int MAX_NODES=10000, MAX_LINKS=50000, MAX_DEPTH=32;
    private AbilityGrowthStore() {}

    public static void create(SQLiteDatabase db) {
        GoalTaskStore.create(db);
        db.execSQL("CREATE TABLE IF NOT EXISTS ability_growth_nodes(id TEXT PRIMARY KEY,parent_id TEXT NOT NULL,title_key TEXT NOT NULL,payload TEXT NOT NULL)");
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS ability_growth_siblings ON ability_growth_nodes(parent_id,title_key)");
        db.execSQL("CREATE TABLE IF NOT EXISTS ability_growth_links(task_id TEXT NOT NULL,ability_id TEXT NOT NULL,PRIMARY KEY(task_id,ability_id))");
        db.execSQL("CREATE INDEX IF NOT EXISTS ability_growth_link_node ON ability_growth_links(ability_id)");
        db.execSQL("CREATE TABLE IF NOT EXISTS ability_growth_task_defaults(task_id TEXT PRIMARY KEY)");
        db.execSQL("CREATE TABLE IF NOT EXISTS ability_growth_meta(id INTEGER PRIMARY KEY,revision INTEGER NOT NULL)");
        db.execSQL("INSERT OR IGNORE INTO ability_growth_meta(id,revision) VALUES(1,0)");
    }

    private static String text(JSONObject p,String key,String fallback,int max) throws Exception {
        if(!p.has(key))return fallback;
        Object value=p.get(key);
        if(!(value instanceof String))throw new Exception("能力字段格式无效："+key);
        String valueText=((String)value).trim();
        if(valueText.length()>max)throw new Exception("能力字段过长："+key);
        return valueText;
    }
    private static String id(JSONObject p,String key) throws Exception {
        String value=text(p,key,"",100);
        if(!value.matches("[A-Za-z0-9_-]{3,100}"))throw new Exception("能力或任务编号无效");
        return value;
    }
    private static long integer(JSONObject p,String key) throws Exception {
        Object value=p.get(key);
        if(!(value instanceof Number))throw new Exception("版本或时间格式无效："+key);
        double n=((Number)value).doubleValue();
        if(Double.isNaN(n)||Double.isInfinite(n)||n<0||n>9007199254740991d||n!=Math.floor(n))throw new Exception("版本或时间无效："+key);
        return ((Number)value).longValue();
    }
    private static String titleKey(String title) {
        return Normalizer.normalize(title,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Z}]+"," ").trim();
    }
    private static JSONObject metadata(JSONObject input) throws Exception {
        String key=id(input,"id"),parent=text(input,"parentId","",100),title=text(input,"title","",120);
        if(titleKey(title).isEmpty())throw new Exception("请填写能力名称");
        if(!parent.isEmpty()&&!parent.matches("[A-Za-z0-9_-]{3,100}"))throw new Exception("上级能力编号无效");
        return new JSONObject().put("id",key).put("parentId",parent).put("title",title).put("description",text(input,"description","",5000));
    }
    private static LinkedHashMap<String,JSONObject> nodes(SQLiteDatabase db) throws Exception {
        LinkedHashMap<String,JSONObject> result=new LinkedHashMap<>();
        try(Cursor c=db.rawQuery("SELECT payload FROM ability_growth_nodes ORDER BY rowid",null)) {
            while(c.moveToNext()){JSONObject node=new JSONObject(c.getString(0));result.put(node.getString("id"),node);}
        }
        return result;
    }
    private static long revision(SQLiteDatabase db) {
        try(Cursor c=db.rawQuery("SELECT revision FROM ability_growth_meta WHERE id=1",null)){c.moveToFirst();return c.getLong(0);}
    }
    private static long bump(SQLiteDatabase db) {
        long value=Math.max(System.currentTimeMillis(),revision(db)+1);
        ContentValues v=new ContentValues();v.put("revision",value);db.update("ability_growth_meta",v,"id=1",null);return value;
    }
    private static boolean exists(SQLiteDatabase db,String sql,String value) {
        try(Cursor c=db.rawQuery(sql,new String[]{value})){return c.moveToFirst();}
    }
    private static void taskExists(SQLiteDatabase db,String key) throws Exception {
        if(!exists(db,"SELECT id FROM goal_tasks WHERE id=?",key))throw new Exception("关联任务已不存在，请刷新后重试");
    }
    private static void version(JSONObject p,JSONObject prior) throws Exception {
        if(!p.has("expectedVersion"))throw new Exception("能力版本缺失，请刷新后重试");
        if(prior==null){if(!p.isNull("expectedVersion"))throw new Exception("能力已不存在，请刷新后重试");}
        else if(p.isNull("expectedVersion")||integer(p,"expectedVersion")!=prior.getLong("updatedAt"))throw new Exception("能力已更新，请刷新后重试");
    }
    private static void validateGraph(Map<String,JSONObject> all) throws Exception {
        if(all.size()>MAX_NODES)throw new Exception("能力节点数量超过上限");
        Set<String> siblings=new HashSet<>();
        for(JSONObject node:all.values()) {
            String parent=node.getString("parentId");
            if(!siblings.add(parent+"\n"+titleKey(node.getString("title"))))throw new Exception("同一层级已有同名能力");
            Set<String> path=new HashSet<>();JSONObject current=node;
            while(current!=null) {
                if(!path.add(current.getString("id")))throw new Exception("能力不能循环关联");
                if(path.size()>MAX_DEPTH)throw new Exception("能力层级最多支持32层");
                String next=current.getString("parentId");if(next.isEmpty())break;
                current=all.get(next);if(current==null)throw new Exception("上级能力已不存在，请重新选择");
            }
        }
    }
    private static Set<String> parents(Map<String,JSONObject> all) throws Exception {
        Set<String> result=new HashSet<>();for(JSONObject node:all.values())result.add(node.getString("parentId"));return result;
    }
    private static void leaf(Set<String> parents,String key) throws Exception {
        if(parents.contains(key))throw new Exception("任务只能关联末级能力，请先将该能力关联任务调整到末级能力，再添加子能力");
    }
    private static void validateLinkedLeaves(SQLiteDatabase db,Map<String,JSONObject> all) throws Exception {
        Set<String> parents=parents(all);
        try(Cursor c=db.rawQuery("SELECT DISTINCT ability_id FROM ability_growth_links",null)){while(c.moveToNext())leaf(parents,c.getString(0));}
    }
    private static void put(SQLiteDatabase db,JSONObject node) throws Exception {
        ContentValues v=new ContentValues();v.put("id",node.getString("id"));v.put("parent_id",node.getString("parentId"));v.put("title_key",titleKey(node.getString("title")));v.put("payload",node.toString());
        if(db.insertWithOnConflict("ability_growth_nodes",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new Exception("能力保存失败");
    }
    // GoalTaskStore intentionally owns task deletion. Remove obsolete references on the next write.
    // No task-delete trigger: a task metadata save uses REPLACE and must retain its ability links.
    private static void prune(SQLiteDatabase db) {
        db.delete("ability_growth_links","task_id NOT IN (SELECT id FROM goal_tasks) OR ability_id NOT IN (SELECT id FROM ability_growth_nodes)",null);
        db.delete("ability_growth_task_defaults","task_id NOT IN (SELECT id FROM goal_tasks WHERE parent_id='')",null);
    }
    private static JSONObject snapshot(SQLiteDatabase db) throws Exception {
        JSONArray all=new JSONArray(),links=new JSONArray();for(JSONObject node:nodes(db).values())all.put(node);
        try(Cursor c=db.rawQuery("SELECT l.task_id,l.ability_id FROM ability_growth_links l JOIN goal_tasks t ON t.id=l.task_id JOIN ability_growth_nodes n ON n.id=l.ability_id ORDER BY l.task_id,l.ability_id",null)) {
            while(c.moveToNext())links.put(new JSONObject().put("taskId",c.getString(0)).put("abilityId",c.getString(1)));
        }
        JSONArray defaults=new JSONArray();
        try(Cursor c=db.rawQuery("SELECT d.task_id FROM ability_growth_task_defaults d JOIN goal_tasks t ON t.id=d.task_id WHERE t.parent_id='' ORDER BY d.task_id",null)){while(c.moveToNext())defaults.put(new JSONObject().put("taskId",c.getString(0)).put("inheritAbilities",true));}
        return new JSONObject().put("nodes",all).put("links",links).put("taskDefaults",defaults).put("revision",revision(db));
    }
    private static Set<String> taskLinks(SQLiteDatabase db,String task) {
        Set<String> result=new HashSet<>();try(Cursor c=db.rawQuery("SELECT ability_id FROM ability_growth_links WHERE task_id=?",new String[]{task})){while(c.moveToNext())result.add(c.getString(0));}return result;
    }
    private static void addLink(SQLiteDatabase db,String task,String ability) throws Exception {
        ContentValues v=new ContentValues();v.put("task_id",task);v.put("ability_id",ability);
        if(db.insertWithOnConflict("ability_growth_links",null,v,SQLiteDatabase.CONFLICT_IGNORE)<0&&!taskLinks(db,task).contains(ability))throw new Exception("能力关联保存失败");
    }
    private static void limitLinks(SQLiteDatabase db) throws Exception {
        try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM ability_growth_links",null)){c.moveToFirst();if(c.getLong(0)>MAX_LINKS)throw new Exception("能力关联数量超过上限");}
    }
    private static Map<String,String> taskParents(SQLiteDatabase db) {
        Map<String,String> result=new LinkedHashMap<>();try(Cursor c=db.rawQuery("SELECT id,parent_id FROM goal_tasks",null)){while(c.moveToNext())result.put(c.getString(0),c.getString(1));}return result;
    }
    private static void validateTaskScopes(SQLiteDatabase db,Set<String> affectedRoots) throws Exception {
        Map<String,String> parents=taskParents(db);Map<String,Set<String>> linked=new HashMap<>();
        try(Cursor c=db.rawQuery("SELECT task_id,ability_id FROM ability_growth_links",null)){while(c.moveToNext()){String task=c.getString(0);if(!linked.containsKey(task))linked.put(task,new HashSet<>());linked.get(task).add(c.getString(1));}}
        for(Map.Entry<String,Set<String>> entry:linked.entrySet()) {
            if(affectedRoots!=null){String cursor=entry.getKey();Set<String> path=new HashSet<>();boolean affected=false;while(cursor!=null&&!cursor.isEmpty()&&path.add(cursor)){if(affectedRoots.contains(cursor)){affected=true;break;}cursor=parents.get(cursor);}if(!affected)continue;}
            String parent=parents.get(entry.getKey());Set<String> visited=new HashSet<>();
            while(parent!=null&&!parent.isEmpty()) {
                if(!visited.add(parent))throw new Exception("任务层级存在循环");
                Set<String> allowed=linked.get(parent);
                if(allowed!=null&&!allowed.isEmpty()&&!allowed.containsAll(entry.getValue()))throw new Exception("子任务能力超出主任务或上级任务范围，请先调整子任务关联");
                parent=parents.get(parent);
            }
        }
    }
    private static void linkVersion(SQLiteDatabase db,JSONObject p,String field) throws Exception {
        if(!p.has(field)||p.isNull(field)||integer(p,field)!=revision(db))throw new Exception("能力关联已更新，请刷新后重试");
    }
    private static void replaceLinks(SQLiteDatabase db,String task,JSONArray requested) throws Exception {
        taskExists(db,task);if(requested.length()>MAX_NODES)throw new Exception("能力关联数量超过上限");
        Set<String> desired=new LinkedHashSet<>();Map<String,JSONObject> all=nodes(db);Set<String> parents=parents(all);
        for(int i=0;i<requested.length();i++){
            String key=id(new JSONObject().put("id",requested.get(i)),"id");
            if(!all.containsKey(key))throw new Exception("关联能力已不存在，请刷新后重试");leaf(parents,key);desired.add(key);
        }
        if(!desired.equals(taskLinks(db,task))){db.delete("ability_growth_links","task_id=?",new String[]{task});for(String key:desired)addLink(db,task,key);limitLinks(db);bump(db);}
    }
    private static void applyGoalSave(SQLiteDatabase db,JSONObject p,boolean wasNew) throws Exception {
        String task=id(p.getJSONObject("item"),"id");
        if(p.has("abilityIds")){replaceLinks(db,task,p.getJSONArray("abilityIds"));return;}
        if(!wasNew)return;
        String parent=taskParents(db).get(task);
        if(parent!=null&&!parent.isEmpty()&&exists(db,"SELECT task_id FROM ability_growth_task_defaults WHERE task_id=?",parent)){
            JSONArray inherited=new JSONArray();for(String ability:taskLinks(db,parent))inherited.put(ability);replaceLinks(db,task,inherited);
        }
    }
    /** All goal mutation entry points share the goal ledger lock and one transaction. No second lock. */
    public static JSONObject executeGoalTasks(SQLiteDatabase db,JSONObject p,MeditationStore.Clock clock) throws Exception {
        synchronized(GoalTaskStore.class){create(db);db.beginTransaction();try{
            Map<String,String> before=taskParents(db);Set<String> existing=new HashSet<>(before.keySet());
            List<JSONObject> saves=new ArrayList<>();String command=p.optString("command","list");
            if(command.equals("save"))saves.add(p);
            else if(command.equals("batch")){JSONArray commands=p.getJSONArray("commands");for(int i=0;i<commands.length();i++)saves.add(commands.getJSONObject(i));}
            for(JSONObject save:saves)if(save.has("abilityIds"))linkVersion(db,save,"abilityRevision");
            JSONObject result=GoalTaskStore.execute(db,p,clock);
            for(JSONObject save:saves){String task=id(save.getJSONObject("item"),"id");applyGoalSave(db,save,!existing.contains(task));existing.add(task);}
            if(!command.equals("list")){prune(db);Set<String> affected=new HashSet<>();for(JSONObject save:saves)affected.add(id(save.getJSONObject("item"),"id"));if(!affected.isEmpty())validateTaskScopes(db,affected);if(!before.equals(taskParents(db)))bump(db);}
            result.put("abilityGrowth",snapshot(db));db.setTransactionSuccessful();return result;
        }finally{db.endTransaction();}}
    }

    /** save/delete use node.updatedAt; creating a node requires expectedVersion:null.
     * link replaces a task's entire ability set and uses the snapshot revision as expectedVersion. */
    public static JSONObject execute(SQLiteDatabase db,JSONObject p) throws Exception {
        synchronized(GoalTaskStore.class){return executeLocked(db,p);}
    }
    private static JSONObject executeLocked(SQLiteDatabase db,JSONObject p) throws Exception {
        create(db);db.beginTransaction();try {
            String command=text(p,"command","list",20);if(!command.equals("list"))prune(db);
            if(command.equals("save")) {
                JSONObject node=metadata(p.getJSONObject("node"));String key=node.getString("id");
                Map<String,JSONObject> all=nodes(db);JSONObject prior=all.get(key);version(p,prior);
                all.put(key,node);validateGraph(all);validateLinkedLeaves(db,all);long now=bump(db);
                node.put("createdAt",prior==null?now:prior.getLong("createdAt")).put("updatedAt",now);put(db,node);
            }else if(command.equals("delete")) {
                String key=id(p,"id");Map<String,JSONObject> all=nodes(db);JSONObject prior=all.get(key);
                if(prior==null)throw new Exception("能力已不存在，请刷新后重试");version(p,prior);
                for(JSONObject node:all.values())if(key.equals(node.getString("parentId")))throw new Exception("请先移动或删除下级能力");
                if(exists(db,"SELECT task_id FROM ability_growth_links WHERE ability_id=? LIMIT 1",key)&&!Boolean.TRUE.equals(p.opt("detachLinks")))throw new Exception("请确认解除任务关联后删除能力；原任务会保留");
                db.delete("ability_growth_links","ability_id=?",new String[]{key});db.delete("ability_growth_nodes","id=?",new String[]{key});bump(db);
            }else if(command.equals("link")) {
                String task=id(p,"taskId");taskExists(db,task);
                linkVersion(db,p,"expectedVersion");replaceLinks(db,task,p.getJSONArray("abilityIds"));validateTaskScopes(db,Collections.singleton(task));
            }else if(command.equals("defaults")) {
                String task=id(p,"taskId");taskExists(db,task);linkVersion(db,p,"expectedVersion");
                if(!taskParents(db).get(task).isEmpty())throw new Exception("只有主任务可以设置子任务默认继承");
                if(!(p.get("inheritAbilities") instanceof Boolean))throw new Exception("子任务默认继承设置必须是开或关");
                boolean enabled=p.getBoolean("inheritAbilities"),prior=exists(db,"SELECT task_id FROM ability_growth_task_defaults WHERE task_id=?",task);
                if(enabled!=prior){if(enabled){ContentValues v=new ContentValues();v.put("task_id",task);if(db.insert("ability_growth_task_defaults",null,v)<0)throw new Exception("继承设置保存失败");}else db.delete("ability_growth_task_defaults","task_id=?",new String[]{task});bump(db);}
            }else if(!command.equals("list"))throw new Exception("未知能力操作");
            JSONObject result=snapshot(db);db.setTransactionSuccessful();return result;
        }finally{db.endTransaction();}
    }

    /** Export alongside GoalTaskStore.export in the caller's common backup transaction. */
    public static JSONObject export(SQLiteDatabase db) throws Exception {
        return execute(db,new JSONObject()).put("schemaVersion",1);
    }

    /** Additive restore: restore goals first. Existing nodes win; existing links are retained.
     * Invalid, duplicate or dangling backup data fails the entire import rather than dropping evidence. */
    public static int restore(SQLiteDatabase db,JSONObject backup) throws Exception {
        synchronized(GoalTaskStore.class){return restoreLocked(db,backup);}
    }
    private static int restoreLocked(SQLiteDatabase db,JSONObject backup) throws Exception {
        if(backup==null)return 0;create(db);db.beginTransaction();try {
            if(integer(backup,"schemaVersion")!=1)throw new Exception("能力备份版本不受支持");
            JSONArray incoming=backup.getJSONArray("nodes"),links=backup.getJSONArray("links");
            if(incoming.length()>MAX_NODES||links.length()>MAX_LINKS)throw new Exception("能力备份过大");
            prune(db);Map<String,JSONObject> all=nodes(db),additions=new LinkedHashMap<>();Set<String> seen=new HashSet<>();
            for(int i=0;i<incoming.length();i++) {
                JSONObject source=incoming.getJSONObject(i),node=metadata(source);String key=node.getString("id");
                if(!seen.add(key))throw new Exception("能力备份存在重复编号");
                long created=integer(source,"createdAt"),updated=integer(source,"updatedAt");
                if(created<=0||updated<created)throw new Exception("能力备份时间无效");
                node.put("createdAt",created).put("updatedAt",updated);
                if(!all.containsKey(key)){all.put(key,node);additions.put(key,node);}
            }
            validateGraph(all);validateLinkedLeaves(db,all);Set<String> linkKeys=new HashSet<>(),existingLinks=new HashSet<>(),checkedTasks=new HashSet<>(),parents=parents(all);List<String[]> newLinks=new ArrayList<>();
            try(Cursor c=db.rawQuery("SELECT task_id,ability_id FROM ability_growth_links",null)){while(c.moveToNext())existingLinks.add(c.getString(0)+"\n"+c.getString(1));}
            for(int i=0;i<links.length();i++) {
                JSONObject link=links.getJSONObject(i);String task=id(link,"taskId"),ability=id(link,"abilityId");
                if(!linkKeys.add(task+"\n"+ability))throw new Exception("能力备份存在重复关联");
                if(checkedTasks.add(task))taskExists(db,task);if(!all.containsKey(ability))throw new Exception("能力备份关联的能力不存在");leaf(parents,ability);
                if(!existingLinks.contains(task+"\n"+ability))newLinks.add(new String[]{task,ability});
            }
            JSONArray defaults=backup.has("taskDefaults")?backup.getJSONArray("taskDefaults"):new JSONArray();if(defaults.length()>MAX_LINKS)throw new Exception("能力默认设置备份过大");
            Set<String> defaultIds=new HashSet<>();List<String> newDefaults=new ArrayList<>();
            for(int i=0;i<defaults.length();i++){JSONObject setting=defaults.getJSONObject(i);String task=id(setting,"taskId");if(!defaultIds.add(task))throw new Exception("能力备份存在重复默认设置");taskExists(db,task);if(!(setting.get("inheritAbilities") instanceof Boolean))throw new Exception("子任务默认继承设置格式无效");if(setting.getBoolean("inheritAbilities")&&taskParents(db).get(task).isEmpty()&&!exists(db,"SELECT task_id FROM ability_growth_task_defaults WHERE task_id=?",task))newDefaults.add(task);}
            if(!additions.isEmpty()||!newLinks.isEmpty()||!newDefaults.isEmpty()) {
                long now=bump(db);
                for(JSONObject node:additions.values())now=Math.max(now,node.getLong("createdAt"));
                ContentValues revisionValue=new ContentValues();revisionValue.put("revision",now);db.update("ability_growth_meta",revisionValue,"id=1",null);
                for(JSONObject node:additions.values()){node.put("updatedAt",now);put(db,node);}
                for(String[] link:newLinks)addLink(db,link[0],link[1]);limitLinks(db);
                for(String task:newDefaults){ContentValues v=new ContentValues();v.put("task_id",task);if(db.insert("ability_growth_task_defaults",null,v)<0)throw new Exception("继承设置恢复失败");}
            }
            validateTaskScopes(db,null);
            db.setTransactionSuccessful();return additions.size();
        }finally{db.endTransaction();}
    }
}
