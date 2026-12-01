package com.insight.quantlife;

import android.content.Context;
import android.webkit.CookieManager;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.*;

/** Phone-only public article transport. No model, remote conversion service, or remote native bridge. */
public final class ArticleImport {
 public static final int LIMIT=12*1024*1024;
 static final String UA="Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
 public static String canonical(String value)throws Exception{
  URI u=new URI(value);String h=u.getHost();if(!"https".equalsIgnoreCase(u.getScheme())||h==null||!h.contains(".")||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))throw new Exception("请填写 HTTPS 文章链接");
  String query=u.getRawQuery(),path=u.getRawPath();h=h.toLowerCase(Locale.ROOT);if(h.equals("zhuanlan.zhihu.com")&&path.matches("/p/[0-9]+/?")||h.equals("mp.weixin.qq.com")&&path.matches("/s/[\\w-]+"))query=null;
  if(query!=null){List<String> fields=new ArrayList<>();for(String f:query.split("&"))if(!f.matches("(?:utm_[^=]*|from|from_source|share_token|scene|subscene|clicktime|enterid|isappinstalled)=.*"))fields.add(f);query=String.join("&",fields);}
  return "https://"+h+(path.isEmpty()?"/":path)+(query==null||query.isEmpty()?"":"?"+query);
 }
 static byte[] bytes(InputStream stream,int limit,long deadline)throws Exception{try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(System.currentTimeMillis()>deadline||Thread.currentThread().isInterrupted())throw new IOException("读取超时，请重试");if(out.size()+n>limit)throw new IOException("内容超过读取上限");out.write(b,0,n);}return out.toByteArray();}}
 private static final class Response {byte[] bytes;String url,mime;Response(byte[] b,String u,String m){bytes=b;url=u;mime=m;}}
 private static Response fetch(String input,boolean image,String referer,long deadline)throws Exception{
  String url=canonical(input);java.net.CookieManager jar=new java.net.CookieManager(null,CookiePolicy.ACCEPT_ORIGINAL_SERVER);
  for(int redirects=0;redirects<6;redirects++){
   URL u=new URL(canonical(url));InetAddress[] addresses=InetAddress.getAllByName(u.getHost());if(addresses.length==0)throw new IOException("域名无法解析");for(InetAddress a:addresses)if(!LinkReader.publicAddress(a))throw new IOException("不能读取本机或内网地址");
   int remaining=(int)Math.min(18000,deadline-System.currentTimeMillis());if(remaining<=0)throw new IOException("文章读取超时，请重试");HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(remaining);c.setReadTimeout(Math.min(7000,remaining));c.setRequestProperty("User-Agent",UA);c.setRequestProperty("Accept",image?"image/*":"text/html,application/xhtml+xml");c.setRequestProperty("Accept-Encoding","identity");if(image)c.setRequestProperty("Referer",referer);
   StringBuilder cookies=new StringBuilder();for(List<String> vs:jar.get(u.toURI(),Collections.emptyMap()).values())for(String v:vs){if(cookies.length()>0)cookies.append("; ");cookies.append(v);}if(!image){String saved=CookieManager.getInstance().getCookie(u.toString());if(saved!=null){if(cookies.length()>0)cookies.append("; ");cookies.append(saved);}}if(cookies.length()>0)c.setRequestProperty("Cookie",cookies.toString());
   try{int status=c.getResponseCode();jar.put(u.toURI(),c.getHeaderFields());if(status>=300&&status<400){String location=c.getHeaderField("Location");if(location==null)throw new IOException("跳转地址缺失");url=canonical(new URL(u,location).toString());continue;}if(status!=200)throw new IOException(status==403||status==401?"网站限制直接读取（HTTP "+status+"），请打开原文，完成登录或验证后读取":"读取失败（HTTP "+status+"），请重试");String mime=String.valueOf(c.getContentType()).toLowerCase(Locale.ROOT);if(image?!mime.startsWith("image/"):!mime.contains("text/html")&&!mime.contains("application/xhtml+xml"))throw new IOException("网站未返回"+(image?"图片":"文章页面"));return new Response(bytes(c.getInputStream(),image?RecordMedia.INPUT_LIMIT:LIMIT,deadline),u.toString(),mime);}finally{c.disconnect();}
  }throw new IOException("页面跳转次数过多");
 }
 public static JSONObject read(String input)throws Exception{String url=canonical(input);Response r=fetch(url,false,"",System.currentTimeMillis()+45000);Charset charset=StandardCharsets.UTF_8;Matcher m=Pattern.compile("charset=[\"']?([a-zA-Z0-9_-]+)").matcher(r.mime);if(m.find())try{charset=Charset.forName(m.group(1));}catch(Exception ignored){}return new JSONObject().put("url",canonical(r.url)).put("requestedUrl",url).put("html",new String(r.bytes,charset));}
 public static JSONObject reader(String input)throws Exception{
  String url=canonical(input);for(InetAddress a:InetAddress.getAllByName(new URI(url).getHost()))if(!LinkReader.publicAddress(a))throw new IOException("不能读取本机或内网地址");
  HttpURLConnection c=(HttpURLConnection)new URL("https://r.jina.ai/"+url).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(70000);c.setRequestProperty("Accept","application/json");
  try{int code=c.getResponseCode();if(code!=200)throw new IOException("联网提取暂不可用（HTTP "+code+"），可以重试或打开原文");JSONObject result=new JSONObject(new String(bytes(c.getInputStream(),LIMIT,System.currentTimeMillis()+75000),StandardCharsets.UTF_8)),data=result.optJSONObject("data");if(result.optInt("code")!=200||data==null||data.optString("content").length()<80||data.optInt("httpStatus",200)>=400)throw new IOException("联网提取未返回有效正文，请打开原文核对");if(!canonical(data.optString("url",url)).equals(url))throw new IOException("联网提取返回了其他页面，未导入");JSONObject metadata=data.optJSONObject("metadata");return new JSONObject().put("url",url).put("title",data.optString("title")).put("markdown",data.optString("content")).put("author",metadata==null?"":metadata.optString("author")).put("publishedAt",metadata==null?"":metadata.optString("article:published_time"));}finally{c.disconnect();}
 }
 public static JSONObject stage(Context c,JSONObject input)throws Exception{
  JSONObject s=new JSONObject(input.toString());s.put("url",canonical(s.getString("url")));String title=s.optString("title"),note=s.optString("note");JSONArray refs=s.optJSONArray("remoteImages"),warnings=s.optJSONArray("warnings");if(title.trim().isEmpty()||title.length()>300||note.length()>1000000||!RecordMedia.hasBody(note)||refs==null||refs.length()>100)throw new Exception("文章预览格式无效");if(warnings==null)warnings=new JSONArray();JSONArray images=new JSONArray();Set<String> ids=new HashSet<>(),markers=new HashSet<>();Map<String,JSONObject> cached=new HashMap<>();long deadline=System.currentTimeMillis()+100000,total=0;
  for(int i=0;i<refs.length();i++){JSONObject ref=refs.getJSONObject(i);String marker=ref.getString("marker"),alt=ref.optString("alt","文章插图").replaceAll("[\\[\\]\\r\\n]"," ");if(alt.length()>100)alt=alt.substring(0,100);if(!marker.matches("ZHISHIARTICLE[A-Z0-9]+IMAGE[0-9]+END")||!markers.add(marker)||!note.contains(marker))throw new Exception("图片占位数据无效");try{boolean inline=ref.has("svg");String imageUrl=inline?"inline:"+FeishuImport.hash(ref.getString("svg")):canonical(ref.getString("url"));JSONObject image=cached.get(imageUrl);if(image==null){if(total>=64L*1024*1024||System.currentTimeMillis()>deadline)throw new Exception("图片读取达到本次上限");byte[] b=inline?ref.getString("svg").getBytes(StandardCharsets.UTF_8):fetch(imageUrl,true,s.getString("url"),deadline).bytes;total+=b.length;if(total>64L*1024*1024)throw new Exception("图片总大小超过64MB");image=RecordMedia.fromBytes(c,b,alt);double displayWidth=ref.optDouble("displayWidth",0);if(displayWidth>=8&&displayWidth<=600)image.put("displayWidth",displayWidth);cached.put(imageUrl,image);}if(ids.add(image.getString("id")))images.put(image);note=note.replace(marker,"!["+alt+"](zhishi-media:"+image.getString("id")+")");}catch(Exception error){note=note.replace(marker,"[第 "+(i+1)+" 张图片未导入，请查看原文]");warnings.put("第 "+(i+1)+" 张图片未导入："+error.getMessage());}}
  s.remove("remoteImages");s.put("note",note).put("images",images).put("warnings",warnings).put("ticket",UUID.randomUUID().toString()).put("fetchedAt",System.currentTimeMillis());RecordMedia.validate(c,s);write(c,"article-import-"+s.getString("ticket")+".json",s);return s;
 }
 static synchronized void write(Context c,String name,JSONObject data)throws Exception{File target=new File(c.getCacheDir(),name),temp=File.createTempFile("article-",".tmp",c.getCacheDir());try{try(FileOutputStream out=new FileOutputStream(temp)){out.write(data.toString().getBytes(StandardCharsets.UTF_8));out.getFD().sync();}if(!temp.renameTo(target))throw new IOException("文章预览保存失败");}finally{temp.delete();}}
 public static JSONObject pending(Context c,String ticket)throws Exception{if(!ticket.matches("[a-f0-9-]{36}"))throw new Exception("导入票据无效");File f=new File(c.getCacheDir(),"article-import-"+ticket+".json");if(!f.isFile())throw new Exception("预览已失效，请重新读取");return new JSONObject(new String(bytes(new FileInputStream(f),LIMIT,System.currentTimeMillis()+5000),StandardCharsets.UTF_8));}
 public static JSONObject capture(Context c)throws Exception{File f=new File(c.getCacheDir(),"article-capture.json");if(!f.isFile())throw new Exception("未获取到页面");return new JSONObject(new String(bytes(new FileInputStream(f),LIMIT*2,System.currentTimeMillis()+5000),StandardCharsets.UTF_8));}
 private ArticleImport(){}
}
