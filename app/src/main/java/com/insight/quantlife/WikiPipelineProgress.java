package com.insight.quantlife;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;

/** Read-only, aggregate pipeline status. Never scans record bodies or starts model work. */
public final class WikiPipelineProgress {
 private static long scalar(SQLiteDatabase db,String sql){try(Cursor c=db.rawQuery(sql,null)){return c.moveToFirst()&&!c.isNull(0)?c.getLong(0):0;}}
 private static JSONObject states(JSONObject source)throws Exception{JSONObject out=new JSONObject();long total=0;for(String key:new String[]{"pending","running","retry","failed","completed"}){long n=Math.max(0,source.optLong(key));out.put(key,n);total+=n;}return out.put("total",total);}
 public static JSONObject snapshot(SQLiteDatabase db,JSONObject documentStatus,JSONObject embeddingStatus,boolean paused,String waitReason,String systemError,boolean modelConfigured)throws Exception{
  JSONObject documents=states(documentStatus.getJSONObject("counts"));
  long pageTotal=scalar(db,"SELECT COUNT(*) FROM wiki_pages"),pageReady=scalar(db,"SELECT COUNT(*) FROM wiki_page_index i JOIN wiki_pages p ON p.id=i.id WHERE i.stale=0 AND i.partial=0 AND i.id NOT IN(SELECT id FROM wiki_view_dirty WHERE kind='page')"),pageIndexing=scalar(db,"SELECT COUNT(*) FROM wiki_view_dirty WHERE kind='page'"),recordsIndexing=scalar(db,"SELECT COUNT(*) FROM wiki_record_dirty");
  JSONObject pages=new JSONObject().put("total",pageTotal).put("ready",pageReady).put("pending",Math.max(0,pageTotal-pageReady)).put("indexing",pageIndexing);
  JSONObject embeddings=states(embeddingStatus.optJSONObject("counts")==null?new JSONObject():embeddingStatus.getJSONObject("counts"));
  embeddings.put("enabled",embeddingStatus.optBoolean("enabled")).put("keyConfigured",embeddingStatus.optBoolean("keyConfigured")).put("dirty",Math.max(0,embeddingStatus.optInt("dirty")));
  // Pending dirty topics may not yet have a vector row. Count them once, not as a second queue.
  long vectorTotal=scalar(db,"SELECT COUNT(*) FROM wiki_pages"),vectorReady=scalar(db,"SELECT COUNT(*) FROM wiki_embeddings e JOIN wiki_page_index p ON p.id=e.id WHERE e.status='completed' AND e.page_version=p.version AND p.stale=0 AND p.partial=0 AND e.config_key=(SELECT value FROM wiki_embedding_meta WHERE id='config') AND e.id NOT IN(SELECT id FROM wiki_view_dirty WHERE kind='page') AND e.id NOT IN(SELECT id FROM wiki_embedding_dirty)");
  if(!embeddingStatus.optBoolean("configurationCurrent",true))vectorReady=0;
  embeddings.put("total",vectorTotal).put("completed",vectorReady).put("pending",Math.max(0,vectorTotal-vectorReady-embeddings.optLong("retry")-embeddings.optLong("failed")-embeddings.optLong("running")));
  JSONObject current=null;try(Cursor c=db.rawQuery("SELECT payload FROM wiki_background_jobs WHERE status='running' ORDER BY updated_at DESC LIMIT 1",null)){if(c.moveToFirst()){JSONObject job=new JSONObject(c.getString(0));current=new JSONObject().put("recordId",job.optString("id")).put("title",job.optString("title")).put("stage",job.optString("stage")).put("updatedAt",job.optLong("updatedAt"));String topic=job.optString("topic");if(!topic.isEmpty())current.put("topic",topic);}}
  if(current==null&&embeddingStatus.optJSONObject("current")!=null)current=new JSONObject(embeddingStatus.getJSONObject("current").toString());
  long lastCompleted=Math.max(scalar(db,"SELECT MAX(updated_at) FROM wiki_background_jobs WHERE status='completed'"),scalar(db,"SELECT MAX(updated_at) FROM wiki_embeddings WHERE status='completed'"));
  lastCompleted=Math.max(lastCompleted,scalar(db,"SELECT MAX(version) FROM wiki_page_index WHERE stale=0 AND partial=0"));
  long updated=Math.max(documentStatus.optLong("updatedAt"),scalar(db,"SELECT MAX(updated_at) FROM wiki_embeddings"));updated=Math.max(updated,scalar(db,"SELECT MAX(version) FROM wiki_page_index"));
  long docWork=documents.optLong("pending")+documents.optLong("running")+documents.optLong("retry"),failed=documents.optLong("failed")+embeddings.optLong("failed"),vectorWork=embeddings.optLong("pending")+embeddings.optLong("running")+embeddings.optLong("retry");
  boolean indexWork=pageIndexing+recordsIndexing>0,sourceWork=docWork>0||pages.optLong("pending")>0||indexWork,vectorEnabled=embeddings.optBoolean("enabled"),vectorKey=embeddings.optBoolean("keyConfigured");
  boolean noWork=!sourceWork&&vectorWork==0&&failed==0;
  String state,message,reason="";
  if(noWork){state=documents.optLong("total")+pageTotal==0?"empty":"complete";message=state.equals("empty")?"暂无需要整理的记录":"记录、知识页与语义索引已更新";}
  else if(current!=null){state="working";message=current.optString("stage","正在整理原文")+" · "+current.optString("title");if(paused)reason="已暂停后续任务，当前请求结束后停止";}
  else if(paused){state="paused";message="后台整理已暂停";reason="继续整理后，从已保存进度恢复";}
  else if(sourceWork&&!modelConfigured&&docWork>0){state="configuration";message="等待配置整理模型";reason="保存有效模型配置后自动继续；原记录仍可查看";}
  else if(!sourceWork&&vectorWork>0&&(!vectorEnabled||!vectorKey)){state="configuration";message=vectorEnabled?"原文已整理，语义索引等待配置":"原文已整理，语义索引已停用";reason="关键词与原文来源检索仍可使用";}
  else if(docWork==0&&!indexWork&&failed>0){state="failed";message="部分整理任务已暂停，请查看失败原因";reason="其余已完成的原文与索引仍可使用";}
  else if(!systemError.isEmpty()){state="waiting";message=systemError;reason="后台保留进度，等待系统重试";}
  else if(!waitReason.isEmpty()){state="waiting";message=waitReason;reason=sourceWork?"仍有原文或知识页待更新":"仍有语义索引待建立";}
  else if(indexWork){state="indexing";message="正在更新本地知识索引";}
  else if(documents.optLong("retry")+embeddings.optLong("retry")>0&&documents.optLong("pending")==0&&embeddings.optLong("pending")==0){state="retry";message="部分任务等待自动重试";}
  else {state="waiting";message=sourceWork?"等待后台继续整理原文与知识页":"等待后台建立语义索引";}
  if(failed>0&&!state.equals("failed"))reason+=(reason.isEmpty()?"":"；")+failed+" 项失败可查看原因";
  return new JSONObject().put("documents",documents).put("pages",pages).put("embeddings",embeddings).put("current",current==null?JSONObject.NULL:current).put("lastCompletedAt",lastCompleted).put("updatedAt",updated).put("recordsIndexing",recordsIndexing).put("state",state).put("message",message).put("reason",reason);
 }
 private WikiPipelineProgress(){}
}
