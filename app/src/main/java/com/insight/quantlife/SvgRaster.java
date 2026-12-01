package com.insight.quantlife;

import android.graphics.*;
import android.util.Xml;
import com.caverock.androidsvg.SVG;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.*;

/** Offline vector rendering. Validate before parsing; no document scripts or external resources. */
public final class SvgRaster {
 public static boolean looksLike(byte[] bytes){String head=new String(bytes,0,Math.min(bytes.length,4096),StandardCharsets.UTF_8);return Pattern.compile("<(?:[A-Za-z_][\\w.-]*:)?svg(?:\\s|>)",Pattern.CASE_INSENSITIVE).matcher(head).find();}
 private static void validate(byte[] bytes)throws Exception{
  if(bytes.length>2*1024*1024)throw new Exception("SVG 超过 2 MB，暂无法转换");
  XmlPullParser p=Xml.newPullParser();p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES,true);p.setInput(new ByteArrayInputStream(bytes),null);int nodes=0;boolean root=false,closed=false;
  for(int event=p.getEventType();event!=XmlPullParser.END_DOCUMENT;event=p.nextToken()){
   if(event==XmlPullParser.DOCDECL)throw new Exception("SVG 含不支持的文档声明");
   if(event==XmlPullParser.ENTITY_REF&&!p.getName().matches("amp|lt|gt|apos|quot|#.*"))throw new Exception("SVG 含不支持的实体引用");
   if(event==XmlPullParser.START_TAG){
    String tag=p.getName();if(!root){if(!"svg".equals(tag))throw new Exception("图片内容不是 SVG");root=true;}
    if(++nodes>20000||p.getDepth()>64)throw new Exception("SVG 图形过于复杂，暂无法转换");
    if(tag.matches("(?i)script|foreignObject|animate.*|set|filter|fe.*"))throw new Exception("SVG 含暂不支持的动态内容或滤镜，请查看原图");
    for(int i=0;i<p.getAttributeCount();i++){
     String name=p.getAttributeName(i),value=p.getAttributeValue(i).trim();
     if(name.toLowerCase(Locale.ROOT).startsWith("on"))throw new Exception("SVG 含动态事件，暂无法转换");
     if((name.equals("href")||name.equals("src"))&&!value.startsWith("#"))throw new Exception("SVG 引用了外部资源，暂无法完整转换");
     references(value);
    }
   }else if(event==XmlPullParser.END_TAG&&p.getDepth()==1)closed=true;else if(event==XmlPullParser.TEXT||event==XmlPullParser.CDSECT)references(p.getText());
  }
  if(!root||!closed)throw new Exception("SVG 内容不完整");
 }
 private static void references(String value)throws Exception{
  if(Pattern.compile("@import",Pattern.CASE_INSENSITIVE).matcher(value).find())throw new Exception("SVG 引用了外部样式，暂无法完整转换");
  Matcher m=Pattern.compile("url\\s*\\(\\s*['\"]?([^)'\"]*)",Pattern.CASE_INSENSITIVE).matcher(value);while(m.find())if(!m.group(1).trim().startsWith("#"))throw new Exception("SVG 引用了外部资源，暂无法完整转换");
 }
 public static byte[] png(byte[] bytes)throws Exception{
  validate(bytes);
  // SVG 2 auto-start-reverse is identical to auto when no start marker is used.
  // Preserve the original byte encoding; reject unsupported start-marker semantics rather than flip arrows.
  String markup=new String(bytes,StandardCharsets.ISO_8859_1);
  if(markup.contains("auto-start-reverse")){
   if(Pattern.compile("<marker\\b[^>]*\\bid\\s*=",Pattern.CASE_INSENSITIVE).matcher(markup).find()&&Pattern.compile("marker-start|\\bmarker\\s*:",Pattern.CASE_INSENSITIVE).matcher(markup).find())throw new Exception("SVG 含暂不支持的起点箭头方向，请查看原图");
   markup=markup.replaceAll("(?i)(\\borient\\s*=\\s*['\"])auto-start-reverse(['\"])","$1auto$2");bytes=markup.getBytes(StandardCharsets.ISO_8859_1);
  }
  SVG.setInternalEntitiesEnabled(false);SVG svg=SVG.getFromInputStream(new ByteArrayInputStream(bytes));RectF box=svg.getDocumentViewBox();
  float w=svg.getDocumentWidth(),h=svg.getDocumentHeight(),ratio=svg.getDocumentAspectRatio();
  if(!(w>0)&&h>0&&ratio>0)w=h*ratio;if(!(h>0)&&w>0&&ratio>0)h=w/ratio;
  if(!(w>0))w=box!=null?box.width():300;if(!(h>0))h=box!=null?box.height():150;
  if(!Float.isFinite(w)||!Float.isFinite(h)||w<=0||h<=0)throw new Exception("SVG 尺寸无效");
  double scale=Math.min(2,2400.0/Math.max(w,h));int width=Math.max(1,(int)Math.round(w*scale)),height=Math.max(1,(int)Math.round(h*scale));
  Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
  try{Canvas canvas=new Canvas(bitmap);canvas.drawColor(Color.WHITE);svg.setDocumentWidth(width);svg.setDocumentHeight(height);svg.renderToCanvas(canvas);ByteArrayOutputStream out=new ByteArrayOutputStream();if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new Exception("SVG 转图失败");return out.toByteArray();}finally{bitmap.recycle();}
 }
 private SvgRaster(){}
}
