package com.insight.quantlife;

import android.content.*;import android.database.sqlite.SQLiteDatabase;import android.net.Uri;import org.json.*;import java.io.*;import java.text.SimpleDateFormat;import java.util.*;import java.util.concurrent.atomic.AtomicBoolean;

/** Independent durable staging and system save-picker delivery; no large bridge payload. */
public final class WikiDiagnosticExportManager {
 private static final AtomicBoolean building=new AtomicBoolean(),copying=new AtomicBoolean();
 private static volatile String stagedTicket="";
 private WikiDiagnosticExportManager(){}
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("wiki-diagnostic-export",Context.MODE_PRIVATE);}
 private static File file(Context c,String ticket,String suffix)throws IOException{if(!ticket.matches("[a-f0-9-]{36}"))throw new IOException("知识导出编号无效");File dir=new File(c.getCacheDir(),"wiki-diagnostic-export");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("无法创建知识导出缓存");return new File(dir,"wiki-"+ticket+suffix);}
 private static void state(Context c,JSONObject s)throws Exception{if(!prefs(c).edit().putString("status",s.toString()).commit())throw new IOException("知识导出状态保存失败");}
 public static synchronized JSONObject status(Context c)throws Exception{JSONObject s=new JSONObject(prefs(c).getString("status","{\"state\":\"idle\",\"message\":\"\"}"));String phase=s.optString("state");if(phase.equals("preparing")&&!building.get()||phase.equals("saving")&&!copying.get()||phase.equals("waiting")&&(!s.optString("ticket").matches("[a-f0-9-]{36}")||!s.optString("ticket").equals(stagedTicket))){s.put("state","failed").put("message","上次知识导出未完成，请重试");state(c,s);}return s;}
 public static JSONObject prepare(Context c,SQLiteDatabase db)throws Exception{
  JSONObject next,old;File part,ready;synchronized(WikiDiagnosticExportManager.class){old=status(c);if(building.get()||copying.get()||old.optString("state").matches("preparing|waiting|saving"))throw new Exception("知识导出正在进行，请先完成或取消保存");String ticket=UUID.randomUUID().toString();part=file(c,ticket,".part");ready=file(c,ticket,".json");next=new JSONObject().put("state","preparing").put("ticket",ticket).put("message","正在导出知识库处理状态与关联原文…");building.set(true);stagedTicket=ticket;}
  try{
   String prior=old.optString("ticket");if(prior.matches("[a-f0-9-]{36}")){file(c,prior,".json").delete();file(c,prior,".part").delete();}state(c,next);
   JSONObject summary;try(FileOutputStream out=new FileOutputStream(part)){summary=WikiDiagnosticExport.write(db,out,c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName,new JSONObject().put("discoveryEnabled",WikiWorkPolicy.discoveryEnabled(c)).put("backgroundPaused",WikiWorkPolicy.paused(c)));out.getFD().sync();}if(!part.renameTo(ready))throw new IOException("知识诊断暂存失败");
   next.put("state","waiting").put("summary",summary).put("bytes",ready.length()).put("fileName","知时知识库诊断-"+new SimpleDateFormat("yyyyMMdd-HHmmss",Locale.US).format(new Date())+".json").put("message","请选择保存位置，文件包含关联记录原文");state(c,next);return next;
  }catch(Exception error){part.delete();ready.delete();next.put("state","failed").put("message","知识诊断导出准备失败，请重试");try{state(c,next);}catch(Exception ignored){}throw error;}finally{building.set(false);}
 }
 public static JSONObject prepare(Context c)throws Exception{try(SQLiteDatabase db=SQLiteDatabase.openDatabase(c.getDatabasePath("quantlife.db").getPath(),null,SQLiteDatabase.OPEN_READONLY)){return prepare(c,db);}}
 public static synchronized JSONObject cancel(Context c)throws Exception{JSONObject s=status(c);if(s.optString("state").equals("waiting")){file(c,s.getString("ticket"),".json").delete();s.put("state","cancelled").put("message","已取消知识导出");state(c,s);}return s;}
 public static synchronized JSONObject failPicker(Context c)throws Exception{JSONObject s=status(c);if(s.optString("state").equals("waiting")){file(c,s.getString("ticket"),".json").delete();s.put("state","failed").put("message","无法打开保存位置，请重试");state(c,s);}return s;}
 public static JSONObject save(Context c,Uri destination)throws Exception{
  JSONObject s;File source;synchronized(WikiDiagnosticExportManager.class){s=status(c);if(!s.optString("state").equals("waiting")||!copying.compareAndSet(false,true))throw new Exception("该知识导出已处理，请重新导出");try{source=file(c,s.getString("ticket"),".json");s.put("state","saving").put("message","正在保存知识诊断…");state(c,s);}catch(Exception e){copying.set(false);throw e;}}
  try{if(!source.isFile())throw new IOException("知识快照已被系统清理，请重新导出");try(InputStream in=new FileInputStream(source);OutputStream out=c.getContentResolver().openOutputStream(destination,"wt")){if(out==null)throw new IOException("所选位置无法写入");byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("知识诊断保存已中断");out.write(buffer,0,n);}out.flush();}s.put("state","complete").put("message","知识诊断已保存，包含关联原文，请仅分享给信任的人");source.delete();}
  catch(Exception e){s.put("state","failed").put("message","知识诊断保存失败，文件可能不完整，请重新导出");}
  finally{synchronized(WikiDiagnosticExportManager.class){try{state(c,s);}finally{copying.set(false);}}}return s;
 }
}
