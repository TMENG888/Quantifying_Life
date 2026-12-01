package com.insight.quantlife.tests;
import android.app.Activity;import android.os.*;import org.json.*;import java.util.*;
/** Real WebView toolbar transitions and save/reopen on disposable emulator. */
public final class ReaderToolbarTest extends DocumentEditorTest {
 final List<String> ids=new ArrayList<>();
 void toolbar(boolean read,String label)throws Exception{
  check(h.js("(()=>{const shown=id=>!!document.querySelector(id).getClientRects().length;return shown('#doc-back')&&shown('#doc-mode')==="+read+"&&(!"+read+"||document.querySelector('#doc-mode').textContent==="+JSONObject.quote("编辑")+")&&shown('#doc-explain')==="+read+"&&['#doc-undo','#doc-redo','#doc-save'].every(id=>shown(id)==="+(!read)+");})()").equals("true"),label+" exposes only actions for current mode");
  check(h.js("(()=>{const buttons=[...document.querySelectorAll('.document-top button')].filter(b=>b.getClientRects().length),rects=buttons.map(b=>b.getBoundingClientRect());return rects.every(r=>r.width>=44&&r.height>=44&&r.left>=0&&r.right<=innerWidth+1)&&rects.every((r,i)=>!i||r.left>=rects[i-1].right);})()").equals("true"),label+" touch targets fit without overlap");
 }
 void checks()throws Exception{
  h=new MainHost(this);h.open();h.js("AutoWiki.kick=()=>{};AutoWiki.resume=()=>{}");
  for(String type:new String[]{"learning","work_note","idea","creation","xinyi"}){
   open(type);String id=new JSONArray("["+h.js("RecordEditor.illustrationRecordId()")+"]").getString(0);ids.add(id);
   String note="原有正文和格式必须完整保留。\n\n第二段包含学习与工作的实际内容。";
   input("工具栏验证 "+type+" "+System.currentTimeMillis(),note);toolbar(false,type+" initial editor");
   h.tap("#doc-save",false);until("!!document.querySelector('#doc-read').getClientRects().length&&!document.querySelector('#doc-save').disabled");toolbar(true,type+" reading");
   check(h.js("!!document.querySelector('#doc-prev').getClientRects().length&&!!document.querySelector('#doc-next').getClientRects().length").equals("true"),type+" keeps pagination controls");
   check(h.js("(()=>{const f=document.querySelector('#doc-read>footer'),t=document.querySelector('.document-top'),v=document.querySelector('#doc-viewport'),a=f.getBoundingClientRect(),b=t.getBoundingClientRect(),c=v.getBoundingClientRect();return Math.abs(a.left-b.left)<1&&Math.abs(a.right-b.right)<1&&c.left>a.left&&c.right<a.right&&c.bottom<=a.top+1&&getComputedStyle(f).backgroundColor===getComputedStyle(t).backgroundColor;})()").equals("true"),type+" pagination background spans the header width and leaves body unobscured");
   if(type.equals("creation"))h.screenshot("reader-toolbar-reading.png");
   h.tap("#doc-mode",false);until("!!document.querySelector('#doc-edit-scroll').getClientRects().length");toolbar(false,type+" returned editor");
   if(type.equals("creation"))h.screenshot("reader-toolbar-editing.png");
   h.tap("#doc-save",false);until("document.querySelector('#doc-mode').textContent==='编辑'&&!document.querySelector('#doc-save').disabled");toolbar(true,type+" saved reader");
   JSONObject saved=record(id);check(saved.getString("note").equals(note),type+" save retains full body");close();
   h.js("RecordEditor.open("+saved.toString()+",null,"+JSONObject.quote(type)+",true)");until("!!document.querySelector('#doc-flow')");toolbar(true,type+" reopened reader");close();
  }
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Disposable emulator required");checks();ok=true;out.putString("stream","PASS ReaderToolbarTest: "+passed+" checks\n");}catch(Throwable error){try{if(h!=null)h.screenshot("reader-toolbar-failure.png");}catch(Exception ignored){}out.putString("stream","FAIL ReaderToolbarTest after "+passed+": "+android.util.Log.getStackTraceString(error));}finally{try{if(h!=null){for(String id:ids){h.call("deleteRecord",new JSONObject().put("id",id));h.call("clearDocumentDraft",new JSONObject().put("id",id));}runOnMainSync(()->h.activity.finish());}}catch(Exception error){ok=false;out.putString("stream",out.getString("stream","")+" cleanup: "+error);}}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
