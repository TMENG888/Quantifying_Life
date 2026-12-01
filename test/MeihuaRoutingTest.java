package com.insight.quantlife.tests;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.*;
import org.json.*;

/** Isolated emulator: real routing, chart arithmetic, calendar and storage; model fixtures only. */
public final class MeihuaRoutingTest extends MeihuaRegressionTest {
 String previous="",temporary="";
 final String GIRL="有一个我比较喜欢 挺好看的一个女生，从西方向向我走来，我想确定她是不是也喜欢我呢，当时是中午12点多";
 void send(String text)throws Exception{h.js("document.querySelector('#chat-input').value="+JSONObject.quote(text)+";document.querySelector('#chat-input').dispatchEvent(new Event('input'));document.querySelector('[data-action=send]').click()");}
 JSONObject last()throws Exception{JSONArray a=((JSONObject)h.call("getChat",new JSONObject())).getJSONArray("messages");return a.getJSONObject(a.length()-1).getJSONObject("divination");}
 void done(int n)throws Exception{until("document.querySelectorAll('[data-xinyi-save]:not(:disabled)').length==="+n);}
 void checks()throws Exception{
  h=new MainHost(this);h.open();previous=((JSONObject)h.call("getChat",new JSONObject())).getJSONObject("session").getString("id");model();temporary=((JSONObject)h.call("getChat",new JSONObject())).getJSONObject("session").getString("id");int before=records().length();
  h.js("window.__routingNative=__orig;window.__selectionSources=[];window.__calendarCalls=0;LifeNative={call:(a,p,id)=>{if(a==='meihuaTime')__calendarCalls++;if(a==='ask'){const q=JSON.parse(p);let out;if(q.tool.name==='select_meihua_method'){const source=q.messages[q.messages.length-1].content;__selectionSources.push(source);out={method:'image',upper:'离',lower:'兑',upperEvidence:'挺好看',lowerEvidence:'西方向',eventText:source,timeText:'中午12点多',reason:'本合成测试以美丽取离，西方取兑；为解释性映射。',numbers:[],text:'',clarification:''};}else out={present:'根据本次卦象解释当前问题。',process:'结合本次问题分析过程。',outcome:'实际结果需核实。',advice:'结合现实情况行动。'};setTimeout(()=>nativeReply({id,data:{text:JSON.stringify(out),model:'synthetic-routing'}}),20);return;}__routingNative.call(a,p,id);}};document.querySelector('[data-page=chat]').click()");
  until("!!document.querySelector('#chat-input')");send("帮我起卦：早上九点多叶子落我头上，想问实习工作。");done(1);JSONObject first=last();String firstId=first.getString("sourceMessageId");
  check(first.getJSONObject("result").getJSONObject("base").getString("name").equals("风天小畜"),"First leaf-over-head event casts its own wind-over-heaven hexagram");
  send(GIRL);done(2);JSONObject second=last();String secondId=second.getString("sourceMessageId");
  check(second.getString("question").equals(GIRL)&&second.getString("inputKind").equals("new")&&!firstId.equals(secondId),"Exact screenshot message creates an independent request rather than appending to the leaf event");
  check(second.getJSONObject("result").getJSONObject("base").getString("name").equals("火泽睽")&&second.getJSONObject("method").getInt("upper")==3&&second.getJSONObject("method").getInt("lower")==2,"Current model-extracted imagery drives the second cast and visible name");
  check(second.getJSONObject("time").getString("solarTime").endsWith("12:00:00")&&!second.getJSONObject("method").getString("reason").contains("叶"),"Second event uses noon and its own imagery explanation");
  check(h.js("__selectionSources.length===1&&__selectionSources[0]==="+JSONObject.quote(GIRL)+"&&document.querySelectorAll('.meihua-hexagrams')[1].innerText.includes('火泽睽')&&!document.querySelectorAll('.meihua-card')[1].innerText.includes('叶在头上')").equals("true"),"Model selection and rendered card contain only the current event's evidence");
  h.js("const b=document.querySelector('#chat-scroll'),c=document.querySelectorAll('.meihua-card')[1];b.scrollTop+=c.getBoundingClientRect().top-b.getBoundingClientRect().top-12");h.screenshot("meihua-independent-event.png");
  send("继续解读这个卦");done(3);check(last().getString("sourceMessageId").equals(secondId)&&h.js("__calendarCalls===2").equals("true"),"Explicit interpretation follow-up keeps its own second cast and time");
  send("报数10、6、8帮我起卦问合作");done(4);check(last().getJSONObject("method").getString("method").equals("numbers3")&&last().getJSONObject("result").getJSONObject("base").getString("name").equals("泽水困"),"A following reported-number request switches method and computes its own hexagram");
  send("用春风两个字的笔画起卦，问出行");done(5);check(last().getJSONObject("method").getString("method").equals("text")&&last().getJSONObject("method").getString("characters").equals("春风"),"A following stroke-count request does not reuse imagery or numbers");
  check(records().length()==before,"None of the independent casts automatically creates a heart-divination record");
  runOnMainSync(()->h.activity.finish());h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};document.querySelector('[data-page=chat]').click()");until("document.querySelectorAll('.meihua-hexagrams').length===5");
  check(h.js("document.querySelectorAll('.meihua-hexagrams')[0].innerText.includes('风天小畜')&&document.querySelectorAll('.meihua-hexagrams')[1].innerText.includes('火泽睽')&&document.querySelectorAll('.meihua-hexagrams')[3].innerText.includes('泽水困')").equals("true"),"Restart restores independently calculated methods and charts for each message");
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;String settings=getTargetContext().getSharedPreferences("secure",0).getString("settings",null);
  try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Disposable emulator required");checks();ok=true;out.putString("stream","PASS MeihuaRoutingTest: "+passed+" checks\n");}
  catch(Throwable error){out.putString("stream","FAIL MeihuaRoutingTest after "+passed+": "+android.util.Log.getStackTraceString(error));}
  finally{try{if(h!=null){if(!temporary.isEmpty())h.call("deleteChat",new JSONObject().put("sessionId",temporary));if(!previous.isEmpty())h.call("getChat",new JSONObject().put("sessionId",previous));runOnMainSync(()->h.activity.finish());}}catch(Exception error){ok=false;out.putString("stream",out.getString("stream","")+" cleanup: "+error);}SharedPreferences.Editor p=getTargetContext().getSharedPreferences("secure",0).edit();if(settings==null)p.remove("settings");else p.putString("settings",settings);p.commit();}
  finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);
 }
}
