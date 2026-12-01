package com.insight.quantlife.tests;

import android.app.Activity;
import android.app.Instrumentation;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import com.insight.quantlife.AbilityGrowthStore;
import com.insight.quantlife.GoalTaskStore;
import com.insight.quantlife.MeditationStore;
import org.json.JSONArray;
import org.json.JSONObject;

/** In-memory native SQLite checks; never opens the application's database or invokes a model. */
public final class AbilityGrowthStoreTest extends Instrumentation {
    private int passed;
    interface Throwing { void run() throws Exception; }
    private void check(boolean value,String label) throws Exception {if(!value)throw new Exception(label);passed++;}
    private void rejects(Throwing operation,String label) throws Exception {boolean rejected=false;try{operation.run();}catch(Exception expected){rejected=true;}check(rejected,label);}
    private JSONObject list(SQLiteDatabase db) throws Exception {return AbilityGrowthStore.execute(db,new JSONObject());}
    private JSONObject node(String id,String parent,String title) throws Exception {return new JSONObject().put("id",id).put("parentId",parent).put("title",title).put("description","可由任务证据观察");}
    private JSONObject get(SQLiteDatabase db,String id) throws Exception {JSONArray rows=list(db).getJSONArray("nodes");for(int i=0;i<rows.length();i++)if(rows.getJSONObject(i).getString("id").equals(id))return rows.getJSONObject(i);return null;}
    private JSONObject save(SQLiteDatabase db,JSONObject node,Object version) throws Exception {return AbilityGrowthStore.execute(db,new JSONObject().put("command","save").put("node",node).put("expectedVersion",version));}
    private JSONObject add(SQLiteDatabase db,String id,String parent,String title) throws Exception {save(db,node(id,parent,title),JSONObject.NULL);return get(db,id);}
    private JSONObject links(SQLiteDatabase db,String task,String... abilities) throws Exception {JSONArray a=new JSONArray();for(String ability:abilities)a.put(ability);return new JSONObject().put("command","link").put("taskId",task).put("abilityIds",a).put("expectedVersion",list(db).getLong("revision"));}
    private JSONObject remove(JSONObject prior) throws Exception {return new JSONObject().put("command","delete").put("id",prior.getString("id")).put("expectedVersion",prior.getLong("updatedAt"));}
    private JSONObject task(SQLiteDatabase db,String id) throws Exception {return GoalTaskStore.execute(db,new JSONObject().put("command","save").put("item",new JSONObject().put("id",id).put("title","任务证据")).put("expectedVersion",JSONObject.NULL)).getJSONObject("saved");}
    private JSONObject goal(SQLiteDatabase db,String id) throws Exception {JSONArray rows=GoalTaskStore.execute(db,new JSONObject()).getJSONArray("items");for(int i=0;i<rows.length();i++)if(rows.getJSONObject(i).getString("id").equals(id))return rows.getJSONObject(i);return null;}
    private JSONObject goalSave(SQLiteDatabase db,String id,String parent) throws Exception {JSONObject prior=goal(db,id);return new JSONObject().put("command","save").put("item",new JSONObject().put("id",id).put("title",id).put("parentId",parent)).put("expectedVersion",prior==null?JSONObject.NULL:prior.getLong("updatedAt"));}
    private JSONObject explicit(SQLiteDatabase db,JSONObject save,String... ids) throws Exception {JSONArray selected=new JSONArray();for(String id:ids)selected.put(id);return save.put("abilityIds",selected).put("abilityRevision",list(db).getLong("revision"));}
    private JSONObject goalRun(SQLiteDatabase db,JSONObject p) throws Exception {return AbilityGrowthStore.executeGoalTasks(db,p,new MeditationStore.Clock(){public long wall(){return System.currentTimeMillis();}public long elapsed(){return android.os.SystemClock.elapsedRealtime();}public int boot(){return Integer.MIN_VALUE;}});}
    private JSONArray abilities(SQLiteDatabase db,String task) throws Exception {JSONArray links=list(db).getJSONArray("links"),out=new JSONArray();for(int i=0;i<links.length();i++)if(links.getJSONObject(i).getString("taskId").equals(task))out.put(links.getJSONObject(i).getString("abilityId"));return out;}
    private JSONObject defaults(SQLiteDatabase db,String task,Object enabled) throws Exception {return new JSONObject().put("command","defaults").put("taskId",task).put("inheritAbilities",enabled).put("expectedVersion",list(db).getLong("revision"));}
    private void legacyGoal(SQLiteDatabase db,String id,String parent)throws Exception {
        goalRun(db,goalSave(db,id,""));JSONObject row=goal(db,id);row.put("parentId",parent);
        db.execSQL("UPDATE goal_tasks SET parent_id=?,payload=? WHERE id=?",new Object[]{parent,row.toString(),id});
    }
    private void inheritance() throws Exception {
        try(SQLiteDatabase db=SQLiteDatabase.create(null)) {
            add(db,"scope-aaa","","甲能力");add(db,"scope-bbb","","乙能力");
            goalRun(db,explicit(db,goalSave(db,"parent-main",""),"scope-aaa","scope-bbb"));
            goalRun(db,goalSave(db,"child-before","parent-main"));
            check(abilities(db,"child-before").length()==0&&list(db).getJSONArray("taskDefaults").length()==0,"Default inheritance starts disabled");
            JSONObject oldDefault=defaults(db,"parent-main",false);
            AbilityGrowthStore.execute(db,defaults(db,"parent-main",true));
            rejects(()->AbilityGrowthStore.execute(db,oldDefault),"Stale inheritance toggle rejected");
            rejects(()->AbilityGrowthStore.execute(db,defaults(db,"parent-main","true")),"Inheritance toggle requires boolean");
            rejects(()->AbilityGrowthStore.execute(db,defaults(db,"missing-task",true)),"Inheritance toggle requires an existing task");
            goalRun(db,goalSave(db,"child-before","parent-main"));
            check(abilities(db,"child-before").length()==0,"Enabling and editing do not retroactively inherit");
            goalRun(db,goalSave(db,"child-auto","parent-main"));
            check(abilities(db,"child-auto").length()==2,"New direct child inherits current parent set without explicit ids");
            goalRun(db,explicit(db,goalSave(db,"child-empty","parent-main")));
            check(abilities(db,"child-empty").length()==0,"Explicit empty set overrides default inheritance");
            goalRun(db,explicit(db,goalSave(db,"child-subset","parent-main"),"scope-bbb"));
            check(abilities(db,"child-subset").length()==1,"Explicit subset overrides default inheritance");
            rejects(()->goalRun(db,goalSave(db,"grandchild-off","child-auto")),"Child cannot create another child");
            check(goal(db,"grandchild-off")==null,"Rejected grandchild is not persisted");
            rejects(()->AbilityGrowthStore.execute(db,defaults(db,"child-auto",true)),"Child cannot enable defaults");
            rejects(()->AbilityGrowthStore.execute(db,defaults(db,"child-auto",false)),"Child cannot configure defaults");
            db.execSQL("INSERT INTO ability_growth_task_defaults(task_id) VALUES(?)",new Object[]{"child-auto"});
            check(list(db).getJSONArray("taskDefaults").length()==1,"Legacy child defaults are hidden");
            AbilityGrowthStore.execute(db,defaults(db,"parent-main",false));
            goalRun(db,goalSave(db,"child-after","parent-main"));
            check(abilities(db,"child-after").length()==0&&abilities(db,"child-auto").length()==2,"Disabling affects only future children");
            String preserved=list(db).toString();
            rejects(()->AbilityGrowthStore.execute(db,links(db,"parent-main","scope-aaa")),"Narrowing parent cannot invalidate existing descendants");
            check(list(db).toString().equals(preserved),"Rejected parent narrowing preserves links and revision");
            goalRun(db,explicit(db,goalSave(db,"scope-parent",""),"scope-aaa"));
            rejects(()->goalRun(db,explicit(db,goalSave(db,"invalid-child","scope-parent"),"scope-bbb")),"New child outside parent scope rejected");
            check(goal(db,"invalid-child")==null,"Rejected explicit links also roll back new task");
            goalRun(db,goalSave(db,"middle-empty","scope-parent"));
            rejects(()->goalRun(db,explicit(db,goalSave(db,"invalid-grandchild","middle-empty"),"scope-bbb")),"Empty immediate parent does not erase ancestor constraint");
            legacyGoal(db,"grandchild-valid","middle-empty");AbilityGrowthStore.execute(db,links(db,"grandchild-valid","scope-aaa"));
            check(abilities(db,"grandchild-valid").length()==1,"Nonempty ancestor range permits its subset through empty parent");
            goalRun(db,explicit(db,goalSave(db,"scope-parent-b",""),"scope-bbb"));
            rejects(()->goalRun(db,goalSave(db,"middle-empty","scope-parent-b")),"Moving an unlinked task still validates its linked descendants");
            check(goal(db,"middle-empty").getString("parentId").equals("scope-parent"),"Rejected subtree move keeps the original parent");
            rejects(()->goalRun(db,goalSave(db,"parent-main","scope-parent")),"Moving a linked subtree outside scope rejected");
            check(goal(db,"parent-main").getString("parentId").isEmpty(),"Rejected move rolls back parentId");
            goalRun(db,goalSave(db,"unrestricted",""));goalRun(db,explicit(db,goalSave(db,"free-child","unrestricted"),"scope-bbb"));
            check(abilities(db,"free-child").length()==1,"No nonempty ancestor means unrestricted selection");
            JSONObject batchParent=explicit(db,goalSave(db,"parent-main",""),"scope-aaa"),batchChild=explicit(db,goalSave(db,"child-auto","parent-main"),"scope-aaa"),batchSubset=explicit(db,goalSave(db,"child-subset","parent-main"));
            goalRun(db,new JSONObject().put("command","batch").put("commands",new JSONArray().put(batchParent).put(batchChild).put(batchSubset)));
            check(abilities(db,"parent-main").length()==1&&abilities(db,"child-auto").length()==1,"Batch parent and child adjustments validate final graph atomically");
            AbilityGrowthStore.execute(db,defaults(db,"parent-main",true));
            goalRun(db,new JSONObject().put("command","batch").put("commands",new JSONArray().put(goalSave(db,"batch-new","parent-main"))));
            check(abilities(db,"batch-new").length()==1,"Batch save without explicit ids inherits");
            JSONObject backup=AbilityGrowthStore.export(db);JSONArray tasks=GoalTaskStore.export(db);
            try(SQLiteDatabase restored=SQLiteDatabase.create(null)) {
                GoalTaskStore.restore(restored,tasks);AbilityGrowthStore.restore(restored,backup);
                check(list(restored).getJSONArray("taskDefaults").length()==1,"Backup restores enabled default");
                goalRun(restored,goalSave(restored,"after-restore","parent-main"));
                check(abilities(restored,"after-restore").length()==1,"Restored default applies to future child");
                JSONObject bad=new JSONObject(backup.toString()).put("taskDefaults",new JSONArray().put(new JSONObject().put("taskId","missing-task").put("inheritAbilities",true)));
                rejects(()->AbilityGrowthStore.restore(restored,bad),"Dangling default restore rejected");
                JSONObject duplicate=new JSONObject(backup.toString());duplicate.getJSONArray("taskDefaults").put(duplicate.getJSONArray("taskDefaults").getJSONObject(0));
                rejects(()->AbilityGrowthStore.restore(restored,duplicate),"Duplicate default restore rejected");
                JSONObject invalidType=new JSONObject(backup.toString()).put("taskDefaults",new JSONArray().put(new JSONObject().put("taskId","parent-main").put("inheritAbilities",1)));
                rejects(()->AbilityGrowthStore.restore(restored,invalidType),"Nonboolean backup default rejected");
                JSONObject invalidScope=new JSONObject(backup.toString());invalidScope.getJSONArray("links").put(new JSONObject().put("taskId","grandchild-valid").put("abilityId","scope-bbb"));String intact=list(restored).toString();
                rejects(()->AbilityGrowthStore.restore(restored,invalidScope),"Restore rejects ancestor scope violations");check(list(restored).toString().equals(intact),"Invalid scope restore is atomic");
            }
            try(SQLiteDatabase legacy=SQLiteDatabase.create(null)) {GoalTaskStore.restore(legacy,tasks);JSONObject old=new JSONObject(backup.toString());old.remove("taskDefaults");AbilityGrowthStore.restore(legacy,old);check(list(legacy).getJSONArray("taskDefaults").length()==0,"Schema 1 backup without defaults stays compatible and disabled");}
            JSONObject parent=goal(db,"parent-main");goalRun(db,new JSONObject().put("command","delete").put("id","parent-main").put("expectedVersion",parent.getLong("updatedAt")).put("detachChildren",true));
            check(goal(db,"child-auto").getString("parentId").isEmpty()&&abilities(db,"child-auto").length()==1,"Deleting parent keeps independent children's abilities");
            check(list(db).getJSONArray("taskDefaults").length()==0,"Deleting parent removes its default");
            // Simulate pre-upgrade links that were legal before parent scope constraints existed.
            GoalTaskStore.execute(db,goalSave(db,"legacy-conflict-one","scope-parent"));
            GoalTaskStore.execute(db,goalSave(db,"legacy-conflict-two","scope-parent"));
            db.execSQL("INSERT INTO ability_growth_links(task_id,ability_id) VALUES('legacy-conflict-one','scope-bbb'),('legacy-conflict-two','scope-bbb')");
            AbilityGrowthStore.execute(db,links(db,"unrestricted","scope-bbb"));
            check(abilities(db,"unrestricted").length()==1,"Unrelated legacy scope conflict does not block linking");
            goalRun(db,goalSave(db,"unrelated-new","unrestricted"));
            check(goal(db,"unrelated-new")!=null,"Unrelated legacy conflict does not block task save");
            AbilityGrowthStore.execute(db,defaults(db,"scope-parent",true));
            check(list(db).getJSONArray("taskDefaults").length()==1,"Defaults toggle does not validate unrelated existing links");
            JSONObject legacy=goal(db,"legacy-conflict-one");goalRun(db,new JSONObject().put("command","complete").put("id",legacy.getString("id")).put("expectedVersion",legacy.getLong("updatedAt")));
            check(goal(db,"legacy-conflict-one").getString("status").equals("completed"),"Ordinary task completion stays available for legacy conflict");
            AbilityGrowthStore.execute(db,links(db,"legacy-conflict-one","scope-aaa"));
            check(abilities(db,"legacy-conflict-one").getString(0).equals("scope-aaa")&&abilities(db,"legacy-conflict-two").getString(0).equals("scope-bbb"),"Legacy conflicts can be repaired individually");
        }
    }

