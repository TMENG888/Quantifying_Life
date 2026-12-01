const test=require('node:test'),assert=require('node:assert/strict');
const D=require('../app/src/main/assets/goal-domain.js'),A=require('../app/src/main/assets/goal-assistant.js'),U=require('../app/src/main/assets/goal-unit.js');
const row=(id,parentId='',targetAmount=0,targetUnit='')=>({id,parentId,kind:'task',title:id,area:'life',plannedMinutes:0,targetAmount,targetUnit});
const get=(d,id)=>D.execute(d,{command:'list'}).items.find(t=>t.id===id);
const save=(d,r)=>D.execute(d,{command:'save',item:r,expectedVersion:d.goalTasks?.find(t=>t.id===r.id)?.updatedAt??null}).saved;
const act=(d,id,command,extra={})=>D.execute(d,{command,id,expectedVersion:get(d,id).updatedAt,...extra});
test('zero/omitted quantity stays active, manual completion persists, reopen does not fabricate progress',()=>{
 const d={};const r=row('task-zero');delete r.targetAmount;delete r.targetUnit;save(d,r);
 assert.equal(get(d,r.id).targetAmount,0);assert.equal(get(d,r.id).status,'active');assert.equal(D.ratio(get(d,r.id)),0);
 act(d,r.id,'complete');assert.equal(get(d,r.id).status,'completed');assert.equal(get(d,r.id).actualAmount,0);assert.deepEqual(get(d,r.id).entries,[]);
 const restored={};D.restore(restored,D.backup(D.execute(d,{}).items));assert.equal(get(restored,r.id).status,'completed');
 act(d,r.id,'reopen');assert.equal(get(d,r.id).status,'active');assert.throws(()=>act(d,r.id,'progress',{entryId:'entry-zero',amount:1,minutes:0}),/设置大于0/);
});
test('mixed optional hierarchy derives completion recursively, reopens on correction, never adds unrelated amounts',()=>{
 const d={};save(d,row('root-zero'));save(d,row('middle-zero','root-zero'));save(d,row('leaf-zero'));d.goalTasks.find(t=>t.id==='leaf-zero').parentId='middle-zero';save(d,row('leaf-quant','root-zero',2,'篇'));
 act(d,'leaf-zero','complete');assert.equal(get(d,'middle-zero').status,'completed');assert.equal(get(d,'root-zero').status,'active');
 act(d,'leaf-quant','progress',{entryId:'entry-quant',amount:2,minutes:0});assert.equal(get(d,'root-zero').status,'completed');assert.equal(get(d,'root-zero').actualAmount,0);
 act(d,'leaf-zero','reopen');assert.equal(get(d,'root-zero').status,'active');assert.throws(()=>act(d,'root-zero','complete'),/子任务/);
});
test('quantity activation/deactivation preserves history and excludes inactive child quantity',()=>{
 const d={};save(d,row('root-quant','',3,'篇'));save(d,row('child-quant','root-quant',3,'篇'));act(d,'child-quant','progress',{entryId:'entry-one',amount:3,minutes:0});assert.equal(get(d,'root-quant').actualAmount,3);
 save(d,row('child-quant','root-quant',0,'篇'));assert.equal(get(d,'child-quant').status,'active');assert.equal(get(d,'child-quant').entries.length,1);assert.equal(get(d,'root-quant').actualAmount,0);
 save(d,row('child-quant','root-quant',3,'篇'));assert.equal(get(d,'root-quant').status,'completed');
 assert.throws(()=>save(d,row('bad-negative','',-1)),/0至/);assert.throws(()=>save(d,row('bad-missing-unit','',2)),/单位/);
});
test('assistant can prepare optional parents and quantified or optional children without inventing units',()=>{
 let i=0;const items=[{ref:'a',kind:'task',title:'完成项目',area:'work'},{ref:'b',parentRef:'a',kind:'task',title:'整理文档',area:'work',targetAmount:2,targetUnit:'篇'},{ref:'c',parentRef:'a',kind:'task',title:'上线审核',area:'work'}];
 const commands=A.prepare(items,[],()=>`task-${++i}`);assert.equal(commands[0].item.targetAmount,0);assert.equal(commands[2].item.targetUnit,'');assert.equal(A.schema.properties.items.items.properties.targetAmount.minimum,0);
 const d={};D.execute(d,{command:'batch',commands});assert.equal(get(d,'task-1').status,'active');
});
function fixture(){let pending=[],calls=0;const s={connected:true,title:'阅读书籍',amount:2,unit:''};let status='';const u=U.create({read:()=>({...s}),write:x=>s.unit=x,status:x=>status=x,request:()=>{calls++;return new Promise((resolve,reject)=>pending.push({resolve,reject}));}});return {s,u,pending,get calls(){return calls;},get status(){return status;}};}
test('unit requests deduplicate, default zero does not call a model and inference never sets quantity',async()=>{
 const f=fixture();f.s.amount=0;assert.equal(await f.u.ensure(),'');assert.equal(f.calls,0);f.s.amount=2;const a=f.u.ensure(),b=f.u.ensure();assert.equal(f.calls,1);f.pending[0].resolve({unit:'本'});assert.equal(await a,'本');assert.equal(await b,'本');assert.equal(f.s.amount,2);
 f.s.title='撰写文章';f.u.changed();assert.equal(f.s.unit,'');const c=f.u.ensure();f.pending[1].resolve({unit:'篇'});await c;assert.equal(f.s.unit,'篇');
});
test('late responses never overwrite manual edits, closed forms, changed title or disabled quantification',async()=>{
 for(const kind of ['manual','close','title','zero']){const f=fixture(),p=f.u.ensure();if(kind==='manual'){f.s.unit='册';f.u.edited();}if(kind==='close')f.s.connected=false;if(kind==='title')f.s.title='跑步';if(kind==='zero')f.s.amount=0;f.pending[0].resolve({unit:'本'});await assert.rejects(p,e=>e.stale);assert.equal(f.s.unit,kind==='manual'?'册':'');}
});
test('unit inference errors are retryable and malformed model output cannot become a unit',async()=>{
 const f=fixture();let p=f.u.ensure();f.pending[0].reject(Error('离线'));await assert.rejects(p,/离线/);assert.equal(f.status,'离线');p=f.u.ensure();f.pending[1].resolve({unit:'<script>'});await assert.rejects(p,/无法确定/);p=f.u.ensure();f.pending[2].resolve({unit:'本'});assert.equal(await p,'本');assert.equal(f.status,'');assert.equal(U.payload({title:'读书'}).purpose,'goal-unit');
});
