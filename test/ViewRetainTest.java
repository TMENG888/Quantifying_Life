package com.insight.quantlife.tests;
import android.app.*;import android.os.*;
public class ViewRetainTest extends DocumentEditorTest {
 @Override public void onStart(){Bundle result=new Bundle();try{h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};ViewRuntime.stop();window.__host=document.createElement('main');__host.style.cssText='height:500px;width:320px';document.body.append(__host);window.__oldReduced=ViewMotion.reduced;ViewMotion.reduced=()=>false;window.__animate=Element.prototype.animate;Element.prototype.animate=function(){return {cancel(){},onfinish:null}};window.__clone=Node.prototype.cloneNode;window.__cloneCount=0;Node.prototype.cloneNode=function(...args){__cloneCount++;return __clone.apply(this,args)};window.__html=Array.from({length:2000},(_,i)=>'<p data-record=\"stress-'+i+'\">记录 '+i+'</p>').join('');ViewRuntime.render(__host,__html,'retain-a',{cache:true});window.__first=__host.firstChild;ViewRuntime.render(__host,'<p id=\"retain-b\">下一页</p>','retain-b',{cache:true});");
  check(h.js("__cloneCount===0").equals("true"),"2000-row transition does not clone DOM");
  check(h.js("!!document.querySelector('.view-outgoing') && document.querySelector('.view-outgoing').firstChild===__first").equals("true"),"outgoing animation uses original page nodes");
  h.js("ViewRuntime.render(__host,__html,'retain-a',{cache:true,direction:'back'});");check(h.js("__host.firstChild===__first && __host.children.length===2000").equals("true"),"rapid back restores original cached nodes");
  h.js("ViewRuntime.stop()");check(h.js("!document.querySelector('.view-outgoing')").equals("true"),"cancelling transition cleans outgoing surface");
  h.js("ViewRuntime.render(__host,'<p id=\"retain-b\">下一页</p>','retain-b',{cache:true});");Thread.sleep(450);check(h.js("!document.querySelector('.view-outgoing')").equals("true"),"missing finish callback has bounded cleanup");
  h.js("ViewRuntime.render(__host,__html,'retain-a',{cache:true});ViewRuntime.stop();Node.prototype.cloneNode=__clone;Element.prototype.animate=__animate;ViewMotion.reduced=__oldReduced;__host.remove()");
  result.putString("stream","PASS ViewRetainTest "+passed+" checks\n");finish(Activity.RESULT_OK,result);
 }catch(Throwable error){result.putString("stream","FAIL ViewRetainTest "+android.util.Log.getStackTraceString(error));finish(Activity.RESULT_CANCELED,result);}}
}
