package com.insight.quantlife;

import org.json.JSONArray;
import org.json.JSONObject;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.*;

/** Non-destructive daily views over the original progress ledger. */
public final class GoalDaily {
    private GoalDaily() {}
    private static final ThreadLocal<SimpleDateFormat> DAY_FORMAT=new ThreadLocal<SimpleDateFormat>(){protected SimpleDateFormat initialValue(){return new SimpleDateFormat("yyyy-MM-dd",Locale.ROOT);}};
    public static String day(long at) {SimpleDateFormat f=DAY_FORMAT.get();TimeZone zone=TimeZone.getDefault();if(!f.getTimeZone().equals(zone))f.setTimeZone(zone);return f.format(new Date(at));}
    private static String validDay(Object value) throws Exception {
        if(!(value instanceof String))throw new Exception("每日任务日期格式无效");String s=(String)value;
        if(!s.matches("(?:19|20|21|22)\\d{2}-\\d{2}-\\d{2}"))throw new Exception("每日任务日期无效");
        SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd",Locale.ROOT);f.setLenient(false);ParsePosition pos=new ParsePosition(0);Date d=f.parse(s,pos);
        if(d==null||pos.getIndex()!=s.length()||!f.format(d).equals(s))throw new Exception("每日任务日期无效");return s;
    }
    // Resolve the current hierarchy without overwriting the child's own preference.
    private static boolean effective(JSONObject item,Map<String,JSONObject> byId){
        Set<String> seen=new HashSet<>();
        while(item!=null&&seen.add(item.optString("id"))){
            if(item.optBoolean("repeatDaily"))return true;
            item=byId.get(item.optString("parentId"));
        }
        return false;
    }
    public static Set<String> prepare(List<JSONObject> rows,long now)throws Exception{
        Set<String> changed=new HashSet<>();String today=day(now);
        Map<String,JSONObject> byId=new HashMap<>();
        for(JSONObject r:rows)byId.put(r.getString("id"),r);
        for(JSONObject r:rows){boolean enabled=effective(r,byId),was=r.optBoolean("dailyEffective");if(!enabled&&!was&&!r.has("dailyEffective"))continue;String before=r.toString();
            boolean legacyInherited=!r.optBoolean("routineIndependent")&&was&&!enabled&&!r.optString("parentId").isEmpty();
            if(enabled&&was)raiseTarget(r,rows,today);
            r.put("routineIndependent",true);
            JSONArray periods=r.optJSONArray("routinePeriods");if(periods==null)periods=new JSONArray();
            if(enabled){
                if(!was||periods.length()==0){
                    String first=today;if(periods.length()==0){JSONArray entries=r.optJSONArray("entries");if(entries!=null)for(int i=0;i<entries.length();i++){String date=day(entries.getJSONObject(i).optLong("at",now));if(date.compareTo(first)<0)first=date;}
                        if(r.optBoolean("manualCompleted")&&r.optLong("completedAt")>0){String date=day(r.getLong("completedAt"));if(date.compareTo(first)<0)first=date;}}
                    if(r.optBoolean("manualCompleted")&&r.optLong("completedAt")>0)setCompletion(r,day(r.getLong("completedAt")),true);
                    if(periods.length()>0){JSONObject last=periods.getJSONObject(periods.length()-1);if(last.optString("end").equals(today)){last.put("end","");}else periods.put(new JSONObject().put("start",first).put("end",""));}
                    else periods.put(new JSONObject().put("start",first).put("end",""));
                    r.put("routinePeriods",periods);r.remove("routineStoppedOn");
                }
                if(!r.optString("routineSeenDay").equals(today)){r.put("status","active");r.remove("completedAt");}
                r.put("dailyEffective",true).put("routineDate",today).put("routineSeenDay",today);r.remove("manualCompleted");
                JSONArray targets=r.optJSONArray("routineTargets");if(targets==null)targets=new JSONArray();
                JSONObject last=targets.length()>0?targets.getJSONObject(targets.length()-1):null;
                if(last==null||last.optDouble("targetAmount")!=r.optDouble("targetAmount")||!last.optString("targetUnit").equals(r.optString("targetUnit"))||!last.optString("title").equals(r.optString("title"))){
                    String date=last==null?periods.getJSONObject(0).getString("start"):today;
                    JSONObject target=new JSONObject().put("date",date).put("targetAmount",r.optDouble("targetAmount")).put("targetUnit",r.optString("targetUnit")).put("title",r.optString("title"));
                    if(last!=null&&last.getString("date").equals(date))targets.put(targets.length()-1,target);else targets.put(target);
                    r.put("routineTargets",targets);
                }
            }else if(was){
                if(periods.length()>0)periods.getJSONObject(periods.length()-1).put("end",today);
                r.put("routinePeriods",periods).put("routineStoppedOn",today).put("dailyEffective",false).put("routineDate","");
                if(completed(r,today))r.put("manualCompleted",true);else r.remove("manualCompleted");
            }else if(r.has("dailyEffective")){r.put("dailyEffective",false).put("routineDate","");}
            if(legacyInherited){r.remove("routineStoppedOn");JSONArray completions=r.optJSONArray("routineCompletions");if(completions!=null&&completions.length()>0){r.put("manualCompleted",true);if(!r.has("completedAt"))r.put("completedAt",new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.ROOT).parse(completions.getString(completions.length()-1)+" 12:00").getTime());}}
            if(!before.equals(r.toString()))changed.add(r.getString("id"));
        }
        return changed;
    }
    private static String unit(String value){return value.trim().equals("项成果")?"项":value.trim();}
    private static void datedAmounts(JSONObject r,List<JSONObject> rows,String from,String until,Map<String,Double> amounts,Set<String> path)throws Exception{
        if(!path.add(r.getString("id")))return;
        JSONArray entries=r.optJSONArray("entries");if(entries!=null)for(int i=0;i<entries.length();i++){JSONObject e=entries.getJSONObject(i);String d=day(e.optLong("at"));if(d.compareTo(from)>=0&&d.compareTo(until)<0)amounts.put(d,amounts.getOrDefault(d,0d)+e.optDouble("amount"));}
        for(JSONObject child:rows)if(child.optString("parentId").equals(r.getString("id"))&&r.optDouble("targetAmount")>0&&child.optDouble("targetAmount")>0&&unit(r.optString("targetUnit")).equals(unit(child.optString("targetUnit"))))datedAmounts(child,rows,from,until,amounts,path);
        path.remove(r.getString("id"));
    }
    /** Only closed days can raise a routine's target. Never substitute lifetime totals for daily effort. */
    private static void raiseTarget(JSONObject r,List<JSONObject> rows,String today)throws Exception{
        String seen=r.optString("routineSeenDay");double target=r.optDouble("targetAmount");
        if(seen.isEmpty()||seen.compareTo(today)>=0||target<=0)return;
        TreeMap<String,Double> amounts=new TreeMap<>();datedAmounts(r,rows,seen,today,amounts,new HashSet<>());
        JSONArray targets=r.optJSONArray("routineTargets");if(targets==null)targets=new JSONArray();
        for(Map.Entry<String,Double> entry:amounts.entrySet()){
            double actual=entry.getValue();if(!Double.isFinite(actual)||actual>1e9||actual<=target+1e-9)continue;
            if(targets.length()==0)targets.put(new JSONObject().put("date",seen).put("targetAmount",target).put("targetUnit",r.optString("targetUnit")).put("title",r.optString("title")));
            Calendar next=Calendar.getInstance();next.setTime(new SimpleDateFormat("yyyy-MM-dd",Locale.ROOT).parse(entry.getKey()));next.add(Calendar.DAY_OF_MONTH,1);String effective=day(next.getTimeInMillis());
            JSONObject snapshot=new JSONObject().put("date",effective).put("targetAmount",actual).put("targetUnit",r.optString("targetUnit")).put("title",r.optString("title"));
            JSONObject last=targets.getJSONObject(targets.length()-1);if(last.optString("date").compareTo(effective)>0)continue;
            if(last.optString("date").equals(effective))targets.put(targets.length()-1,snapshot);else targets.put(snapshot);
            target=actual;r.put("targetAmount",target).put("routineTargets",targets);
        }
    }
    public static double amount(JSONObject r,long now){
        String scope=r.optBoolean("dailyEffective")?day(now):r.optString("routineStoppedOn");if(scope.isEmpty())return r.optDouble("actualAmount");
        double amount=0;JSONArray entries=r.optJSONArray("entries");if(entries!=null)for(int i=0;i<entries.length();i++){JSONObject ev=entries.optJSONObject(i);if(ev==null)continue;String date=day(ev.optLong("at"));if(r.optBoolean("dailyEffective")?date.equals(scope):date.compareTo(scope)>=0)amount+=ev.optDouble("amount");}return amount;
    }
    public static boolean completed(JSONObject r,String date){JSONArray a=r.optJSONArray("routineCompletions");if(a!=null)for(int i=0;i<a.length();i++)if(date.equals(a.optString(i)))return true;return false;}
    public static void setCompletion(JSONObject r,String date,boolean enabled)throws Exception{JSONArray prior=r.optJSONArray("routineCompletions"),out=new JSONArray();TreeSet<String> dates=new TreeSet<>();if(prior!=null)for(int i=0;i<prior.length();i++)dates.add(prior.getString(i));if(enabled)dates.add(date);else dates.remove(date);for(String s:dates)out.put(s);r.put("routineCompletions",out);}
    public static boolean manualComplete(JSONObject r,long now){return r.optBoolean("dailyEffective")?completed(r,day(now)):r.optBoolean("manualCompleted");}
    public static void checkDate(JSONObject request,JSONObject r,long now)throws Exception{if(request.has("routineDate")&&!(request.get("routineDate") instanceof String))throw new Exception("每日任务日期格式无效");if(r.optBoolean("dailyEffective")&&request.has("routineDate")&&!request.optString("routineDate").equals(day(now)))throw new Exception("日期已切换，请重新打开今日任务后登记");}
    public static final String[] FIELDS={"dailyEffective","routineIndependent","routineDate","routineSeenDay","routinePeriods","routineStoppedOn","routineTargets","routineCompletions"};
    public static void preserve(JSONObject old,JSONObject target)throws Exception{for(String key:FIELDS)if(old.has(key))target.put(key,old.get(key));}
    public static void restore(JSONObject source,JSONObject target)throws Exception{
        if(source.has("routineIndependent")){if(!(source.get("routineIndependent") instanceof Boolean))throw new Exception("每日重复设置无效");target.put("routineIndependent",source.getBoolean("routineIndependent"));}
        if(source.has("dailyEffective")&&!(source.get("dailyEffective") instanceof Boolean))throw new Exception("每日任务状态无效");
        JSONArray periods=source.optJSONArray("routinePeriods");if(source.has("routinePeriods")&&periods==null)throw new Exception("每日任务周期格式无效");
        if(periods!=null){if(periods.length()>50000)throw new Exception("每日任务周期过多");JSONArray clean=new JSONArray();String previousEnd="";for(int i=0;i<periods.length();i++){JSONObject p=periods.getJSONObject(i);String start=validDay(p.get("start")),end=p.getString("end");if(!end.isEmpty())validDay(end);if(!end.isEmpty()&&end.compareTo(start)<0||i>0&&(previousEnd.isEmpty()||start.compareTo(previousEnd)<0))throw new Exception("每日任务周期重叠或倒序");clean.put(new JSONObject().put("start",start).put("end",end));previousEnd=end;}target.put("routinePeriods",clean);}
        for(String key:new String[]{"routineDate","routineSeenDay","routineStoppedOn"})if(source.has(key)){String value=source.getString(key);if(!value.isEmpty())validDay(value);target.put(key,value);}
        if(source.has("routineCompletions")){JSONArray a=source.getJSONArray("routineCompletions");if(a.length()>50000)throw new Exception("每日完成记录过多");TreeSet<String> dates=new TreeSet<>();JSONArray clean=new JSONArray();for(int i=0;i<a.length();i++){String d=validDay(a.get(i));if(!dates.add(d))throw new Exception("每日完成日期重复");clean.put(d);}target.put("routineCompletions",clean);}
        if(source.has("routineTargets")){JSONArray a=source.getJSONArray("routineTargets");if(a.length()>50000)throw new Exception("每日目标快照过多");JSONArray clean=new JSONArray();String prior="";for(int i=0;i<a.length();i++){JSONObject t=a.getJSONObject(i);String date=validDay(t.get("date")),unit=t.getString("targetUnit"),title=t.getString("title");Object value=t.get("targetAmount");if(!(value instanceof Number))throw new Exception("每日目标数量无效");double amount=((Number)value).doubleValue();if(!Double.isFinite(amount)||amount<0||amount>1e9||unit.length()>20||title.length()>300||amount>0&&unit.isEmpty()||date.compareTo(prior)<=0)throw new Exception("每日目标快照无效");clean.put(new JSONObject().put("date",date).put("targetAmount",amount).put("targetUnit",unit).put("title",title));prior=date;}target.put("routineTargets",clean);}
        if(source.has("dailyEffective"))target.put("dailyEffective",source.getBoolean("dailyEffective"));
        if(target.optBoolean("dailyEffective")&&(periods==null||periods.length()==0||!periods.getJSONObject(periods.length()-1).optString("end").isEmpty()))throw new Exception("每日任务缺少有效周期");
    }
}
