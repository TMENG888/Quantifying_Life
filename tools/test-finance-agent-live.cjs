const fs=require('node:fs'),path=require('node:path'),A=require('../app/src/main/assets/finance-agent.js'),I=require('../app/src/main/assets/assistant-intent.js');
const OUT=process.env.FINANCE_EVAL_DIR||'E:/Codex/work/2026-11-29-statistics-agent/live';fs.mkdirSync(OUT,{recursive:true});
const base=path.join(process.env.USERPROFILE,'.pi/agent'),auth=JSON.parse(fs.readFileSync(path.join(base,'auth.json'),'utf8')),config=JSON.parse(fs.readFileSync(path.join(base,'models.json'),'utf8')),provider=config.providers['aliyun-bailian'],key=auth['aliyun-bailian']?.key,model=provider.models.find(m=>m.id.includes('deepseek'))?.id;
if(!key||!model)throw Error('Configured DeepSeek unavailable');
const D=86400000;
function dates(start,end,empty=false){const rows=[];for(let d=new Date(start+'T00:00:00Z');d<=new Date(end+'T00:00:00Z');d=new Date(+d+D))if(!empty&&![0,6].includes(d.getUTCDay()))rows.push(d.toISOString().slice(0,10));return rows;}
const cases=[
 {id:'chinese-daily-rate',q:'本月上半月工资，日薪一百五十元',range:['2026-11-01','2026-11-15'],amount:'1500.00'},
 {id:'scaled-yearly-rate',q:'年薪12万，固定按整年计算，去年全年的工资',range:['2025-01-01','2025-12-31'],amount:'120000.00',basis:'whole_periods'},
 {id:'annual-monthly-installment',q:'年薪120000元，约定平均分12个月发，帮我算上个月整月工资',range:['2026-10-01','2026-10-31'],amount:'10000.00',basis:'equal_months'},
 {id:'annual-two-months',q:'年薪120000元，明确平均分12个月发，算今年9月和10月这两个完整月份工资总和',range:['2026-09-01','2026-10-31'],amount:'20000.00',basis:'equal_months'},
 {id:'this-week',q:'这周上班了几天？',range:['2026-11-23','2026-11-29']},
 {id:'reverse-weekdays',q:'这周一到上上周二，我上了几天班？每天150元能拿多少？',range:['2026-11-10','2026-11-23'],amount:'1500.00'},
 {id:'ambiguous-month',q:'现在到上个月的工资有多少？一天150元',clarify:true},
 {id:'last-month-since',q:'从上个月开始到现在上了多少天班？一天150元',range:['2026-10-01','2026-11-29']},
 {id:'half-month',q:'这个月上半个月的工资，每天150元，算一下',range:['2026-11-01','2026-11-15'],amount:'1500.00'},
 {id:'second-half',q:'本月下半个月截至今天打了几天卡',range:['2026-11-16','2026-11-29']},
 {id:'two-months-ago',q:'上上个月的出勤天数',range:['2026-09-01','2026-09-30']},
 {id:'last-week',q:'上周上了几天班',range:['2026-11-16','2026-11-22']},
 {id:'yesterday',q:'昨天有上班记录吗？',range:['2026-11-28','2026-11-28']},
 {id:'recent-seven',q:'含今天的最近七天上班多少天',range:['2026-11-23','2026-11-29']},
 {id:'last-month-sameday',q:'从上个月29号到今天上班了几天',range:['2026-10-29','2026-11-29']},
 {id:'cross-year-week',now:'2027-01-05T12:00:00',q:'上周上班了几天',range:['2026-12-28','2027-01-03']},
 {id:'cross-year-month',now:'2027-01-05T12:00:00',q:'上上个月上了几天班',range:['2026-11-01','2026-11-30']},
 {id:'leap-february',now:'2028-03-03T12:00:00',q:'上个月打卡天数',range:['2028-02-01','2028-02-29']},
 {id:'nonleap-february',now:'2027-03-03T12:00:00',q:'上个月打卡天数',range:['2027-02-01','2027-02-28']},
 {id:'iso-range',q:'2026-10-28到2026-11-03上了几天班？日薪150.25元',range:['2026-10-28','2026-11-03'],amount:'751.25'},
 {id:'monthly-full',q:'我的固定月薪6000元，不按出勤折算，算上个月完整月份的工资',range:['2026-10-01','2026-10-31'],amount:'6000.00',basis:'whole_periods'},
 {id:'yearly-full',q:'固定年薪120000元，按完整年度算去年全年的工资',range:['2025-01-01','2025-12-31'],amount:'120000.00',basis:'whole_periods'},
 {id:'monthly-partial-ask',q:'月薪6000元，本月上半个月能拿多少钱？',clarify:true},
 {id:'monthly-calendar',q:'月薪6000元，按每月实际自然日比例折算，本月1号到15号算多少钱？',range:['2026-11-01','2026-11-15'],amount:'3000.00',basis:'calendar_prorata'},
 {id:'monthly-divisor',q:'月薪6000元，明确按6000除以21.75再乘实际出勤天数，算本月上半个月工资',range:['2026-11-01','2026-11-15'],amount:'2758.62',basis:'fixed_divisor'},
 {id:'yearly-calendar',now:'2028-03-03T12:00:00',q:'年薪120000元，按当年实际自然日比例折算今年2月份工资',range:['2028-02-01','2028-02-29'],amount:'9508.20',basis:'calendar_prorata'},
 {id:'cross-month-prorata',q:'月薪6000元，按各月实际自然日比例折算10月16日至11月15日的工资',range:['2026-10-16','2026-11-15'],amount:'6096.77',basis:'calendar_prorata'},
 {id:'follow-rate',turns:['算这个月上半个月的工资','150一天工资'],range:['2026-11-01','2026-11-15'],amount:'1500.00'},
 {id:'follow-confirm',prior:[{role:'user',text:'我想算这个月上半个月工资，日薪150元'},{role:'assistant',text:'按11月1日至15日的实际打卡，每天150元计算，对吗？'}],q:'对',range:['2026-11-01','2026-11-15'],amount:'1500.00'},
 {id:'follow-period',turns:['这个月上班几天，如果一天工资150元能拿多少','那上上个月呢？'],range:['2026-09-01','2026-09-30']},
 {id:'follow-correction',turns:['本月上半个月工资，日薪150元','改成一天200元'],range:['2026-11-01','2026-11-15'],amount:'2000.00'},
 {id:'empty-data',q:'2001年1月1日至2日上了几天班？每天150元工资多少？',empty:true,range:['2001-01-01','2001-01-02'],noCalculation:true},
 {id:'knowledge-delegate',q:'请解释一下LangGraph的状态图',delegate:true},
 {id:'write-delegate',q:'帮我补卡11月1日',delegate:true},
 {id:'invalid-date',q:'2026年2月30号到31号打卡几天？',clarify:true},
 {id:'future-range',q:'下个月上班几天能拿多少工资，每天150元',clarify:true}
];
const selected=process.argv[2]?cases.filter(c=>new RegExp(process.argv[2]).test(c.id)):cases;
async function evaluate(c){const history=(c.prior||[]).slice(),results=[],requests=[];const now=new Date(c.now||'2026-11-29T22:57:00');let callCount=0;
 const api=async(action,p)=>{if(action==='getAttendanceFacts'){const rows=dates(p.start,p.end,c.empty);return {start:p.start,end:p.end,dates:rows,dayCount:rows.length};}if(action!=='ask')throw Error('Unexpected action');callCount++;const intent=p.purpose==='assistant-intent',body={model,messages:p.messages,tools:intent?[{type:'function',function:p.tool}]:p.tools,tool_choice:p.forceTool?{type:'function',function:{name:p.forceTool}}:'auto',enable_thinking:intent,max_tokens:intent?8192:4096};if(intent)body.reasoning_effort='high';const start=Date.now();const response=await fetch(provider.baseUrl.replace(/\/$/,'')+'/chat/completions',{method:'POST',headers:{Authorization:'Bearer '+key,'Content-Type':'application/json'},body:JSON.stringify(body),signal:AbortSignal.timeout(120000)});const data=await response.json();if(!response.ok)throw Error('Provider HTTP '+response.status);const message=data.choices?.[0]?.message;if(data.choices?.[0]?.finish_reason==='length')throw Error('Output truncated');requests.push({ms:Date.now()-start,message,usage:data.usage});if(intent){const call=message.tool_calls?.find(c=>c.function.name===p.tool.name);return {text:call?.function.arguments||message.content,model};}return {message,model};};
 try{for(const q of c.turns||[c.q]){history.push({role:'user',text:q});if(process.env.FINANCE_WITH_INTENT==='1'){const decision=await I.run({text:q,messages:history,now:now.toISOString(),api});if(!c.delegate&&decision.action!=='finance')throw Error('Intent gate returned '+decision.action);}const r=await A.run({messages:history,now,api});results.push(r);history.push({role:'assistant',text:r.answer||'已移交'});}const result=results.at(-1),trace=result.financeAgent?.trace||[],checks={handled:c.delegate?!result.handled:!!result.handled};if(c.range)checks.range=trace.some(t=>t.name==='calendar_range'&&!t.error&&t.result.start===c.range[0]&&t.result.effectiveEnd===c.range[1]);if(c.amount){const computed=trace.findLast(t=>t.name==='salary_calculate'&&!t.error);checks.amount=computed?.result.amount===c.amount;checks.answerAmount=result.answer.replaceAll(',','').includes(c.amount)||result.answer.replaceAll(',','').includes(String(Number(c.amount)));}if(c.basis)checks.basis=trace.some(t=>t.name==='salary_calculate'&&!t.error&&t.result.basis===c.basis);if(c.clarify||c.noCalculation)checks.noCalculation=!trace.some(t=>t.name==='salary_calculate'&&!t.error);if(c.noCalculation)checks.noZeroSalary=!/(?<![\d.])(?:0[.,]00|0|零)\s*元/.test(result.answer);if(c.clarify)checks.clarifies=!!result.answer&&/？|\?|请|需要|无法|确认|具体|折算|不存在|哪|不能|未来/.test(result.answer);if(c.range&&!c.basis){const fact=trace.findLast(t=>t.name==='attendance_query'&&!t.error);checks.attendance=fact?.result.start===c.range[0]&&fact?.result.end===c.range[1];}const record={id:c.id,model,pass:Object.values(checks).every(Boolean),checks,callCount,results,requests};fs.writeFileSync(path.join(OUT,c.id+'.json'),JSON.stringify(record,null,2));console.log(JSON.stringify({id:c.id,pass:record.pass,checks,callCount}));return record;}catch(e){const record={id:c.id,model,pass:false,error:e.message,callCount,results,requests};fs.writeFileSync(path.join(OUT,c.id+'.json'),JSON.stringify(record,null,2));console.log(JSON.stringify({id:c.id,pass:false,error:e.message}));return record;}}
(async()=>{const out=[];let next=0;await Promise.all(Array.from({length:2},async()=>{while(next<selected.length)out.push(await evaluate(selected[next++]));}));fs.writeFileSync(path.join(OUT,'summary.json'),JSON.stringify({model,total:out.length,passed:out.filter(r=>r.pass).length,results:out.map(({id,pass,checks,error,callCount})=>({id,pass,checks,error,callCount}))},null,2));})().catch(e=>{console.error(e.message);process.exitCode=1;});
