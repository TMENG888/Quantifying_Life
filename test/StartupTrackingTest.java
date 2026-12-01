package com.insight.quantlife.tests;
import android.app.*;import android.os.*;import android.content.*;import android.view.accessibility.AccessibilityNodeInfo;
import com.insight.quantlife.TrackingService;import org.json.*;
/** Real lifecycle, permission dialogs and foreground service; no network or synthetic locations. */
public final class StartupTrackingTest extends Instrumentation {
 MainHost h;int passed;boolean reject;
 @Override public void onCreate(Bundle b){super.onCreate(b);reject="reject".equals(b.getString("phase"));start();}
 void check(boolean value,String label)throws Exception{if(!value)throw new Exception(label);passed++;Bundle out=new Bundle();out.putString("stream","PASS "+label+"\n");sendStatus(0,out);}
 void running(boolean expected)throws Exception{for(int i=0;i<60&&TrackingService.running!=expected;i++)Thread.sleep(100);check(TrackingService.running==expected,"Foreground tracker running="+expected);}
 boolean permission(String id)throws Exception{
  for(int i=0;i<60;i++){AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();if(root!=null)for(String pkg:new String[]{"com.android.permissioncontroller","com.google.android.permissioncontroller"})for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByViewId(pkg+":id/"+id))if(n.isClickable()&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK))return true;Thread.sleep(100);}return false;
 }
 boolean permissionVisible(){AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();return root!=null&&String.valueOf(root.getPackageName()).contains("permissioncontroller");}
 void launch()throws Exception{runOnMainSync(()->{Intent i=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(getTargetContext(),"com.insight.quantlife.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);getTargetContext().startActivity(i);});Thread.sleep(500);}
 @Override public void onStart(){Bundle out=new Bundle();try{
  android.accessibilityservice.AccessibilityServiceInfo info=getUiAutomation().getServiceInfo();info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;getUiAutomation().setServiceInfo(info);
  getTargetContext().stopService(new Intent(getTargetContext(),TrackingService.class));Thread.sleep(300);
  SharedPreferences prefs=TrackingService.prefs(getTargetContext());prefs.edit().remove("startupLocationAsked").remove("startupNotificationAsked").commit();
  h=new MainHost(this);h.open();
  if(reject){
   check(!TrackingService.precise(getTargetContext()),"Permission initially absent");
   check(permission("permission_deny_button"),"App startup requests system location permission automatically");Thread.sleep(500);running(false);
   check(prefs.getBoolean("startupLocationAsked",false),"Automatic prompt attempt persisted");
   launch();check(!permissionVisible()&&!TrackingService.running,"Denied permission does not loop on launcher reentry");
   runOnMainSync(()->h.activity.finish());Thread.sleep(300);h=new MainHost(this);h.open();Thread.sleep(300);
   check(!permissionVisible()&&!TrackingService.running,"Denied permission does not loop on cold Activity restart");
   h.call("trackStart",new JSONObject());check(permission("permission_allow_foreground_only_button"),"Manual retry can grant location after automatic denial");
   if(Build.VERSION.SDK_INT>=33)check(permission("permission_deny_button"),"Notification permission can be declined independently");running(true);
   check(!TrackingService.background(getTargetContext()),"Startup does not force background location permission");
   h.call("trackStop",new JSONObject());running(false);launch();running(true);
   check(!permissionVisible(),"Notification denial does not block automatic restart or repeat prompt");
  }else{
   check(TrackingService.precise(getTargetContext()),"Existing precise permission available");running(true);
   check(prefs.getBoolean("enabled",false),"Cold launch enables tracking without visiting map");
  }
  prefs.edit().putString("message","startup-test-running-sentinel").commit();launch();
  check(prefs.getString("message","").equals("startup-test-running-sentinel"),"Repeated launcher does not restart an already running service");
  h.call("trackStop",new JSONObject());running(false);
  h.js("document.querySelector('[data-page=chat]').click()");Thread.sleep(300);h.js("document.querySelector('[data-page=tracks]').click()");Thread.sleep(300);
  check(!TrackingService.running,"Navigation leaves manual pause in place");
  ActivityMonitor monitor=addMonitor("com.insight.quantlife.MainActivity",null,false);
  runOnMainSync(()->h.activity.recreate());Activity recreated=monitor.waitForActivityWithTimeout(5000);removeMonitor(monitor);Thread.sleep(400);
  check(recreated!=null,"Real Activity recreated for lifecycle verification");h.activity=recreated;
  check(!TrackingService.running&&!permissionVisible(),"Configuration recreation does not cancel pause or reopen permission dialogs");
  launch();running(true);
  check(prefs.getBoolean("enabled",false),"Explicit desktop reentry resumes paused tracking");
  getTargetContext().stopService(new Intent(getTargetContext(),TrackingService.class));running(false);
  // New Activity is a genuine new app entry, unlike configuration recreation.
  runOnMainSync(()->h.activity.finish());Thread.sleep(300);h=new MainHost(this);h.open();running(true);
  if(!TrackingService.locationEnabled(getTargetContext())){Thread.sleep(150);check(prefs.getString("message","").contains("系统定位已关闭"),"Disabled system location remains off and reports why no points can be sampled");}
  out.putString("stream","PASS StartupTrackingTest "+(reject?"reject":"granted")+": "+passed+" checks\n");finish(Activity.RESULT_OK,out);
 }catch(Throwable e){out.putString("stream","FAIL StartupTrackingTest after "+passed+": "+e+"\n");finish(Activity.RESULT_CANCELED,out);}finally{getTargetContext().stopService(new Intent(getTargetContext(),TrackingService.class));}}
}
