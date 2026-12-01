package com.insight.quantlife.tests;
import android.app.*;import android.os.*;import org.json.*;
/** Measure the actual rendered shared tab row across record types; no data or model writes. */
public final class RecordTabAlignmentTest extends DocumentEditorTest{
 final String[] tabs={"learning","work","thoughts","creation","xinyi"};int originalWidth;
 JSONObject metrics()throws Exception{return new JSONObject(h.js("(()=>{const nav=document.querySelector('.record-navigation'),row=document.querySelector('.record-tabs'),button=row.querySelector('button'),r=document.createRange();r.selectNodeContents(button);const a=row.getBoundingClientRect(),b=button.getBoundingClientRect(),t=r.getBoundingClientRect(),n=nav.getBoundingClientRect(),p=getComputedStyle(document.querySelector('#main'));return {top:a.top,bottom:a.bottom,left:a.left,right:a.right,height:a.height,buttonHeight:b.height,textTop:t.top,textBottom:t.bottom,navTop:n.top,paddingTop:parseFloat(p.paddingTop),scrollY};})()"));}
 void scan(String stage)throws Exception{
  JSONObject reference=null;
  for(String tab:tabs){click("[data-record-tab='"+tab+"']");h.js("window.scrollTo(0,0)");Thread.sleep(220);JSONObject m=metrics();Bundle report=new Bundle();report.putString("stream",stage+" "+tab+" "+m+"\n");sendStatus(0,report);
   if(tab.equals("learning"))reference=m;
   if(!phase.equals("probe")){for(String k:new String[]{"top","bottom","left","right","height","buttonHeight","textTop","textBottom","navTop","paddingTop"})check(Math.abs(m.getDouble(k)-reference.getDouble(k))<1,stage+" "+tab+" matches shared "+k);}
   if(stage.equals("phone")&&(tab.equals("learning")||tab.equals("work")||tab.equals("thoughts")))h.screenshot("record-tabs-"+phase+"-"+tab+".png");
  }
 }
 @Override public void onStart(){Bundle b=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Disposable emulator required");h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{}");click("[data-page=records]");scan("phone");if(!phase.equals("probe")){originalWidth=h.web.getLayoutParams().width;runOnMainSync(()->{android.view.ViewGroup.LayoutParams p=h.web.getLayoutParams();p.width=Math.round(320*getTargetContext().getResources().getDisplayMetrics().density);h.web.setLayoutParams(p);});Thread.sleep(250);scan("small");runOnMainSync(()->{android.view.ViewGroup.LayoutParams p=h.web.getLayoutParams();p.width=Math.round(720*getTargetContext().getResources().getDisplayMetrics().density);h.web.setLayoutParams(p);});Thread.sleep(250);scan("wide");}ok=true;b.putString("stream","PASS RecordTabAlignmentTest "+phase+": "+passed+" checks\n");}catch(Throwable e){b.putString("stream","FAIL RecordTabAlignmentTest "+phase+" after "+passed+": "+android.util.Log.getStackTraceString(e));}finally{try{if(h!=null)runOnMainSync(()->h.activity.finish());}catch(Exception ignored){}}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,b);}
}
