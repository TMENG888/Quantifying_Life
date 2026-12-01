package com.insight.quantlife.tests;
import android.app.*;import android.os.*;import android.graphics.*;import org.json.*;
/** Samples actual screen pixels during modal entry, not just the final CSS state. */
public final class ChatDrawerAppearanceTest extends DocumentEditorTest{
 String original="",temporary="";int minimum=255;
 int brightness()throws Exception{int[] at=new int[2];runOnMainSync(()->h.web.getLocationOnScreen(at));Bitmap b=getUiAutomation().takeScreenshot();if(b==null)throw new Exception("Screenshot unavailable");int x=at[0]+h.web.getWidth()-12,y=at[1]+Math.round(110*getTargetContext().getResources().getDisplayMetrics().density),sum=0,n=0;for(int dx=-2;dx<=2;dx++)for(int dy=-2;dy<=2;dy++){int c=b.getPixel(x+dx,y+dy);sum+=(Color.red(c)+Color.green(c)+Color.blue(c))/3;n++;}b.recycle();return sum/n;}
 void sample(String action)throws Exception{int min=255;for(int i=0;i<8;i++){min=Math.min(min,brightness());Thread.sleep(30);}minimum=Math.min(minimum,min);Bundle b=new Bundle();b.putString("stream",action+" right-side minimum brightness="+min+"\n");sendStatus(0,b);if(!phase.equals("probe"))check(min>=190,action+" keeps chat background light throughout animation");}
 void checks()throws Exception{
  h=new MainHost(this);h.open();original=((JSONObject)h.call("init",new JSONObject())).getJSONObject("chatSession").getString("id");temporary=((JSONObject)h.call("newChat",new JSONObject())).getJSONObject("session").getString("id");h.js("window.__appearanceReload=1;location.reload()");until("!window.__appearanceReload&&!!document.querySelector('.today-workspace')");h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{}");click("[data-page=chat]");until("!!document.querySelector('#chat-input')");
  check(brightness()>=190,"Baseline chat uses a light background");
  for(int i=0;i<3;i++){h.js("document.querySelector('[data-action=chat-history]').click()");sample("Menu open "+i);h.js("document.querySelector('#chat-history-close').click()");sample("Menu close "+i);}
  if(!phase.equals("probe")){check(h.js("getComputedStyle(document.querySelector('.chat-history-scrim')).backgroundColor==='rgba(0, 0, 0, 0)'&&getComputedStyle(document.querySelector('#chat-history-drawer'),'::backdrop').backgroundColor==='rgba(0, 0, 0, 0)'").equals("true"),"Both click-catcher and native modal backdrop are transparent");}
  h.js("document.querySelector('[data-action=chat-history]').click()");Thread.sleep(500);h.screenshot("chat-history-no-dim.png");
 }
 @Override public void onStart(){Bundle b=new Bundle();boolean ok=false;try{checks();ok=true;b.putString("stream","PASS ChatDrawerAppearanceTest "+phase+": "+passed+" checks; minimumBrightness="+minimum+"\n");}catch(Throwable e){b.putString("stream","FAIL ChatDrawerAppearanceTest after "+passed+": "+android.util.Log.getStackTraceString(e));}finally{try{if(h!=null){if(!temporary.isEmpty())h.call("deleteChat",new JSONObject().put("sessionId",temporary));if(!original.isEmpty())h.call("getChat",new JSONObject().put("sessionId",original));runOnMainSync(()->h.activity.finish());}}catch(Exception ignored){}}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,b);}
}
