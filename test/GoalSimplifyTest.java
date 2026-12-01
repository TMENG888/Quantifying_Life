package com.insight.quantlife.tests;
import android.app.Activity;import android.os.*;import android.database.sqlite.SQLiteDatabase;import android.content.ContentValues;
import com.insight.quantlife.*;import org.json.*;

/** Synthetic emulator-only coverage for quantity-driven task completion. */
public class GoalSimplifyTest extends DocumentEditorTest {
 SQLiteDatabase db;
 JSONObject row(String id,String parent,String unit,double target)throws Exception{return new JSONObject().put("id",id).put("kind","task").put("title",id).put("area","life").put("parentId",parent).put("targetUnit",unit).put("targetAmount",target);}
 JSONObject list()throws Exception{return GoalTaskStore.execute(db,new JSONObject().put("command","list"));}
 JSONObject get(String id)throws Exception{JSONArray a=list().getJSONArray("items");for(int i=0;i<a.length();i++)if(a.getJSONObject(i).getString("id").equals(id))return a.getJSONObject(i);throw new Exception("Missing "+id);}
 void save(JSONObject r)throws Exception{GoalTaskStore.execute(db,new JSONObject().put("command","save").put("item",r).put("expectedVersion",JSONObject.NULL));}
 JSONObject act(String command,String id,JSONObject extra)throws Exception{extra.put("command",command).put("id",id).put("expectedVersion",get(id).getLong("updatedAt"));return GoalTaskStore.execute(db,extra);}
 void ledger()throws Exception{
  db=SQLiteDatabase.create(null);save(row("root-task","","项成果",3));save(row("child-task","root-task","项",3));save(row("leaf-task","","项",3));
  // Existing three-level backups remain readable; new third-level creation is intentionally prohibited.
  JSONObject legacyNested=get("leaf-task").put("parentId","child-task");ContentValues nested=new ContentValues();nested.put("parent_id","child-task");nested.put("payload",legacyNested.toString());db.update("goal_tasks",nested,"id=?",new String[]{"leaf-task"});
  long old=get("root-task").getLong("updatedAt");JSONObject progress=new JSONObject().put("entryId","leaf-entry").put("amount",3).put("minutes",0);
  act("progress","leaf-task",progress);act("progress","leaf-task",progress);
  for(String id:new String[]{"root-task","child-task","leaf-task"})check(get(id).getDouble("actualAmount")==3&&get(id).getString("status").equals("completed"),"native automatic completion "+id);
  check(get("root-task").getDouble("ownAmount")==0&&get("root-task").getLong("updatedAt")>old,"derived ancestor total and version, no duplicate ledger");
  JSONArray backup=GoalTaskStore.export(db);SQLiteDatabase restored=SQLiteDatabase.create(null);check(GoalTaskStore.restore(restored,backup)==3,"completed nested task backup restores");check(GoalTaskStore.execute(restored,new JSONObject()).getJSONArray("items").length()==3,"restored tasks retained");restored.close();
  act("updateProgress","leaf-task",new JSONObject().put("entryId","leaf-entry").put("editId","leaf-edit").put("amount",1).put("minutes",0));
  check(get("root-task").getDouble("actualAmount")==1&&get("root-task").getString("status").equals("active"),"editing progress reopens ancestor");
  act("deleteProgress","leaf-task",new JSONObject().put("entryId","leaf-entry"));check(get("root-task").getDouble("actualAmount")==0,"deletion reverses descendant total");
  boolean rejected=false;try{JSONObject cycle=row("root-task","leaf-task","项成果",3);GoalTaskStore.execute(db,new JSONObject().put("command","save").put("item",cycle).put("expectedVersion",get("root-task").getLong("updatedAt")));}catch(Exception expected){rejected=true;}check(rejected&&get("root-task").getString("parentId").isEmpty(),"cycle rejected with rollback");
  act("delete","child-task",new JSONObject().put("detachChildren",true).put("stopTimer",true));check(get("leaf-task").getString("parentId").isEmpty(),"deleting parent preserves child");
  JSONObject legacy=get("leaf-task");for(String k:new String[]{"ownAmount","ownMinutes","ownElapsedMinutes","childAmount","childMinutes","childElapsedMinutes","elapsedMinutes"})legacy.remove(k);legacy.put("manualCompleted",true).put("status","completed");ContentValues v=new ContentValues();v.put("payload",legacy.toString());v.put("status","completed");db.update("goal_tasks",v,"id=?",new String[]{"leaf-task"});
  check(get("leaf-task").getString("status").equals("active")&&!get("leaf-task").has("manualCompleted")&&get("leaf-task").getJSONArray("entries").length()==0,"legacy checkbox cleared without fabricating progress");
  save(row("unit-child","root-task","公里",3));act("progress","unit-child",new JSONObject().put("entryId","unit-entry").put("amount",3).put("minutes",0));check(get("root-task").getDouble("actualAmount")==0&&get("root-task").getInt("excludedQuantityChildren")==1,"different units excluded");db.close();
 }
 void fill(String id,String value)throws Exception{h.js("document.querySelector("+JSONObject.quote(id)+").value="+JSONObject.quote(value)+";document.querySelector("+JSONObject.quote(id)+").dispatchEvent(new Event('input',{bubbles:true}))");}
 void refresh(String id)throws Exception{h.js("GoalTasksUI.open("+JSONObject.quote(id)+");GoalTasksUI.load({force:true})");until("!!document.querySelector('#goal-root')");Thread.sleep(300);}
 String taskId()throws Exception{return new JSONArray("["+h.js("document.querySelector('[data-goal-detail]').dataset.goalDetail")+"]").getString(0);}
 JSONObject nativeItem(String id)throws Exception{JSONArray a=((JSONObject)h.call("goalTasks",new JSONObject().put("command","list"))).getJSONArray("items");for(int i=0;i<a.length();i++)if(a.getJSONObject(i).getString("id").equals(id))return a.getJSONObject(i);throw new Exception("missing UI item");}
 void swipe(String selector)throws Exception{
  h.js("document.querySelector("+JSONObject.quote(selector)+").scrollIntoView({block:'center'})");Thread.sleep(100);
  JSONArray a=new JSONArray(h.js("(()=>{const r=document.querySelector("+JSONObject.quote(selector)+").getBoundingClientRect();return [r.right-25,(r.top+r.bottom)/2,innerWidth]})()"));
  float scale=h.web.getWidth()/(float)a.getDouble(2),x=(float)a.getDouble(0)*scale,y=(float)a.getDouble(1)*scale;
  runOnMainSync(()->{long start=SystemClock.uptimeMillis();for(int i=0;i<=12;i++){int action=i==0?0:i==12?1:2;android.view.MotionEvent event=android.view.MotionEvent.obtain(start,start+i*18,action,x-i*12*scale,y,0);h.web.dispatchTouchEvent(event);event.recycle();}});Thread.sleep(300);
 }
 void rotate(int orientation)throws Exception{
  ActivityMonitor monitor=addMonitor("com.insight.quantlife.MainActivity",null,false);
  runOnMainSync(()->h.activity.setRequestedOrientation(orientation));Activity recreated=waitForMonitorWithTimeout(monitor,5000);removeMonitor(monitor);
  if(recreated!=null){h.activity=recreated;java.lang.reflect.Field web=recreated.getClass().getDeclaredField("web");web.setAccessible(true);h.web=(android.webkit.WebView)web.get(recreated);}
  until("!!document.querySelector('.today-workspace') || !!document.querySelector('#goal-root')");
 }
 @Override public void onStart(){Bundle result=new Bundle();try{
  if(!Build.HARDWARE.contains("ranchu")&&!Build.HARDWARE.contains("goldfish"))throw new Exception("Emulator only");ledger();h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{}");
  check(getTargetContext().getPackageManager().getPackageInfo(getTargetContext().getPackageName(),0).versionName.equals("1.27.20"),"installed signed version 1.27.20");
  refresh("");click("[data-goal-add]");until("!!document.querySelector('#goal-form')");check(h.js("!document.querySelector('#goal-note,#goal-area,#goal-start,#goal-end,#goal-parent')").equals("true"),"minimal form omits removed fields");
  fill("#goal-title","完成学习计划");fill("#goal-amount","3");fill("#goal-unit","章");h.screenshot("task-create.png");h.tap("#goal-save",false);until("!document.querySelector('#editor').open && !!document.querySelector('[data-goal-detail]')");String parent=taskId();
  click("[data-goal-child]");fill("#goal-title","完成前三章练习");fill("#goal-amount","3");check(h.js("!document.querySelector('#goal-unit').readOnly").equals("true"),"child unit is editable");fill("#goal-unit","章");h.tap("#goal-save",false);until("!document.querySelector('#editor').open");Thread.sleep(250);JSONObject p=nativeItem(parent);JSONArray all=((JSONObject)h.call("goalTasks",new JSONObject())).getJSONArray("items");String child="";for(int i=0;i<all.length();i++)if(all.getJSONObject(i).optString("parentId").equals(parent))child=all.getJSONObject(i).getString("id");check(!child.isEmpty(),"child saved under ordinary task");
  refresh(child);click("[data-goal-progress]");fill("#goal-progress-amount","3");h.js("document.querySelector('#goal-progress-save').click();document.querySelector('#goal-progress-save').click()");until("!document.querySelector('#editor').open");check(nativeItem(child).getJSONArray("entries").length()==1,"double submit writes one progress entry");check(nativeItem(parent).getDouble("actualAmount")==3&&nativeItem(parent).getString("status").equals("completed"),"UI child progress completes parent");
  refresh("");check(h.js("!document.querySelector('[data-goal-check],.goal-tabs,.goal-overview') && !document.querySelector('#goal-completed-tasks').open").equals("true"),"unified list without checkboxes or tabs; completed collapsed");click("#goal-completed-tasks summary");check(h.js("document.querySelector('#goal-completed-tasks').open").equals("true"),"completed tasks remain accessible");h.screenshot("task-completed.png");
  refresh(child);click("[data-goal-entry-edit]");fill("#goal-progress-amount","1");h.tap("#goal-progress-save",false);until("!document.querySelector('#editor').open");check(nativeItem(parent).getDouble("actualAmount")==1&&nativeItem(parent).getString("status").equals("active"),"editing 3 to 1 restores parent to active");refresh(parent);h.screenshot("task-detail.png");
  refresh(child);swipe(".goal-progress-content");check(h.js("document.querySelector('[data-goal-progress-entry]').classList.contains('is-open')").equals("true"),"native progress swipe reveals delete");click("[data-goal-entry-delete]");until("document.querySelector('#confirm-dialog').open");click("#confirm-ok");until("!document.querySelector('[data-goal-progress-entry]')");check(nativeItem(parent).getDouble("actualAmount")==0,"UI progress delete subtracts ancestor quantity");
  refresh("");h.screenshot("task-list.png");swipe("[data-goal-row='"+parent+"'] .goal-item");check(h.js("document.querySelector('[data-goal-row="+parent+"]').classList.contains('is-open')").equals("true"),"native task swipe reveals deletion");h.screenshot("task-swipe.png");
  // Keep a synthetic task for screenshots after restart, preserve all unrelated data.
  runOnMainSync(()->h.activity.finish());h=new MainHost(this);h.open();refresh(parent);check(nativeItem(parent).getDouble("actualAmount")==0,"restart retains corrected ledger");
  check(h.js("document.documentElement.scrollWidth<=innerWidth+1").equals("true"),"task layout has no horizontal overflow");
  // Exercise list paging and persisted deletion using only this runner's own fixtures.
  for(int i=0;i<25;i++){JSONObject r=row("paging-task-"+i,"","次",1).put("title",i==0?"一个很长的任务名称，用来检查手机窄屏下的自动换行和触摸区域，保留完整文字":"复习任务 "+(i+1));try{h.call("goalTasks",new JSONObject().put("command","save").put("item",r).put("expectedVersion",JSONObject.NULL));}catch(Exception exists){}}
  refresh("");check(h.js("document.querySelectorAll('[data-goal-row]').length<=20 && !!document.querySelector('[data-goal-more]')").equals("true"),"large list renders first 20 tasks");click("[data-goal-more]");check(h.js("document.querySelectorAll('[data-goal-row]').length>=25").equals("true"),"load more exposes remaining tasks");
  refresh("paging-task-24");click("[data-goal-options]");click("#goal-option-delete");until("document.querySelector('#confirm-dialog').open");click("#confirm-ok");until("!document.querySelector('[data-goal-detail]')");boolean deleted=false;try{nativeItem("paging-task-24");}catch(Exception expected){deleted=true;}check(deleted,"confirmed task deletion persists");
  rotate(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);refresh(parent);check(h.js("document.documentElement.scrollWidth<=innerWidth+1").equals("true"),"landscape task detail fits width");h.screenshot("task-landscape.png");
  rotate(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);refresh("");h.screenshot("task-list-many.png");
  result.putString("stream","PASS "+passed+" task simplification assertions\n");finish(Activity.RESULT_OK,result);
 }catch(Throwable error){try{if(h!=null)h.screenshot("task-failure.png");}catch(Exception ignored){}result.putString("stream","FAIL "+error+"\n");finish(Activity.RESULT_CANCELED,result);}}
}
