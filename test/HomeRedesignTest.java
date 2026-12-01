package com.insight.quantlife.tests;
import android.app.*;import android.os.*;import android.view.accessibility.AccessibilityNodeInfo;import org.json.*;import java.util.*;
/** Home interactions on a disposable emulator; never calls a model or alters non-fixture records. */
public final class HomeRedesignTest extends DocumentEditorTest{
 final List<String> ids=new ArrayList<>();String prefix="home-redesign-";int width;
 void reload()throws Exception{h.js("window.__homeReload=1;location.reload()");until("!window.__homeReload&&!!document.querySelector('.today-workspace')");h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};window.__homePage=HomeUI.page;HomeUI.page=p=>__homePage({...p,records:p.records.filter(r=>r.id.startsWith('home-redesign-')||r.type==='work'&&r.date===LifeDomain.localDate())})");click("[data-page=records]");click("[data-page=today]");}
 void date(String d)throws Exception{h.js("document.querySelector('#today-date').value="+JSONObject.quote(d)+";document.querySelector('#today-date').dispatchEvent(new Event('change'))");Thread.sleep(200);}
 void layout(String stage)throws Exception{
  check(h.js("document.documentElement.scrollWidth<=innerWidth+1&&document.body.scrollWidth<=innerWidth+1").equals("true"),stage+" has no horizontal overflow");
  check(h.js("[...document.querySelectorAll('.home-ai-entry,.home-shortcuts button,.home-tools>button,.home-date-picker')].every(n=>n.getBoundingClientRect().height>=48)").equals("true"),stage+" touch targets are at least 48 CSS pixels high");
 }
 void checks()throws Exception{
  h=new MainHost(this);h.open();reload();String today=new JSONArray("["+h.js("LifeDomain.localDate()")+"]").getString(0);
  date("2020-01-02");check(h.js("!!document.querySelector('.home-empty')&&document.querySelector('.home-record-count').textContent==='0 条'").equals("true"),"Empty historical day gives an accurate count and writing action");layout("Empty day");h.screenshot("home-empty.png");
  click("#home-back-today");check(h.js("document.querySelector('#today-date').value===LifeDomain.localDate()").equals("true"),"Return to today resets only the record filter");
  for(int i=0;i<3;i++){
   JSONObject r=new JSONObject().put("id",prefix+i).put("type",i==2?"idea":"learning").put("date",today).put("title",i==0?"大疆 Pocket 3 的智能体调参思路":i==1?"把阅读变成可实践的知识":"一次产品体验带来的想法").put("note",i==0?"## 记录要点\n\n**智能体**应从真实需求出发，先解决清晰的拍摄任务，再考虑参数自动化。":i==1?"用自己的话复述知识，并补充一个实际案例。下一步是在项目中验证。":"减少操作步骤，让用户先完成眼前的事情。").put("occurredAt",today+"T"+(i==0?"16:27":i==1?"14:20":"10:05")+":00").put("tags",new JSONArray().put("首页不显示的标签")).put("createdAt",System.currentTimeMillis());
   if(i<2)r.put("platform",i==0?"飞书":"微信公众号").put("contentType","article");h.call("saveRecord",new JSONObject().put("record",r));ids.add(r.getString("id"));
  }
  reload();check(h.js("document.querySelectorAll('.home-record').length>=3").equals("true"),"Learning and essay records use the same daily list");
  check(h.js("!document.querySelector('.home-record-items').innerText.match(/首页不显示的标签|##|\\*\\*/)").equals("true"),"Home previews omit formatting marks and tags without editing records");
  check(record(prefix+0).getJSONArray("tags").length()==1&&record(prefix+0).getString("note").contains("**智能体**"),"Original formatted text and tags are retained");layout("Daily journal");h.screenshot("home-redesigned.png");
  h.tap("#today-date",false);Thread.sleep(400);AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();List<AccessibilityNodeInfo> cancel=root==null?Collections.emptyList():root.findAccessibilityNodeInfosByViewId("android:id/button2");check(!cancel.isEmpty(),"Compact date control opens native Android date picker");cancel.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK);Thread.sleep(200);
  click("[data-record='"+prefix+"0']");until("!!document.querySelector('#doc-read')");check(h.js("document.querySelector('#doc-title').value.includes('Pocket')").equals("true"),"Daily record still opens complete reader");close();
  click("[data-action=add-learning]");until("!!document.querySelector('#doc-body')");check(h.js("RecordEditor.active()").equals("true"),"Learning shortcut opens existing editor");close();
  click("[data-goal-entry]");until("!!document.querySelector('.goal-page')");check(true,"Task entry opens existing task page");click("[data-page=today]");
  click("[data-go=meditation]");until("!!document.querySelector('#meditation-root')");check(true,"Meditation entry opens existing controls");click("[data-page=today]");
  h.js("MeditationUI.accept({active:{id:'home-ui-only',state:'running',durationMs:123000},sessions:[]})");click("[data-page=records]");click("[data-page=today]");check(h.js("document.querySelector('#meditation-entry-status').textContent==='进行中'&&document.querySelector('#meditation-entry-value').textContent.includes('02:')").equals("true"),"Grouped meditation row retains live timer state");h.screenshot("home-active-meditation.png");h.js("MeditationUI.refresh()");
  width=h.web.getLayoutParams().width;runOnMainSync(()->{android.view.ViewGroup.LayoutParams p=h.web.getLayoutParams();p.width=Math.round(320*getTargetContext().getResources().getDisplayMetrics().density);h.web.setLayoutParams(p);});Thread.sleep(300);layout("320 CSS pixel viewport");
  runOnMainSync(()->{android.view.ViewGroup.LayoutParams p=h.web.getLayoutParams();p.width=width;h.web.setLayoutParams(p);h.web.getSettings().setTextZoom(180);});Thread.sleep(400);layout("180 percent text");
  check(h.js("[...document.querySelectorAll('.home-shortcuts button>span:last-child')].every(n=>{const r=document.createRange();r.selectNodeContents(n);return r.getClientRects().length===1&&n.getBoundingClientRect().right<=n.parentElement.getBoundingClientRect().right})").equals("true"),"Large text shortcut labels remain whole words within their controls");
  h.screenshot("home-large-text.png");runOnMainSync(()->h.web.getSettings().setTextZoom(100));Thread.sleep(200);
  click("[data-go=chat]");until("!!document.querySelector('#chat-input')");check(true,"Primary capture opens chat without sending content");
 }
 @Override public void onStart(){Bundle b=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Disposable emulator required");checks();ok=true;b.putString("stream","PASS HomeRedesignTest: "+passed+" checks\n");}catch(Throwable e){try{h.screenshot("home-failure.png");}catch(Exception ignored){}b.putString("stream","FAIL HomeRedesignTest after "+passed+": "+android.util.Log.getStackTraceString(e));}finally{try{if(h!=null){runOnMainSync(()->h.web.getSettings().setTextZoom(100));for(String id:ids){h.call("deleteRecord",new JSONObject().put("id",id));h.call("clearDocumentDraft",new JSONObject().put("id",id));}runOnMainSync(()->h.activity.finish());}}catch(Exception ignored){}}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,b);}
}
