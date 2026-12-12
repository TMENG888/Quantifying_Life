package com.insight.quantlife.tests;

import android.app.Activity;
import android.os.*;
import android.database.sqlite.*;
import com.insight.quantlife.WikiWorkPolicy;
import org.json.*;
import java.util.*;
import java.text.SimpleDateFormat;
import java.lang.reflect.Field;

/** Emulator-only actual bridge and SQLite, synthetic routines and no model calls. */
public final class RoutineChainFlowTest extends DocumentEditorTest {
 boolean paused,captured;String originalDefault="",chainId="",secondId="",today,yesterday;Set<String> originalIds=new HashSet<>();
 final String prefix="作息测试-"+System.currentTimeMillis()+"-";
 JSONObject call(JSONObject p)throws Exception{return (JSONObject)h.call("routineChains",p);}
 JSONObject list()throws Exception{return call(new JSONObject().put("command","list"));}
 JSONObject find(String id)throws Exception{JSONArray a=list().getJSONArray("items");for(int i=0;i<a.length();i++)if(a.getJSONObject(i).getString("id").equals(id))return a.getJSONObject(i);return null;}
 JSONObject day(String date)throws Exception{JSONArray a=call(new JSONObject().put("command","history").put("month",date.substring(0,7))).getJSONArray("days");for(int i=0;i<a.length();i++)if(a.getJSONObject(i).getString("chainId").equals(chainId)&&a.getJSONObject(i).getString("date").equals(date))return a.getJSONObject(i);return null;}
 void blockModel()throws Exception{h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};window.__routineNative=LifeNative;LifeNative={call(action,payload,id){if(action==='ask'){nativeReply({id,error:'Synthetic test disables model requests'});return;}__routineNative.call(action,payload,id);}}");}
 void input(String selector,String value)throws Exception{h.js("(()=>{const el=document.querySelector("+JSONObject.quote(selector)+");el.value="+JSONObject.quote(value)+";el.dispatchEvent(new Event('input'));})()");}
 void refresh()throws Exception{h.js("window.__routineDone=false;RoutineChains.refresh().then(()=>__routineDone=true)");until("__routineDone");}
 String create(String name)throws Exception{
  if(!h.js("!!document.querySelector('#routine-edit-form')").equals("true"))click("#routine-new");until("!!document.querySelector('#routine-save')");
  check(h.js("document.querySelector('#routine-page h1').textContent==='创建时间链' && !document.querySelector('[data-routine-template]') && !document.querySelector('#routine-continue')").equals("true"),"Create opens editable nodes directly without a template page");
  input("#routine-name",name);input("[data-routine-time]","00:00");input("[data-routine-title]","图书馆学习");click("#routine-add-event");
  input(".routine-edit-row:last-child [data-routine-time]","23:59");input(".routine-edit-row:last-child [data-routine-title]","睡觉");click("#routine-save");until("!!document.querySelector('#routine-edit') && !document.querySelector('#routine-edit-form')");
  JSONArray a=list().getJSONArray("items");for(int i=0;i<a.length();i++)if(a.getJSONObject(i).getString("name").equals(name))return a.getJSONObject(i).getString("id");throw new Exception("Saved routine missing");
 }
 void touch(String selector)throws Exception{
  JSONArray point=new JSONArray(h.js("(()=>{const r=document.querySelector("+JSONObject.quote(selector)+").getBoundingClientRect();return [(r.left+r.right)/2,(r.top+r.bottom)/2,innerWidth];})()"));
  int[] location=new int[2];runOnMainSync(()->h.web.getLocationOnScreen(location));float scale=h.web.getWidth()/(float)point.getDouble(2),x=location[0]+(float)point.getDouble(0)*scale,y=location[1]+(float)point.getDouble(1)*scale;
  long down=SystemClock.uptimeMillis();android.view.MotionEvent a=android.view.MotionEvent.obtain(down,down,android.view.MotionEvent.ACTION_DOWN,x,y,0);a.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);sendPointerSync(a);a.recycle();Thread.sleep(80);android.view.MotionEvent b=android.view.MotionEvent.obtain(down,SystemClock.uptimeMillis(),android.view.MotionEvent.ACTION_UP,x,y,0);b.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);sendPointerSync(b);b.recycle();
 }
 void selectDate(String date)throws Exception{h.js("(()=>{const el=document.querySelector('#routine-history-month');el.value="+JSONObject.quote(date.substring(0,7))+";el.dispatchEvent(new Event('change'));})()");until("!!document.querySelector('[data-routine-day=\""+date+"\"]')");click("[data-routine-day=\""+date+"\"]");}
 void checks()throws Exception{
  h=new MainHost(this);h.open();blockModel();JSONObject original=list();originalDefault=original.getString("defaultId");JSONArray prior=original.getJSONArray("items");for(int i=0;i<prior.length();i++)originalIds.add(prior.getJSONObject(i).getString("id"));captured=true;
  SimpleDateFormat fmt=new SimpleDateFormat("yyyy-MM-dd",Locale.US);today=fmt.format(new Date());Calendar c=Calendar.getInstance();c.add(Calendar.DATE,-1);yesterday=fmt.format(c.getTime());
  check(h.js("!!(document.querySelector('.home-tools').compareDocumentPosition(document.querySelector('#routine-home-slot')) & Node.DOCUMENT_POSITION_FOLLOWING)").equals("true"),"Routine card follows AI shortcuts, tasks and meditation");
  click("[data-routine-open]");if(prior.length()==0){until("!!document.querySelector('#routine-edit-form')");click("#routine-back");until("!!document.querySelector('.home-ai-entry')");click("[data-routine-open]");until("!!document.querySelector('#routine-edit-form')");check(true,"First plan opens directly from home and cancel returns home");}chainId=create(prefix+"学习日");if(!list().getString("defaultId").equals(chainId)){click("#routine-default");until("document.querySelector('#routine-default').getAttribute('aria-pressed')==='true'");}
  check(h.js("!!document.querySelector('#routine-delete-plan')").equals("true"),"Delete is directly available in plan details");
  click("#routine-back");until("!!document.querySelector('#routine-home-action [data-routine-check]') && !document.querySelector('#routine-home-action [data-routine-check]').disabled");
  check(h.js("!document.querySelector('#routine-home-slot button button') && document.querySelector('#routine-home-action [data-routine-check]').dataset.routineAction==='check'").equals("true"),"Homepage exposes a separate check-in button");
  long before=System.currentTimeMillis();h.js("document.querySelector('#routine-home-action [data-routine-check]').scrollIntoView({block:'center'})");Thread.sleep(600);touch("#routine-home-action [data-routine-check]");
  until("document.querySelector('#routine-home-action [data-routine-check]')?.dataset.routineAction==='uncheck'");long first=day(today).getJSONArray("events").getJSONObject(0).getLong("checkedAt");
  check(first>=before&&first<=System.currentTimeMillis(),"Actual touch records the native clock timestamp");check(h.js("document.querySelector('#routine-home-slot').textContent.includes('进行中')").equals("true"),"Checked current event is in progress");h.screenshot("routine-home-checked.png");
  String eventId=find(chainId).getJSONArray("events").getJSONObject(0).getString("id");call(new JSONObject().put("command","check").put("id",chainId).put("eventId",eventId).put("date",today));check(day(today).getJSONArray("events").getJSONObject(0).getLong("checkedAt")==first,"Repeated request keeps the first timestamp");
  click("#routine-home-action [data-routine-check]");until("document.querySelector('#confirm-dialog').open");click("#confirm-cancel");check(day(today).getJSONArray("events").getJSONObject(0).getLong("checkedAt")==first,"Cancelled undo preserves check-in");
  click("#routine-home-action [data-routine-check]");click("#confirm-ok");until("document.querySelector('#routine-home-action [data-routine-check]')?.dataset.routineAction==='check'");check(day(today).getJSONArray("events").getJSONObject(0).isNull("checkedAt"),"Confirmed undo clears only this event");
  click("#routine-home-action [data-routine-check]");until("document.querySelector('#routine-home-action [data-routine-check]')?.dataset.routineAction==='uncheck'");
  long checkedBeforeEdit=day(today).getJSONArray("events").getJSONObject(0).getLong("checkedAt");
  click("[data-routine-open]");until("!!document.querySelector('#routine-edit')");click("#routine-edit");input("[data-routine-title]","修改后的学习计划");h.js("window.__focused=document.querySelector('[data-routine-title]');__focused.focus();RoutineChains.tick()");refresh();
  check(h.js("document.activeElement===__focused && __focused.value==='修改后的学习计划'").equals("true"),"Clock and history refresh preserve editor focus");click("#routine-save");until("!!document.querySelector('#routine-now')");
  check(day(today).getJSONArray("events").getJSONObject(0).getString("title").equals("修改后的学习计划")&&day(today).getJSONArray("events").getJSONObject(0).getLong("checkedAt")==checkedBeforeEdit,"Saving immediately changes today's plan and preserves actual check time");
  click("#routine-back");check(h.js("document.querySelector('#routine-home-content').textContent.includes('修改后的学习计划')").equals("true"),"Homepage immediately displays the edited event");
  click("[data-routine-open]");click("#routine-edit");click("#routine-add-event");input(".routine-edit-row:last-child [data-routine-time]","00:01");input(".routine-edit-row:last-child [data-routine-title]","立即新增阅读");click("#routine-save");until("!!document.querySelector('#routine-now')");
  String addedId=day(today).getJSONArray("events").getJSONObject(1).getString("id");check(h.js("document.querySelector('#routine-now').textContent.includes('立即新增阅读')").equals("true"),"New event takes effect in today's timeline without restarting");
  click("[data-routine-check][data-event-id=\""+addedId+"\"]");until("document.querySelector('[data-event-id=\""+addedId+"\"]')?.dataset.routineAction==='uncheck'");long addedCheck=day(today).getJSONArray("events").getJSONObject(1).getLong("checkedAt");
  check(addedCheck>0,"New same-day event is immediately checkable through the native API");
  click("#routine-edit");click("[data-routine-remove=\""+addedId+"\"]");click("#routine-save");until("!!document.querySelector('#routine-now')");
  check(day(today).getJSONArray("events").length()==2&&day(today).getJSONArray("archivedEvents").getJSONObject(0).getLong("checkedAt")==addedCheck,"Deleting a checked node removes it from the plan and archives its real check time");
  click("#routine-calendar-toggle");until("document.querySelector('#routine-history').textContent.includes('立即新增阅读')");check(h.js("!document.querySelector('[data-routine-check][data-event-id=\""+addedId+"\"]')").equals("true"),"Removed check stays visible in today's calendar as read-only history");click("#routine-calendar-toggle");
  JSONObject old=new JSONObject(day(today).toString()).put("date",yesterday);old.remove("archivedEvents");Calendar stamp=Calendar.getInstance();stamp.add(Calendar.DATE,-1);stamp.set(Calendar.HOUR_OF_DAY,9);stamp.set(Calendar.MINUTE,30);stamp.set(Calendar.SECOND,12);old.getJSONArray("events").getJSONObject(0).put("title","图书馆学习").put("checkedAt",stamp.getTimeInMillis());
  JSONObject backup=new JSONObject().put("schemaVersion",1).put("defaultId","").put("items",new JSONArray()).put("days",new JSONArray().put(old));h.call("import",new JSONObject().put("records",new JSONArray()).put("routineChains",backup));refresh();
  click("#routine-calendar-toggle");until("!!document.querySelector('[data-routine-day]')");selectDate(yesterday);until("document.querySelector('#routine-page').textContent.includes('09:30:12')");
  check(h.js("document.querySelector('#routine-page').textContent.includes('图书馆学习') && !document.querySelector('.routine-history-day [data-routine-action=check]')").equals("true"),"Calendar displays historical event and exact time read-only");h.screenshot("routine-calendar-history.png");
  selectDate(today);secondId=create(prefix+"周末");check(list().getString("defaultId").equals(chainId),"Second plan preserves existing default");
  click("[data-routine-select=\""+chainId+"\"]");click("#routine-delete-plan");until("document.querySelector('#confirm-dialog').open");click("#confirm-ok");until("!document.querySelector('#confirm-dialog').open");check(find(chainId)==null&&day(today)!=null&&day(yesterday)!=null,"Deletion preserves all existing check-ins");
  JSONObject exported=call(new JSONObject().put("command","export"));check(exported.getJSONArray("days").length()>=2&&!list().has("days"),"Backup includes history and ordinary reads exclude it");
  runOnMainSync(()->h.activity.finish());h=new MainHost(this);h.open();blockModel();check(day(yesterday).getJSONArray("events").getJSONObject(0).getLong("checkedAt")==stamp.getTimeInMillis(),"History persists after deletion and restart");
 }
 void cleanup()throws Exception{if(h==null||!captured)return;JSONArray a=list().getJSONArray("items");for(int i=0;i<a.length();i++){JSONObject row=a.getJSONObject(i);if(!originalIds.contains(row.getString("id"))&&row.getString("name").startsWith(prefix))call(new JSONObject().put("command","delete").put("id",row.getString("id")));}call(new JSONObject().put("command","default").put("id",originalDefault));Field field=h.activity.getClass().getDeclaredField("store");field.setAccessible(true);SQLiteDatabase db=((SQLiteOpenHelper)field.get(h.activity)).getWritableDatabase();for(String id:new String[]{chainId,secondId})if(!id.isEmpty())db.delete("routine_days","chain_id=?",new String[]{id});}
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;paused=WikiWorkPolicy.paused(getTargetContext());try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");WikiWorkPolicy.pause(getTargetContext(),true);checks();ok=true;out.putString("stream","PASS RoutineChainFlowTest: "+passed+" checks\n");}catch(Throwable error){out.putString("stream","FAIL RoutineChainFlowTest after "+passed+": "+android.util.Log.getStackTraceString(error));}finally{try{cleanup();}catch(Exception error){ok=false;out.putString("stream",out.getString("stream","")+"Cleanup failed: "+error.getMessage()+"\n");}WikiWorkPolicy.pause(getTargetContext(),paused);if(h!=null)runOnMainSync(()->h.activity.finish());}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
