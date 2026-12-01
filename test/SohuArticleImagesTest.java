package com.insight.quantlife.tests;
import android.app.*;import android.os.*;import com.insight.quantlife.*;import org.json.*;

/** Public Sohu image metadata, browser-loaded images, and live supplied article. */
public final class SohuArticleImagesTest extends DocumentEditorTest {
 String created="",url="https://m.sohu.com/a/916670471_121123831/";
 JSONObject parse(String html)throws Exception{return new JSONObject((String)new JSONTokener(h.js("JSON.stringify(ArticleParser.extract("+JSONObject.quote(html)+","+JSONObject.quote(url)+"))")).nextValue());}
 String fixture(String metadata,String images){return "<title>图片测试</title><script>var cfgs={imageList:"+metadata+"};window.__sohuExecuted=true;</script><section id='articleContent'><p>正文测试：需要保留正文图片原来的位置和顺序，不读取推荐区或作者头像，不把编码字符串当作网址。</p>"+images+"</section><img src='https://example.org/avatar.png'>";}
 void checks()throws Exception{
  h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{}");
  String token="AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",img="<img width='1080' height='548' data-src='"+token+"'>",metadata="[{\"url\":\"https://q9.itc.cn/test.png\",\"width\":\"1080\",\"height\":\"548\",}]";
  JSONObject p=parse(fixture(metadata,img));check(p.getJSONArray("remoteImages").getJSONObject(0).getString("url").equals("https://q9.itc.cn/test.png")&&p.getJSONArray("warnings").length()==0,"Opaque Sohu token maps to matching public image metadata");
  check(h.js("typeof window.__sohuExecuted==='undefined'").equals("true"),"Extracting metadata never executes remote scripts");
  p=parse(fixture("[]",img.replace(">"," src='https://q9.itc.cn/loaded.png'>")));check(p.getJSONArray("remoteImages").getJSONObject(0).getString("url").endsWith("/loaded.png"),"Browser-loaded src wins over unusable encoded data-src");
  for(String bad:new String[]{"[]",metadata.replace("548","123"),"[window.__sohuExecuted=true]"}){p=parse(fixture(bad,img));check(p.getJSONArray("remoteImages").length()==0&&p.getJSONArray("warnings").length()>0,"Missing, mismatched or executable metadata produces a warning, never a fabricated URL");}
  p=parse(fixture(metadata,"<img src='/images/real.png'>"));check(p.getJSONArray("remoteImages").getJSONObject(0).getString("url").equals("https://m.sohu.com/images/real.png"),"Ordinary relative image URLs remain supported");
  String two="[{\"url\":\"https://q9.itc.cn/first.png\",\"width\":1080,\"height\":548},{\"url\":\"https://q9.itc.cn/second.png\",\"width\":600,\"height\":400}]";
  p=parse(fixture(two,img+img.replace("1080","600").replace("548","400")));check(p.getJSONArray("remoteImages").getJSONObject(0).getString("url").endsWith("first.png")&&p.getJSONArray("remoteImages").getJSONObject(1).getString("url").endsWith("second.png"),"Multiple matching metadata images preserve article order");
  JSONObject page=(JSONObject)h.call("articleRead",new JSONObject().put("url",url));p=parse(page.getString("html"));check(p.getString("platform").equals("搜狐")&&p.getJSONArray("remoteImages").length()==1&&p.getJSONArray("warnings").length()==0,"Live supplied Sohu article extracts one actual image without warnings");
  JSONObject stage=(JSONObject)h.call("articleStage",new JSONObject().put("snapshot",p));check(stage.getJSONArray("images").length()==1&&stage.getJSONArray("warnings").length()==0,"Real image downloads and saves locally without HTTPS errors");
  JSONObject image=stage.getJSONArray("images").getJSONObject(0);check(image.getInt("width")==1080&&image.getInt("height")==548&&RecordMedia.file(getTargetContext(),image.getString("id")).isFile(),"Stored image has original 1080 by 548 dimensions");
  JSONObject result=(JSONObject)h.call("articleCommit",new JSONObject().put("ticket",stage.getString("ticket"))),record=result.getJSONObject("record");if(!result.optBoolean("unchanged"))created=record.getString("id");check(RecordCollections.learning(record),"Article saves into the new learning collection");
  h.js("RecordEditor.open("+record+",null,'learning',true)");until("!!document.querySelector('#doc-flow img')&&document.querySelector('#doc-flow img').complete&&document.querySelector('#doc-flow img').naturalWidth>0");check(h.js("document.querySelector('#doc-flow img').naturalWidth===1080").equals("true"),"Reader displays the imported local image");h.screenshot("sohu-article-reader.png");
 }
 @Override public void onStart(){Bundle b=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");checks();ok=true;b.putString("stream","PASS SohuArticleImagesTest: "+passed+" checks\n");}catch(Throwable ex){b.putString("stream","FAIL after "+passed+": "+android.util.Log.getStackTraceString(ex));}finally{if(h!=null){try{if(!created.isEmpty())h.call("deleteRecord",new JSONObject().put("id",created));}catch(Exception ignored){}runOnMainSync(()->h.activity.finish());}}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,b);}
}
