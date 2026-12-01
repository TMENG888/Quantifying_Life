package com.insight.quantlife;
import android.content.*;import android.os.*;
/** Cooperative admission, never blocks the UI or holds a database lock while waiting. */
public final class WikiWorkPolicy {
 private static volatile boolean foreground,editing;private static volatile long touched,heartbeat;private static volatile int network;
 public static void foreground(boolean value){foreground=value;editing=false;if(value)touch();}
 public static void touch(){touched=SystemClock.elapsedRealtime();}
 public static void activity(boolean busy){editing=busy;heartbeat=SystemClock.elapsedRealtime();if(busy)touch();}
 public static synchronized void network(boolean start){network=Math.max(0,network+(start?1:-1));if(!start)touch();}
 public static boolean interacting(){long now=SystemClock.elapsedRealtime();return foreground&&(network>0||now-touched<8000||(editing&&now-heartbeat<15000));}
 public static void checkpoint()throws InterruptedException{if(Thread.currentThread().isInterrupted()||interacting())throw new InterruptedException("用户操作优先，稍后继续");}
 public static boolean paused(Context c){return c.getSharedPreferences("wiki-pipeline",0).getBoolean("paused",false);}
 public static void pause(Context c,boolean value){c.getSharedPreferences("wiki-pipeline",0).edit().putBoolean("paused",value).apply();}
 /** Legacy discovery preferences must never restart broad conflict/gap audits after upgrade. */
 public static boolean discoveryEnabled(Context c){return false;}
 public static void discoveryEnabled(Context c,boolean value){if(value)throw new IllegalArgumentException("自动知识发现已停用；Wiki 继续整理原文并用于有来源的回答");c.getSharedPreferences("wiki-pipeline",0).edit().remove("discovery-opt-in-v1").apply();}
 public static String reason(Context c){if(paused(c))return "后台整理已暂停";if(interacting())return "优先响应当前操作，空闲后继续";Intent battery=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(battery!=null){int level=battery.getIntExtra(BatteryManager.EXTRA_LEVEL,100),scale=battery.getIntExtra(BatteryManager.EXTRA_SCALE,100);boolean plugged=battery.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)>0;if(!plugged&&scale>0&&level*100/scale<15)return "电量较低，充电或电量恢复后继续";}return "";}
 private WikiWorkPolicy(){}
}
