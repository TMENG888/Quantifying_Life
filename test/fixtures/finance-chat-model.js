// Scripted model and synthetic attendance, only loaded by Android QA.
AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};
window.__modelCalls=0;window.__statsCalls=0;window.__wikiCalls=0;window.__hasHistory=false;window.__clarify=true;window.__syntheticCount=2;window.__rawNative=LifeNative;
LifeNative={call(a,raw,id){const p=JSON.parse(raw),reply=data=>setTimeout(()=>nativeReply({id,data}),5);
 if(a==='getAttendanceFacts'){__statsCalls++;const dates=Array.from({length:__syntheticCount},(_,i)=>{const d=new Date(p.start+'T12:00:00');d.setDate(d.getDate()+i);return LifeDomain.localDate(d);});reply({start:p.start,end:p.end,dates,dayCount:dates.length});return;}
 if(a==='retrieveWikiEvidence')__wikiCalls++;
 if(a!=='ask'){__rawNative.call(a,raw,id);return;}__modelCalls++;
 if(p.purpose!=='finance-agent'){setTimeout(()=>nativeReply({id,error:'Unexpected model purpose'}),0);return;}
 if(p.forceTool){reply({message:{role:'assistant',content:null,tool_calls:[{id:'scope-review-'+__modelCalls,type:'function',function:{name:'review_statistics_scope',arguments:JSON.stringify({feedback:'本月截至今天',firstDate:LifeDomain.localDate(new Date()).slice(0,7)+'-01',secondDate:LifeDomain.localDate(new Date()),needsClarification:false})}}]},model:'scripted-deepseek-tools'});return;}
 __hasHistory=p.messages.some(m=>m.role==='user'&&m.content==='算本月工资');const results=p.messages.filter(m=>m.role==='tool').map(m=>JSON.parse(m.content));
 const tc=(name,args)=>({role:'assistant',content:null,tool_calls:[{id:'qa-call-'+__modelCalls,type:'function',function:{name,arguments:JSON.stringify(args)}}]});let message;
 if(__clarify)message={role:'assistant',content:'请补充工资金额与计薪单位。'};
 else if(!results.some(r=>r.rangeId))message=tc('calendar_range',{start:{base:'month',offset:0,position:'start',index:1,date:''},end:{base:'day',offset:0,position:'start',index:1,date:''}});
 else if(!results.some(r=>r.attendanceId))message=tc('attendance_query',{rangeId:'range-1'});
 else if(!results.some(r=>r.calculationId))message=tc('salary_calculate',{rangeId:'range-1',attendanceId:'attendance-1',rate:'150',rateUnit:'day',basis:'attendance_days',divisor:'',rateEvidence:'150一天工资',prorationEvidence:''});
 else message={role:'assistant',content:'模型核算：按已记录出勤及你给的日薪，金额为 '+results.find(r=>r.calculationId).amount+' 元。'};
 reply({message,model:'scripted-deepseek-tools'});
}};
