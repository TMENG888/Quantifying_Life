package com.insight.quantlife.tests;
/** Legacy regressions accept the first eligible method through the real confirmation form.
 * Method-choice blocking/restart/cancel is separately checked without this helper. */
public class MeihuaRegressionTest extends ChatMessageActionsTest {
 @Override void until(String expression)throws Exception{
  for(int i=0;i<180;i++){
   if(h.js(expression).equals("true"))return;
   if(h.js("!!document.querySelector('[data-meihua-method-form] button[type=submit]:not(:disabled)')").equals("true"))h.js("(()=>{const f=document.querySelector('[data-meihua-method-form]');f.querySelector('input[type=radio]').click();f.requestSubmit();})()");
   Thread.sleep(100);
  }
  throw new Exception("UI timeout: "+expression+"; UI: "+h.js("document.body.innerText.slice(-2200)"));
 }
}
