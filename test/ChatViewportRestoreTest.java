package com.insight.quantlife.tests;
import android.app.*;import android.os.*;import android.view.*;import android.view.inputmethod.*;import android.graphics.Rect;import org.json.*;

/** Real nested form -> IME -> async reply -> composer. Synthetic model only. */
public final class ChatViewportRestoreTest extends DocumentEditorTest {
 String original="",temporary="";
 void geometry(String stage)throws Exception{
  JSONObject css=new JSONObject(h.js("(()=>{const rect=s=>{const r=document.querySelector(s).getBoundingClientRect();return {top:r.top,bottom:r.bottom,height:r.height}};return {inner:innerHeight,width:innerWidth,visual:visualViewport.height,offset:visualViewport.offsetTop,scroll:scrollY,host:window.__lifeViewport,classes:document.body.className,app:rect('.app'),toolbar:rect('.chat-toolbar'),composer:rect('.composer'),nav:rect('.bottom-nav'),foot:rect('.chat-footnote')}})()"));
  JSONObject host=new JSONObject();runOnMainSync(()->{try{int[] xy=new int[2];h.web.getLocationOnScreen(xy);Rect frame=new Rect();h.web.getWindowVisibleDisplayFrame(frame);host.put("y",xy[1]).put("height",h.web.getHeight()).put("scroll",h.web.getScrollY()).put("bottom",h.physicalBottom()).put("keyboard",h.web.getRootWindowInsets().isVisible(WindowInsets.Type.ime()));}catch(Exception x){throw new RuntimeException(x);}});
  Bundle b=new Bundle();b.putString("stream",stage+" CSS "+css+" NATIVE "+host+"\n");sendStatus(0,b);
  if(phase.equals("probe"))return;
  check(Math.abs(css.getJSONObject("toolbar").getDouble("top"))<2&&css.getInt("scroll")==0&&host.getInt("scroll")==0,stage+": toolbar visible; only messages scroll");
  double scale=h.web.getWidth()/css.getDouble("width"),bottom=css.getJSONObject("composer").getDouble("bottom");
  if(host.getBoolean("keyboard")){double gap=host.getInt("bottom")-host.getInt("y")-bottom*scale;check(gap>=-3&&gap<20*scale,stage+": composer aligned with real keyboard; gap="+gap);}
  else check(Math.abs(css.getJSONObject("app").getDouble("height")-host.getInt("height")/scale)<2&&Math.abs(css.getJSONObject("nav").getDouble("top")-css.getJSONObject("foot").getDouble("bottom"))<12,stage+": full height restored; composer above navigation");
 }
 void hide()throws Exception{h.js("document.activeElement?.blur()");runOnMainSync(()->((InputMethodManager)h.activity.getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(h.web.getWindowToken(),0));Thread.sleep(850);}
 static final String INPUT_METHOD_SERVICE=android.content.Context.INPUT_METHOD_SERVICE;
 void showComposer()throws Exception{
  h.js("document.activeElement?.blur()");Thread.sleep(200);
  JSONArray p=new JSONArray(h.js("(()=>{const r=document.querySelector('#chat-input').getBoundingClientRect();return [(r.left+r.right)/2,(r.top+r.bottom)/2,innerWidth]})()"));int[] xy=new int[2];runOnMainSync(()->h.web.getLocationOnScreen(xy));float scale=h.web.getWidth()/(float)p.getDouble(2),x=xy[0]+(float)p.getDouble(0)*scale,y=xy[1]+(float)p.getDouble(1)*scale;long t=SystemClock.uptimeMillis();
  MotionEvent down=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,x,y,0);down.setSource(InputDevice.SOURCE_TOUCHSCREEN);sendPointerSync(down);down.recycle();Thread.sleep(60);MotionEvent up=MotionEvent.obtain(t,SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,x,y,0);up.setSource(InputDevice.SOURCE_TOUCHSCREEN);sendPointerSync(up);up.recycle();
  runOnMainSync(()->{h.web.requestFocus();InputMethodManager ime=(InputMethodManager)h.activity.getSystemService(INPUT_METHOD_SERVICE);ime.restartInput(h.web);ime.showSoftInput(h.web,InputMethodManager.SHOW_FORCED);});until("document.body.classList.contains('chat-keyboard')");Thread.sleep(600);h.js("document.querySelector('#chat-input').focus({preventScroll:true})");until("document.activeElement.id==='chat-input'");
 }
 void checks()throws Exception{
  h=new MainHost(this);h.open();original=((JSONObject)h.call("init",new JSONObject())).getJSONObject("chatSession").getString("id");model();temporary=((JSONObject)h.call("init",new JSONObject())).getJSONObject("chatSession").getString("id");
  h.call("saveMessage",new JSONObject().put("message",new JSONObject().put("id","layout-event-"+System.nanoTime()).put("sessionId",temporary).put("role","user").put("text","我明天准备去公园散步，想知道需要注意什么。").put("createdAt",System.currentTimeMillis())));
  h.js("window.__restoreReload=1;location.reload()");until("!window.__restoreReload&&!!document.querySelector('.today-workspace')");
  h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};window.__layoutNative=LifeNative;LifeNative={chatViewport:active=>__layoutNative.chatViewport(active),call:(a,p,id)=>{if(a!=='ask'){__layoutNative.call(a,p,id);return;}const req=JSON.parse(p);if(req.tool?.name!=='prepare_meihua_interpretation'){nativeReply({id,error:'Unexpected synthetic request'});return;}setTimeout(()=>nativeReply({id,data:{text:JSON.stringify({present:'这是当前状态的合成解读。'.repeat(40),process:'这是过程分析。'.repeat(40),outcome:'这是变化后的分析。'.repeat(40),advice:'这些文字仅用于复现界面与键盘布局。'.repeat(40)}),model:'synthetic-layout'}}),300);}};document.querySelector('[data-page=chat]').click();document.querySelector('#chat-input').value='帮我起卦';document.querySelector('#chat-input').dispatchEvent(new Event('input'));document.querySelector('[data-action=send]').click()");
  until("!!document.querySelector('[data-meihua-method-form]')");
  h.js("document.querySelector('[data-meihua-method-form] input[value=text]').click();document.querySelector('[data-meihua-method-form] textarea').scrollIntoView({block:'center'})");Thread.sleep(300);
  h.tap("[data-meihua-method-form] textarea",false);until("document.body.classList.contains('chat-keyboard')");Thread.sleep(600);geometry("material keyboard");
  runOnMainSync(()->{InputConnection c=h.web.onCreateInputConnection(new EditorInfo());c.commitText("春风",1);});until("document.querySelector('[data-meihua-method-form] textarea').value==='春风'");
  h.js("document.querySelector('[data-meihua-method-form]').requestSubmit()");until("!!document.querySelector('[data-xinyi-save]:not(:disabled)')");Thread.sleep(800);geometry("reply after focused form removed");
  hide();geometry("reply keyboard closed");h.screenshot("chat-restore-closed-"+phase+".png");
  // Simulate the native page pan retained by an IME focus restoration. This
  // offset is independent of both CSS scrollY and the message list position.
  runOnMainSync(()->h.web.scrollTo(0,600));Thread.sleep(500);geometry("native page pan");h.screenshot("chat-restore-native-pan-"+phase+".png");runOnMainSync(()->h.web.scrollTo(0,0));
  h.js("window.__savedHost={...__lifeViewport};__lifeViewport={...__lifeViewport,height:Math.round(__lifeViewport.height*.6)};window.dispatchEvent(new Event('lifeviewportchange'));document.querySelector('#chat-input').focus({preventScroll:true})");Thread.sleep(650);geometry("focus repairs stale native snapshot");hide();
  h.js("document.body.classList.remove('chat-mode');nativeEvent('attachment',{kind:'text',name:'恢复布局.txt',text:'合成附件'})");Thread.sleep(500);check(h.js("document.body.classList.contains('chat-mode')").equals("true"),"Reply refresh restores page mode before taking the retained-input path");geometry("refresh repairs layout flags");click("[data-action=remove-attachment]");
  for(int i=0;i<1;i++){
   h.js("document.querySelector('#chat-input').scrollIntoView({block:'center'})");showComposer();geometry("composer keyboard "+i);h.screenshot("chat-restore-open-"+phase+".png");
   h.js("window.__keptInput=document.querySelector('#chat-input');__keptInput.value='保留草稿';__keptInput.dispatchEvent(new Event('input'));nativeEvent('attachment',{kind:'text',name:'布局测试.txt',text:'合成附件'})");Thread.sleep(300);geometry("reply refresh "+i);
   check(h.js("document.querySelector('#chat-input')===__keptInput&&document.activeElement===__keptInput&&__keptInput.value==='保留草稿'").equals("true"),"Refresh keeps input connection and draft "+i);
   click("[data-action=remove-attachment]");hide();geometry("dismiss "+i);
  }
  h.js("RecordEditor.open(null,null,'learning')");until("document.body.classList.contains('document-open')");Thread.sleep(200);check(h.js("!document.documentElement.classList.contains('chat-viewport')").equals("true"),"Opening a record editor releases chat root pinning");
  h.js("RecordEditor.close()");until("!document.body.classList.contains('document-open')&&document.documentElement.classList.contains('chat-viewport')");Thread.sleep(350);geometry("return from record editor");
 }
 @Override public void onStart(){Bundle b=new Bundle();boolean ok=false;String settings=getTargetContext().getSharedPreferences("secure",0).getString("settings",null);try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");checks();ok=true;b.putString("stream","PASS ChatViewportRestoreTest "+phase+": "+passed+" checks\n");}catch(Throwable e){try{h.screenshot("chat-restore-failure.png");}catch(Exception ignored){}b.putString("stream","FAIL ChatViewportRestoreTest after "+passed+": "+android.util.Log.getStackTraceString(e));}finally{try{if(h!=null){hide();if(!temporary.isEmpty())h.call("deleteChat",new JSONObject().put("sessionId",temporary));if(!original.isEmpty())h.call("getChat",new JSONObject().put("sessionId",original));runOnMainSync(()->h.activity.finish());}}catch(Exception ignored){}android.content.SharedPreferences.Editor ed=getTargetContext().getSharedPreferences("secure",0).edit();if(settings==null)ed.remove("settings");else ed.putString("settings",settings);ed.commit();}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,b);}
}
