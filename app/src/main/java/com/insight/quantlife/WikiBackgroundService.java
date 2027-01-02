package com.insight.quantlife;
import android.app.job.*;import android.content.*;import android.database.sqlite.SQLiteDatabase;import org.json.*;import java.util.concurrent.atomic.AtomicBoolean;
/** OS-scheduled durable pipeline. A failed item yields to other due records. */
public final class WikiBackgroundService extends JobService {
 public static final int JOB=7314;
 private static final AtomicBoolean active=new AtomicBoolean(),requested=new AtomicBoolean();
 private volatile boolean stopped;
 public static void schedule(Context c){schedule(c,1000);}
 public static synchronized void ensureScheduled(Context c){if(active.get())return;JobScheduler js=c.getSystemService(JobScheduler.class);if(js.getPendingJob(JOB)==null)schedule(c);}
 static synchronized void schedule(Context c,long delay){try{JobScheduler js=c.getSystemService(JobScheduler.class);js.cancel(7304);if(active.get()){requested.set(true);return;}JobInfo old=js.getPendingJob(JOB);if(old!=null&&delay>=old.getMinLatencyMillis())return;js.schedule(new JobInfo.Builder(JOB,new ComponentName(c,WikiBackgroundService.class)).setMinimumLatency(Math.max(1000,delay)).setBackoffCriteria(30000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).setPersisted(true).build());}catch(RuntimeException ignored){c.getSharedPreferences("wiki-pipeline",MODE_PRIVATE).edit().putString("message","系统暂未允许后台调度，打开App后将重试").apply();}}
 public static void process(SQLiteDatabase db,JSONObject j,WikiNativeCompiler.Model model)throws Exception{
  if(!WikiBackgroundStore.current(db,j))return;JSONObject r=WikiInsightStore.row(db,"records",j.getString("id"));
  if(j.optString("operation").equals("upsert")&&(r==null||r.optLong("updatedAt")!=j.optLong("version")))throw new Exception("来源版本变化，等待队列更新");
  if(r!=null&&WikiClassificationService.needs(r)){
   WikiBackgroundStore.running(db,j,"提取知识主题");WikiClassificationService.step(db,r,model::ask);WikiBackgroundStore.progress(db,j);return;
  }
  WikiBackgroundStore.running(db,j,"编译Wiki文档");
  for(String topic:WikiNativeCompiler.affected(db,r,j.getString("id"))){
   JSONObject page=WikiNativeCompiler.page(db,topic);if(WikiNativeCompiler.fresh(db,page))continue;
   j.put("topic",topic);WikiBackgroundStore.running(db,j,"编译知识页");
   boolean complete=WikiNativeCompiler.step(db,topic,model);if(!complete){WikiBackgroundStore.progress(db,j);return;}
   // One topic per quantum; the next pass verifies every affected page before acknowledgement.
   WikiBackgroundStore.progress(db,j);return;
  }
  WikiBackgroundStore.complete(db,j);
 }
 @Override public boolean onStartJob(JobParameters params){
  if(!active.compareAndSet(false,true)){requested.set(true);return false;}stopped=false;requested.set(false);
  new Thread(()->{android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);long next=-1;boolean error=false;try{
   if(!getDatabasePath("quantlife.db").exists())return;
   try(SQLiteDatabase db=SQLiteDatabase.openDatabase(getDatabasePath("quantlife.db").getPath(),null,SQLiteDatabase.OPEN_READWRITE)){
    db.enableWriteAheadLogging();WikiAutomation.create(db);WikiClassificationService.create(db);WikiInsightStore.create(db);WikiBackgroundStore.recover(db);WikiReadStore.create(db);WikiRecordCatalog.create(db);WikiEmbedding.create(db);LifeMemoryStore.create(db);
    WikiAutomation.ensureBackfill(db,this);WikiBackgroundStore.sync(db);WikiEmbedding.sync(db,ModelRequests.settings(this));getSharedPreferences("wiki-pipeline",0).edit().remove("message").apply();
    long end=android.os.SystemClock.elapsedRealtime()+30000;int used=0,phase=getSharedPreferences("wiki-pipeline",0).getInt("phase",0);
    WikiNativeCompiler.Model model=request->{if(stopped||!WikiWorkPolicy.reason(this).isEmpty())throw new InterruptedException();WikiAutomation.reserve(this);return ModelRequests.ask(this,request);};
    LifeMemoryExtraction.Model memoryModel=request->{if(stopped)throw new InterruptedException();return ModelRequests.ask(this,request);};
    while(!stopped&&used<6&&android.os.SystemClock.elapsedRealtime()<end){
     try{
      if(LifeMemoryExtraction.stepNext(db,this,memoryModel)){used++;continue;}
      if(!WikiWorkPolicy.reason(this).isEmpty()){next=30000;break;}used++;
      WikiRecordCatalog.refresh(db,12);if(WikiRecordCatalog.pending(db))continue;WikiReadStore.refresh(db,8);
      boolean did=false;
      for(int attempt=0;attempt<2&&!did;attempt++){int stage=phase++%2;if(stage==0){JSONObject j=WikiBackgroundStore.next(db,System.currentTimeMillis());if(j!=null){did=true;try{process(db,j,model);}catch(InterruptedException cancelled){throw cancelled;}catch(Exception failure){WikiBackgroundStore.fail(db,j,failure);}}}else did=WikiEmbedding.step(db,this);}
      if(!did&&!WikiReadStore.pending(db))break;
     }catch(InterruptedException cancelled){next=30000;break;}
    }
    getSharedPreferences("wiki-pipeline",0).edit().putInt("phase",phase%2).apply();WikiBackgroundStore.recover(db);
    if(next<0){for(long d:new long[]{LifeMemoryExtraction.delay(db,this),WikiBackgroundStore.delay(db),WikiEmbedding.delay(db,this),WikiReadStore.pending(db)||WikiRecordCatalog.pending(db)?1000:-1})if(d>=0)next=next<0?d:Math.min(next,d);}
   }
  }catch(InterruptedException yielding){next=30000;}catch(Exception failure){error=true;getSharedPreferences("wiki-pipeline",MODE_PRIVATE).edit().putString("message","后台存储或任务恢复失败，将重试").apply();}
  finally{synchronized(WikiBackgroundService.class){boolean wake=requested.getAndSet(false);active.set(false);if(stopped){long delay=Math.max(30000,next);new android.os.Handler(android.os.Looper.getMainLooper()).post(()->schedule(getApplicationContext(),delay));}else{jobFinished(params,error);if(!error&&(next>=0||wake)){long delay=wake?1000:next;new android.os.Handler(android.os.Looper.getMainLooper()).post(()->schedule(getApplicationContext(),delay));}}}}
  },"wiki-background-pipeline").start();return true;
 }
 @Override public boolean onStopJob(JobParameters params){stopped=true;return true;}
}
