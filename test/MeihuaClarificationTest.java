package com.insight.quantlife.tests;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.*;
import org.json.*;

/** Real WebView, confirmation forms, native calendar and persistence; model fixtures only. */
public final class MeihuaClarificationTest extends MeihuaRegressionTest {
 String previous="",temporary="";
 void send(String text)throws Exception{h.js("document.querySelector('#chat-input').value="+JSONObject.quote(text)+";document.querySelector('#chat-input').dispatchEvent(new Event('input'));document.querySelector('[data-action=send]').click()");}
 JSONObject last()throws Exception{JSONArray a=((JSONObject)h.call("getChat",new JSONObject())).getJSONArray("messages");return a.getJSONObject(a.length()-1).getJSONObject("divination");}
 void pending()throws Exception{until("!!document.querySelector('[data-meihua-form] button[type=submit]:not(:disabled)')");}
 void done(int n)throws Exception{until("document.querySelectorAll('[data-xinyi-save]:not(:disabled)').length==="+n);}
 void confirm(String text)throws Exception{h.js("{const f=document.querySelector('[data-meihua-form]'),i=f.querySelector('textarea');i.value="+JSONObject.quote(text)+";i.dispatchEvent(new Event('input'));f.requestSubmit();}");}
 void checks()throws Exception{
  h=new MainHost(this);h.open();previous=((JSONObject)h.call("getChat",new JSONObject())).getJSONObject("session").getString("id");model();temporary=((JSONObject)h.call("getChat",new JSONObject())).getJSONObject("session").getString("id");int before=records().length();
  h.js("window.__clarificationNative=__orig;window.__selectionCount=0;window.__calendarCount=0;LifeNative={call:(a,p,id)=>{if(a==='meihuaTime')__calendarCount++;if(a==='ask'){const q=JSON.parse(p);let out;if(q.tool.name==='select_meihua_method'){__selectionCount++;const source=q.messages[q.messages.length-1].content;out=__selectionCount<3?{method:'image',clarification:'是谁从哪个方向走来？'}:{method:'image',upper:'乾',lower:'兑',upperEvidence:'父亲',lowerEvidence:'正西',eventText:'上午十点父亲从正西走来',timeText:'上午十点',clarification:''};}else out={present:'结合本次卦象解释问题。',process:'分析本次事情的发展过程。',outcome:'以现实情况核实。',advice:'核实信息后行动。'};setTimeout(()=>nativeReply({id,data:{text:JSON.stringify(out),model:'synthetic-clarification'}}),20);return;}__clarificationNative.call(a,p,id);}};document.querySelector('[data-page=chat]').click()");
  until("!!document.querySelector('#chat-input')");send("帮我用三数起卦，报数10、6，想问合作");pending();
  check(last().getString("status").equals("needs_input")&&last().getJSONObject("pendingMethod").getJSONArray("numbers").length()==2,"Initial incomplete reported numbers persist as two known fields");
  confirm("第三个数是8");done(1);
  check(last().getJSONObject("method").getJSONArray("numbers").toString().equals("[10,6,8]")&&last().getJSONObject("result").getJSONObject("base").getString("name").equals("泽水困"),"Actual confirmation form combines the third number and casts instead of asking again");
  check(h.js("!document.querySelector('[data-meihua-form]')&&__selectionCount===0&&__calendarCount===1").equals("true"),"Completed material closes the pending card and needs no model selection round");
  send("重新起卦：昨天九点左右叶子落在头上，想问工作");pending();confirm("上午");pending();
  check(last().getString("clarification").contains("交界"),"Second question only asks the genuinely unresolved hour boundary");
  confirm("九点之后");done(2);
  check(last().getJSONObject("time").getString("solarTime").endsWith("09:00:00")&&last().getJSONObject("time").getJSONObject("lunar").getString("hourBranch").equals("巳"),"Third answer retains confirmed morning and resolves the boundary in real ICU time");
  check(h.js("!document.querySelector('[data-meihua-form]')&&__calendarCount===2&&__selectionCount===0").equals("true"),"Multi-round time clarification completes exactly one cast");
  send("重新起卦：看到有人走来，想问合作");pending();confirm("上午十点父亲从正西走来");done(3);
  check(h.js("__selectionCount===3&&__calendarCount===3&&!document.querySelector('[data-meihua-form]')").equals("true"),"Repeated model question is automatically repaired once without another user prompt");
  check(last().getJSONObject("method").getInt("upper")==1&&last().getJSONObject("method").getInt("lower")==2&&last().getString("question").contains("想问合作"),"Model extraction retains original question and uses newly supplied person/direction");
  h.js("{const b=document.querySelector('#chat-scroll');b.scrollTop=b.scrollHeight;}");h.screenshot("meihua-clarification-complete.png");
  check(records().length()==before,"Completing clarification does not automatically save a heart-divination record");
  runOnMainSync(()->h.activity.finish());h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};document.querySelector('[data-page=chat]').click()");until("document.querySelectorAll('.meihua-hexagrams').length===3");
  check(h.js("!document.querySelector('[data-meihua-form]')&&document.querySelectorAll('[data-xinyi-save]').length===3").equals("true"),"Restart restores all results and never reopens answered clarification cards");
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;String settings=getTargetContext().getSharedPreferences("secure",0).getString("settings",null);
  try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Disposable emulator required");checks();ok=true;out.putString("stream","PASS MeihuaClarificationTest: "+passed+" checks\n");}
  catch(Throwable error){out.putString("stream","FAIL MeihuaClarificationTest after "+passed+": "+android.util.Log.getStackTraceString(error));}
  finally{try{if(h!=null){if(!temporary.isEmpty())h.call("deleteChat",new JSONObject().put("sessionId",temporary));if(!previous.isEmpty())h.call("getChat",new JSONObject().put("sessionId",previous));runOnMainSync(()->h.activity.finish());}}catch(Exception error){ok=false;out.putString("stream",out.getString("stream","")+" cleanup: "+error);}SharedPreferences.Editor p=getTargetContext().getSharedPreferences("secure",0).edit();if(settings==null)p.remove("settings");else p.putString("settings",settings);p.commit();}
  finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);
 }
}
