const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const read=n=>fs.readFileSync(require.resolve('../app/src/main/assets/'+n),'utf8');
const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const flush=async()=>{for(let i=0;i<12;i++)await Promise.resolve();};
function harness(api){
 const nodes=new Map(),calls=[],frames=[],listeners=new Map(),timers=[];let now=1000;
 function parse(html){for(const m of html.matchAll(/id="([^"]+)"/g))nodes.set(m[1],element(m[1]));}
 function element(id){let html='';return {id,dataset:{},hidden:false,isConnected:true,textContent:'',disabled:false,querySelectorAll:()=>[],setAttribute(){},removeAttribute(){},remove(){nodes.delete(id);this.isConnected=false;},set innerHTML(value){html=value;parse(value);},get innerHTML(){return html;},insertAdjacentHTML(where,value){html+=value;parse(value);}};}
 const document={hidden:false,getElementById:id=>nodes.get(id)||null,querySelectorAll:()=>[],querySelector:()=>null,addEventListener:(name,fn)=>listeners.set(name,fn)};
 const sandbox={document,Date:Object.assign(class extends Date{},{now:()=>now}),Set,Promise,setTimeout:(fn,delay)=>(timers.push({fn,delay}),timers.length),clearTimeout(){},LifeDomain:{},LifeWiki:{},WikiInsights:new Proxy({},{get(){throw Error('Front-end content analysis forbidden');}})};sandbox.window=sandbox;
 const env={esc,safe:fn=>fn(),toast(){},showWiki(){},showRecord:async()=>{},state:new Proxy({busy:false,settings:{}},{get(o,k){if(k==='records'||k==='wikiPages'||k==='wikiInsights')throw Error('Full state access forbidden');return o[k];}}),editorFrame:(title,html)=>{for(const n of nodes.values())n.isConnected=false;nodes.clear();parse(html);frames.push({title,html});},api:async(name,p)=>{calls.push({name,p});if(name==='wikiDiagnosticExportStatus')return {state:'idle'};return api(name,p);}};
 vm.runInNewContext(read('wiki-insights-ui.js'),sandbox);sandbox.WikiInsightsUI.init(env);
 vm.runInNewContext(read('wiki-job-ui.js'),sandbox);sandbox.WikiJobUI.init(env);
 return {sandbox,env,nodes,calls,frames,listeners,timers,setNow:n=>now=n,close(){for(const n of nodes.values())n.isConnected=false;nodes.clear();}};
}
test('Wiki opens from paginated projections, appends a page and never reads full records',async()=>{
 const h=harness(async(name,p)=>{assert.equal(name,'getWikiHome');return p.offset===0?{pages:[{id:'p1',topic:'first',sourceCount:4}],counts:{gap:2},revision:7,hasMore:true,nextOffset:24}:{pages:[{id:'p2',topic:'second',sourceCount:1}],counts:{gap:2},revision:7,hasMore:false,nextOffset:25};});
 h.sandbox.WikiJobUI.showHome();assert.match(h.frames[0].html,/正在读取/);await flush();const list=h.nodes.get('wiki-page-list');assert.match(list.innerHTML,/first/);await h.sandbox.WikiJobUI.loadHome(false);assert.equal(h.nodes.get('wiki-page-list'),list);assert.match(list.innerHTML,/first/);assert.match(list.innerHTML,/second/);assert.deepEqual(h.calls.filter(x=>x.name==='getWikiHome').map(x=>x.p.offset),[0,24]);assert.ok(h.calls.filter(x=>x.name==='getWikiHome').every(x=>x.p.limit===24));
});
test('status updates leave list nodes and content untouched and only offer a refresh',async()=>{
 const h=harness(async()=>({pages:[{id:'p',topic:'stable',sourceCount:1}],counts:{gap:0},revision:2,hasMore:false,nextOffset:1}));h.sandbox.WikiJobUI.showHome();await flush();const list=h.nodes.get('wiki-page-list'),before=list.innerHTML,count=h.calls.length;await h.sandbox.WikiJobUI.accept({wikiRevision:3,counts:{pending:1}});await h.sandbox.WikiJobUI.refreshHome();assert.equal(h.calls.length,count);assert.equal(h.nodes.get('wiki-page-list'),list);assert.equal(list.innerHTML,before);assert.equal(h.nodes.get('wiki-home-changed').hidden,false);
});
test('loading after close cannot reopen or overwrite another screen',async()=>{
 let resolve;const h=harness(()=>new Promise(r=>resolve=r));h.sandbox.WikiJobUI.showHome();h.close();resolve({pages:[{id:'p',topic:'late'}],counts:{},revision:1});await flush();assert.equal(h.frames.length,1);assert.equal(h.nodes.size,0);
});
test('new projection indexing is explained rather than reported as an empty knowledge base',async()=>{
 const h=harness(async()=>({pages:[],counts:{},revision:0,indexing:true,hasMore:false,nextOffset:0}));h.sandbox.WikiJobUI.showHome();await flush();assert.match(h.nodes.get('wiki-page-list').innerHTML,/后台正在准备知识页/);
});
test('finding counts and list consume only the persisted projection, no semantic scans',async()=>{
 const h=harness(async(name,p)=>{assert.equal(name,'getWikiFindings');assert.equal(p.kind,'gap');return {items:[{key:'f1',title:'evidence',reason:'why',kind:'gap',topics:['topic'],review:{state:'pending'}}],hasMore:false,nextOffset:1};});assert.equal(h.sandbox.WikiInsightsUI.entry({gap:6}),'');assert.equal(h.calls.length,0);h.sandbox.WikiInsightsUI.open('gap');await flush();assert.match(h.nodes.get('insight-items').innerHTML,/evidence/);assert.deepEqual(h.calls.map(x=>x.name),['wikiDiagnosticExportStatus','getWikiFindings']);const html=h.nodes.get('insight-items').innerHTML;h.sandbox.WikiInsightsUI.refresh();assert.equal(h.nodes.get('insight-items').innerHTML,html);assert.equal(h.nodes.get('insight-updated').hidden,false);
});
test('typing bursts report activity at most twice a second without touching record data',async()=>{
 const h=harness(async(name)=>{assert.equal(name,'wikiActivity');return true;});vm.runInNewContext(read('auto-wiki.js'),h.sandbox);h.sandbox.AutoWiki.init(h.env);for(let i=0;i<20;i++)h.listeners.get('input')();await flush();assert.equal(h.calls.length,1);h.setNow(1500);h.listeners.get('input')();await flush();assert.equal(h.calls.length,2);assert.ok(h.calls.every(x=>x.p.busy===true));
});
test('derived failures are visible on explicit refresh and configuration is read only when expanded',async()=>{
 const h=harness(async(name)=>{if(name==='getSettings')return {wikiEmbedding:{enabled:true,keyConfigured:true,baseUrl:'https://example.invalid/v1'}};assert.equal(name,'getWikiPipeline');return {counts:{completed:114},items:[],nextOffset:0,hasMore:false,discovery:{items:[{id:'d',version:9,title:'关联核对',status:'failed',lastError:'请求超时',failures:3,lastFailure:1730000000000}]},embedding:{items:[{id:'v',title:'向量',status:'retry',lastError:'密钥未配置',failures:1}]}};});
 await h.sandbox.WikiJobUI.open();assert.deepEqual(h.calls.map(x=>x.name),['wikiDiagnosticExportStatus','getWikiPipeline']);const html=h.nodes.get('wiki-derived-jobs').innerHTML;assert.doesNotMatch(html,/请求超时/);assert.match(html,/密钥未配置/);assert.doesNotMatch(html,/data-derived-kind="discovery"/);assert.match(html,/data-derived-kind="embedding"/);const panel=h.nodes.get('wiki-embedding-settings');panel.open=true;panel.ontoggle();await flush();assert.equal(h.calls.at(-1).name,'getSettings');assert.match(h.nodes.get('wiki-embedding-fields').innerHTML,/type="password"/);assert.doesNotMatch(h.nodes.get('wiki-embedding-fields').innerHTML,/value="sk-/);
});
test('diagnostic export is kept in background tools, prevents duplicates and follows native save events',async()=>{
 let finish;const h=harness(async(name)=>name==='wikiDiagnosticExportStart'?new Promise(r=>finish=r):({pages:[],counts:{},revision:1}));
 await h.sandbox.WikiJobUI.open();await flush();assert.match(h.frames[0].html,/<details class="wiki-tools" id="wiki-tools"><summary>工具与设置/);assert.match(h.frames[0].html,/导出诊断，包含关联原文/);
 const b=h.nodes.get('wiki-diagnostic-export');const pending=b.onclick();assert.equal(b.disabled,true);await b.onclick();assert.equal(h.calls.filter(x=>x.name==='wikiDiagnosticExportStart').length,1);
 finish({state:'waiting',fileName:'diagnostics.json'});await pending;assert.equal(b.disabled,true);assert.match(h.nodes.get('wiki-diagnostic-status').textContent,/保存位置/);
 h.sandbox.WikiJobUI.acceptDiagnosticExport({state:'saving'});assert.match(h.nodes.get('wiki-diagnostic-status').textContent,/保存/);
 h.sandbox.WikiJobUI.acceptDiagnosticExport({state:'complete',fileName:'diagnostics.json'});assert.equal(b.disabled,false);assert.equal(h.nodes.get('wiki-diagnostic-status').textContent,'诊断已保存');assert.doesNotMatch(h.nodes.get('wiki-diagnostic-status').textContent,/diagnostics.json/);
});
test('export errors restore controls and late results do not reopen closed views or replace terminal events',async()=>{
 let fail;const h=harness(async(name)=>{if(name==='wikiDiagnosticExportStart')return new Promise((_,reject)=>fail=reject);return {pages:[],counts:{},revision:1};});await h.sandbox.WikiJobUI.open();await flush();const b=h.nodes.get('wiki-diagnostic-export');const pending=b.onclick();fail(Error('空间不足'));await pending;assert.equal(b.disabled,false);assert.match(h.nodes.get('wiki-diagnostic-status').textContent,/空间不足/);
 let finish;h.env.api=async()=>new Promise(r=>finish=r);const second=b.onclick();h.sandbox.WikiJobUI.acceptDiagnosticExport({state:'complete',fileName:'done.json'});finish({state:'waiting'});await second;assert.equal(h.nodes.get('wiki-diagnostic-status').textContent,'诊断已保存');
 const frameCount=h.frames.length;h.close();h.sandbox.WikiJobUI.acceptDiagnosticExport({state:'failed',message:'保存失败'});assert.equal(h.frames.length,frameCount);assert.equal(h.nodes.size,0);
});
test('routine Wiki removes discovery entries and keeps tools away from the knowledge homepage',async()=>{
 const h=harness(async()=>({counts:{pending:3},items:[],pages:[],hasMore:false,discovery:{enabled:true}}));await h.sandbox.WikiJobUI.open();
 assert.match(h.frames[0].html,/整理进度/);assert.doesNotMatch(h.frames[0].html,/wiki-discovery-enabled/);assert.equal(h.nodes.has('wiki-discovery-enabled'),false);
 assert.ok(h.calls.every(x=>x.name!=='setWikiDiscoveryEnabled'));assert.equal(h.sandbox.WikiInsightsUI.entry({gap:7}),'');
 h.sandbox.WikiJobUI.showHome();await flush();const html=h.frames.at(-1).html;assert.doesNotMatch(html,/insight-history|data-open-insight|wiki-diagnostic-export|历史分析|知识缺口/);for(const label of ['文档整理','知识页更新','语义索引','查看任务'])assert.match(html,new RegExp(label));
});
