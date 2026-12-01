package com.insight.quantlife.tests;
import android.app.*;import android.os.*;import org.json.*;
/** Emulator-only navigation regression: no imports, deletion or model calls. */
public final class ChatToolsMenuTest extends DocumentEditorTest {
 void menu()throws Exception{click("[data-action=chat-tools]");until("!!document.querySelector('.chat-tool-list')");}
 void closed()throws Exception{click("#close-editor");until("!document.querySelector('#editor').open");}
 void layout(int width,int height,int zoom)throws Exception{
  runOnMainSync(()->{android.view.ViewGroup.LayoutParams p=h.web.getLayoutParams();float d=getTargetContext().getResources().getDisplayMetrics().density;p.width=Math.round(width*d);p.height=Math.round(height*d);h.web.setLayoutParams(p);h.web.getSettings().setTextZoom(zoom);});Thread.sleep(250);
  check(h.js("(()=>{const list=document.querySelector('.chat-tool-list');return list.scrollWidth<=list.clientWidth+1&&[...list.querySelectorAll('button')].every(b=>b.getBoundingClientRect().height>=48)})()").equals("true"),"Menu fits "+width+"x"+height+" at "+zoom+" percent with usable touch targets");
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;try{
  if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");h=new MainHost(this);h.open();h.js("Object.defineProperty(document,'hidden',{configurable:true,get:()=>true});document.querySelector('[data-page=chat]').click()");until("!!document.querySelector('#chat-input')");
  h.js("window.__menuInput=document.querySelector('#chat-input');__menuInput.value='菜单关闭后保留的草稿';__menuInput.dispatchEvent(new Event('input'))");menu();
  check(h.js("document.querySelectorAll('.chat-tool-list button').length===5&&!document.querySelector('#chat-clear')&&!document.querySelector('#chat-meihua')&&!document.querySelector('.wiki-strip')&&!document.querySelector('.chat-privacy')&&!document.querySelector('#chat-wiki').textContent.includes('0')").equals("true"),"Menu contains only working destinations without duplicate actions or stale counts");h.screenshot("chat-tools-simple.png");
  layout(375,760,100);layout(320,640,180);layout(760,375,100);layout(393,800,100);
  click("#chat-article");until("!!document.querySelector('#article-dialog[open] #article-url')");check(h.js("!document.querySelector('#editor').open").equals("true"),"Article import opens after menu dismissal");click("#article-close");
  menu();click("#chat-feishu");until("!!document.querySelector('#feishu-dialog[open] #feishu-url')");check(true,"Feishu import stays reachable");click("#feishu-close");
  menu();click("#chat-wiki");until("!!document.querySelector('#wiki-home')");check(true,"Knowledge library stays reachable");closed();
  menu();click("#chat-record-tools");until("!!document.querySelector('#record-export')");Thread.sleep(250);check(h.js("document.querySelector('#editor').open&&!!document.querySelector('#record-import')").equals("true"),"Backup opens once and does not disappear after delayed menu dismissal");closed();
  menu();click("#chat-user-guide");until("!!document.querySelector('.user-guide')");Thread.sleep(250);check(h.js("document.querySelector('#editor').open").equals("true"),"Guide remains open after navigation");closed();
  check(h.js("__menuInput===document.querySelector('#chat-input')&&__menuInput.value==='菜单关闭后保留的草稿'").equals("true"),"All menu routes preserve chat composer and unsent text");
  click("[data-action=chat-history]");until("document.querySelector('#chat-history-drawer').open");check(h.js("!!document.querySelector('#drawer-manage')").equals("true"),"Session management remains reachable in history");ok=true;out.putString("stream","PASS ChatToolsMenuTest: "+passed+" checks\n");
 }catch(Throwable ex){try{if(h!=null)h.screenshot("chat-tools-failure.png");}catch(Exception ignored){}out.putString("stream","FAIL ChatToolsMenuTest after "+passed+": "+android.util.Log.getStackTraceString(ex));}finally{if(h!=null)runOnMainSync(()->h.activity.finish());}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
