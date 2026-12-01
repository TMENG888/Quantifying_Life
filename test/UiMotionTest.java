package com.insight.quantlife.tests;
import android.app.*;import android.os.*;import android.graphics.Bitmap;import org.json.*;import java.io.*;
/** Measures in-flight transitions and cancellation, not only final screenshots. */
public class UiMotionTest extends DocumentEditorTest {
 void frame(String name)throws Exception{File dir=new File(getTargetContext().getFilesDir(),"qa");dir.mkdirs();Bitmap b=getUiAutomation().takeScreenshot();try(FileOutputStream out=new FileOutputStream(new File(dir,name))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();}
 @Override public void onStart(){Bundle result=new Bundle();try{
  if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");h=new MainHost(this);h.open();
  JSONObject task=new JSONObject().put("id","motion-task").put("kind","task").put("title","整理学习笔记").put("area","life").put("targetAmount",3).put("targetUnit","篇");
  try{h.call("goalTasks",new JSONObject().put("command","save").put("item",task).put("expectedVersion",JSONObject.NULL));}catch(Exception existing){}
  h.js("GoalTasksUI.open();GoalTasksUI.load({force:true})");until("!!document.querySelector('[data-goal-open=motion-task]')");Thread.sleep(350);
  h.js("window.__motionSamples=[];window.__watch=true;function motionFrame(){if(!__watch)return;const out=document.querySelector('.view-outgoing'),editor=document.querySelector('#editor');__motionSamples.push({at:performance.now(),out:out?Number(getComputedStyle(out).opacity):null,dialog:editor.open?Number(getComputedStyle(editor).opacity):null,animations:document.getAnimations().length});requestAnimationFrame(motionFrame)}requestAnimationFrame(motionFrame);document.querySelector('[data-goal-open=motion-task]').click()");
  Thread.sleep(85);frame("motion-page-mid.png");Thread.sleep(330);
  check(h.js("__motionSamples.some(s=>s.out>0&&s.out<1)").equals("true"),"page departure has intermediate opacity frames");check(h.js("!document.querySelector('.view-outgoing')").equals("true"),"outgoing page clone removed");
  h.js("document.querySelector('[data-goal-edit]').click()");Thread.sleep(320);h.js("document.querySelector('#close-editor').click()");
  check(h.js("document.querySelector('#editor').open && document.querySelector('#editor').hasAttribute('data-ui-dismissing')").equals("true"),"editor stays mounted during closing motion");Thread.sleep(70);frame("motion-dialog-mid.png");until("!document.querySelector('#editor').open");
  check(h.js("__motionSamples.some(s=>s.dialog>0&&s.dialog<1)").equals("true"),"modal open/close has intermediate frames");
  h.js("GoalTasksUI.edit();document.querySelector('#close-editor').click();GoalTasksUI.edit();document.querySelector('#goal-title').value='新的草稿'");Thread.sleep(450);
  check(h.js("document.querySelector('#editor').open && document.querySelector('#goal-title').value==='新的草稿'").equals("true"),"rapid reopen keeps new draft and cancels stale close");h.js("document.querySelector('#close-editor').click()");until("!document.querySelector('#editor').open");
  h.js("GoalTasksUI.open();GoalTasksUI.open('motion-task');GoalTasksUI.open();GoalTasksUI.open('motion-task')");Thread.sleep(450);
  check(h.js("!document.querySelector('.view-outgoing') && document.querySelectorAll('[id=goal-root]').length===1 && !document.getAnimations().some(a=>a.playState==='running')").equals("true"),"rapid navigation cleans snapshots and animations");
  h.js("window.__origMatch=matchMedia;window.matchMedia=q=>q.includes('prefers-reduced-motion')?{matches:true}:__origMatch(q);GoalTasksUI.edit();document.querySelector('#close-editor').click()");check(h.js("!document.querySelector('#editor').open").equals("true"),"reduced motion dismisses without waiting");h.js("window.matchMedia=__origMatch;__watch=false");
  check(h.js("ViewMotion.stats().active===0").equals("true"),"no residual motion jobs");
  String samples=new JSONArray("["+h.js("JSON.stringify(__motionSamples)")+"]").getString(0);try(FileOutputStream out=new FileOutputStream(new File(getTargetContext().getFilesDir(),"qa/motion-frames.json"))){out.write(samples.getBytes("UTF-8"));}
  result.putString("stream","PASS UiMotionTest "+passed+" checks\n");finish(Activity.RESULT_OK,result);
 }catch(Throwable ex){result.putString("stream","FAIL UiMotionTest "+android.util.Log.getStackTraceString(ex));finish(Activity.RESULT_CANCELED,result);}}
}
