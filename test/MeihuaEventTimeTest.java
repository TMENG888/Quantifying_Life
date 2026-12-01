package com.insight.quantlife.tests;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.*;
import com.insight.quantlife.MeihuaTime;
import org.json.*;

/** Disposable emulator: real time bridge and persisted chat; synthetic interpretation only. */
public final class MeihuaEventTimeTest extends MeihuaRegressionTest {
 String previous="",temporary="";
 final String TEXT="帮我起卦：早上九点多的时候，骑单车居然有片叶子掉我头上了，你觉得有可能是什么征兆呢？我当时想的是，这份实习工作是不是快要结束了呢？而且身体有些许不适，因为昨晚一整晚没睡好，都被热醒了";
 void send(String text)throws Exception{h.js("document.querySelector('#chat-input').value="+JSONObject.quote(text)+";document.querySelector('#chat-input').dispatchEvent(new Event('input'));document.querySelector('[data-action=send]').click()");}
 JSONObject last()throws Exception{JSONArray a=((JSONObject)h.call("getChat",new JSONObject())).getJSONArray("messages");return a.getJSONObject(a.length()-1).getJSONObject("divination");}
 void checks()throws Exception{
  h=new MainHost(this);h.open();previous=((JSONObject)h.call("getChat",new JSONObject())).getJSONObject("session").getString("id");model();temporary=((JSONObject)h.call("getChat",new JSONObject())).getJSONObject("session").getString("id");int before=records().length();
  h.js("window.__timeCalls=0;window.__interpretation=null;window.__eventNative=__orig;LifeNative={call:(a,p,id)=>{if(a==='meihuaTime')__timeCalls++;if(a==='ask'){const q=JSON.parse(p);if(q.tool.name!=='prepare_meihua_interpretation'){setTimeout(()=>nativeReply({id,error:'Unexpected method selection'}),5);return;}__interpretation=JSON.parse(q.messages[q.messages.length-1].content);setTimeout(()=>nativeReply({id,data:{model:'synthetic-event-time',text:JSON.stringify({present:'本卦结合实习问题分析现状。',process:'昨晚睡眠情况仅作为辅助背景，不用于起卦取数。',outcome:'结合实际核实工作安排。',advice:'先休息，再核实实习安排。'})}}),20);return;}__eventNative.call(a,p,id);}};document.querySelector('[data-page=chat]').click()");
  until("!!document.querySelector('#chat-input')");send(TEXT);until("!!document.querySelector('[data-xinyi-save]:not(:disabled)')");
  JSONObject d=last(),t=d.getJSONObject("time"),m=d.getJSONObject("method");String day=MeihuaTime.snapshot(d.getLong("requestedAt")).getString("solarTime").substring(0,10);
  check(t.getString("solarTime").equals(day+" 09:00:00")&&t.getJSONObject("lunar").getString("hourBranch").equals("巳"),"Exact reported message uses today's morning event and real ICU Si hour");
  check(m.getString("eventText").contains("早上九点多")&&!m.getString("eventText").contains("昨晚")&&m.getString("supportingContext").contains("昨晚")&&m.getString("supportingContext").contains("实习工作"),"Primary casting scene is stored separately from sleep and employment context");
  check(h.js("__timeCalls===1&&__interpretation.question.includes('昨晚')&&__interpretation.supportingContext.includes('实习工作')&&!__interpretation.castingEvent.includes('昨晚')&&__interpretation.fixedCast.time.lunar.hourBranch==='巳'").equals("true"),"Interpreter receives full auxiliary context without changing fixed primary-event time");
  check(records().length()==before,"Corrected cast still waits for explicit record-save confirmation");
  h.js("const b=document.querySelector('#chat-scroll'),c=document.querySelector('.meihua-card');b.scrollTop+=c.getBoundingClientRect().top-b.getBoundingClientRect().top-12");h.screenshot("meihua-morning-fixed.png");
  send("帮我起卦：九点多叶子掉我头上，想问工作。因为昨晚没睡好。");until("!!document.querySelector('[data-meihua-form] button[type=submit]:not(:disabled)')");
  check(last().getString("status").equals("needs_input")&&h.js("__timeCalls===1").equals("true"),"Last-night background cannot resolve an unspecified morning-or-evening event");
  click("[data-meihua-choice=上午]");click("[data-meihua-form] button[type=submit]");until("document.querySelectorAll('[data-xinyi-save]:not(:disabled)').length===2");
  check(last().getJSONObject("time").getString("solarTime").equals(day+" 09:00:00"),"Explicit morning confirmation computes the event on the original request date");
  runOnMainSync(()->h.activity.finish());h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};document.querySelector('[data-page=chat]').click()");until("document.querySelectorAll('.meihua-hexagrams').length===2");
  check(last().getJSONObject("method").getString("eventText").contains("九点多")&&last().getJSONObject("time").getJSONObject("lunar").getString("hourBranch").equals("巳"),"Restart retains corrected main-event clock and separated context");
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;String settings=getTargetContext().getSharedPreferences("secure",0).getString("settings",null);
  try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Disposable emulator required");checks();ok=true;out.putString("stream","PASS MeihuaEventTimeTest: "+passed+" checks\n");}
  catch(Throwable error){out.putString("stream","FAIL MeihuaEventTimeTest after "+passed+": "+android.util.Log.getStackTraceString(error));}
  finally{try{if(h!=null){if(!temporary.isEmpty())h.call("deleteChat",new JSONObject().put("sessionId",temporary));if(!previous.isEmpty())h.call("getChat",new JSONObject().put("sessionId",previous));runOnMainSync(()->h.activity.finish());}}catch(Exception error){ok=false;out.putString("stream",out.getString("stream","")+" cleanup: "+error);}SharedPreferences.Editor p=getTargetContext().getSharedPreferences("secure",0).edit();if(settings==null)p.remove("settings");else p.putString("settings",settings);p.commit();}
  finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);
 }
}
