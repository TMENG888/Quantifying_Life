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
    void tapMap(String action)throws Exception{
        String selector=JSONObject.quote("[data-action=\""+action+"\"]");
        org.json.JSONArray pt=new org.json.JSONArray(h.js("(()=>{const r=kq("+selector+").getBoundingClientRect();return [r.x+r.width/2,r.y+r.height/2,innerWidth]})()"));
        tapMapPoint(pt);
    }
    void tapMapPoint(org.json.JSONArray pt)throws Exception{
        int[] origin=new int[2];runOnMainSync(()->h.web.getLocationOnScreen(origin));
        float scale=h.web.getWidth()/(float)pt.getDouble(2);
        float x=origin[0]+(float)pt.getDouble(0)*scale,y=origin[1]+(float)pt.getDouble(1)*scale;
        long down=android.os.SystemClock.uptimeMillis();
        for(int event:new int[]{android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP}){
            android.view.MotionEvent motion=android.view.MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),event,x,y,0);
            motion.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);sendPointerSync(motion);motion.recycle();
        }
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
        tapMapPoint(new org.json.JSONArray(h.js("(()=>{const r=kq('.mind-board').getBoundingClientRect();return [r.left+20,r.top+20,innerWidth]})()")));
        until("kq('.mind-tools').hidden&&!kq('.mind-node[aria-pressed=true]')");
        tapMap("mapNode:-1");until("!kq('.mind-tools').hidden");
        action("mapChild");fill("[name=title]","怎么核验证据？");submit();
        action("mapSibling");fill("[name=title]","怎样迁移应用？");submit();
        action("mapChild");fill("[name=title]","连续新增子分支");
        h.js("window.firstBranchInput=kq('.mind-inline input')");
        action("mapSibling");
        check(h.js("kq('.mind-inline input')===firstBranchInput&&firstBranchInput.getRootNode().activeElement===firstBranchInput").equals("true"),
            "Adding the next sibling preserves the focused editor for the keyboard");
        fill("[name=title]","同级分支");submit();
        action("mapNode:1");action("mapDelete");
        check(h.js("!kq('[data-action=\"mapNode:1\"]')").equals("true"),"Delete removes the branch and its children immediately");
        action("mapUndo");until("!!kq('[data-action=\"mapNode:3\"]')");
        action("mapRedo");until("!kq('[data-action=\"mapNode:1\"]')");
        action("mapUndo");action("mapUndo");action("mapUndo");
        until("!!kq('[data-action=\"mapNode:1\"]')&&!kq('[data-action=\"mapNode:2\"]')");

        h.js("kq(\u0027.map-fit\u0027).click()");tapMap("mapBranchFold:-1");Thread.sleep(300);check(h.js("!kq('[data-action=\\\"mapNode:0\\\"]')").equals("true"),"Branch handle collapses descendants");
        tapMap("mapBranchFold:-1");Thread.sleep(300);tapMap("mapNode:0");tapMap("mapNode:0");until("!!kq(\u0027form input[name=title]\u0027)");check(h.js("kq('.mind-inline input').selectionStart===kq('.mind-inline input').value.length&&!kq('dialog').open").equals("true"),"Rename focuses the end of the inline title");submit();action("mapNode:0");action("new");
        check(h.js("!!kq('#name')&&!!kq('#body')").equals("true"),"A leaf opens the first card editor in one tap");
        fill("#name","核验出处");fill("#body","回到材料核对论据");submit();
        action("mapNode:1");action("link:1");action("attach:0");
        check(h.js("!!kq('[data-action=mapCards]')").equals("true"),"A second leaf links an existing card directly");
        action("themeMenu");action("sources");action("book");fill("[name=book]","读书样本");fill("[name=location]","第 48 页");submit();
        settled();JSONObject model=read().getJSONObject("data");
        check(model.getJSONArray("themes").getJSONObject(0).getJSONArray("sources").length()==1,"Independent theme, card and book source persisted");
        h.js("kq('details').open=false;kq('.map-fit').click()");h.screenshot("knowledge-map.png");
        action("back");action("shelf:flows");action("sopCreate");check(h.js("!kq('[data-action=sopTemplate]')").equals("true"),"New SOP has no template selector");
        fill("[name=title]","简历投递");fill("[name=goal]","获得面试机会");check(h.js("!kq('[name=job]')").equals("true"),"New workflow has no optional statistics checkbox");submit();
        check(h.js("!kq('.step')&&!!kq('[data-action=sopAdd]')").equals("true"),"V1 starts empty and editable");
        action("sopAdd");fill("[name=title]","制作简历");fill("[name=input]","个人经历");fill("[name=product]","简历初稿");submit();
        action("sopAdd");
        check(h.js("!kq('dialog [name=input]')&&kq('.sop-inherited-input').textContent==='简历初稿'").equals("true"),
            "A new second step previews the preceding output without a duplicate input editor");
        fill("[name=title]","制作问候语");fill("[name=standard]","结合岗位要求手写");submit();
        check(h.js("kq('.sop-spec .sop-input-source').textContent.includes('制作简历')&&kq('.sop-spec').textContent.includes('简历初稿')").equals("true"),
            "The expanded step shows the linked input and its source");
        check(h.js("kq('.step-toggle[aria-expanded=true]')?.dataset.action==='sopStep:1'&&!!kq('.sop-spec')").equals("true"),"Expanded SOP detail identifies the selected step");
        check(h.js("(()=>{const buttons=kq('.step:last-child .sop-step-tools').querySelectorAll('button');"+
            "if(Array.from(buttons,b=>b.dataset.action).join(',')!=='sopLog,sopCards:1,sopEdit:1')return false;"+
            "const rects=Array.from(buttons,b=>b.getBoundingClientRect());"+
            "return rects.every((r,i)=>r.top===rects[0].top&&r.width>=48&&r.height>=48&&(!i||r.left>=rects[i-1].right));})()").equals("true"),
            "Feedback, link and edit share a single row with separate touch targets");
        action("sopStep:1");check(h.js("!kq('.step-toggle[aria-expanded=true]')&&!kq('.sop-spec')").equals("true"),"Second tap collapses the step");
        check(h.js("!kq('.sop-step-tools')&&!kq('[data-action=sopLog]')").equals("true"),"Collapsed steps hide all actions");
        action("sopStep:0");action("sopLog");
        check(h.js("kq('select[name=stepId]').selectedIndex===1&&!!kq('.step:first-child .sop-step-tools')").equals("true"),"First step defaults to itself");
        action("close");
        action("sopStep:1");action("sopLog");
        check(h.js("kq('select[name=stepId]').selectedIndex===2").equals("true"),"Feedback follows the expanded step");
        fill("[name=output]","手写问候语");fill("[name=minutes]","32");submit();
        action("sopVersions");action("sopCopy");action("sopStep:0");action("sopEdit:0");fill("[name=product]","V2 简历定稿");submit();
        action("sopStep:1");action("sopEdit:1");fill("[name=standard]","AI 起草，人工结合 JD 核对");
        check(h.js("!kq('dialog [name=input]')&&kq('.sop-inherited-input').textContent==='V2 简历定稿'").equals("true"),
            "Changing the preceding output updates the next step within the selected version");
        submit();
        action("sopVersions");action("sopCompare");
        check(h.js("kq('#sop-comparison').textContent.includes('AI 起草')&&kq('#sop-comparison').textContent.includes('32 分钟')").equals("true"),"Version comparison shows changed standard and V1 observations");
        h.screenshot("knowledge-versions.png");action("close");action("sopVersions");action("sopSwitch:1");action("sopStep:1");action("sopEdit:1");fill("[name=standard]","人工核对后发送");submit();settled();
        JSONObject sop=read().getJSONObject("data").getJSONArray("sops").getJSONObject(0);
        check(sop.getInt("active")==1&&sop.getJSONArray("versions").length()==2&&sop.getJSONArray("versions").getJSONObject(1).getJSONArray("steps").getJSONObject(1).getString("standard").contains("AI 起草"),"Switch back and edit V1 without modifying V2");
        check(sop.getJSONArray("sessions").getJSONObject(0).getJSONObject("snapshot").getJSONArray("steps").getJSONObject(1).getString("standard").contains("手写"),"Execution keeps its original standard");
        action("sopHistory:0");check(h.js("kq('dialog').textContent.includes('结合岗位要求手写')&&kq('dialog .sop-input-source').parentNode.textContent.includes('简历初稿')").equals("true"),"Feedback preserves the original standard and linked input");
        action("sopFeedbackEdit:0");fill("[name=note]","三天后收到回信");submit();
        action("sopLog");fill("[name=note]","第二次实践");submit();settled();
        check(read().getJSONObject("data").getJSONArray("sops").getJSONObject(0).getJSONArray("history").length()==2,"Second practice appends a separate record");
        action("sopHistory:1");action("sopDelete:1");action("sopDeleteConfirm:1");settled();
        check(h.js("kq('.sop-history').textContent.includes('三天后收到回信')&&!kq('.sop-history').textContent.includes('第二次实践')").equals("true"),"Deleting the second practice preserves the edited first feedback");
        action("sopVersions");action("sopBlank");
        check(h.js("!kq('.step')&&!!kq('[data-action=sopAdd]')").equals("true"),"Additional blank version has no copied steps");
        action("sopAdd");fill("[name=title]","独立环节");submit();action("sopVersions");action("sopSwitch:2");settled();
        check(h.js("kq('.step-toggle').textContent.includes('制作简历')").equals("true"),"Switching from a blank version restores the selected version's steps");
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
