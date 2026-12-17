const test=require('node:test'),assert=require('node:assert/strict'),D=require('../app/src/main/assets/goal-domain'),P=require('../app/src/main/assets/goal-priority'),A=require('../app/src/main/assets/goal-assistant');
const row=(id,extra={})=>({id,kind:'task',title:'完成报告',note:'核对数据',area:'work',targetAmount:0,targetUnit:'',plannedMinutes:0,...extra});
const save=(data,t)=>D.execute(data,{command:'save',item:t,expectedVersion:data.goalTasks?.find(x=>x.id===t.id)?.updatedAt??null}).saved;
test('priority is independent on parent and child, invalid values are rejected, legacy stays unset',()=>{const d={};const parent=save(d,row('parent',{priority:'P0'}));save(d,row('child',{parentId:parent.id,priority:'P3'}));assert.deepEqual(d.goalTasks.map(t=>t.priority),['P0','P3']);save(d,row('legacy'));assert.equal(d.goalTasks[2].priority,'');for(const priority of ['P4',0,null]){assert.throws(()=>save(d,row('bad',{priority})),/优先级/);}save(d,row('parent'));assert.equal(d.goalTasks[0].priority,'P0');});
test('label updates preserve editor version, priority, progress and backup; content edits invalidate labels',()=>{const d={},r=save(d,row('task',{priority:'P1'}));D.execute(d,{command:'label',id:r.id,source:P.source(r),shortLabel:'报告数据核对'});assert.equal(d.goalTasks[0].updatedAt,r.updatedAt);assert.equal(d.goalTasks[0].priority,'P1');assert(P.fresh(d.goalTasks[0]));save(d,row('task',{priority:'P0'}));assert(P.fresh(d.goalTasks[0]));const restored={};D.restore(restored,D.backup(d.goalTasks));assert.equal(restored.goalTasks[0].shortLabel,'报告数据核对');assert.equal(restored.goalTasks[0].priority,'P0');save(d,row('task',{note:'新的说明'}));assert(!P.fresh(d.goalTasks[0]));assert.throws(()=>D.execute(d,{command:'label',id:r.id,source:P.source(r),shortLabel:'旧简称'}),/描述已更新/);});
test('deleted task cannot be resurrected, invalid/oversized labels do not write',()=>{const d={},r=save(d,row('task'));for(const shortLabel of ['','<script>', 'a\nb','12345678901234567890',null])assert.throws(()=>D.execute(d,{command:'label',id:r.id,source:P.source(r),shortLabel}),/简称/);D.execute(d,{command:'delete',id:r.id,expectedVersion:r.updatedAt});assert.throws(()=>D.execute(d,{command:'label',id:r.id,source:P.source(r),shortLabel:'旧简称'}),/删除/);assert.equal(d.goalTasks.length,0);});
test('assistant proposed priority is preserved and invalid proposal rejected',()=>{const p={...row('unused'),ref:'a',priority:'P2'};assert.equal(A.prepare([p],[],()=> 'task-123')[0].item.priority,'P2');assert.throws(()=>A.prepare([{...p,priority:'P8'}],[],()=> 'task-123'),/优先级/);});
function harness(){const s={tasks:[row('task',{status:'active'})],now:0,timers:[],calls:[],writes:[],pending:[]};const w=P.worker({read:()=>s.tasks,now:()=>s.now,schedule:(fn,delay)=>{const t={fn,delay};s.timers.push(t);return t;},cancel:t=>{s.timers=s.timers.filter(x=>x!==t);},request:p=>{s.calls.push(p);return new Promise((resolve,reject)=>s.pending.push({resolve,reject}));},persist:async p=>{s.writes.push(p);Object.assign(s.tasks.find(t=>t.id===p.id),{shortLabel:p.shortLabel,labelSource:p.source});}});s.w=w;s.tick=async()=>{const t=s.timers.shift();if(t){s.now+=t.delay;await t.fn();}};return s;}
const flush=()=>new Promise(r=>setImmediate(r));
test('worker serializes/deduplicates and only new or changed descriptions call DeepSeek',async()=>{const h=harness();h.w.kick();h.w.kick();assert.equal(h.timers.length,1);await h.tick();assert.equal(h.calls.length,1);h.w.kick();assert.equal(h.timers.length,0);h.pending.shift().resolve({shortLabel:'报告核对'});await flush();await h.tick();assert.equal(h.calls.length,1);h.tasks[0].priority='P0';h.tasks[0].actualAmount=2;h.w.kick();await h.tick();assert.equal(h.calls.length,1);h.tasks.push(row('task-new',{status:'active'}));h.w.kick();await h.tick();assert.equal(h.calls.length,2);assert.equal(h.calls[0].purpose,'goal-label');h.w.dispose();h.pending.shift().resolve({shortLabel:'新报告'});await flush();assert.equal(h.writes.length,1);});
test('in-flight stale/deleted/completed tasks never persist late labels',async()=>{for(const change of ['title','note','delete','complete']){const h=harness();h.w.kick();await h.tick();if(change==='delete')h.tasks=[];else if(change==='complete')h.tasks[0].status='completed';else h.tasks[0][change]='改了';h.pending.shift().resolve({shortLabel:'旧报告'});await flush();assert.equal(h.writes.length,0,change);h.w.dispose();}});
test('offline retries are bounded and manual retry recovers',async()=>{const h=harness();h.w.kick();await h.tick();h.pending.shift().reject(Error('断网'));await flush();await h.tick();assert.equal(h.calls.length,1);await h.tick();assert.equal(h.calls.length,2);h.pending.shift().reject(Error('断网'));await flush();await h.tick();assert.equal(h.timers.length,0);assert.equal(h.w.status().errors[0].message,'断网');h.w.retry();await h.tick();h.pending.shift().resolve({shortLabel:'核对报告'});await flush();assert(P.fresh(h.tasks[0]));assert.equal(h.w.status().errors.length,0);h.w.dispose();});
test('completed or fresh tasks are not sent and labels have unicode length bounds',async()=>{const h=harness();h.tasks[0].status='completed';h.w.kick();await h.tick();assert.equal(h.calls.length,0);h.w.dispose();assert.equal(P.label('读书📚'),'读书📚');assert.throws(()=>P.label('一'.repeat(19)),/18/);assert.equal(P.payload(row('task')).tool.name,'summarize_goal_label');});
function matrix(tasks,priority=P){
 const fs=require('node:fs'),vm=require('node:vm'),window={GoalPriority:priority};
 vm.runInNewContext(fs.readFileSync('app/src/main/assets/goal-matrix.js','utf8'),{window,document:{addEventListener(){}},setTimeout,clearTimeout});
 window.GoalMatrix.init({state:{goalTasks:tasks,goalTasksLoaded:false},esc:s=>String(s).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;')});
 return window.GoalMatrix;
}
test('matrix hides children in every quadrant and unset group, including label requests and counts',()=>{
 let read;
 const tasks=[row('parent',{priority:'P1'}),row('independent',{priority:'P3'}),row('done',{priority:'P0',status:'completed'})];
 for(const priority of [...Object.keys(P.levels),''])tasks.push(row('child-'+priority,{parentId:'parent',priority}));
 const view=matrix(tasks,{...P,worker:options=>{read=options.read;return P.worker(options);}});
 const points=()=>Array.from(view.page().matchAll(/data-goal-open="([^"]+)"/g),m=>m[1]);
 assert.deepEqual(points(),['parent','independent']);
 assert.deepEqual(read().filter(t=>t.parentId),[]);
 assert(!view.page().includes('goal-unset'));
 assert.deepEqual(Array.from(view.page().matchAll(/<small>(\d+)<\/small>/g),m=>Number(m[1])),[1,0,1,0]);
 tasks[1].parentId='parent';tasks.at(-1).parentId='';
 assert.deepEqual(points(),['parent','child-']);
 assert(view.page().includes('未设置优先级 <small>1</small>'));
 tasks[3].parentId='';
 assert.deepEqual(points(),['parent','child-P0','child-']);
});
test('large matrix limits rendered points, keeps all counts and never inserts label HTML',()=>{
 const tasks=Array.from({length:1000},(_,i)=>row('task-'+i,{priority:'P0',status:'active',title:'<img onerror=bad>'}));
 tasks.unshift(row('hidden',{priority:'P0',parentId:'task-1'}));
 const html=matrix(tasks).page();assert.equal((html.match(/data-goal-open=/g)||[]).length,20);assert(html.includes('更多 980 项'));assert(html.includes('<small>1000</small>'));assert(!html.includes('<img'));assert(html.includes('&lt;img'));
});
