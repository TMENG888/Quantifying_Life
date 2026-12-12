package com.insight.quantlife.tests;

import android.app.*;import android.os.*;import android.content.pm.ActivityInfo;import android.webkit.WebView;
import org.json.*;import java.io.*;import java.lang.reflect.*;

/** System-wide visual and interaction checks on an isolated emulator, no model calls. */
public final class UiSystemTest extends DocumentEditorTest {
 final String prefix="ui-system-qa-";int originalWidth,orientation;boolean baseline;
 void offline()throws Exception{h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{}");}
 void capture(String name)throws Exception{
  Thread.sleep(400);String file=(baseline?"before-":"after-")+name+".png";
  try(ParcelFileDescriptor fd=getUiAutomation().executeShellCommand("screencap -p /sdcard/Download/"+file);InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){while(in.read()!=-1){}}
 }
 void layout(String where)throws Exception{
  if(baseline)return;
  String fits=h.js("window.__layoutSnapshot={viewport:innerWidth,root:document.documentElement.scrollWidth,body:document.body.scrollWidth,nodes:[...document.querySelectorAll('body *')].filter(n=>{const r=n.getBoundingClientRect();return r.width&&r.height&&r.right>innerWidth+1}).map(n=>{const r=n.getBoundingClientRect(),s=getComputedStyle(n);return {tag:n.tagName,id:n.id,cls:n.className,x:r.x,w:r.width,min:s.minWidth,flex:s.flex,transform:s.transform,sw:n.scrollWidth}}).slice(0,35)};__layoutSnapshot.root<=innerWidth+1&&__layoutSnapshot.body<=innerWidth+1");
  if(!fits.equals("true")){Bundle diagnostic=new Bundle();diagnostic.putString("stream",where+" LAYOUT "+h.js("JSON.stringify(__layoutSnapshot)")+"\n");sendStatus(0,diagnostic);}
  check(fits.equals("true"),where+": no horizontal page overflow");
  check(h.js("[...document.querySelectorAll('.bottom-nav button')].every(b=>{const r=b.getBoundingClientRect();return r.width>=48&&r.height>=48})").equals("true"),where+": navigation keeps Android touch targets");
 }
 void contrast(String selector,String label)throws Exception{
  if(baseline)return;
  String expression="(()=>{const n=document.querySelector("+JSONObject.quote(selector)+");if(!n)return false;const rgb=v=>v.match(/[\\d.]+/g).slice(0,3).map(Number),lum=a=>a.map(x=>{x/=255;return x<=.04045?x/12.92:((x+.055)/1.055)**2.4}).reduce((s,x,i)=>s+x*[.2126,.7152,.0722][i],0);let p=n,bg;while(p){const s=getComputedStyle(p).backgroundColor;if(s!=='transparent'&&s!=='rgba(0, 0, 0, 0)'){bg=rgb(s);break}p=p.parentElement;}const a=lum(rgb(getComputedStyle(n).color)),b=lum(bg||[255,255,255]);return (Math.max(a,b)+.05)/(Math.min(a,b)+.05)>=4.5})()";
  check(h.js(expression).equals("true"),label+": rendered text contrast at least 4.5 to 1");
 }
 void width(int css)throws Exception{runOnMainSync(()->{android.view.ViewGroup.LayoutParams p=h.web.getLayoutParams();p.width=css==0?originalWidth:Math.round(css*getTargetContext().getResources().getDisplayMetrics().density);h.web.setLayoutParams(p);});Thread.sleep(400);}
 void rotate(int value)throws Exception{
  ActivityMonitor monitor=addMonitor("com.insight.quantlife.MainActivity",null,false);runOnMainSync(()->h.activity.setRequestedOrientation(value));Activity next=waitForMonitorWithTimeout(monitor,3500);removeMonitor(monitor);
  if(next!=null){h.activity=next;Field f=next.getClass().getDeclaredField("web");f.setAccessible(true);h.web=(WebView)f.get(next);h.execute=next.getClass().getDeclaredMethod("execute",String.class,JSONObject.class);h.execute.setAccessible(true);}
  until("!!document.querySelector('.today-workspace')&&[...document.styleSheets].some(s=>s.href?.endsWith('/ui-system.css'))");offline();
 }
 void seed()throws Exception{
  String today=new JSONArray("["+h.js("LifeDomain.localDate()")+"]").getString(0);
  String[][] rows={{"learning","从零理解 Agent：模型如何调用工具","学习的关键，是理解模型、工具和反馈之间的关系。\n\n先用一个小任务跑通流程，再增加复杂度。"},{"idea","让记录自然融入每天的生活","减少操作步骤，把注意力留给内容。"},{"creation","工具调用：让模型从回答走向行动",""}};
  for(String[] row:rows){String note=row[2];if(row[0].equals("creation")){StringBuilder text=new StringBuilder();for(int j=0;j<16;j++)text.append("工具调用把语言模型和实际操作连接起来。模型根据任务选择合适的工具，由执行环境处理请求，再将结果交给模型继续判断。这是用于核验阅读排版与进度的合成测试文章。\n\n");note=text.toString()+"末段校验：正文必须从原始记录完整加载，不能只显示列表摘要。";}
   JSONObject record=new JSONObject().put("id",prefix+row[0]).put("type",row[0].equals("creation")?"learning":row[0]).put("recordCollection",row[0].equals("creation")?"learning":"notes").put("title",row[1]).put("note",note).put("date",today).put("occurredAt",today+"T10:30:00").put("tags",new JSONArray()).put("durationMinutes",0);
   if(row[0].equals("learning"))record.put("platform","本地学习").put("contentType","article");
   if(row[0].equals("creation"))record.put("platform","合成文章").put("contentType","article").put("source","article-import");
   h.call("saveRecord",new JSONObject().put("record",record));
  }
  h.js("window.__uiReload=1;location.reload()");until("!window.__uiReload&&!!document.querySelector('.today-workspace')");offline();
 }
 void findRecord(String id,String title)throws Exception{
  until("!!document.querySelector('#learning-search')");h.js("document.querySelector('#learning-search').value="+JSONObject.quote(title)+";document.querySelector('#learning-search').dispatchEvent(new Event('input'))");
  until("!!document.querySelector('[data-record=\""+id+"\"]')");
 }
 void checks()throws Exception{
  baseline=phase.equals("before");h=new MainHost(this);h.open();offline();originalWidth=h.web.getLayoutParams().width;orientation=h.activity.getRequestedOrientation();seed();
  if(!baseline){until("[...document.styleSheets].some(s=>s.href?.endsWith('/ui-system.css'))");check(true,"Installed APK loads new shared UI system");}
  layout("Home");contrast(".today-heading time","Home metadata");contrast(".home-ai-entry strong","Main recording action");capture("home");
  click("[data-goal-entry]");until("!!document.querySelector('.goal-page')");layout("Tasks");capture("tasks");click("[data-page=today]");
  click("[data-page=records]");click("[data-record-tab=notes]");findRecord(prefix+"learning","从零理解 Agent：模型如何调用工具");layout("Notes");contrast(".record-main strong","Record title");capture("records");
  if(!baseline){check(h.js("[...document.querySelectorAll('[data-record-tab]')].every(b=>{const r=b.getBoundingClientRect();return r.width>=48&&r.height>=48})").equals("true"),"Five record categories have readable Android touch targets");check(h.js("!document.querySelector('[data-record-tab=creation]')&&!document.querySelector('[data-record=\""+prefix+"creation\"]')").equals("true"),"Notes exclude the learning collection and retired creation navigation");}
  click("[data-record-tab=learning]");findRecord(prefix+"creation","工具调用：让模型从回答走向行动");layout("Learning materials");contrast(".record-main strong","Learning article title");capture("learning");
  if(!baseline)check(h.js("!document.querySelector('[data-record=\""+prefix+"learning\"]')").equals("true"),"Imported learning materials are separate from personal notes");
  click("[data-record=\""+prefix+"creation\"]");until("!!document.querySelector('#doc-flow')&&!!document.querySelector('#doc-page')");Thread.sleep(600);capture("reader");
  if(!baseline){check(h.js("document.querySelector('#doc-flow').textContent.includes('末段校验')").equals("true"),"Lazy opening hydrates the original tail beyond the list summary");int total=Integer.parseInt(h.js("+document.querySelector('#doc-page').textContent.split('/')[1]"));check(total>1,"Redesign keeps paginated long-form reader");click("#doc-next");String page=h.js("document.querySelector('#doc-page').textContent");close();click("[data-record=\""+prefix+"creation\"]");until("!!document.querySelector('#doc-flow')");Thread.sleep(400);check(h.js("document.querySelector('#doc-page').textContent").equals(page),"Redesign preserves article reading resume position");}
  close();
  if(!baseline){
   width(375);layout("375px learning");click("[data-record-tab=notes]");layout("375px notes");
   check(h.js("document.querySelector('#collection-filters').hidden").equals("true"),"Filters start collapsed on a fresh collection");
   check(h.js("['#collection-filter-toggle','[data-action=add-notes]'].every(s=>{const b=document.querySelector(s),r=b.getBoundingClientRect();return b.getAttribute('aria-label')&&r.width>=48&&r.height>=48&&getComputedStyle(b,'::before').webkitMaskImage.startsWith('url(')})").equals("true"),"Record toolbar renders named icons with full-size touch targets");
   click("#collection-filter-toggle");
   check(h.js("(()=>{const a=[...document.querySelectorAll('.chip-row>[data-type]')].map(n=>n.getBoundingClientRect());return a.length===5&&a.every(r=>r.width>=48&&r.height>=48&&Math.abs(r.top-a[0].top)<1)})()").equals("true"),"Five content filters fit one row with 48px touch targets");capture("notes-narrow");
   click("[data-type=article]");click("#collection-filter-toggle");
   check(h.js("document.querySelector('#collection-filters').hidden&&document.querySelector('.collection-applied').textContent.includes('文章')").equals("true"),"Collapsed filters preserve the selected condition");
   click("#collection-reset");check(h.js("!document.querySelector('.collection-applied')").equals("true"),"Clear restores the full collection");
   h.js("window.__edgeSamples=[];window.__edgeActive=true;(function sample(){__edgeSamples.push({width:innerWidth,root:document.documentElement.scrollWidth,body:document.body.scrollWidth});if(__edgeActive)requestAnimationFrame(sample)})()");
   for(int turn=0;turn<6;turn++){click(turn%2==0?"[data-record-tab=learning]":"[data-record-tab=notes]");Thread.sleep(turn<4?30:280);}
   h.js("__edgeActive=false");check(h.js("__edgeSamples.length>12&&__edgeSamples.every(s=>s.root<=s.width+1&&s.body<=s.width+1)").equals("true"),"Every sampled frame during normal and interrupted transitions stays within viewport");
   runOnMainSync(()->h.web.getSettings().setTextZoom(180));Thread.sleep(400);layout("180 percent text");
   check(h.js("[...document.querySelectorAll('[data-record-tab]')].every(n=>n.scrollWidth<=n.clientWidth+1)").equals("true"),"Record category labels remain contained with enlarged text");capture("large-text");
   runOnMainSync(()->h.web.getSettings().setTextZoom(100));width(0);
   rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);click("[data-page=records]");layout("Landscape records");capture("landscape");rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
   click("[data-page=records]");click("[data-record-tab=work]");until("!!document.querySelector('.work-collection')");layout("Work calendar");capture("work");
   click("[data-record-tab=thoughts]");until("!!document.querySelector('#thought-search')");layout("Essays");
   click(".bottom-nav [data-page=today]");click(".home-trip");until("!!document.querySelector('#track-date')");layout("Tracks");capture("tracks");
  }
  click("[data-page=chat]");until("!!document.querySelector('#chat-input')");layout("Chat");capture("chat");
  if(!baseline)check(h.js("!!document.querySelector('#chat-input')&&document.querySelector('.composer').getBoundingClientRect().bottom<=innerHeight").equals("true"),"Composer remains visible above bottom navigation");
  if(!baseline){try(InputStream in=getContext().getAssets().open("wiki-cooperative-ui-fixture.js");ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);h.js(out.toString("UTF-8"));}h.js("WikiJobUI.accept(__cooperativeStatus);WikiJobUI.showHome()");until("document.querySelectorAll('[data-wiki-page]').length>=24");layout("Knowledge progress");capture("wiki-progress");h.js("window.appBack()");}
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Disposable emulator only");checks();ok=true;out.putString("stream","PASS UiSystemTest "+phase+": "+passed+" checks\n");}catch(Throwable error){try{capture("failure");}catch(Exception ignored){}out.putString("stream","FAIL UiSystemTest after "+passed+": "+android.util.Log.getStackTraceString(error));}finally{try{if(h!=null){runOnMainSync(()->h.web.getSettings().setTextZoom(100));width(0);for(String type:new String[]{"learning","idea","creation"})h.call("deleteRecord",new JSONObject().put("id",prefix+type));runOnMainSync(()->h.activity.finish());}}catch(Exception ignored){}}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
