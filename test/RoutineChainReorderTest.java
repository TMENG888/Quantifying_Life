package com.insight.quantlife.tests;

import android.app.Activity;
import android.content.Context;
import android.database.sqlite.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodManager;
import com.insight.quantlife.WikiWorkPolicy;
import org.json.*;
import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.*;

/** Emulator-only real touchscreen gestures, actual WebView/SQLite, synthetic data. */
public final class RoutineChainReorderTest extends DocumentEditorTest {
 boolean paused,captured;
 String originalDefault="",chainId="",readingId="",historyBefore="";
 final String dinnerId="qa-dinner",sleepId="qa-sleep";
 JSONObject call(JSONObject p)throws Exception{return (JSONObject)h.call("routineChains",p);}
 JSONObject command(String name)throws Exception{return call(new JSONObject().put("command",name));}
 JSONObject chain()throws Exception{
  JSONArray items=command("list").getJSONArray("items");
  for(int i=0;i<items.length();i++)if(items.getJSONObject(i).getString("id").equals(chainId))return items.getJSONObject(i);
  throw new Exception("Synthetic routine missing");
 }
 void refresh()throws Exception{h.js("window.__reorderReady=false;RoutineChains.refresh().then(()=>__reorderReady=true)");until("__reorderReady");}
 void input(String selector,String value)throws Exception{
  h.js("(()=>{const el=document.querySelector("+JSONObject.quote(selector)+");el.value="+JSONObject.quote(value)+";el.dispatchEvent(new Event('input'));})()");
 }
 String title(String id){return "[data-routine-title=\""+id+"\"]";}
 String time(String id){return "[data-routine-time=\""+id+"\"]";}
 String rows()throws Exception{
  return h.js("Array.from(document.querySelectorAll('[data-routine-row]')).map(row=>({id:row.dataset.routineRow,time:row.querySelector('[data-routine-time]').value,title:row.querySelector('[data-routine-title]').value}))");
 }
 JSONArray expected()throws Exception{
  JSONObject dinner=new JSONObject().put("id",dinnerId).put("time","19:00").put("title","晚餐");
  JSONObject sleep=new JSONObject().put("id",sleepId).put("time","23:00").put("title","睡觉");
  JSONObject reading=new JSONObject().put("id",readingId).put("time","22:00").put("title","阅读");
  return new JSONArray().put(dinner).put(reading).put(sleep);
 }
 void matches(JSONArray actual,JSONArray wanted,String label)throws Exception{
  boolean same=actual.length()==wanted.length();
  for(int i=0;same&&i<wanted.length();i++)for(String key:new String[]{"id","time","title"})same&=actual.getJSONObject(i).getString(key).equals(wanted.getJSONObject(i).getString(key));
  check(same,label+(same?"":"; actual="+actual+" expected="+wanted));
 }
 void keyboardDown()throws Exception{
  h.js("document.activeElement?.blur()");
  runOnMainSync(()->((InputMethodManager)h.activity.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(h.web.getWindowToken(),0));
  Thread.sleep(500);
 }
 float[] point(String selector)throws Exception{
  JSONArray r=new JSONArray(h.js("(()=>{const r=document.querySelector("+JSONObject.quote(selector)+").getBoundingClientRect();return [r.left+Math.min(24,r.width/2),(r.top+r.bottom)/2,innerWidth,r.top,r.bottom,innerHeight];})()"));
  check(r.getDouble(3)>=0&&r.getDouble(4)<=r.getDouble(5),"Touch target is inside the viewport: "+selector);
  int[] origin=new int[2];runOnMainSync(()->h.web.getLocationOnScreen(origin));
  float scale=h.web.getWidth()/(float)r.getDouble(2);
  return new float[]{origin[0]+(float)r.getDouble(0)*scale,origin[1]+(float)r.getDouble(1)*scale,scale};
 }
 void pointer(long down,int action,float x,float y){
  MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
  event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
  try{sendPointerSync(event);}finally{event.recycle();}
 }
 void shortTap(String selector)throws Exception{
  float[] p=point(selector);long down=SystemClock.uptimeMillis();pointer(down,MotionEvent.ACTION_DOWN,p[0],p[1]);Thread.sleep(70);pointer(down,MotionEvent.ACTION_UP,p[0],p[1]);
 }
 boolean timePicker(AccessibilityNodeInfo node){
  if(node==null)return false;
  try{
   if(String.valueOf(node.getClassName()).contains("TimePicker"))return true;
   for(int i=0;i<node.getChildCount();i++)if(timePicker(node.getChild(i)))return true;
   return false;
  }finally{node.recycle();}
 }
 boolean timePicker(){return timePicker(getUiAutomation().getRootInActiveWindow());}
 void shortTimeTap()throws Exception{
  keyboardDown();String before=rows();shortTap(time(sleepId));
  boolean shown=false;for(int i=0;i<40;i++){if(timePicker()){shown=true;break;}Thread.sleep(100);}
  check(shown,"Short tap on time opens the native Android TimePicker");
  sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
  boolean closed=false;for(int i=0;i<40;i++){if(!timePicker()){closed=true;break;}Thread.sleep(100);}
  check(closed&&rows().equals(before),"Back dismisses native TimePicker without changing any event value or order");
 }
 String histories()throws Exception{
  JSONArray days=command("export").getJSONArray("days");TreeMap<String,String> map=new TreeMap<>();
  for(int i=0;i<days.length();i++){JSONObject day=days.getJSONObject(i);map.put(day.getString("chainId")+"/"+day.getString("date"),day.toString());}
  return map.toString();
 }
 void checks()throws Exception{
  h=new MainHost(this);h.open();
  h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};window.__reorderNative=LifeNative;LifeNative={call(action,payload,id){if(action==='ask'){nativeReply({id,error:'Synthetic reorder test disables model requests'});return;}__reorderNative.call(action,payload,id);}}");
  originalDefault=command("list").getString("defaultId");captured=true;
  chainId="routine-reorder-"+System.currentTimeMillis();
  JSONArray events=new JSONArray().put(new JSONObject().put("id",dinnerId).put("time","19:00").put("title","晚餐")).put(new JSONObject().put("id",sleepId).put("time","23:00").put("title","睡觉"));
  call(new JSONObject().put("command","save").put("chain",new JSONObject().put("id",chainId).put("name","时间自动排序合成测试").put("events",events)));
  call(new JSONObject().put("command","default").put("id",chainId));
  Calendar yesterday=Calendar.getInstance();yesterday.add(Calendar.DATE,-1);
  String date=new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(yesterday.getTime());
  JSONArray historyEvents=new JSONArray(events.toString());historyEvents.getJSONObject(0).put("checkedAt",yesterday.getTimeInMillis());historyEvents.getJSONObject(1).put("checkedAt",JSONObject.NULL);
  JSONObject history=new JSONObject().put("chainId",chainId).put("chainName","原始晚间计划").put("date",date).put("events",historyEvents);
  h.call("import",new JSONObject().put("records",new JSONArray()).put("routineChains",new JSONObject().put("schemaVersion",1).put("defaultId","").put("items",new JSONArray()).put("days",new JSONArray().put(history))));
  historyBefore=histories();refresh();click("[data-routine-open]");until("!!document.querySelector('#routine-edit')");
  if(h.js("!!document.querySelector('[data-routine-select=\""+chainId+"\"]')").equals("true"))click("[data-routine-select=\""+chainId+"\"]");
  click("#routine-edit");until("document.querySelectorAll('[data-routine-row]').length===2");
  click("#routine-add-event");
  readingId=new JSONArray(rows()).getJSONObject(2).getString("id");input(title(readingId),"阅读");input(time(readingId),"22:00");
  h.js("document.querySelector("+JSONObject.quote(time(readingId))+").dispatchEvent(new Event('change'))");
  matches(new JSONArray(rows()),expected(),"Changing new 22:00 time inserts reading between dinner and sleep without losing rows");
  keyboardDown();h.screenshot("routine-reorder-inserted.png");
  shortTap(title(readingId));until("document.activeElement?.dataset.routineTitle==='"+readingId+"'");
  input(title(readingId),"阅读一章");
  check(new JSONArray(rows()).getJSONObject(1).getString("title").equals("阅读一章"),"Short tap focuses event text and allows editing the inserted node");
  input(title(readingId),"阅读");
  matches(new JSONArray(rows()),expected(),"Text editing preserves existing dinner and sleep identities, titles and times");
  shortTimeTap();
  keyboardDown();String unsaved=rows();click("#routine-back");until("document.querySelector('#confirm-dialog').open");click("#confirm-cancel");
  check(rows().equals(unsaved)&&h.js("!!document.querySelector('#routine-save')").equals("true"),"Cancelling unsaved-exit confirmation retains the entire ordered draft");
  check(chain().getJSONArray("events").length()==2,"Unsaved inserted event has not modified persisted plan");
  click("#routine-save");until("!!document.querySelector('#routine-edit') && !document.querySelector('#routine-save')");
  matches(chain().getJSONArray("events"),expected(),"Saving persists chronological order and exact times through the native API");
  click("#routine-edit");until("document.querySelectorAll('[data-routine-row]').length===3");
  matches(new JSONArray(rows()),expected(),"Reopening editor restores all chronologically sorted event values");
  check(histories().equals(historyBefore),"Insertion, text editing, save and reopen leave every existing daily snapshot unchanged");
  h.screenshot("routine-reorder-reopened.png");
 }
 void cleanup()throws Exception{
  if(h==null||!captured)return;
  if(!chainId.isEmpty())call(new JSONObject().put("command","delete").put("id",chainId));
  call(new JSONObject().put("command","default").put("id",originalDefault));
  Field field=h.activity.getClass().getDeclaredField("store");field.setAccessible(true);
  SQLiteDatabase db=((SQLiteOpenHelper)field.get(h.activity)).getWritableDatabase();
  if(!chainId.isEmpty())db.delete("routine_days","chain_id=?",new String[]{chainId});
 }
 @Override public void onStart(){
  Bundle out=new Bundle();boolean ok=false;paused=WikiWorkPolicy.paused(getTargetContext());
  try{
   if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");
   WikiWorkPolicy.pause(getTargetContext(),true);checks();ok=true;out.putString("stream","PASS RoutineChainReorderTest: "+passed+" checks\n");
  }catch(Throwable error){
   try{if(h!=null)h.screenshot("routine-reorder-failure.png");}catch(Exception ignored){}
   out.putString("stream","FAIL RoutineChainReorderTest after "+passed+": "+android.util.Log.getStackTraceString(error));
  }finally{
   try{cleanup();}catch(Exception error){ok=false;out.putString("stream",out.getString("stream","")+"Cleanup failed: "+error.getMessage()+"\n");}
   WikiWorkPolicy.pause(getTargetContext(),paused);if(h!=null)runOnMainSync(()->h.activity.finish());
  }
  finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);
 }
}
