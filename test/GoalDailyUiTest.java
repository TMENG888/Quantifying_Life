package com.insight.quantlife.tests;

import android.database.sqlite.SQLiteDatabase;
import com.insight.quantlife.GoalTaskStore;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Actual WebView controls and SQLite bridge; yesterday is seeded in an isolated database. */
public final class GoalDailyUiTest extends AbilityGrowthUiTest {
 String routine,abilityId,today,yesterday;
 String day(Calendar c){return new SimpleDateFormat("yyyy-MM-dd",Locale.ROOT).format(c.getTime());}
 String history(String scope){return "[data-routine-history=\""+scope+":"+routine+"\"]";}
 boolean hasDay(String scope,String date,String amount)throws Exception{
  return h.js("(()=>{const t=document.querySelector("+JSONObject.quote(history(scope)+" time[datetime=\""+date+"\"]")+");return !!t&&t.parentElement.textContent.includes("+JSONObject.quote(amount)+")})()").equals("true");
 }
 void openTask()throws Exception{
  h.js("GoalTasksUI.load({force:true,render:false}).then(()=>{GoalTasksUI.open("+JSONObject.quote(routine)+");AbilityGrowthUI.load({force:true})})");
  until("document.querySelector('[data-goal-detail]')?.dataset.goalDetail==="+JSONObject.quote(routine));
 }
 void seed()throws Exception{seed(15,7);}
 void seed(double target,double achieved)throws Exception{
  Calendar now=Calendar.getInstance();today=day(now);now.add(Calendar.DAY_OF_MONTH,-1);yesterday=day(now);now.set(Calendar.HOUR_OF_DAY,12);now.set(Calendar.MINUTE,0);now.set(Calendar.SECOND,0);
  GoalDailyTest.Clock clock=new GoalDailyTest.Clock();clock.wall=now.getTimeInMillis();JSONArray seed;
  try(SQLiteDatabase isolated=SQLiteDatabase.create(null)){
   JSONObject t=GoalTaskStore.execute(isolated,new JSONObject().put("command","save").put("expectedVersion",JSONObject.NULL).put("item",new JSONObject().put("id",routine).put("title","每日阅读练习（测试）").put("kind","task").put("priority","P1").put("targetAmount",target).put("targetUnit","个").put("repeatDaily",true)),clock).getJSONObject("saved");
   GoalTaskStore.execute(isolated,new JSONObject().put("command","progress").put("id",routine).put("entryId",routine+"-yesterday").put("amount",achieved).put("minutes",0).put("expectedVersion",t.getLong("updatedAt")),clock);
   seed=GoalTaskStore.export(isolated,clock);
  }
  taskIds.add(routine);
  try(SQLiteDatabase db=SQLiteDatabase.openDatabase(getTargetContext().getDatabasePath("quantlife.db").getPath(),null,SQLiteDatabase.OPEN_READWRITE)){check(GoalTaskStore.restore(db,seed)==1,"Only the synthetic yesterday task is imported");}
 }
 @Override void checks()throws Exception{
  prefix="qa-daily-"+System.nanoTime()+"-";routine=prefix+"reading";abilityId=prefix+"ability";
  h=new MainHost(this);h.open();originalWidth=h.web.getLayoutParams().width;
  h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};GoalMatrix.kick=()=>{};window.__dailyNative=LifeNative;LifeNative={call:(a,p,id)=>{if(a==='ask'){setTimeout(()=>nativeReply({id,error:'Synthetic test disables models'}),0);return;}__dailyNative.call(a,p,id)}}");
  seed();ability(abilityId,"","阅读理解（测试）");h.call("abilityGrowth",new JSONObject().put("command","link").put("taskId",routine).put("abilityIds",new JSONArray().put(abilityId)).put("expectedVersion",growth().getLong("revision")));
  openTask();until("document.querySelector('.goal-quantity strong')?.textContent==='0'");
  check(task(routine).getDouble("actualAmount")==0&&task(routine).getDouble("ownLifetimeAmount")==7,"Today's native task starts at zero and keeps yesterday seven");
  check(h.js("document.querySelector('[data-goal-repeat]').getAttribute('aria-checked')==='true'&&document.querySelector('.goal-quantity').textContent.includes('15')").equals("true"),"Daily switch and unchanged target are visible");
  click(history("task")+">summary");until("document.querySelectorAll("+JSONObject.quote(history("task")+" ol li")+").length===2");
  check(hasDay("task",yesterday,"7 / 15 个")&&hasDay("task",today,"0 / 15 个"),"Task history separates yesterday seven from today zero");
  click("[data-goal-progress]");until("!!document.querySelector('#goal-progress-amount')");h.js("document.querySelector('#goal-progress-amount').value='3';document.querySelector('#goal-progress-amount').dispatchEvent(new Event('input'))");click("#goal-progress-save");until("!document.querySelector('#editor').open&&document.querySelector('.goal-quantity strong')?.textContent==='3'");
  JSONObject t=task(routine);check(t.getDouble("actualAmount")==3&&t.getDouble("ownLifetimeAmount")==10&&t.getJSONArray("entries").length()==2,"UI progress writes today's three to native ledger without losing yesterday seven");
  check(hasDay("task",yesterday,"7 / 15 个")&&hasDay("task",today,"3 / 15 个"),"Daily history updates after actual progress submission");
  click("[data-goal-repeat]");until("document.querySelector('[data-goal-repeat]').getAttribute('aria-checked')==='false'");t=task(routine);check(!t.getBoolean("dailyEffective")&&t.getDouble("actualAmount")==3&&t.getJSONArray("entries").length()==2,"Disabling repetition retains today's amount and complete history");
  click("[data-goal-repeat]");until("document.querySelector('[data-goal-repeat]').getAttribute('aria-checked')==='true'");t=task(routine);check(t.getBoolean("dailyEffective")&&t.getDouble("actualAmount")==3&&t.getDouble("ownLifetimeAmount")==10,"Reenabling the same day does not duplicate or reset progress");
  h.screenshot("daily-task.png");
  h.js("AbilityGrowthUI.load({force:true}).then(()=>AbilityGrowthUI.open("+JSONObject.quote(abilityId)+"))");until("!!document.querySelector("+JSONObject.quote(history("ability"))+")");click(history("ability")+">summary");until("document.querySelectorAll("+JSONObject.quote(history("ability")+" ol li")+").length===2");
  check(hasDay("ability",yesterday,"7 / 15 个")&&hasDay("ability",today,"3 / 15 个"),"Linked ability exposes both days with their own actual quantities");
  check(h.js("document.documentElement.scrollWidth<=innerWidth+1&&document.querySelector('.growth-task').textContent.includes('3 / 15 个')").equals("true"),"Ability task summary agrees with native daily quantity and fits viewport");
  h.screenshot("daily-ability.png");
  routine=prefix+"overachievement";seed(7,9);openTask();until("document.querySelector('.goal-quantity strong')?.textContent==='0'");
  check(task(routine).getDouble("targetAmount")==9&&h.js("document.querySelector('.goal-quantity').textContent.replace(/\\s/g,'').includes('0/9个')").equals("true"),"Actual task detail shows today 0/9 after yesterday 9/7");
  click(history("task")+">summary");until("document.querySelectorAll("+JSONObject.quote(history("task")+" ol li")+").length===2");
  check(hasDay("task",yesterday,"9 / 7 个")&&hasDay("task",today,"0 / 9 个"),"Actual history keeps yesterday 9/7 alongside today 0/9");
  h.screenshot("daily-raised-target.png");
 }
}
