package com.insight.quantlife.tests;
import org.json.*;

/** Touch the production WebView while an imported article covers the chat page. */
public final class ReaderDrawerIsolationTest extends ChatViewportDrawerTest {
 @Override void checks()throws Exception{
  h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{}");
  click("[data-page=chat]");until("!!document.querySelector('.chat-surface')");
  String id="reader-drawer-"+System.nanoTime();StringBuilder note=new StringBuilder();
  for(int i=0;i<60;i++)note.append("## 文章段落 ").append(i).append("\n\n这是导入文章的测试正文，阅读时左右滑动仅用于翻页，不应打开底层聊天历史。\n\n");
  JSONObject record=(JSONObject)h.call("saveRecord",new JSONObject().put("record",new JSONObject().put("id",id).put("type","learning").put("recordCollection","learning").put("date","2026-11-25").put("title","导入文章手势隔离").put("note",note.toString()).put("sourceUrl","https://mp.weixin.qq.com/s/3LgEeiinEwSn4YGVMIa90w")));
  try{
   h.js("document.querySelector('#chat-input').value='保留聊天草稿';document.querySelector('#chat-input').dispatchEvent(new Event('input'));window.__readerChatInput=document.querySelector('#chat-input');RecordEditor.open("+record+",null,'learning',true)");
   until("!!document.querySelector('#doc-flow')&&!document.querySelector('#doc-next').disabled");Thread.sleep(400);
   check(h.js("document.body.classList.contains('chat-mode')&&document.querySelector('#editor').open").equals("true"),"Article overlays the mounted AI chat, matching assistant import entry");
   float y=(float)new JSONArray(h.js("(()=>{const r=document.querySelector('#doc-viewport').getBoundingClientRect();return [r.top+120]})()")).getDouble(0);
   for(int i=0;i<3;i++){
    drag(35,y,290,y,true);
    check(h.js("!document.querySelector('#chat-history-drawer').open&&document.querySelector('#editor').open").equals("true"),"Reader right swipe never opens history, attempt "+i);
   }
   click("#doc-next");check(h.js("document.querySelector('#doc-page').textContent.startsWith('2 /')").equals("true"),"Reader next page still works");
   drag(35,y,290,y,true);check(h.js("document.querySelector('#doc-page').textContent.startsWith('1 /')&&!document.querySelector('#chat-history-drawer').open").equals("true"),"Right swipe turns back a page without opening history");
   click("#doc-mode");drag(35,120,290,120,true);
   check(h.js("!document.querySelector('#chat-history-drawer').open&&!document.querySelector('#doc-edit-scroll').hidden").equals("true"),"Editor header gesture does not reach chat history");
   close();until("!RecordEditor.active()");
   check(h.js("document.querySelector('#chat-input')===__readerChatInput&&__readerChatInput.value==='保留聊天草稿'").equals("true"),"Returning preserves chat input and draft");
   y=pointY();drag(35,y,290,y,true);
   check(h.js("document.querySelector('#chat-history-drawer').open").equals("true")&&progress()>.99,"Chat history right swipe resumes after reader closes");
   drag(290,y,35,y,true);until("!document.querySelector('#chat-history-drawer').open");
   click("[data-action=chat-history]");until("Number(document.querySelector('#chat-history-drawer').dataset.drawerProgress)>.999");
   check(h.js("document.querySelector('#chat-history-drawer').open").equals("true"),"History toolbar button remains functional");
   click("#chat-history-close");until("!document.querySelector('#chat-history-drawer').open");
   h.screenshot("reader-drawer-isolation.png");
  }finally{h.call("clearDocumentDraft",new JSONObject().put("id",id));h.call("deleteRecord",new JSONObject().put("id",id));}
 }
}
