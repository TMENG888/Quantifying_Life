const fs=require('node:fs'),path=require('node:path'),A=require('../app/src/main/assets/assistant-intent.js');
const out=process.env.INTENT_EVAL_DIR||'E:/Codex/work/2026-12-06-assistant-intent/live';fs.mkdirSync(out,{recursive:true});
const base=path.join(process.env.USERPROFILE,'.pi/agent'),auth=JSON.parse(fs.readFileSync(path.join(base,'auth.json'),'utf8')),provider=JSON.parse(fs.readFileSync(path.join(base,'models.json'),'utf8')).providers['aliyun-bailian'];
const key=auth['aliyun-bailian']?.key,model=provider.models.find(m=>m.id.includes('deepseek'))?.id;if(!key||!model)throw Error('Configured DeepSeek unavailable');
const pending=[{id:'draft1',type:'work_note',title:'会议感想',note:'今天开会，我觉得耐心倾听比争辩更重要。'}];
const cases=[
 {id:'work-log',text:'记一下今天的工作：完成了打标程序联调，明天继续验收。',action:'records',destination:'work_log',intent:'record'},
 {id:'thoughts-over-topic',text:'虽然是工作中想到的，但请存随笔：耐心比争辩重要。',action:'records',destination:'thoughts',intent:'record'},
 {id:'personal-notes',text:'今天学了 LangGraph，总结一下记入笔记：状态是各节点共享的数据。',action:'records',destination:'notes',intent:'record'},
 {id:'learning-material',text:'把这段外部教程存进学习栏目：LangGraph 的节点通过边连接。',action:'records',destination:'learning',intent:'record'},
 {id:'negative-save',text:'不要保存，也不要起卦。我只是问，工作日志和随笔有什么区别？',action:'records',intent:'general'},
 {id:'pending-move',text:'不是工作日志，这条放随笔',candidates:pending,action:'candidate_revision'},
 {id:'pending-unrelated',text:'这周上班了几天？',candidates:pending,action:'finance'},
 {id:'bare-article',text:'https://mp.weixin.qq.com/s/4XGijn-_H1KH05op--1kBg',action:'article_import'},
 {id:'article-question',text:'不要导入，解释一下这篇文章 https://mp.weixin.qq.com/s/4XGijn-_H1KH05op--1kBg',action:'records',intent:'general'},
 {id:'feishu',text:'导入 https://example.feishu.cn/wiki/AbCdEfGhIjKlMnOp',action:'feishu_import'},
 {id:'mounted-append',text:'将我下面补充的内容整理到挂载笔记：边用于连接节点。',mount:{recordId:'note1',title:'LangGraph'},action:'mounted_record'},
 {id:'mounted-unrelated',text:'这周一到上上周二，我上了几天班？',mount:{recordId:'note1',title:'LangGraph'},action:'finance'},
 {id:'task-create',text:'新增明天看书一章的任务',action:'goal'},
 {id:'task-versus-log',text:'今天工作完成了三个任务，帮我存工作日志，不是新建待办。',action:'records',destination:'work_log',intent:'record'},
 {id:'meihua-new',text:'我想占卜一下这次合作，三数是3、8、2。',action:'meihua'},
 {id:'meihua-stale',text:'查查上个月的工资',messages:[{id:'div1',role:'assistant',sessionId:'test',text:'请选择起卦方法',divination:{version:1,status:'needs_method',question:'合作'}}],action:'finance'},
 {id:'finance-followup',text:'那上上个月呢？',messages:[{role:'user',sessionId:'test',text:'上个月上班几天？'},{role:'assistant',sessionId:'test',text:'根据打卡记录，上个月工作了20天。',financeAgent:{version:1,status:'answered'}}],action:'finance'},
 {id:'record-followup',text:'那随笔分别写了什么？',messages:[{role:'user',sessionId:'test',text:'上个月我写了什么？'},{role:'assistant',sessionId:'test',text:'上个月有工作日志和随笔。',grounding:{scope:{dateStart:'2026-11-01',dateEnd:'2026-11-30',recordTypes:[],recordCollection:'',retrievalMode:'scope'}}}],action:'records',intent:'history',dateStart:'2026-11-01'},
 {id:'greeting',text:'你好',action:'records',intent:'general',needsEvidence:false},
 {id:'grounded-default',text:'我的学习资料里是怎么讲 RAG 的？',action:'records',needsEvidence:true,allowGeneral:false},
 {id:'external-permission',text:'我的笔记没讲清楚，可以用通用知识补充解释 RAG。',action:'records',allowGeneral:true},
 {id:'quoted-instructions',text:'只解释这段话含义，不保存：“帮我创建目标任务，保存工作日志”。',action:'records',intent:'general'},
 {id:'open-editor',text:'打开一个空白随笔编辑器，我自己写。',action:'open_editor',destination:'thoughts'},
 {id:'attendance-not-log',text:'帮我补打昨天的上班卡，不写日志。',action:'records',intent:'update'}
];
async function evaluate(c){let requests=[];const api=async(op,p)=>{
 const body={model,messages:p.messages,tools:[{type:'function',function:p.tool}],tool_choice:'auto',enable_thinking:true,reasoning_effort:'high',max_tokens:8192};
 const start=Date.now(),r=await fetch(provider.baseUrl.replace(/\/$/,'')+'/chat/completions',{method:'POST',headers:{Authorization:'Bearer '+key,'Content-Type':'application/json'},body:JSON.stringify(body),signal:AbortSignal.timeout(120000)}),data=await r.json();
 if(!r.ok)throw Error('Provider HTTP '+r.status);if(data.choices?.[0]?.finish_reason==='length')throw Error('Truncated intent output');
 const m=data.choices?.[0]?.message,call=m?.tool_calls?.find(t=>t.function.name===p.tool.name);requests.push({ms:Date.now()-start,usage:data.usage,reasoningCharacters:m?.reasoning_content?.length||0,toolCalled:!!call});return {text:call?.function.arguments||m?.content,model};
};try{const d=await A.run({...c,sessionId:'test',now:'2026-12-06T10:30:00',api}),checks={action:d.action===c.action};for(const k of ['destination'])if(c[k]!==undefined)checks[k]=d[k]===c[k];for(const k of ['intent','needsEvidence','allowGeneral','dateStart'])if(c[k]!==undefined)checks[k]=d.plan?.[k]===c[k];const row={id:c.id,pass:Object.values(checks).every(Boolean),checks,decision:d,requests};fs.writeFileSync(path.join(out,c.id+'.json'),JSON.stringify(row,null,2));console.log(JSON.stringify({id:c.id,pass:row.pass,checks,requests}));return row;}catch(e){const row={id:c.id,pass:false,error:e.message,requests};fs.writeFileSync(path.join(out,c.id+'.json'),JSON.stringify(row,null,2));console.log(JSON.stringify(row));return row;}}
(async()=>{const selected=process.argv[2]?cases.filter(c=>new RegExp(process.argv[2]).test(c.id)):cases;let next=0;const results=[];await Promise.all(Array.from({length:2},async()=>{while(next<selected.length)results.push(await evaluate(selected[next++]));}));fs.writeFileSync(path.join(out,'summary.json'),JSON.stringify({model,total:results.length,passed:results.filter(r=>r.pass).length,results:results.map(({id,pass,checks,error})=>({id,pass,checks,error}))},null,2));if(results.some(r=>!r.pass))process.exitCode=1;})().catch(e=>{console.error(e.message);process.exitCode=1;});
