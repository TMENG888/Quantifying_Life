package com.insight.quantlife.tests;
import android.app.*;import android.os.*;import org.json.*;import java.io.*;
/** Real supplied public HTML replay; media fetched by the production Android path. */
public class ArticleOriginalTypographyTest extends DocumentEditorTest {
 String rid="";JSONObject report=new JSONObject();
 String asset(String name)throws Exception{try(InputStream in=getContext().getAssets().open(name);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return new String(out.toByteArray(),"UTF-8");}}
 String string(String expr)throws Exception{return new JSONArray("["+h.js(expr)+"]").getString(0);}
 void write(String name,String data)throws Exception{File dir=new File(getTargetContext().getFilesDir(),"qa");dir.mkdirs();try(FileOutputStream out=new FileOutputStream(new File(dir,name))){out.write(data.getBytes("UTF-8"));}}
 @Override public void onStart(){Bundle result=new Bundle();boolean ok=false;try{
  if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};window.__currentParser=ArticleParser;window.__rawArticle=''");
  String html=asset("original.html");for(int i=0;i<html.length();i+=100000)h.js("__rawArticle+="+JSONObject.quote(html.substring(i,Math.min(html.length(),i+100000))));
  h.js(asset("baseline-parser.js"));h.js("window.__oldArticle=ArticleParser.extract(__rawArticle,'https://mp.weixin.qq.com/s/4XGijn-_H1KH05op--1kBg');window.ArticleParser=__currentParser;window.__newArticle=ArticleParser.extract(__rawArticle,'https://mp.weixin.qq.com/s/4XGijn-_H1KH05op--1kBg')");
  check(h.js("/^#{1,6} .*给 Agent/m.test(__oldArticle.note)").equals("true"),"Original HTML reproduces pre-fix introduction misclassified as heading");
  check(h.js("!/^#{1,6} .*给 Agent/m.test(__newArticle.note)&&__newArticle.note.includes('给 Agent 的输入')").equals("true"),"Current parser retains introduction as body");
  check(h.js("__newArticle.title==='Agent时代，RAG怎么选？这份指南一次讲清！'").equals("true"),"Original title extracted exactly");
  check(h.js("__oldArticle.remoteImages.length===__newArticle.remoteImages.length").equals("true"),"Formatting fix retains source image count");
  check(h.js("(()=>{const plain=n=>{const d=document.createElement('div');d.innerHTML=ChatMarkdown.render(n);return d.textContent.replace(/ZHISHIARTICLE[A-Z0-9]+IMAGE[0-9]+END/g,'').replace(/[\\s*#]/g,'')};return plain(__oldArticle.note)===plain(__newArticle.note)})()").equals("true"),"Full article text preserved across old/new conversion");
  write("original-before.md",string("__oldArticle.note"));write("original-after.md",string("__newArticle.note"));
  JSONObject p=new JSONObject(string("JSON.stringify(__newArticle)"));report.put("url",p.getString("url")).put("title",p.getString("title")).put("sourceImages",p.getJSONArray("remoteImages").length()).put("characters",p.getString("note").length());
  JSONObject stage=(JSONObject)h.call("articleStage",new JSONObject().put("snapshot",p));report.put("storedImages",stage.getJSONArray("images").length()).put("warnings",stage.getJSONArray("warnings"));
  check(stage.getJSONArray("images").length()>0&&!stage.getString("note").contains("未导入，请查看原文"),"Every article image downloaded by production media pipeline");
  JSONObject saved=((JSONObject)h.call("articleCommit",new JSONObject().put("ticket",stage.getString("ticket")).put("date","2026-11-28").put("acknowledge",true))).getJSONObject("record");rid=saved.getString("id");
  check(saved.getString("recordCollection").equals("learning"),"Article committed to learning collection");
  h.js("RecordEditor.open("+saved.toString()+",null,'learning',true)");until("!!document.querySelector('#doc-flow')");Thread.sleep(700);
  check(h.js("(()=>{const p=[...document.querySelectorAll('#doc-flow p')].find(p=>p.textContent.startsWith('给 Agent'));return p&&Number(getComputedStyle(p).fontWeight)<600&&parseFloat(getComputedStyle(p).fontSize)<20&&!p.querySelector('strong')})()").equals("true"),"Actual reader introduction has normal body weight and size");
  check(h.js("(()=>{const p=[...document.querySelectorAll('#doc-flow p')].find(p=>p.textContent.includes('作者：'));return p&&!p.textContent.includes('**')&&!!p.querySelector('strong')})()").equals("true"),"Actual author line keeps bold without visible stars");
  h.screenshot("rag-original-reader.png");report.put("readerPages",string("document.querySelector('#doc-page').textContent"));ok=true;result.putString("stream","PASS ArticleOriginalTypographyTest: "+passed+" checks\n"+report.toString(2));
 }catch(Throwable error){try{if(h!=null)h.screenshot("rag-original-failure.png");}catch(Exception ignored){}result.putString("stream","FAIL ArticleOriginalTypographyTest: "+android.util.Log.getStackTraceString(error));}finally{try{report.put("passed",ok);write("rag-original-report.json",report.toString(2));if(h!=null){h.js("RecordEditor.close()");if(!rid.isEmpty())h.call("deleteRecord",new JSONObject().put("id",rid));}}catch(Exception ignored){}}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);}
}
