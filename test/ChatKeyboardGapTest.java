package com.insight.quantlife.tests;
import android.app.*;import android.os.*;import android.content.*;import android.graphics.Rect;import android.view.*;import android.view.inputmethod.InputMethodManager;import org.json.*;
/** Native and CSS geometry must agree across real IME transitions. No model calls. */
public final class ChatKeyboardGapTest extends DocumentEditorTest {
 String original="",temporary="";
 void resizedHost()throws Exception{
  View frame=(View)h.web.getParent();int[] oldHeight={0},oldPadding={0};
  runOnMainSync(()->{android.view.ViewGroup.LayoutParams p=frame.getLayoutParams();oldHeight[0]=p.height;oldPadding[0]=frame.getPaddingBottom();Rect visible=new Rect();frame.getWindowVisibleDisplayFrame(visible);int[] xy=new int[2];frame.getLocationOnScreen(xy);p.height=h.physicalBottom()-xy[1];frame.setLayoutParams(p);});
  try{Thread.sleep(900);h.screenshot("chat-resized-host-"+(phase.equals("oem")?"before":"after")+".png");geometry("system already resized host");}
  finally{runOnMainSync(()->{android.view.ViewGroup.LayoutParams p=frame.getLayoutParams();p.height=oldHeight[0];frame.setLayoutParams(p);frame.setPadding(frame.getPaddingLeft(),frame.getPaddingTop(),frame.getPaddingRight(),oldPadding[0]);});Thread.sleep(700);}
 }
 void geometry(String stage)throws Exception{
  JSONObject css=new JSONObject(h.js("(()=>{const rect=s=>{const r=document.querySelector(s).getBoundingClientRect();return {top:r.top,bottom:r.bottom,height:r.height}};return {inner:innerHeight,visible:visualViewport.height,offset:visualViewport.offsetTop,scroll:scrollY,app:rect('.app'),toolbar:rect('.chat-toolbar'),composer:rect('.composer'),keyboard:document.body.classList.contains('chat-keyboard'),height:getComputedStyle(document.body).getPropertyValue('--chat-visible-height')}})()"));
  JSONObject nativeBox=new JSONObject();runOnMainSync(()->{try{int[] xy=new int[2];h.web.getLocationOnScreen(xy);Rect visible=new Rect();h.web.getWindowVisibleDisplayFrame(visible);View parent=(View)h.web.getParent();WindowInsets wi=h.web.getRootWindowInsets();nativeBox.put("top",xy[1]).put("height",h.web.getHeight()).put("scroll",h.web.getScrollY()).put("paddingBottom",parent.getPaddingBottom()).put("visibleBottom",visible.bottom).put("physicalBottom",h.physicalBottom()).put("ime",wi!=null&&wi.isVisible(WindowInsets.Type.ime())).put("imeBottom",wi==null?0:wi.getInsets(WindowInsets.Type.ime()).bottom); }catch(Exception e){throw new RuntimeException(e);}});
  Bundle b=new Bundle();b.putString("stream",stage+" CSS "+css+" native "+nativeBox+"\n");sendStatus(0,b);if(phase.equals("probe"))return;
  double scale=h.web.getWidth()/Double.parseDouble(h.js("innerWidth")),bottom=css.getJSONObject("composer").getDouble("bottom");
  check(css.getInt("scroll")==0&&nativeBox.getInt("scroll")==0,stage+": no page pan");
  check(Math.abs(css.getJSONObject("toolbar").getDouble("top"))<2,stage+": toolbar stays visible");
  if(nativeBox.getBoolean("ime")){
   double gap=nativeBox.getInt("physicalBottom")-nativeBox.getInt("top")-bottom*scale;
   check(gap>=-3&&gap<20*scale,stage+": composer against physical keyboard (gap px="+gap+")");
   check(css.getBoolean("keyboard"),stage+": navigation hidden with keyboard");
  }else check(!css.getBoolean("keyboard")&&Math.abs(css.getJSONObject("app").getDouble("height")-css.getInt("inner"))<2,stage+": full layout restored");
 }
 void show()throws Exception{
  h.js("document.activeElement?.blur()");Thread.sleep(300);
  JSONArray point=new JSONArray(h.js("(()=>{const r=document.querySelector('#chat-input').getBoundingClientRect();return [(r.left+r.right)/2,(r.top+r.bottom)/2,innerWidth]})()"));
  int[] origin=new int[2];runOnMainSync(()->h.web.getLocationOnScreen(origin));float scale=h.web.getWidth()/(float)point.getDouble(2),x=origin[0]+(float)point.getDouble(0)*scale,y=origin[1]+(float)point.getDouble(1)*scale;long t=SystemClock.uptimeMillis();
  MotionEvent down=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,x,y,0);down.setSource(InputDevice.SOURCE_TOUCHSCREEN);sendPointerSync(down);down.recycle();Thread.sleep(60);MotionEvent up=MotionEvent.obtain(t,SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,x,y,0);up.setSource(InputDevice.SOURCE_TOUCHSCREEN);sendPointerSync(up);up.recycle();
  runOnMainSync(()->{h.web.requestFocus();InputMethodManager ime=(InputMethodManager)h.activity.getSystemService(Context.INPUT_METHOD_SERVICE);ime.restartInput(h.web);ime.showSoftInput(h.web,InputMethodManager.SHOW_FORCED);});
  until("document.body.classList.contains('chat-keyboard')");h.js("document.querySelector('#chat-input').focus({preventScroll:true})");Thread.sleep(500);check(h.js("innerHeight<600&&document.activeElement.id==='chat-input'").equals("true"),"Real keyboard has resized content and input is focused");
 }
 void hide()throws Exception{runOnMainSync(()->((InputMethodManager)h.activity.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(h.web.getWindowToken(),0));Thread.sleep(800);}
 void checks()throws Exception{
  h=new MainHost(this);h.open();original=((JSONObject)h.call("init",new JSONObject())).getJSONObject("chatSession").getString("id");temporary=((JSONObject)h.call("newChat",new JSONObject())).getJSONObject("session").getString("id");
  h.js("window.__qaReload=1;location.reload()");until("!window.__qaReload&&!!document.querySelector('.today-workspace')");h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{}");click("[data-page=chat]");Thread.sleep(400);geometry("initial");
  if(phase.equals("oem")){show();resizedHost();return;}
  for(int i=0;i<4;i++){show();geometry("open "+i);if(i==0)stale();h.js("window.__input=document.querySelector('#chat-input');__input.value='保留中文草稿第"+i+"次';__input.dispatchEvent(new Event('input'))");
   h.js("nativeEvent('attachment',{kind:'text',name:'合成测试.txt',text:'界面验证'})");Thread.sleep(300);geometry("attachment "+i);check(h.js("document.querySelector('#chat-input')===__input&&document.activeElement===__input").equals("true"),"Refresh keeps live input and focus "+i);
   h.js("document.querySelector('[data-action=remove-attachment]').click()");Thread.sleep(300);hide();geometry("closed "+i);if(phase.equals("probe"))return;
  }
  show();runOnMainSync(()->{Intent home=new Intent(Intent.ACTION_MAIN);home.addCategory(Intent.CATEGORY_HOME);home.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);h.activity.startActivity(home);});Thread.sleep(500);runOnMainSync(()->{Intent back=new Intent();back.setClassName(getTargetContext(),"com.insight.quantlife.MainActivity");back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);h.activity.startActivity(back);});Thread.sleep(1200);geometry("return from background");show();geometry("reopen after background");
  stale();resizedHost();hide();geometry("final closed");
 }
 void stale()throws Exception{
  // Inject an OEM visual-viewport lag while the actual system keyboard stays open.
  h.js("window.__vvHeight=Object.getOwnPropertyDescriptor(visualViewport,'height');Object.defineProperty(visualViewport,'height',{configurable:true,value:innerHeight-130});visualViewport.dispatchEvent(new Event('resize'))");Thread.sleep(250);geometry("stale visual viewport");h.screenshot(phase.equals("probe")?"chat-keyboard-gap-before.png":"chat-keyboard-gap-fixed.png");h.js("delete visualViewport.height;if(__vvHeight)Object.defineProperty(visualViewport,'height',__vvHeight);visualViewport.dispatchEvent(new Event('resize'))");
 }
 @Override public void onStart(){Bundle b=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");checks();ok=true;b.putString("stream","PASS ChatKeyboardGapTest "+phase+": "+passed+" checks\n");}catch(Throwable e){b.putString("stream","FAIL ChatKeyboardGapTest after "+passed+": "+android.util.Log.getStackTraceString(e));}finally{try{if(h!=null){hide();if(!temporary.isEmpty())h.call("deleteChat",new JSONObject().put("sessionId",temporary));if(!original.isEmpty())h.call("getChat",new JSONObject().put("sessionId",original));runOnMainSync(()->h.activity.finish());}}catch(Exception ignored){}}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,b);}
}
