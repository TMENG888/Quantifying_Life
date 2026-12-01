package com.insight.quantlife.tests;

import android.app.*;import android.os.*;import android.view.*;import android.view.inputmethod.*;import android.content.*;import android.content.pm.ActivityInfo;import android.graphics.Rect;import org.json.*;

/** Ordinary touches and Android Back, without forced IME/focus repair in the test. */
public final class ChatKeyboardInteractionTest extends DocumentEditorTest {
 String original="",temporary="";int samples;
 void tapReal(String selector)throws Exception{
  JSONArray p=new JSONArray(h.js("(()=>{const r=document.querySelector("+JSONObject.quote(selector)+").getBoundingClientRect();return [(r.left+r.right)/2,(r.top+r.bottom)/2,innerWidth]})()"));
  int[] xy=new int[2];runOnMainSync(()->h.web.getLocationOnScreen(xy));float k=h.web.getWidth()/(float)p.getDouble(2),x=xy[0]+(float)p.getDouble(0)*k,y=xy[1]+(float)p.getDouble(1)*k;long t=SystemClock.uptimeMillis();
  MotionEvent d=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,x,y,0);d.setSource(InputDevice.SOURCE_TOUCHSCREEN);sendPointerSync(d);d.recycle();Thread.sleep(50);
  MotionEvent u=MotionEvent.obtain(t,SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,x,y,0);u.setSource(InputDevice.SOURCE_TOUCHSCREEN);sendPointerSync(u);u.recycle();
 }
 boolean keyboard(){boolean[] yes={false};runOnMainSync(()->yes[0]=h.web.getRootWindowInsets().isVisible(WindowInsets.Type.ime()));return yes[0];}
 void awaitKeyboard(boolean visible)throws Exception{for(int i=0;i<60;i++){if(keyboard()==visible){Thread.sleep(650);return;}Thread.sleep(100);}throw new Exception("IME did not become "+visible);}
 void text(String value)throws Exception{runOnMainSync(()->{InputConnection c=h.web.onCreateInputConnection(new EditorInfo());if(c==null)throw new RuntimeException("No input connection");c.commitText(value,1);});Thread.sleep(350);}
 void sample(String stage)throws Exception{
  JSONObject css=new JSONObject(h.js("(()=>{const rect=s=>{const r=document.querySelector(s).getBoundingClientRect();return {top:r.top,bottom:r.bottom,height:r.height}};return {inner:innerHeight,width:innerWidth,visual:visualViewport.height,offset:visualViewport.offsetTop,scale:visualViewport.scale,scroll:scrollY,host:window.__lifeViewport,classes:document.body.className,active:document.activeElement?.id,app:rect('.app'),toolbar:rect('.chat-toolbar'),composer:rect('.composer'),nav:rect('.bottom-nav'),foot:rect('.chat-footnote')}})()"));
  JSONObject box=new JSONObject();runOnMainSync(()->{try{int[] xy=new int[2];h.web.getLocationOnScreen(xy);Rect r=new Rect();h.web.getWindowVisibleDisplayFrame(r);View parent=(View)h.web.getParent();WindowInsets wi=h.web.getRootWindowInsets();int physicalBottom=h.activity.getWindowManager().getCurrentWindowMetrics().getBounds().bottom-wi.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime()).bottom;box.put("top",xy[1]).put("height",h.web.getHeight()).put("scroll",h.web.getScrollY()).put("frame",parent.getHeight()).put("pad",parent.getPaddingBottom()).put("visibleBottom",r.bottom).put("physicalBottom",physicalBottom).put("ime",wi.isVisible(WindowInsets.Type.ime())).put("imeBottom",wi.getInsets(WindowInsets.Type.ime()).bottom);}catch(Exception ex){throw new RuntimeException(ex);}});
  Bundle b=new Bundle();b.putString("stream",stage+" CSS "+css+" NATIVE "+box+"\n");sendStatus(0,b);samples++;
  boolean ok=Math.abs(css.getJSONObject("toolbar").getDouble("top"))<2&&box.getInt("scroll")==0&&css.getInt("scroll")==0;
  double k=h.web.getWidth()/css.getDouble("width"),gap=box.getInt("physicalBottom")-box.getInt("top")-css.getJSONObject("composer").getDouble("bottom")*k;
  if(box.getBoolean("ime"))ok&=gap>=-4&&gap<20*k;
  else ok&=Math.abs(css.getJSONObject("app").getDouble("height")-box.getInt("height")/k)<2&&Math.abs(css.getJSONObject("nav").getDouble("top")-css.getJSONObject("foot").getDouble("bottom"))<12;
  if(!ok)h.screenshot("interaction-"+samples+".png");
  if(!phase.equals("probe"))check(ok,stage+": native and CSS geometry agree (gap="+gap+")");
 }
 void checks()throws Exception{
  h=new MainHost(this);h.open();original=((JSONObject)h.call("init",new JSONObject())).getJSONObject("chatSession").getString("id");temporary=((JSONObject)h.call("newChat",new JSONObject())).getJSONObject("session").getString("id");
  h.call("saveSettings",new JSONObject().put("settings",new JSONObject().put("profile",new JSONObject().put("id","custom").put("label","Synthetic model").put("baseUrl","https://127.0.0.1:9/v1").put("model","synthetic").put("protocol","chat").put("effort","off").put("apiKey","synthetic-not-a-real-key"))));
  for(int i=0;i<20;i++)h.call("saveMessage",new JSONObject().put("message",new JSONObject().put("id","interaction-"+i+"-"+System.nanoTime()).put("sessionId",temporary).put("role",i%2==0?"user":"assistant").put("text",("第"+i+"条：这是合成的长对话，用来验证真实点击和键盘交互，不使用实际模型。\n\n输入框应紧邻键盘，历史消息应保持自己的滚动位置。\n\n在收起键盘后应恢复至底部。")).put("createdAt",System.currentTimeMillis()+i)));
  h.js("window.__interactionReload=1;location.reload()");until("!window.__interactionReload&&!!document.querySelector('.today-workspace')");h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};document.querySelector('[data-page=chat]').click()");Thread.sleep(500);sample("initial");
  if(phase.equals("overlay")){
   runOnMainSync(()->h.activity.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING));
   tapReal("#chat-input");awaitKeyboard(true);sample("system leaves content unresized while keyboard is visible");return;
  }
  for(int i=0;i<5;i++){
   tapReal("#chat-input");awaitKeyboard(true);sample("ordinary tap "+i);
   text(i==0?"第一行\n第二行\n第三行\n第四行\n第五行\n第六行\n第七行\n第八行":"，继续输入中文");sample("multiline "+i);
   if(i==0)h.screenshot("interaction-open.png");
   if(i==1){h.js("document.querySelector('#chat-scroll').scrollTop=80");Thread.sleep(300);sample("reading history with focused composer");}
   sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);awaitKeyboard(false);sample("Android Back, focus retained "+i);
   if(i==0)h.screenshot("interaction-closed.png");
   if(i==2){getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);Thread.sleep(700);Intent intent=new Intent();intent.setClassName(getTargetContext(),"com.insight.quantlife.MainActivity");intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);getTargetContext().startActivity(intent);Thread.sleep(800);sample("resume while input retains focus");}
  }
  tapReal("#chat-input");awaitKeyboard(true);tapReal("[data-action=chat-history]");Thread.sleep(650);sample("history drawer from open keyboard");
  tapReal("#chat-history-close");Thread.sleep(700);sample("history drawer closed");
  if(keyboard()){sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);awaitKeyboard(false);}
  h.js("window.__interactionNative=LifeNative;LifeNative={chatViewport:a=>__interactionNative.chatViewport(a),call:(a,p,id)=>{if(a!=='ask'){__interactionNative.call(a,p,id);return;}setTimeout(()=>nativeReply({id,data:{text:JSON.stringify(JSON.parse(p).tool?.name==='plan_record_search'?{intent:'general',topic:'',keywords:[],dateStart:'',dateEnd:''}:{answer:'这是合成回复，用于验证发送后输入连接和布局仍然正确。'.repeat(30),records:[],citations:[]}),model:'synthetic'}}),180);}};window.__interactionInput=document.querySelector('#chat-input')");
  for(int i=0;i<3;i++){
   tapReal("#chat-input");awaitKeyboard(true);
   h.js("document.querySelector('#chat-input').value='帮我说明普通发送的布局测试"+i+"';document.querySelector('#chat-input').dispatchEvent(new Event('input'))");
   tapReal(".chat-send");until("!document.querySelector('.chat-processing')&&Array.from(document.querySelectorAll('.chat-message:not(.user)')).filter(n=>n.innerText.includes('这是合成回复')).length>="+(i+1));Thread.sleep(400);sample("send and synthetic reply "+i);
   check(h.js("document.querySelector('#chat-input')===__interactionInput").equals("true"),"Sending preserves composer node "+i);
   if(keyboard()){text("草稿");sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);awaitKeyboard(false);}sample("dismiss after reply "+i);
  }
  runOnMainSync(()->h.activity.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING));
  tapReal("#chat-input");awaitKeyboard(true);sample("adjustNothing keyboard open");
  sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);awaitKeyboard(false);sample("adjustNothing keyboard dismissed");
  runOnMainSync(()->h.activity.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE));
  h.screenshot("interaction-final.png");
 }
 @Override public void onStart(){Bundle b=new Bundle();boolean ok=false;String settings=getTargetContext().getSharedPreferences("secure",0).getString("settings",null);try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");checks();ok=true;b.putString("stream","PASS ChatKeyboardInteractionTest "+phase+": "+passed+" checks, "+samples+" samples\n");}catch(Throwable ex){try{if(h!=null)h.screenshot("interaction-failure.png");}catch(Exception ignored){}b.putString("stream","FAIL ChatKeyboardInteractionTest: "+android.util.Log.getStackTraceString(ex));}finally{try{if(h!=null){runOnMainSync(()->((InputMethodManager)h.activity.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(h.web.getWindowToken(),0));if(!temporary.isEmpty())h.call("deleteChat",new JSONObject().put("sessionId",temporary));if(!original.isEmpty())h.call("getChat",new JSONObject().put("sessionId",original));runOnMainSync(()->h.activity.finish());}}catch(Exception ignored){}android.content.SharedPreferences.Editor ed=getTargetContext().getSharedPreferences("secure",0).edit();if(settings==null)ed.remove("settings");else ed.putString("settings",settings);ed.commit();}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,b);}
}

