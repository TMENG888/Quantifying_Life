package com.insight.quantlife.tests;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.*;
import com.insight.quantlife.MeihuaTime;
import org.json.*;

/** Disposable emulator only. Native ICU dates + actual chat persistence and mocked model. */
public final class MeihuaTest extends MeihuaRegressionTest {
 String previous="",temporary="",xinyiId="";int startingRecordCount;
 long instant(String date)throws Exception{return java.time.OffsetDateTime.parse(date).toInstant().toEpochMilli();}
 JSONObject lunar(String date)throws Exception{return MeihuaTime.snapshot(instant(date)).getJSONObject("lunar");}
 void dateChecks()throws Exception{
  JSONObject l=lunar("2025-01-16T15:30:00+08:00");
  check(l.getInt("year")==2024&&l.getInt("yearNumber")==5&&l.getInt("month")==12&&l.getInt("day")==17&&l.getInt("hourNumber")==9,"ICU: Chen year, twelfth month, day 17, Shen hour");
  l=lunar("2025-01-28T23:30:00+08:00");check(l.getInt("yearNumber")==5&&l.getInt("month")==12&&l.getInt("day")==29&&l.getInt("hourNumber")==1,"23h Zi keeps civil-day lunar date");
  l=lunar("2025-01-29T00:00:00+08:00");check(l.getInt("year")==2025&&l.getInt("yearNumber")==6&&l.getInt("month")==1&&l.getInt("day")==1,"Lunar New Year changes year branch at midnight");
  l=lunar("2026-02-17T12:00:00+08:00");check(l.getInt("yearNumber")==7&&l.getInt("month")==1&&l.getInt("day")==1,"2026 lunar new year and Wu year");
  l=lunar("2025-07-25T12:00:00+08:00");check(l.getBoolean("isLeapMonth")&&l.getInt("month")==6&&l.getInt("day")==1,"ICU leap sixth month keeps month six");
  for(int hour=0;hour<24;hour++){l=lunar(String.format(java.util.Locale.ROOT,"2025-01-16T%02d:00:00+08:00",hour));check(l.getInt("hourNumber")==((hour+1)/2%12+1),"Hour branch "+hour);}
  boolean rejected=false;try{MeihuaTime.snapshot(-1);}catch(Exception error){rejected=true;}check(rejected,"Invalid instant does not silently cast");
 }
 void send(String text)throws Exception{h.js("document.querySelector('#chat-input').value="+JSONObject.quote(text)+";document.querySelector('#chat-input').dispatchEvent(new Event('input'));document.querySelector('[data-action=send]').click()");}
 void uiChecks()throws Exception{
  h=new MainHost(this);h.open();startingRecordCount=records().length();runOnMainSync(()->h.activity.finish());
  h=new MainHost(this);h.open();previous=((JSONObject)h.call("getChat",new JSONObject())).getJSONObject("session").getString("id");model();temporary=((JSONObject)h.call("getChat",new JSONObject())).getJSONObject("session").getString("id");
  h.js("window.__timeCalls=0;window.__modelCalls=0;window.__failCast=true;window.__savedNative=__orig;LifeNative={call:(a,p,id)=>{if(a==='meihuaTime'){__timeCalls++;p=JSON.stringify({timestamp:1737012600000});}if(a==='ask'){__modelCalls++;const q=JSON.parse(p);if(q.tool.name!=='prepare_meihua_interpretation'){setTimeout(()=>nativeReply({id,error:'Unexpected model request'}),5);return;}if(__failCast){setTimeout(()=>nativeReply({id,error:'合成断网错误'}),5);return;}const result={present:'革卦提示先厘清这次面试的岗位要求，准备能体现改变与成长的实际经历。',process:'姤卦象征相遇与沟通，可把互卦当作交流中核实信息的提醒。',outcome:'咸卦提示双向感应，若沟通充分，可观察双方是否适合；这不是录取保证。',advice:'核实岗位职责，并准备一个具体工作案例。'};setTimeout(()=>nativeReply({id,data:{text:JSON.stringify(result),model:'synthetic-meihua'}}),30);return;}__savedNative.call(a,p,id);}};document.querySelector('[data-page=chat]').click()");
  until("!!document.querySelector('#chat-input')");send("用梅花易数起卦：这次面试怎么样？");until("!!document.querySelector('[data-meihua-retry]:not(:disabled)')");
  check(h.js("document.querySelectorAll('.meihua-card svg').length===3&&document.body.innerText.includes('泽火革')&&document.body.innerText.includes('天风姤')&&document.body.innerText.includes('泽山咸')").equals("true"),"Actual chat displays all three correct hexagrams");
  check(h.js("__timeCalls===1&&__modelCalls===1&&document.body.innerText.includes('合成断网错误')").equals("true"),"Model failure keeps one captured cast and exposes retry reason");
  h.js("__failCast=false");click("[data-meihua-retry]");until("document.body.innerText.includes('准备一个具体工作案例')&&!document.querySelector('[data-meihua-retry]')");
  check(h.js("__timeCalls===1&&__modelCalls===2&&document.querySelectorAll('.meihua-card').length===1").equals("true"),"Retry interprets the same card without a new time snapshot");
  JSONArray messages=((JSONObject)h.call("getChat",new JSONObject())).getJSONArray("messages");JSONObject last=messages.getJSONObject(messages.length()-1).getJSONObject("divination");
  check(last.getJSONObject("time").getLong("timestamp")==1737012600000L&&last.getJSONObject("result").getJSONObject("base").getString("name").equals("泽火革"),"Original instant and computed result persist in native chat store");
  click(".meihua-card summary");check(h.js("document.body.innerText.includes('己日乃孚')&&document.body.innerText.includes('34')").equals("true"),"Original guaci and formula expand inside the conversation");
  h.js("document.querySelector('.meihua-card details').open=false;const box=document.querySelector('#chat-scroll'),card=document.querySelector('.meihua-card');box.scrollTop+=card.getBoundingClientRect().top-box.getBoundingClientRect().top-12");Thread.sleep(200);h.screenshot("meihua-chat.png");
  check(h.js("document.documentElement.scrollWidth<=innerWidth+1&&document.querySelector('.meihua-card').scrollWidth<=document.querySelector('.meihua-card').clientWidth+1").equals("true"),"Phone card does not overflow horizontally");
  runOnMainSync(()->h.web.getSettings().setTextZoom(200));Thread.sleep(300);check(h.js("document.documentElement.scrollWidth<=innerWidth+1&&document.querySelector('.meihua-card').scrollWidth<=document.querySelector('.meihua-card').clientWidth+1").equals("true"),"200 percent text preserves three figures and readable wrapping");h.screenshot("meihua-large-text.png");runOnMainSync(()->h.web.getSettings().setTextZoom(100));
  send("继续解读这个卦的过程");until("document.querySelectorAll('.meihua-card').length===2&&!document.querySelector('.chat-processing')");check(h.js("__timeCalls===1&&__modelCalls===3").equals("true"),"Follow-up reuses original time and only requests interpretation");
  xinyiChecks();
  runOnMainSync(()->h.activity.finish());h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};document.querySelector('[data-page=chat]').click()");until("document.querySelectorAll('.meihua-card').length===2");check(h.js("document.body.innerText.includes('天风姤')").equals("true"),"App restart restores saved charts and interpretation");
  methodChecks();
 }
 void xinyiChecks()throws Exception{
  int before=records().length();
  check(h.js("document.querySelectorAll('[data-xinyi-save]').length===2").equals("true")&&before==startingRecordCount,"Completed interpretations show confirmation without writing records");
  h.js("window.__xinyiAnswerId=document.querySelector('[data-xinyi-save]').dataset.xinyiSave");
  click("[data-xinyi-save]");until("document.querySelectorAll('[data-xinyi-open]').length===2");
  xinyiId=(String)new JSONTokener(h.js("document.querySelector('[data-xinyi-open]').dataset.xinyiOpen")).nextValue();
  JSONObject saved=record(xinyiId);String snapshot=saved.getJSONObject("meihuaSnapshot").toString();
  check(records().length()==before+1&&saved.getString("type").equals("xinyi")&&saved.getJSONArray("images").length()==1&&saved.getString("note").contains("zhishi-media:"),"One confirmation commits a full xinyi document with real stored hexagram image");
  check(saved.getString("note").contains("准备一个具体工作案例")&&saved.getJSONObject("meihuaSnapshot").getJSONObject("result").getJSONObject("base").getString("name").equals("泽火革"),"Saved record contains original question, computed cast and completed interpretation");
  h.js("XinyiUI.save(__xinyiAnswerId)");
  until("!!document.querySelector('[data-xinyi-open]:not(:disabled)')");check(records().length()==before+1,"Follow-up and repeated confirmation do not create duplicate records");
  click("[data-page=records]");click("[data-record-tab=xinyi]");until("!!document.querySelector('.xinyi-record')");
  check(h.js("document.querySelector('.xinyi-record').querySelectorAll('svg').length===3&&document.documentElement.scrollWidth<=innerWidth+1").equals("true"),"Heart-divination library shows compact three-hexagram preview");h.screenshot("xinyi-library.png");
  click(".xinyi-record");until("!!document.querySelector('#doc-read .doc-image img')&&document.querySelector('#doc-read .doc-image img').complete&&document.querySelector('#doc-read .doc-image img').naturalWidth>0");
  check(h.js("document.querySelector('#doc-mode').textContent==='编辑'&&document.querySelector('#doc-read').textContent.includes('所问之事')").equals("true"),"Xinyi opens in existing reader with fully loaded local image and text");h.screenshot("xinyi-reader.png");
  click("#doc-mode");h.js("document.querySelector('#doc-title').value='测试编辑的心易记录';document.querySelector('#doc-title').dispatchEvent(new Event('input'))");
  click("#doc-info");h.js("document.querySelector('[data-meta=date]').value='2025-01-17';document.querySelector('[data-meta=date]').dispatchEvent(new Event('input'))");click("#doc-meta-done");saveUI();
  saved=record(xinyiId);check(saved.getString("title").equals("测试编辑的心易记录")&&saved.getString("occurredAt").startsWith("2025-01-17T")&&saved.getJSONObject("meihuaSnapshot").toString().equals(snapshot),"Editing record date and title preserves original cast snapshot");
  click("[data-page=chat]");until("document.querySelectorAll('.meihua-card').length===2");
 }
 void methodChecks()throws Exception{
  h.js("window.__methodCalls=0;window.__newCalendarCalls=0;window.__real=LifeNative;LifeNative={call:(a,p,id)=>{if(a==='meihuaTime')__newCalendarCalls++;if(a==='ask'){__methodCalls++;const q=JSON.parse(p);const out=q.tool.name==='select_meihua_method'?{method:'image',upper:'乾',lower:'兑',upperEvidence:'父亲',lowerEvidence:'正西',timeText:'今天上午十点',reason:'对象与后天方位',clarification:'',numbers:[],text:''}:{present:'按选定方法结合问题观察现状。',process:'结合互卦看过程。',outcome:'结合变卦看条件与倾向。',advice:'核实相关情况，再采取行动。'};setTimeout(()=>nativeReply({id,data:{text:JSON.stringify(out),model:'synthetic-methods'}}),30);return;}__real.call(a,p,id);}};");
  send("我要起卦");until("!!document.querySelector('[data-meihua-form] button[type=submit]:not(:disabled)')");
  check(h.js("__methodCalls===0&&__newCalendarCalls===0").equals("true"),"Bare request waits in confirmation card before calendar or model calls");
  click("[data-meihua-form] button[type=submit]");check(h.js("document.querySelector('.meihua-field-error').textContent.includes('请先选择')").equals("true"),"Empty card shows inline validation without submitting");
  h.js("document.querySelector('[data-meihua-input]').value='今天九点多一片叶子落在我头上，想问今天出行';document.querySelector('[data-meihua-input]').dispatchEvent(new Event('input'))");
  click("[data-meihua-form] button[type=submit]");until("!!document.querySelector('[data-meihua-choice=上午]:not(:disabled)')");
  click("[data-meihua-choice=上午]");check(h.js("__methodCalls===0&&__newCalendarCalls===0&&document.querySelector('[data-meihua-choice=上午]').getAttribute('aria-pressed')==='true'").equals("true"),"Choosing morning changes choice only; explicit confirm still required");
  h.screenshot("meihua-confirmation.png");click("[data-meihua-form] button[type=submit]");until("document.body.innerText.includes('风天小畜')&&!document.querySelector('[data-meihua-form]')&&!document.querySelector('.chat-processing')");
  check(h.js("__methodCalls===1&&__newCalendarCalls===1&&document.body.innerText.includes('物象起卦')&&document.body.innerText.includes('水天需')").equals("true"),"Confirmed event uses local imagery and event hour, not sending time");
  check(h.js("document.documentElement.scrollWidth<=innerWidth+1").equals("true"),"Confirmation and result stay within phone width");h.screenshot("meihua-event-cast.png");
  send("今天上午十点父亲从正西来，帮我起卦问出行");until("__methodCalls===3&&!document.querySelector('.chat-processing')");
  JSONArray messages=((JSONObject)h.call("getChat",new JSONObject())).getJSONArray("messages");JSONObject result=messages.getJSONObject(messages.length()-1).getJSONObject("divination").getJSONObject("result");
  check(result.getJSONObject("base").getInt("upper")==1&&result.getJSONObject("base").getInt("lower")==2&&result.getInt("moving")==3,"Model extraction is followed by local trigram and moving-line arithmetic");
  runOnMainSync(()->h.activity.finish());h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};document.querySelector('[data-page=chat]').click()");until("document.body.innerText.includes('物象起卦')");
  check(h.js("!document.querySelector('[data-meihua-form]')&&document.body.innerText.includes('已确认：上午')").equals("true"),"Reload retains chosen method and resolved confirmation, without resubmitting");
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;String settings=getTargetContext().getSharedPreferences("secure",0).getString("settings",null);
  try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Disposable emulator required");dateChecks();uiChecks();ok=true;out.putString("stream","PASS MeihuaTest: "+passed+" checks\n");}
  catch(Throwable error){out.putString("stream","FAIL MeihuaTest after "+passed+": "+android.util.Log.getStackTraceString(error));try{if(h!=null)h.screenshot("meihua-failure.png");}catch(Exception ignored){}}
  finally{try{if(h!=null){runOnMainSync(()->h.web.getSettings().setTextZoom(100));if(!xinyiId.isEmpty())h.call("deleteRecord",new JSONObject().put("id",xinyiId));if(!temporary.isEmpty())h.call("deleteChat",new JSONObject().put("sessionId",temporary));if(!previous.isEmpty())h.call("getChat",new JSONObject().put("sessionId",previous));runOnMainSync(()->h.activity.finish());}}catch(Exception error){ok=false;out.putString("stream",out.getString("stream","")+" cleanup: "+error);}SharedPreferences.Editor prefs=getTargetContext().getSharedPreferences("secure",0).edit();if(settings==null)prefs.remove("settings");else prefs.putString("settings",settings);prefs.commit();}
  finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);
 }
}
