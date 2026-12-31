package com.insight.quantlife.tests;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import com.insight.quantlife.WikiWorkPolicy;
import org.json.*;

/** Real packaged HTML, send routing and native message persistence; synthetic model/read replies only. */
public final class WikiAgentFlowTest extends DocumentEditorTest {
    final String recordId="wiki-agent-flow-synthetic";
    boolean hadSettings,paused;String savedSettings;
    JSONObject lastAssistant()throws Exception{JSONArray messages=((JSONObject)h.call("getChat",new JSONObject())).getJSONArray("messages");for(int i=messages.length()-1;i>=0;i--)if(messages.getJSONObject(i).optString("role").equals("assistant"))return messages.getJSONObject(i);throw new Exception("No persisted assistant reply");}
    void send(String text)throws Exception{
        h.js("document.querySelector('#chat-input').value="+JSONObject.quote(text)+";document.querySelector('#chat-input').dispatchEvent(new Event('input'));document.querySelector('.chat-send').click()");
        until("!document.querySelector('[data-action=chat-new]').disabled && document.querySelector('#chat-input').value===''");
    }
    void checks()throws Exception{
        h=new MainHost(this);h.open();
        h.call("saveRecord",new JSONObject().put("record",new JSONObject().put("id",recordId).put("type","learning").put("recordCollection","notes").put("title","合成索引实验原文").put("date","2026-12-06").put("durationMinutes",0).put("note","今天只试验了向量检索，没有做重排序，也没有上线生产环境。").put("tags",new JSONArray())));
        model();JSONObject source=(JSONObject)h.call("getRecord",new JSONObject().put("id",recordId));
        check(h.js("typeof WikiAgent==='object' && typeof WikiAgent.run==='function' && [...document.scripts].some(s=>s.src.endsWith('/wiki-agent.js'))").equals("true"),"Packaged HTML loads the actual WikiAgent module");
        h.js("window.__source="+source.toString()+";"+String.join("\n",
            "window.__actions=[];window.__requests=[];window.__backgroundRequests=[];window.__round=0;window.__mode='valid';window.__saveFailure=false;window.__fullReads=0;",
            "window.__toolReply=(name,args)=>({model:'synthetic-deepseek',message:{role:'assistant',content:null,reasoning_content:'Synthetic protocol context',tool_calls:[{id:'flow-'+__round,type:'function',function:{name,arguments:JSON.stringify(args)}}]}});",
            "LifeNative={call(action,input,id){const p=JSON.parse(input);__actions.push(action);let data;",
            "if(action==='getRecords'){__fullReads++;__actions.push({unexpectedFullRead:p,stack:new Error().stack});nativeReply({id,error:'Full record load forbidden in Wiki flow'});return;}",
            "if(action==='saveMessage'&&p.message.role==='user'){__round=0;if(__saveFailure){__saveFailure=false;nativeReply({id,error:'Synthetic disk save failure'});return;}}",
            "if(action==='wikiBrowse'){if(p.command==='catalog')data={items:[{id:'synthetic-topic',topic:'索引实验',summary:'仅导航',sourceCount:1}],total:1,hasMore:false,nextOffset:1};else if(p.command==='read')data={...__source,version:__source.updatedAt,start:0,end:__source.note.length,text:__source.note,bodyCharacters:__source.note.length,hasMore:false,nextOffset:__source.note.length};else{nativeReply({id,error:'Unexpected browse command'});return;}}",
            "else if(action==='verifyWikiSources')data=true;",
            // GoalMatrix can have a 300ms label job queued during startup. Isolate only that
            // known background purpose; all foreground model calls remain strictly checked.
            "else if(action==='ask'){if(p.purpose==='goal-label'){__backgroundRequests.push(p.purpose);nativeReply({id,error:'Synthetic unrelated goal-label background paused'});return;}__requests.push(p);if(p.purpose==='assistant-intent')data={model:'synthetic-deepseek',text:JSON.stringify({action:'records',destination:'',clarification:'',urls:[],plan:{intent:'general',purpose:'record_evidence',topic:'索引实验',keywords:['索引实验'],dateStart:'',dateEnd:'',recordTypes:[],recordCollection:'',retrievalMode:'search',needsEvidence:true,allowGeneral:false}})};",
            "else if(p.purpose==='knowledge-navigator'){if(__mode==='navigation_error'){nativeReply({id,error:'Synthetic navigator unavailable'});return;}__round++;if(__round===1)data=__toolReply('browse_knowledge_catalog',{query:'',offset:0,limit:20});else if(__round===2)data=__toolReply('read_original_record',{id:__source.id,offset:0,limit:6000,version:0});else data=__toolReply('finish_evidence_selection',{resolvedQuestion:'之前的索引实验是否上线？',selections:[{evidenceId:'read-1',start:0,end:__source.note.length}],scopeId:'',missingInformation:[]});}",
            "else if(p.purpose==='knowledge-answer'||p.purpose==='knowledge-answer-repair')data={model:'synthetic-deepseek',text:JSON.stringify({answer:__mode==='invalid_quote'?'你已经上线生产环境。':'记录表明：只试验了向量检索，没有做重排序，也没有上线生产环境。[1]',basis:'records',citations:[__mode==='invalid_quote'?'invented':'block-1'],followUps:[]})};",
            "else if(p.purpose==='knowledge-verifier')data={model:'synthetic-deepseek',text:JSON.stringify({verdict:'supported',issues:[]})};else{nativeReply({id,error:'Unexpected model purpose '+p.purpose});return;}}",
            "else{__orig.call(action,input,id);return;}setTimeout(()=>nativeReply({id,data}),10);}};document.querySelector('[data-page=chat]').click();"));
        until("!!document.querySelector('#chat-input')");send("之前的索引实验是否上线？");
        JSONObject reply=lastAssistant();
        check(reply.getJSONArray("citations").getString(0).equals(recordId)&&reply.getJSONArray("knowledgeCitations").getJSONObject(0).getString("text").equals(source.getString("note")),"Native message persistence retains program-selected block anchors");
        check(reply.getJSONObject("grounding").getString("mode").equals("wiki_agent")&&!reply.getJSONObject("grounding").getJSONObject("coverage").getBoolean("fullLibraryRead"),"Persisted grounding records the bounded Wiki-agent evidence flow");
        JSONObject agent=reply.getJSONObject("knowledgeAgent");
        check(agent.getString("status").equals("answered")&&agent.getString("navigatorEffort").equals("high")&&agent.getString("answerEffort").equals("high")&&agent.getJSONObject("verification").getString("status").equals("supported"),"Saved agent metadata records high navigation, high answer and verified outcome");
        check(h.js("JSON.stringify(__requests.map(p=>p.purpose))===JSON.stringify(['assistant-intent','knowledge-navigator','knowledge-navigator','knowledge-navigator','knowledge-answer','knowledge-verifier']) && __fullReads===0").equals("true"),"Actual send entry routes intent through browse/read/select/answer/audit without getRecords; "+h.js("({purposes:__requests.map(p=>p.purpose),backgroundPurposes:__backgroundRequests,fullReads:__fullReads,actions:__actions})"));
        check(h.js("__requests[2].messages.some(m=>m.role==='tool'&&JSON.parse(m.content).items?.[0]?.id==='synthetic-topic') && __requests[3].messages.some(m=>m.role==='tool'&&JSON.parse(m.content).evidenceId==='read-1')").equals("true"),"Native bridge tool results are fed into subsequent navigator turns");
        check(h.js("JSON.parse(__requests[4].messages.at(-1).content).evidencePackage.records[0].excerpts[0].text===__source.note && __requests[4].tool.name==='answer_from_wiki' && __requests[5].tool.name==='audit_wiki_answer'").equals("true"),"Answer and verifier receive the selected original evidence contract");
        until("!!document.querySelector('[data-knowledge-citation]')");h.screenshot("wiki-inline-citations.png");click("[data-knowledge-citation]");until("document.querySelector('#editor').open && !!document.querySelector('#doc-flow')");
        check(h.js("document.querySelector('#doc-title').value==='合成索引实验原文' && document.querySelector('#doc-flow').textContent.includes('没有上线生产环境')").equals("true"),"Citation button opens the persisted original in the reader");close();
        h.js("__mode='invalid_quote'");send("再核实是否正式上线？");reply=lastAssistant();
        check(reply.getJSONObject("knowledgeAgent").getString("status").equals("failed")&&reply.getString("text").contains("没能把相关记录核对完整")&&!reply.getString("text").contains("引用分块编号不在证据包"),"Invalid generated citations are rejected without exposing verifier internals");
        check(!h.js("document.querySelector('#chat-messages').lastElementChild.textContent").contains("你已经上线生产环境"),"Unsupported generated answer never reaches the chat UI");
        h.js("__mode='navigation_error'");send("这次阅读服务失败怎么办？");reply=lastAssistant();
        check(reply.getJSONObject("knowledgeAgent").getString("status").equals("failed")&&reply.getString("text").contains("没能把相关记录核对完整")&&!reply.getString("text").contains("Synthetic navigator unavailable"),"Navigator outage is visibly persisted as a natural user-facing message");
        h.js("__saveFailure=true;window.__beforeRequests=__requests.length");send("测试消息写盘失败");
        check(h.js("!!document.querySelector('.chat-delivery.is-failed [data-send-retry]') && document.querySelector('.chat-delivery.is-failed').textContent.includes('Synthetic disk save failure') && __requests.length===__beforeRequests && __fullReads===0").equals("true"),"Failed user-message save exposes retry and never starts model or full-library reads");
        h.call("deleteRecord",new JSONObject().put("id",recordId));
        h.js("(()=>{const box=document.querySelector('#chat-scroll'),space=document.createElement('div');space.style.height='1800px';box.append(space);box.scrollTop=240;window.__beforeDeletedCitation=box.scrollTop;document.querySelector('[data-knowledge-citation]').click();})()");
        until("document.querySelector('#toast').textContent.includes('不存在') || document.querySelector('#toast').textContent.includes('无法读取')");
        check(h.js("!document.querySelector('#editor').open && !RecordEditor.active() && Math.abs(document.querySelector('#chat-scroll').scrollTop-__beforeDeletedCitation)<1").equals("true"),"Deleted original clicked through actual chat reports failure and restores chat position");
    }
    @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;SharedPreferences settings=getTargetContext().getSharedPreferences("secure",0);hadSettings=settings.contains("settings");savedSettings=settings.getString("settings",null);paused=WikiWorkPolicy.paused(getTargetContext());try{
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");WikiWorkPolicy.pause(getTargetContext(),true);checks();ok=true;out.putString("stream","PASS WikiAgentFlowTest: "+passed+" checks\n");
    }catch(Throwable error){out.putString("stream","FAIL WikiAgentFlowTest after "+passed+": "+android.util.Log.getStackTraceString(error));}
    finally{try{if(h!=null){h.call("deleteRecord",new JSONObject().put("id",recordId));runOnMainSync(()->h.activity.finish());}}catch(Exception ignored){}SharedPreferences.Editor editor=settings.edit();if(hadSettings)editor.putString("settings",savedSettings);else editor.remove("settings");editor.commit();WikiWorkPolicy.pause(getTargetContext(),paused);}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