    private void verify() throws Exception {
        inheritance();
        try(SQLiteDatabase db=SQLiteDatabase.create(null)) {
            check(list(db).getJSONArray("nodes").length()==0&&list(db).getLong("revision")==0,"New database starts empty");
            JSONObject root=add(db,"ability-root","","表达能力"),child=add(db,"ability-child","ability-root","书面表达"),other=add(db,"ability-other","","研究能力");
            check(get(db,"ability-child").getString("parentId").equals("ability-root"),"Hierarchy is persisted");
            rejects(()->add(db,"ability-duplicate",""," 表达能力 "),"Sibling names must be unique");
            add(db,"ability-case","","ＡＢＣ");rejects(()->add(db,"ability-case-copy","","abc"),"Normalized sibling duplicate is rejected");
            save(db,node("ability-case","ability-root","ＡＢＣ"),get(db,"ability-case").getLong("updatedAt"));
            add(db,"ability-domain-only","","未细分领域");
            add(db,"ability-repeat","ability-other","书面表达");
            rejects(()->add(db,"ability-orphan","missing-parent","孤儿"),"Missing parent is rejected");
            rejects(()->add(db,"ability-self","ability-self","自身"),"Self cycle is rejected");
            rejects(()->save(db,node("ability-root","ability-child","表达能力"),root.getLong("updatedAt")),"Ancestor cannot move into descendant");
            check(get(db,"ability-root").getString("parentId").isEmpty(),"Rejected move rolls back");
            JSONObject edited=node("ability-child","ability-root","写作").put("score",99).put("status","completed");
            save(db,edited,child.getLong("updatedAt"));
            check(!get(db,"ability-child").has("score")&&!get(db,"ability-child").has("status"),"Metadata cannot introduce arbitrary ability scores");
            rejects(()->save(db,node("ability-child","ability-root","旧页面"),child.getLong("updatedAt")),"Stale node edit is rejected");
            long current=get(db,"ability-child").getLong("updatedAt");
            rejects(()->save(db,edited,current+0.5d),"Fractional optimistic version is rejected");
            rejects(()->save(db,edited,String.valueOf(current)),"String optimistic version is rejected");
            rejects(()->AbilityGrowthStore.execute(db,new JSONObject().put("command","save").put("node",edited)),"Missing node version is rejected");
            check(list(db).getLong("revision")==list(db).getLong("revision"),"Read does not bump revision");
            JSONObject task=task(db,"task-first");task(db,"task-second");
            AbilityGrowthStore.execute(db,links(db,"task-first","ability-child","ability-case","ability-child"));
            AbilityGrowthStore.execute(db,links(db,"task-second","ability-child"));
            check(list(db).getJSONArray("links").length()==3,"Many-to-many links are unique");
            rejects(()->AbilityGrowthStore.execute(db,links(db,"task-first","ability-root")),"Tasks cannot link broad parent abilities");
            AbilityGrowthStore.execute(db,links(db,"task-second","ability-domain-only"));
            check(list(db).getJSONArray("links").length()==3,"Independent top-level leaf can be linked");
            String beforePromotion=list(db).toString();
            rejects(()->add(db,"top-level-promotion","ability-domain-only","新增下级"),"Linked top-level leaf cannot become a parent");
            check(list(db).toString().equals(beforePromotion),"Rejected top-level child insertion is atomic");
            save(db,node("ability-child","","写作"),get(db,"ability-child").getLong("updatedAt"));
            check(get(db,"ability-child").getString("parentId").isEmpty()&&list(db).getJSONArray("links").length()==3,"Linked leaf can move to root without losing task references");
            rejects(()->add(db,"linked-promotion","ability-child","细分能力"),"Linked leaf cannot silently become a parent");
            rejects(()->save(db,node("ability-repeat","ability-child","书面表达"),get(db,"ability-repeat").getLong("updatedAt")),"Reparenting cannot promote a linked leaf");
            JSONObject staleLinks=links(db,"task-first","ability-root");
            AbilityGrowthStore.execute(db,links(db,"task-second","ability-repeat"));
            rejects(()->AbilityGrowthStore.execute(db,staleLinks),"Stale link replacement cannot overwrite concurrent changes");
            long unchanged=list(db).getLong("revision");AbilityGrowthStore.execute(db,links(db,"task-first","ability-case","ability-child"));
            check(list(db).getLong("revision")==unchanged,"Unchanged link sets do not bump revision");
            rejects(()->AbilityGrowthStore.execute(db,links(db,"task-first","ability-root","missing-ability")),"Invalid ability link rejected atomically");
            check(list(db).getJSONArray("links").length()==3,"Partial link replacement rolled back");
            rejects(()->AbilityGrowthStore.execute(db,links(db,"missing-task","ability-root")),"Missing task rejected");
            JSONObject editedTask=new JSONObject(task.toString()).put("title","改名后继续积累证据");
            db.execSQL("PRAGMA recursive_triggers=ON");
            task=GoalTaskStore.execute(db,new JSONObject().put("command","save").put("item",editedTask).put("expectedVersion",task.getLong("updatedAt"))).getJSONObject("saved");
            check(list(db).getJSONArray("links").length()==3,"Task REPLACE edit preserves ability links even with recursive triggers");
            GoalTaskStore.execute(db,new JSONObject().put("command","complete").put("id","task-first").put("expectedVersion",task.getLong("updatedAt")));
            check(list(db).getJSONArray("links").length()==3&&!get(db,"ability-child").has("status"),"Task completion remains in the authoritative ledger");
            rejects(()->AbilityGrowthStore.execute(db,remove(get(db,"ability-root")).put("detachLinks",true)),"Non-leaf deletion is rejected");
            rejects(()->AbilityGrowthStore.execute(db,remove(get(db,"ability-child"))),"Linked node needs explicit detach confirmation");
            AbilityGrowthStore.execute(db,remove(get(db,"ability-child")).put("detachLinks",true));
            check(get(db,"ability-child")==null&&GoalTaskStore.execute(db,new JSONObject()).getJSONArray("items").length()==2,"Deleting an ability never deletes tasks");
            check(list(db).getJSONArray("links").length()==2,"Ability deletion removes its own links");
            long beforeDelete=list(db).getLong("revision");db.delete("goal_tasks","id=?",new String[]{"task-second"});
            check(list(db).getJSONArray("links").length()==1,"Deleted task references are absent from list");
            check(list(db).getLong("revision")==beforeDelete,"Filtering a deleted task does not mutate list revision");
            JSONObject backup=AbilityGrowthStore.export(db);JSONArray goals=GoalTaskStore.export(db);
            try(SQLiteDatabase restored=SQLiteDatabase.create(null)) {
                rejects(()->AbilityGrowthStore.restore(restored,backup),"Restore refuses missing evidence tasks");
                check(list(restored).getJSONArray("nodes").length()==0,"Failed restore leaves no partial hierarchy");
                GoalTaskStore.restore(restored,goals);
                check(AbilityGrowthStore.restore(restored,backup)==backup.getJSONArray("nodes").length(),"Backup restores every ability");
                check(list(restored).getJSONArray("links").toString().equals(backup.getJSONArray("links").toString()),"Backup restores exact references");
                long restoredRevision=list(restored).getLong("revision");
                check(AbilityGrowthStore.restore(restored,backup)==0&&list(restored).getLong("revision")==restoredRevision,"Reimport is additive and idempotent");
                JSONObject local=get(restored,"ability-other");save(restored,new JSONObject(local.toString()).put("title","本地最新名称"),local.getLong("updatedAt"));
                AbilityGrowthStore.restore(restored,backup);check(get(restored,"ability-other").getString("title").equals("本地最新名称"),"Restore preserves existing local nodes");
                JSONObject broken=new JSONObject(backup.toString());broken.getJSONArray("nodes").put(new JSONObject(backup.getJSONArray("nodes").getJSONObject(0).toString()));
                rejects(()->AbilityGrowthStore.restore(restored,broken),"Duplicate backup ids rejected");
                JSONObject cycle=new JSONObject().put("schemaVersion",1).put("nodes",new JSONArray().put(node("cycle-one","cycle-two","循环一").put("createdAt",1).put("updatedAt",1)).put(node("cycle-two","cycle-one","循环二").put("createdAt",1).put("updatedAt",1))).put("links",new JSONArray());
                rejects(()->AbilityGrowthStore.restore(restored,cycle),"Cycles in backup rejected");
                check(get(restored,"cycle-one")==null,"Cycle import rolled back");
                JSONObject broadLink=new JSONObject(backup.toString());broadLink.getJSONArray("links").put(new JSONObject().put("taskId","task-first").put("abilityId","ability-other"));
                rejects(()->AbilityGrowthStore.restore(restored,broadLink),"Backup cannot link a broad parent ability");
                JSONObject rootLink=new JSONObject(backup.toString());rootLink.getJSONArray("links").put(new JSONObject().put("taskId","task-first").put("abilityId","ability-domain-only"));
                AbilityGrowthStore.restore(restored,rootLink);
                check(list(restored).getJSONArray("links").length()==backup.getJSONArray("links").length()+1,"Backup restores independent top-level leaf links");
                JSONObject restoredTopLevel=AbilityGrowthStore.export(restored);
                try(SQLiteDatabase roundtrip=SQLiteDatabase.create(null)) {
                    GoalTaskStore.restore(roundtrip,goals);AbilityGrowthStore.restore(roundtrip,restoredTopLevel);
                    check(list(roundtrip).getJSONArray("links").toString().equals(restoredTopLevel.getJSONArray("links").toString()),"Top-level leaf links survive a full backup round trip");
                }
                JSONObject rootPromotion=new JSONObject().put("schemaVersion",1).put("nodes",new JSONArray().put(node("restored-root-child","ability-domain-only","新增下级").put("createdAt",1).put("updatedAt",1))).put("links",new JSONArray());
                rejects(()->AbilityGrowthStore.restore(restored,rootPromotion),"Restore cannot add children to a linked top-level leaf");
                check(get(restored,"restored-root-child")==null,"Rejected top-level restore promotion is atomic");
                JSONObject promotion=new JSONObject().put("schemaVersion",1).put("nodes",new JSONArray().put(node("restored-child","ability-case","新增下级").put("createdAt",1).put("updatedAt",1))).put("links",new JSONArray());
                rejects(()->AbilityGrowthStore.restore(restored,promotion),"Additive restore cannot promote a linked leaf");
                check(get(restored,"restored-child")==null,"Rejected promotion is atomic");
                restored.beginTransaction();try{AbilityGrowthStore.restore(restored,new JSONObject().put("schemaVersion",1).put("nodes",new JSONArray().put(node("outer-rollback","","外层事务").put("createdAt",1).put("updatedAt",1))).put("links",new JSONArray()));}finally{restored.endTransaction();}
                check(get(restored,"outer-rollback")==null,"Caller rollback also rolls back nested ability restore");
            }
            String parent="";for(int i=0;i<32;i++){String key="depth-"+i;add(db,key,parent,"层级"+i);parent=key;}
            rejects(()->add(db,"depth-too-far","depth-31","超限"),"Hierarchy depth cap is enforced");
            rejects(()->save(db,node("depth-0","ability-root","层级0"),get(db,"depth-0").getLong("updatedAt")),"Moving a subtree checks descendant depths");
            AbilityGrowthStore.execute(db,links(db,"task-first"));check(list(db).getJSONArray("links").length()==0,"Empty link set unlinks without deleting evidence");
            rejects(()->AbilityGrowthStore.execute(db,new JSONObject().put("command","score")),"Unknown command cannot introduce proficiency measures");
        }
    }
    public static void main(String[] args) throws Exception {AbilityGrowthStoreTest test=new AbilityGrowthStoreTest();test.verify();System.out.println("PASS AbilityGrowthStoreTest "+test.passed+" checks");}
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);start();}
    @Override public void onStart(){Bundle result=new Bundle();try{verify();result.putString("stream","PASS AbilityGrowthStoreTest "+passed+" checks\n");finish(Activity.RESULT_OK,result);}catch(Throwable error){result.putString("stream","FAIL AbilityGrowthStoreTest "+android.util.Log.getStackTraceString(error));finish(Activity.RESULT_CANCELED,result);}}
}
