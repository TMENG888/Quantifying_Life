package com.insight.quantlife.tests;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import com.insight.quantlife.WikiWorkPolicy;
import org.json.JSONObject;

/** Exercises the signed WebView assets and the actual SQLite bridge on a disposable emulator. */
public final class PersonalKnowledgeFlowTest extends DocumentEditorTest {
    JSONObject original;
    String fixture="qa-knowledge-"+System.currentTimeMillis();
    final String selector="window.kq=s=>document.querySelector('#personal-knowledge > div')?.shadowRoot?.querySelector(s)";
    void action(String action)throws Exception{
        String node="kq("+JSONObject.quote("[data-action=\""+action+"\"]")+")";
        until("!!"+node);
        h.js(node+".click()");
    }
    void fill(String field,String value)throws Exception{
        h.js("kq("+JSONObject.quote(field)+").value="+JSONObject.quote(value));
    }
    void submit()throws Exception{h.js("kq('form').requestSubmit()");}
    JSONObject read()throws Exception{return (JSONObject)h.call("personalKnowledgeRead",new JSONObject());}
    void settled()throws Exception{
        h.js("window.__flushed=false;PersonalKnowledge.flush().then(()=>window.__flushed=true)");
        until("window.__flushed");
    }
    void checks()throws Exception{
        h=new MainHost(this);h.open();original=read();
        if(!original.isNull("data")&&original.getJSONObject("data").getJSONArray("themes").length()>0)throw new Exception("Requires empty knowledge test fixture");
        click("[data-page=knowledge]");h.js(selector);
        action("createTheme");fill("[name=title]","纸上读书");submit();
        action("mapChild");fill("[name=title]","怎么核验证据？");submit();
        action("mapSibling");fill("[name=title]","怎样迁移应用？");submit();
        action("mapNode:0");action("new");
        check(h.js("!!kq('#name')&&!!kq('#body')").equals("true"),"A leaf opens the first card editor in one tap");
        fill("#name","核验出处");fill("#body","回到材料核对论据");submit();
        action("mapNode:1");action("link:1");action("attach:0");
        check(h.js("!!kq('[data-action=mapCards]')").equals("true"),"A second leaf links an existing card directly");
        action("themeMenu");action("sources");action("book");fill("[name=book]","读书样本");fill("[name=location]","第 48 页");submit();
        settled();JSONObject model=read().getJSONObject("data");
        check(model.getJSONArray("themes").getJSONObject(0).getJSONArray("sources").length()==1,"Independent theme, card and book source persisted");
        h.js("kq('details').open=false;kq('.map-fit').click()");h.screenshot("knowledge-map.png");
        action("back");action("shelf:flows");action("sopCreate");action("sopTemplate");action("sopStep:1");
        check(h.js("kq('.step-toggle[aria-expanded=true]')?.dataset.action==='sopStep:1'&&!!kq('.sop-spec')").equals("true"),"Expanded SOP detail identifies the selected step");
        action("sopStep:1");check(h.js("!kq('.step-toggle[aria-expanded=true]')&&!kq('.sop-spec')").equals("true"),"Second tap collapses the step");
        action("sopStep:1");action("sopStart");action("sopLog");
        fill("[name=output]","手写问候语");fill("[name=minutes]","32");fill("[name=sent]","5");submit();
        action("sopVersions");action("sopCopy");action("sopEdit:1");fill("[name=standard]","AI 起草，人工结合 JD 核对");submit();
        action("sopVersions");action("sopCompare");
        check(h.js("kq('#sop-comparison').textContent.includes('AI 起草')&&kq('#sop-comparison').textContent.includes('32 分钟')").equals("true"),"Version comparison shows changed standard and V1 observations");
        h.screenshot("knowledge-versions.png");action("close");action("sopVersions");action("sopSwitch:1");action("sopFinish");action("sopStep:1");action("sopEdit:1");fill("[name=standard]","人工核对后发送");submit();settled();
        JSONObject sop=read().getJSONObject("data").getJSONArray("sops").getJSONObject(0);
        check(sop.getInt("active")==1&&sop.getJSONArray("versions").length()==2,"Switch back and edit V1 without modifying V2");
        check(sop.getJSONArray("sessions").getJSONObject(0).getJSONObject("snapshot").getJSONArray("steps").getJSONObject(1).getString("standard").contains("手写"),"Execution keeps its original standard");
        // Exercise the native backup restore transaction and compare-and-swap semantics.
        JSONObject row=read(),payload=new JSONObject().put("records",new org.json.JSONArray());
        payload.put("knowledgeRestore",new JSONObject().put("revision",row.getInt("revision")).put("data",row.getJSONObject("data")));
        h.call("import",payload);
        check(read().getJSONObject("data").toString().equals(row.getJSONObject("data").toString()),"Native backup restore preserves semantic graph, sources and SOP snapshots");
        boolean rejected=false;
        try{h.call("personalKnowledgeSave",payload.getJSONObject("knowledgeRestore"));}catch(Exception expected){rejected=true;}
        check(rejected,"Stale saves cannot overwrite restored knowledge");
        // Simulate the JS acknowledgement after the normal restore operation.
        h.js("PersonalKnowledge.restored("+read()+")");
        org.json.JSONObject record=new JSONObject().put("id",fixture).put("type","learning").put("recordCollection","learning").put("date","2026-12-12").put("title","原文材料").put("note","第一段说明核对引用的方法。").put("tags",new org.json.JSONArray()).put("source","manual").put("createdAt",System.currentTimeMillis());
        h.call("saveRecord",new JSONObject().put("record",record));
        h.js("RecordEditor.open("+record+",null,'learning',true,'learning')");
        until("!!document.querySelector('#doc-info')");click("#doc-info");click("#doc-sort-knowledge");
        until("!!kq('form select[name=theme]')");h.js("kq('[name=theme]').value='0';kq('[name=theme]').dispatchEvent(new Event('change'))");submit();
        settled();action("openSource:1");until("!!document.querySelector('#doc-flow .doc-source')&&document.querySelector('#editor').open");check(true,"Reader attaches a real source and reopens it");
        click("#doc-back");until("!document.querySelector('#editor').open");check(h.js("!!kq('.mind-board')").equals("true"),"Closing reader returns to the map");
        click(".bottom-nav [data-page=today]");h.js("const d=document.querySelector('#today-date');d.value='2026-12-01';d.dispatchEvent(new Event('change'))");
        click(".home-trip");until("document.querySelector('#track-date')?.value==='2026-12-01'");click("#track-back");until("document.querySelector('#today-date')?.value==='2026-12-01'");check(true,"Home and trip share the selected date in both directions");
        runOnMainSync(()->h.activity.finish());h=new MainHost(this);h.open();click("[data-page=knowledge]");h.js(selector);action("theme:0");check(h.js("kq('.mind-world').innerText.includes('怎样迁移应用')").equals("true"),"Cold reopen renders saved knowledge");
    }
    @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;boolean paused=WikiWorkPolicy.paused(getTargetContext());
        try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");WikiWorkPolicy.pause(getTargetContext(),true);checks();ok=true;out.putString("stream","PASS PersonalKnowledgeFlowTest: "+passed+" checks\n");}
        catch(Throwable err){out.putString("stream","FAIL: "+android.util.Log.getStackTraceString(err));}
        finally{if(h!=null){try{if(original!=null&&(original.isNull("data")||original.getJSONObject("data").getJSONArray("themes").length()==0)){JSONObject current=read();if(!current.isNull("data")){JSONObject empty=new JSONObject("{\"schemaVersion\":1,\"themes\":[],\"cards\":[],\"edges\":[],\"sops\":[],\"recent\":0}");h.call("personalKnowledgeSave",new JSONObject().put("revision",current.getInt("revision")).put("data",empty));}}h.call("deleteRecord",new JSONObject().put("id",fixture));}catch(Exception ignored){}runOnMainSync(()->h.activity.finish());}WikiWorkPolicy.pause(getTargetContext(),paused);}
        finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);
    }
}
