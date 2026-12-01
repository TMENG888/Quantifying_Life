package com.insight.quantlife.tests;
import android.app.*;import android.os.*;import org.json.*;

/** Deterministic 403 response, real native browser launch and capture return path. */
public final class ArticleBrowserFallbackTest extends DocumentEditorTest {
 String url="https://www.zhihu.com/question/2043326626511984631/answer/2077362897768936397";
 Activity browser;ActivityMonitor monitor;
 void openBrowser()throws Exception{browser=waitForMonitorWithTimeout(monitor,6000);check(browser!=null,"HTTP restriction launches the native original-page reader automatically");}
 void leave(boolean captured)throws Exception{runOnMainSync(()->{if(captured)browser.setResult(Activity.RESULT_OK);browser.finish();});browser=null;Thread.sleep(400);monitor=addMonitor("com.insight.quantlife.ArticleReaderActivity",null,false);}
 void checks()throws Exception{
  h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{}");
  monitor=addMonitor("com.insight.quantlife.ArticleReaderActivity",null,false);
  String html="<html><head><meta property='og:title' content='测试知乎回答'></head><body><div class='RichText ztext'><p>这是用于验证原文读取回调的合成回答。只有用户明确确认导入后才能创建记录，自动打开原文并不自动保存。内容应完整展示在导入预览中。</p></div></body></html>";
  h.js("window.__fallbackNative=LifeNative;window.__fallbackCalls=[];window.__failure='网站限制直接读取（HTTP 403），请打开原文';window.__failureDelay=20;window.__captureHtml="+JSONObject.quote(html)+";LifeNative={call:(action,payload,id)=>{__fallbackCalls.push(action);const p=JSON.parse(payload);if(action==='articleRead'){const error=__failure;setTimeout(()=>nativeReply({id,error}),__failureDelay);return;}if(action==='articleCapture'){nativeReply({id,data:{url:"+JSONObject.quote(url)+",html:__captureHtml}});return;}__fallbackNative.call(action,payload,id);}}");
  h.js("ArticleImportUI.open("+JSONObject.quote(url)+")");openBrowser();
  check(browser.getIntent().getStringExtra("url").equals(url),"Fallback opens exactly the requested answer URL");leave(false);
  check(h.js("__fallbackCalls.filter(x=>x==='articleOpen').length===1&&!!document.querySelector('#article-browser')").equals("true"),"Cancel returns to retry controls without a browser loop");
  click("#article-browser");openBrowser();leave(true);until("!!document.querySelector('#article-save')");
  check(h.js("document.querySelector('.feishu-title').textContent==='测试知乎回答'&&!__fallbackCalls.includes('articleCommit')").equals("true"),"Browser capture returns to preview without saving automatically");
  h.js("ArticleImportUI.close();__failure='测试断网：连接超时';__fallbackCalls=[];ArticleImportUI.open("+JSONObject.quote(url)+")");until("!!document.querySelector('#article-read')");
  check(h.js("!__fallbackCalls.includes('articleOpen')").equals("true"),"Network timeout stays on retry instead of opening browser");
  h.js("__failure='HTTP 403';__fallbackCalls=[];ArticleImportUI.open('https://example.org/article')");until("!!document.querySelector('#article-read')");
  check(h.js("!__fallbackCalls.includes('articleOpen')").equals("true"),"Automatic fallback is scoped to Zhihu");
  h.js("__failureDelay=300;__fallbackCalls=[];ArticleImportUI.open("+JSONObject.quote(url)+");ArticleImportUI.close()");Thread.sleep(600);
  check(h.js("!__fallbackCalls.includes('articleOpen')&&!document.querySelector('#article-dialog').open").equals("true"),"Cancelled import ignores late 403 without reopening UI");
  h.js("__failureDelay=20;__failure='HTTP 401';__fallbackCalls=[];ArticleImportUI.open("+JSONObject.quote(url)+")");openBrowser();leave(false);
  h.js("__captureHtml='<title>安全验证</title><p>请登录</p>';ArticleImportUI.capture()");until("!!document.querySelector('#article-read')");
  check(h.js("__fallbackCalls.filter(x=>x==='articleOpen').length===1&&!__fallbackCalls.includes('articleCommit')").equals("true"),"Verification page cannot be saved or cause an automatic reopening loop");
 }
 @Override public void onStart(){Bundle b=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");checks();ok=true;b.putString("stream","PASS ArticleBrowserFallbackTest: "+passed+" checks\n");}catch(Throwable ex){b.putString("stream","FAIL after "+passed+": "+android.util.Log.getStackTraceString(ex));}finally{if(browser!=null)runOnMainSync(()->browser.finish());if(monitor!=null)removeMonitor(monitor);if(h!=null)runOnMainSync(()->h.activity.finish());}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,b);}
}
