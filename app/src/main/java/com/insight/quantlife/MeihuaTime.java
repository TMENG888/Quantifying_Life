package com.insight.quantlife;

import android.icu.util.Calendar;
import android.icu.util.ChineseCalendar;
import android.icu.util.TimeZone;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONObject;

/** Offline Chinese lunar conversion. One captured instant, Beijing civil-day convention. */
public final class MeihuaTime {
 private MeihuaTime() {}
 public static JSONObject snapshot(long timestamp) throws Exception {
  if(timestamp<0)throw new Exception("起卦时间无效");
  java.util.TimeZone zone=java.util.TimeZone.getTimeZone("Asia/Shanghai");
  java.util.Calendar solar=java.util.Calendar.getInstance(zone,Locale.ROOT);
  solar.setTimeInMillis(timestamp);
  int year=solar.get(java.util.Calendar.YEAR);
  if(year<1901||year>2100)throw new Exception("农历起卦支持1901至2100年");
  ChineseCalendar lunar=new ChineseCalendar(TimeZone.getTimeZone("Asia/Shanghai"));
  lunar.setTimeInMillis(timestamp);
  int cycle=lunar.get(Calendar.YEAR),month=lunar.get(Calendar.MONTH)+1,day=lunar.get(Calendar.DAY_OF_MONTH);
  int branch=(cycle-1)%12+1,hour=(solar.get(java.util.Calendar.HOUR_OF_DAY)+1)/2%12+1;
  boolean leap=lunar.get(Calendar.IS_LEAP_MONTH)==1;
  String branches="子丑寅卯辰巳午未申酉戌亥",stems="甲乙丙丁戊己庚辛壬癸";
  SimpleDateFormat fmt=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.ROOT);fmt.setTimeZone(zone);
  JSONObject parts=new JSONObject().put("year",lunar.get(Calendar.EXTENDED_YEAR)-2637)
   .put("yearName",""+stems.charAt((cycle-1)%10)+branches.charAt(branch-1))
   .put("yearBranch",String.valueOf(branches.charAt(branch-1))).put("yearNumber",branch)
   .put("month",month).put("day",day).put("isLeapMonth",leap)
   .put("hourBranch",String.valueOf(branches.charAt(hour-1))).put("hourNumber",hour);
  return new JSONObject().put("timestamp",timestamp).put("timeZone","Asia/Shanghai")
   .put("solarTime",fmt.format(new Date(timestamp))).put("lunar",parts);
 }
}
