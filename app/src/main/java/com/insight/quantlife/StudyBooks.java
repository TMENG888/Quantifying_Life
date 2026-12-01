package com.insight.quantlife;
import android.content.Context;
import org.json.*;
import java.util.*;

public final class StudyBooks {
 public static JSONObject validate(JSONObject b)throws Exception{
  if(b.getInt("version")!=1||b.getString("id").length()>180||b.getString("id").isEmpty()||b.getString("topic").isEmpty()||b.getString("topic").length()>200)throw new Exception("学习书本信息无效");
  JSONArray units=b.getJSONArray("units");if(units.length()<1||units.length()>500)throw new Exception("学习目录数量无效");Set<String> ids=new HashSet<>();
  for(int i=0;i<units.length();i++){JSONObject u=units.getJSONObject(i);if(u.getString("id").isEmpty()||u.getString("id").length()>180||!ids.add(u.getString("id"))||u.getString("title").isEmpty()||u.getString("title").length()>300)throw new Exception("学习目录存在无效或重复知识点");JSONArray terms=u.optJSONArray("keywords");if(terms!=null){if(terms.length()>1200)throw new Exception("检索词数量过多");for(int j=0;j<terms.length();j++)if(terms.getString(j).length()>600)throw new Exception("检索词过长");}}
  if(!ids.contains(b.getString("unitId")))throw new Exception("文章未对应学习目录中的知识点");if(b.toString().length()>500000)throw new Exception("学习书本信息过大");return new JSONObject(b.toString());
 }
 public static synchronized JSONObject positions(Context c)throws Exception{return new JSONObject(c.getSharedPreferences("study-reading-v1",Context.MODE_PRIVATE).getString("positions","{}"));}
 public static synchronized JSONObject save(Context c,String id,JSONObject p)throws Exception{
  int page=p.getInt("page"),pages=p.getInt("pages");double fraction=p.getDouble("fraction");if(id.isEmpty()||id.length()>200||page<0||pages<1||page>=pages||!Double.isFinite(fraction)||fraction<0||fraction>1||p.getInt("caret")<0)throw new Exception("阅读位置无效");
  JSONObject value=new JSONObject(p.toString());value.put("savedAt",System.currentTimeMillis());JSONObject all=positions(c);all.put(id,value);if(!c.getSharedPreferences("study-reading-v1",Context.MODE_PRIVATE).edit().putString("positions",all.toString()).commit())throw new Exception("阅读位置保存失败");return value;
 }
 private StudyBooks(){}
}
