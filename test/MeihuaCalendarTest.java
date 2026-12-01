package com.insight.quantlife.tests;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.*;
import org.json.*;

/** Real WebView and touch, offline calendar and SQLite. Only AI responses are synthetic. */
public final class MeihuaCalendarTest extends MeihuaRegressionTest {
 String previousSession="",temporary="";
 final String WEATHER="起卦：现在外边多云，而且风向是南风，请问下明早九点多时候的天气，还有明天的天气情况如何呢";
 void send(String text)throws Exception{h.js("document.querySelector('#chat-input').value="+JSONObject.quote(text)+";document.querySelector('#chat-input').dispatchEvent(new Event('input'));document.querySelector('[data-action=send]').click()");}
 JSONObject last()throws Exception{JSONArray a=((JSONObject)h.call("getChat",new JSONObject())).getJSONArray("messages");return a.getJSONObject(a.length()-1).getJSONObject("divination");}
 void checks()throws Exception{
  h=new MainHost(this);h.open();previousSession=((JSONObject)h.call("getChat",new JSONObject())).getJSONObject("session").getString("id");model();temporary=((JSONObject)h.call("getChat",new JSONObject())).getJSONObject("session").getString("id");int before=records().length();
  h.js("window.__calendarNative=__orig;window.__calendars=0;window.__interpretations=[];LifeNative={call:(a,p,id)=>{if(a==='meihuaTime')__calendars++;if(a==='ask'){const q=JSON.parse(p);let out;if(q.tool.name==='select_meihua_method'){out={method:'image',upper:'巽',lower:'离',upperEvidence:'风',lowerEvidence:'南',eventText:'现在外边多云，而且风向是南风',timeText:'现在',reason:'测试夹具以风取巽、南取离，不代表唯一取象。',clarification:''};}else{__interpretations.push(JSON.parse(q.messages[q.messages.length-1].content));out={present:'按事件月令与本卦体用作象征解释。',process:'结合互卦与实际问题核实。',outcome:'变卦是象征结果，不是实际天气预报。',advice:'出行前核实当地天气预报。'};}setTimeout(()=>nativeReply({id,data:{text:JSON.stringify(out),model:'synthetic-calendar'}}),20);return;}__calendarNative.call(a,p,id);}};document.querySelector('[data-page=chat]').click()");
  until("!!document.querySelector('#chat-input')");send(WEATHER);until("!!document.querySelector('[data-xinyi-save]:not(:disabled)')");
  JSONObject d=last();check(d.getString("status").equals("complete")&&d.getJSONObject("method").getString("timeSource").equals("event")&&d.getJSONObject("time").getLong("timestamp")==d.getLong("requestedAt"),"Exact weather screenshot uses captured current observation with no extra time question");
  check(h.js("!document.querySelector('[data-meihua-form]')&&__calendars===1&&!!__interpretations[0].fixedCast.calendarContext&&__interpretations[0].question.includes('明天')&&!__interpretations[0].castingEvent.includes('明天')").equals("true"),"AI receives local calendar evidence while tomorrow remains question context only");
  check(d.getJSONObject("time").getJSONObject("calendar").getString("engine").equals("lunar-javascript@1.7.8"),"Calendar engine and rules persist before interpretation");
  check(h.js("(()=>{const C=MeihuaCalendar,S=s=>C.snapshot(Date.parse(s+'+08:00'));return S('2005-12-23T08:37:00').day.name==='辛巳'&&S('2005-12-23T08:37:00').hour.name==='壬辰'&&S('2012-09-07T13:29:00').month.branch==='申'&&S('2012-09-07T13:29:01').month.branch==='酉'})()").equals("true"),"Real Android JS engine resolves known day/hour pillars and Jie boundary");
  check(h.js("(()=>{const S=s=>MeihuaCalendar.snapshot(Date.parse(s+'+08:00'));return S('2026-02-04T04:02:07').year.name==='乙巳'&&S('2026-02-04T04:02:08').year.name==='丙午'&&S('1988-02-15T23:00:00').day.name==='庚子'&&S('1988-02-15T23:00:00').hour.name==='丙子'&&S('1988-02-16T00:00:00').day.name==='辛丑'})()").equals("true"),"Lichun year and zero-hour day policies match visible documented rules");
  click(".meihua-calendar summary");
  check(h.js("document.querySelectorAll('.meihua-calendar tbody tr').length===4&&document.querySelector('.meihua-calendar').innerText.includes('立春')&&document.querySelector('.meihua-calendar').innerText.includes('零点')").equals("true"),"Expanded card shows four stem/branch element rows and explicit calendar conventions");
  for(int width:new int[]{320,375}){h.js("document.querySelector('meta[name=viewport]').setAttribute('content','width="+width+",initial-scale=1')");Thread.sleep(180);check(h.js("document.querySelector('.meihua-calendar table').scrollWidth<=document.querySelector('.meihua-card').clientWidth+1&&document.documentElement.scrollWidth<=innerWidth+1").equals("true"),"Calendar table fits phone width "+width);}
  h.js("document.querySelector('meta[name=viewport]').setAttribute('content','width=device-width,initial-scale=1,viewport-fit=cover');{const c=document.querySelector('.meihua-calendar'),b=document.querySelector('#chat-scroll');b.scrollTop+=c.getBoundingClientRect().top-b.getBoundingClientRect().top-16;}");h.screenshot("meihua-calendar-details.png");
  h.js("document.querySelector('.meihua-calendar').open=false;{const c=document.querySelector('.chat-message.user'),b=document.querySelector('#chat-scroll');b.scrollTop+=c.getBoundingClientRect().top-b.getBoundingClientRect().top-12;}");Thread.sleep(200);
  longPress(".chat-message.user .message-content",false);until("document.querySelector('#chat-message-menu').open");
  check(h.js("(()=>{const t=document.querySelector('#chat-message-menu .chat-menu-date time');return !!t&&t.textContent===ChatMessageActions.dateLabel("+d.getLong("requestedAt")+").text&&t.dateTime===new Date("+d.getLong("requestedAt")+").toISOString()})()").equals("true"),"Real long press shows original user message full date, weekday and time");
  check(h.js("document.querySelectorAll('[data-message-action]').length===3&&!document.querySelector('#chat-edit-banner')&&document.querySelector('#chat-message-menu').getBoundingClientRect().right<=innerWidth").equals("true"),"Dated menu retains copy/select/edit and fits viewport without triggering input edit");h.screenshot("chat-message-date.png");
  h.js("ChatMessageActions.close();{const c=document.querySelector('.chat-message:not(.user) .message-content>div'),b=document.querySelector('#chat-scroll');if(c)b.scrollTop+=c.getBoundingClientRect().top-b.getBoundingClientRect().top-24;}");
  // Contextmenu uses the same handler as touch; assert assistant cannot be edited.
  h.js("document.querySelector('.chat-message:not(.user) .message-content').dispatchEvent(new MouseEvent('contextmenu',{bubbles:true,cancelable:true}))");
  check(h.js("document.querySelector('#chat-message-menu').open&&!!document.querySelector('.chat-menu-date time')&&document.querySelectorAll('[data-message-action]').length===2&&!document.querySelector('[data-message-action=edit]')").equals("true"),"Assistant message menu also shows its own timestamp, with copy and select only");
  h.js("ChatMessageActions.close()");String snapshot=d.getJSONObject("time").toString();send("继续解读这个卦");until("document.querySelectorAll('[data-xinyi-save]:not(:disabled)').length===2");
  check(last().getJSONObject("time").toString().equals(snapshot)&&h.js("__calendars===1&&JSON.stringify(__interpretations[0].fixedCast.calendarContext)===JSON.stringify(__interpretations[1].fixedCast.calendarContext)").equals("true"),"Follow-up preserves original hexagrams and calendar background");
  check(records().length()==before,"Neither calendar enrichment nor message menu auto-saves a record");
  runOnMainSync(()->h.activity.finish());h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};document.querySelector('[data-page=chat]').click()");until("document.querySelectorAll('.meihua-calendar').length===2");
  check(last().getJSONObject("time").toString().equals(snapshot),"Restart restores original locally calculated calendar evidence");
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;String settings=getTargetContext().getSharedPreferences("secure",0).getString("settings",null);
  try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Disposable emulator required");checks();ok=true;out.putString("stream","PASS MeihuaCalendarTest: "+passed+" checks\n");}
  catch(Throwable error){try{if(h!=null)h.screenshot("calendar-failure.png");}catch(Exception ignored){}out.putString("stream","FAIL MeihuaCalendarTest after "+passed+": "+android.util.Log.getStackTraceString(error));}
  finally{try{if(h!=null){if(!temporary.isEmpty())h.call("deleteChat",new JSONObject().put("sessionId",temporary));if(!previousSession.isEmpty())h.call("getChat",new JSONObject().put("sessionId",previousSession));runOnMainSync(()->h.activity.finish());}}catch(Exception error){ok=false;out.putString("stream",out.getString("stream","")+" cleanup: "+error);}SharedPreferences.Editor p=getTargetContext().getSharedPreferences("secure",0).edit();if(settings==null)p.remove("settings");else p.putString("settings",settings);p.commit();}
  finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);
 }
}
