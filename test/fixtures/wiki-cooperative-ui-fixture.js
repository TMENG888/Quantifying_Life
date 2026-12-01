window.__cooperativeOriginal=LifeNative;
AutoWiki.kick=()=>{};AutoWiki.resume=()=>{};
window.__cooperativeCalls=[];window.__cooperativeFullReads=0;window.__cooperativeDelay=5;
window.__cooperativePages=Array.from({length:600},(_,i)=>({id:'wiki-page-'+i,topic:'合成主题 '+i+'：知识关联与来源核对',sourceCount:12,stale:false,partial:false,updatedAt:100+i}));
window.__cooperativeStatus={wikiRevision:1,updatedAt:1,paused:false,counts:{pending:200,running:1,retry:0,failed:0,completed:399},items:[],hasMore:false,nextOffset:0,noticeCount:0,discovery:{enabled:false,updatedAt:1,counts:{pending:20,running:0,retry:0,failed:1,completed:4},items:[{id:'discovery-test',version:5,title:'两个主题关联核对',status:'failed',lastError:'模型请求超时',failures:3,lastFailure:Date.now(),nextAttempt:Date.now()+60000}]},embedding:{message:'部分向量生成失败，可重试',counts:{failed:1},items:[{id:'embedding-test',title:'语义向量',status:'failed',lastError:'模型授权失败',failures:3,lastFailure:Date.now(),nextAttempt:Date.now()+60000}]}};
window.__cooperativeStatus.progress={state:'working',message:'正在整理原文',reason:'',documents:{total:600,completed:399,pending:200,running:1,retry:0,failed:0},pages:{total:600,ready:320,pending:280,indexing:0},embeddings:{total:320,completed:300,pending:19,failed:1,retry:0,dirty:0,enabled:true,keyConfigured:true},current:{title:'合成来源文章',stage:'编译知识页',recordId:'synthetic-wiki-source'},updatedAt:1,lastCompletedAt:1730000000000};
window.__cooperativeFinding={id:'finding-test',key:'r|s|f',reportId:'r',signature:'s',kind:'gap',title:'需要补充适用条件',topics:['合成主题'],reason:'记录提到了方法，但没有明确适用条件。',question:'哪些情况下适用？',nextStep:'补充一个实际例子。',review:{state:'pending',note:''},coverage:{sampledSources:1,totalSources:12},sides:[{pageId:'wiki-page-0',topic:'合成主题',claim:'方法应结合条件使用。',evidence:[{recordId:'synthetic-wiki-source',title:'合成来源',date:'2026-11-29',quote:'这个方法需要结合实际条件进行验证。'}]}]};
LifeNative={call:(action,payload,id)=>{const p=JSON.parse(payload);__cooperativeCalls.push({action,p});let data;
 if(action==='getWikiHome')data={pages:__cooperativePages.slice(p.offset,p.offset+p.limit),counts:{connection:2,conflict:0,gap:6},revision:__cooperativeStatus.wikiRevision,hasMore:p.offset+p.limit<600,nextOffset:p.offset+p.limit};
 else if(action==='getWikiQueue')data={nativePipeline:true,count:200,settings:{},pipeline:__cooperativeStatus};
 else if(action==='wikiDiagnosticExportStatus')data={state:'idle'};
 else if(action==='wikiDiagnosticExportStart')data={state:'waiting',fileName:'wiki-diagnostic.json'};
 else if(action==='setWikiDiscoveryEnabled'){__cooperativeStatus.discovery.enabled=p.enabled;data=__cooperativeStatus;}
 else if(action==='getWikiPipeline')data=__cooperativeStatus;
 else if(action==='getWikiPage')data={id:p.id,topic:'合成主题详情',stale:false,partial:false,summary:'这是一份已经保存在本地的主题摘要。',concepts:[{title:'来源核对',description:'保持原始记录及引用可追溯。',sourceIds:['synthetic-wiki-source']}],sourceTitles:{'synthetic-wiki-source':{title:'合成来源',date:'2026-11-29'}}};
 else if(action==='getWikiFindings')data={items:[__cooperativeFinding],revision:1,hasMore:false,nextOffset:1};
 else if(action==='getWikiFinding')data=__cooperativeFinding;
 else if(action==='getRecord'&&p.id==='synthetic-wiki-source')data={id:p.id,type:'idea',title:'合成来源',date:'2026-11-29',occurredAt:'2026-11-29T10:00:00',note:'这个方法需要结合实际条件进行验证。',updatedAt:1,tags:[],images:[],durationMinutes:0};
 else if(action==='wikiActivity')data=true;
 else if(action==='setWikiPaused'){__cooperativeStatus.paused=p.paused;__cooperativeStatus.progress.state=p.paused?'paused':'waiting';__cooperativeStatus.progress.message=p.paused?'后台整理已暂停':'等待后台整理';data=__cooperativeStatus;}
 else if(action==='retryWikiDiscovery'){__cooperativeStatus.discovery.items=[];__cooperativeStatus.discovery.counts.failed=0;data=true;}
 else if(action==='retryWikiEmbedding'){__cooperativeStatus.embedding.items=[];__cooperativeStatus.embedding.counts.failed=0;__cooperativeStatus.progress.embeddings.failed=0;data=true;}
 else if(action==='getSettings')data={wikiEmbedding:{enabled:true,keyConfigured:true,baseUrl:'https://dashscope.aliyuncs.com/compatible-mode/v1'}};
 else if(action==='saveWikiEmbeddingSettings')data={enabled:p.settings.enabled,keyConfigured:true};
 else if(['getRecords','getWikiPages','getWikiInsights'].includes(action)){__cooperativeFullReads++;setTimeout(()=>nativeReply({id,error:'Unexpected full Wiki read'}),5);return;}
 else{__cooperativeOriginal.call(action,payload,id);return;}
 setTimeout(()=>nativeReply({id,data}),__cooperativeDelay);
}};
document.querySelector('[data-page=chat]').click();
