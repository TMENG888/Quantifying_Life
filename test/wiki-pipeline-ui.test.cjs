const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const read=name=>fs.readFileSync(require.resolve('../app/src/main/assets/'+name),'utf8');
const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
function uiHarness(){
 const nodes=new Map(),toasts=[],calls=[];
 const element=()=>({setAttribute(){},hidden:false,textContent:'',innerHTML:'',querySelectorAll:()=>[],dataset:{}});
 const document={getElementById:id=>nodes.get(id)||null,querySelectorAll:()=>[]};
 const sandbox={document,Date,Set,Promise};sandbox.window=sandbox;
 vm.runInNewContext(read('wiki-job-ui.js'),sandbox);
 const env={esc,toast:t=>toasts.push(t),safe:fn=>fn(),state:{wikiPages:[],records:[]},showWiki(){},editorFrame(title,html){for(const m of html.matchAll(/id="([^"]+)"/g))nodes.set(m[1],element());calls.push({title,html});},api:async(name,payload)=>{calls.push({name,payload});if(name==='getWikiPipeline')return {counts:{retry:1,failed:1},items:[{id:'record-one',version:7,operation:'upsert',title:'<img onerror=alert(1)>',status:'failed',stage:'compile',failures:3,lastError:'网络失败 <script>',errorCode:'NETWORK',lastAttempt:1730000000000,nextAttempt:1730000300000}],nextOffset:1,hasMore:false};return true;}};
 sandbox.WikiJobUI.init(env);return {ui:sandbox.WikiJobUI,env,nodes,toasts,calls};
}
test('status counts distinguish pending, processing, retry, failure and actual completion',()=>{
 const {ui}=uiHarness();assert.deepEqual(JSON.parse(JSON.stringify(ui.counts({counts:{pending:114,running:1,retry:2,failed:3,completed:8}}))),{pending:114,running:1,retry:2,failed:3,completed:8});
 assert.match(ui.summary({counts:{pending:114}}),/队列/);assert.doesNotMatch(ui.summary({counts:{pending:114}}),/已整理/);assert.match(ui.summary({counts:{failed:2}}),/失败/);assert.match(ui.nextText({status:'retry',nextAttempt:1730000300000}),/^最早 .* 后自动重试$/);
});
test('repeated failed polls show one notice and persist acknowledgement without repeated toasts on ack failure',async()=>{
 const h=uiHarness();let acks=0;h.env.api=async(name,p)=>{assert.equal(name,'ackWikiNotices');assert.equal(p.ids[0],'r1');if(++acks===1)throw Error('db busy');};
 const data={counts:{failed:1},noticeCount:1,noticeIds:['r1'],items:[]};await h.ui.accept(data);await h.ui.accept(data);await h.ui.accept({...data,noticeCount:0,noticeIds:[]});assert.equal(h.toasts.length,1);assert.equal(acks,2);
});
test('failure detail shows actual source, reason, attempt count, dates and recovery actions with safe escaping',async()=>{
 const h=uiHarness();await h.ui.open('failed');const html=h.nodes.get('wiki-job-list').innerHTML;
 for(const text of ['连续失败','3 次','最近尝试','已暂停，修正后重试','立即重试','查看原记录','错误类型','NETWORK','网络失败 &lt;script&gt;','&lt;img onerror=alert(1)&gt;'])assert.ok(html.includes(text),text);
 assert.doesNotMatch(html,/<script>|<img onerror/);assert.equal(h.calls.find(x=>x.name==='getWikiPipeline').payload.filter,'failed');assert.ok(h.calls[0].html.includes('安卓系统调度'));
});
test('native status polling continues while typing but never runs old compilation or redraws the composer',async()=>{
 const calls=[],timers=[],accepted=[];let renders=0;
 const state={busy:true,records:[],settings:{},page:'chat'};
 const sandbox={Date,document:{hidden:false,getElementById:()=>null,querySelectorAll:()=>[],addEventListener(){}},setTimeout:(fn,delay)=>(timers.push({fn,delay}),timers.length),clearTimeout(){},LifeDomain:{},LifeWiki:{},WikiJobUI:{accept:async p=>accepted.push(p),refreshHome:async()=>{}}};sandbox.window=sandbox;
 vm.runInNewContext(read('auto-wiki.js'),sandbox);sandbox.AutoWiki.init({state,modelConfigured:()=>true,render:()=>renders++,api:async name=>{calls.push(name);if(name!=='getWikiQueue')throw Error('Unexpected API');return {nativePipeline:true,count:114,settings:{},pipeline:{counts:{pending:110,failed:4},message:'部分记录等待重试'}};},compileWiki:()=>{throw Error('Legacy compile must not run');}});
 sandbox.AutoWiki.kick(0);await timers.shift().fn();assert.deepEqual(calls,['getWikiQueue']);assert.equal(renders,0);assert.equal(accepted.length,1);assert.equal(timers.at(-1).delay,5000);
});
test('native knowledge discovery stays outside the WebView even with Wiki open and pending records',async()=>{
 const timers=[],calls=[],records=[{id:'done',note:'已完成的来源'}],pages=[{id:'wiki-done'}];let discoveries=0;
 const sandbox={Date,document:{hidden:false,getElementById:id=>id==='wiki-home'?{}:null,querySelectorAll:()=>[],addEventListener(){}},setTimeout:(fn,delay)=>(timers.push({fn,delay}),timers.length),clearTimeout(){},LifeDomain:{},LifeWiki:{},WikiJobUI:{accept:async()=>{},refreshHome:async()=>{}},WikiInsights:{nextTask:(p,r)=>r===records?{id:'ready'}:null,run:async args=>{assert.equal(args.records,records);discoveries++;return {report:null,pending:false};}}};sandbox.window=sandbox;
 vm.runInNewContext(read('auto-wiki.js'),sandbox);sandbox.AutoWiki.init({state:{busy:false,settings:{},wikiPages:[],records:[]},modelConfigured:()=>true,api:async(name,p)=>{calls.push({name,p});if(name==='getWikiQueue')return {nativePipeline:true,count:114,settings:{},pipeline:{}};if(name==='getWikiPages')return pages;if(name==='getRecords')return records;if(name==='getWikiInsights')return {reports:[]};throw Error(name);}});
 sandbox.AutoWiki.kick(0);await timers.shift().fn();for(let i=0;i<8;i++)await Promise.resolve();assert.equal(discoveries,0);assert.deepEqual(calls.map(x=>x.name),['getWikiQueue']);
});
test('closed Wiki pages do not request summaries or full record bodies on background status ticks',async()=>{
 const h=uiHarness();await h.ui.accept({counts:{pending:2},updatedAt:1});await h.ui.refreshHome();assert.equal(h.calls.length,0);
});

test('stopped technical failures are distinct from automatic retries even with an old retry timestamp',()=>{const {ui}=uiHarness();assert.equal(ui.nextText({status:'failed',nextAttempt:1730000300000}),'已暂停，修正后重试');assert.equal(ui.nextText({status:'completed'}),'已完成');});

test('native three-stage completion wins over the old interaction notice',()=>{
 const {ui}=uiHarness();const data={message:'优先响应当前操作，空闲后继续',counts:{completed:114},progress:{state:'complete',message:'知识库已更新',documents:{total:114,completed:114},pages:{total:29,ready:29,pending:0},embeddings:{total:29,completed:29,enabled:true,keyConfigured:true}}};
 assert.equal(ui.summary(data),'知识库已更新');for(const key of ['documents','pages','embeddings'])assert.equal(ui.stageModel(key,data).state,'complete');assert.equal(ui.stageModel('documents',data).count,'114 / 114');assert.equal(ui.stageModel('pages',data).count,'29 / 29');
});
test('finished document tasks do not imply finished pages or semantic index',()=>{
 const {ui}=uiHarness();const data={progress:{documents:{total:114,completed:114},pages:{total:29,ready:27,pending:2,indexing:1},embeddings:{total:29,completed:15,pending:10,failed:4,enabled:true,keyConfigured:true}}};
 assert.equal(ui.stageModel('documents',data).state,'complete');assert.match(ui.stageModel('pages',data).detail,/2 待处理.*1 待核对/);assert.equal(ui.stageModel('pages',data).count,'27 / 29');assert.equal(ui.stageModel('embeddings',data).state,'failed');assert.match(ui.stageModel('embeddings',data).detail,/4 失败/);
});
test('missing or disabled embedding configuration is explicit without faking percentage',()=>{
 const {ui}=uiHarness();let data={progress:{embeddings:{total:29,completed:0,enabled:true,keyConfigured:false}}};assert.match(ui.stageModel('embeddings',data).detail,/待配置.*关键词/);assert.equal(ui.stageModel('embeddings',data).state,'configuration');data.progress.embeddings.enabled=false;assert.match(ui.stageModel('embeddings',data).detail,/已关闭/);assert.equal(ui.stageModel('pages',null).count,'—');
});
test('current document stage and actual completion time are separate from polling time',()=>{
 const {ui}=uiHarness();const data={progress:{current:{title:'来源文章',stage:'分块阅读',completedChunks:2,totalChunks:5},lastCompletedAt:1730000000000,updatedAt:1730000001000}};assert.equal(ui.progressDetail(data),'来源文章 · 已读 2 / 5 片段');assert.match(ui.progressTime(data),/^最近完成 /);assert.equal(ui.progressDetail({progress:{message:'等待继续',reason:'电量较低'}}),'电量较低');
});
test('status read failure stays visible above a cached native completion and clears on recovery',async()=>{
 const {ui}=uiHarness();const data={progress:{state:'complete',message:'知识库已更新',documents:{total:2,completed:2}}};await ui.accept(data);ui.readError('连接中断');assert.match(ui.entry(),/状态读取失败，显示上次进度/);assert.match(ui.entry(),/2 \/ 2/);await ui.accept(data);assert.doesNotMatch(ui.entry(),/连接中断/);assert.match(ui.entry(),/知识库已更新/);
});
test('working header is a concise stage while details retain title topic and chunk progress',()=>{
 const {ui}=uiHarness();const data={progress:{state:'working',message:'编译Wiki文档 · 很长的原文标题',current:{stage:'编译Wiki文档',title:'很长的原文标题',topic:'检索方法',phase:'read',completedChunks:2,totalChunks:5}}};assert.equal(ui.summary(data),'正在整理知识页');assert.equal(ui.progressDetail(data),'很长的原文标题 · 检索方法 · 已读 2 / 5 片段');data.progress.current.phase='merge';data.progress.current.completedChunks=5;assert.equal(ui.summary(data),'正在汇总知识页');assert.match(ui.progressDetail(data),/已读 5 \/ 5 片段，正在汇总/);assert.doesNotMatch(ui.summary(data),/完成|已更新/);
});
test('empty embedding queue does not ask for unnecessary model configuration',()=>{
 const {ui}=uiHarness();for(const enabled of [true,false]){const row=ui.stageModel('embeddings',{progress:{embeddings:{total:0,completed:0,pending:0,failed:0,retry:0,dirty:0,enabled,keyConfigured:false}}});assert.equal(row.detail,'暂无需要建立的索引');assert.equal(row.state,'empty');}assert.match(ui.stageModel('embeddings',{progress:{embeddings:{total:0,dirty:1,enabled:true,keyConfigured:false}}}).detail,/待配置/);
});
