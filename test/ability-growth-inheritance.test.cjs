const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs');
require('../app/src/main/assets/ability-growth-domain.js');
const D=globalThis.AbilityGrowthDomain,G=require('../app/src/main/assets/goal-domain.js');
const app=fs.readFileSync('app/src/main/assets/app.js','utf8'),dispatch=new Function('data','payload','GoalTasksPreview','AbilityGrowthDomain','let result;switch("goalTasks"){'+app.slice(app.indexOf("case 'goalTasks':"),app.indexOf("case 'studyTimer':"))+'}return result;');
function setup(){const data={goalTasks:[]};for(const id of ['ability-one','ability-two','ability-three'])D.execute(data,{command:'save',node:{id,title:id},expectedVersion:null},100);return data;}
const item=(id,parentId='')=>({id,parentId,title:id,kind:'task',area:'life',targetAmount:0,targetUnit:'',plannedMinutes:0});
function save(data,id,parentId='',extra={}){const old=data.goalTasks.find(t=>t.id===id);return dispatch(data,{command:'save',item:item(id,parentId),expectedVersion:old?.updatedAt??null,...extra},{execute:G.execute},D);}
const link=(data,taskId,abilityIds)=>D.execute(data,{command:'link',taskId,abilityIds,expectedVersion:data.abilityGrowth.revision});
const defaults=(data,taskId,inheritAbilities)=>D.execute(data,{command:'defaults',taskId,inheritAbilities,expectedVersion:data.abilityGrowth.revision});
function legacy(data,id,parent){save(data,id);data.goalTasks.find(t=>t.id===id).parentId=parent;}
const linked=(data,id)=>data.abilityGrowth.links.filter(l=>l.taskId===id).map(l=>l.abilityId).sort();
test('defaults are off initially, optimistic, idempotent, and store only true',()=>{
 const data=setup();save(data,'parent-task');const before=D.execute(data,{});assert.deepEqual(before.taskDefaults,[]);defaults(data,'parent-task',false);assert.equal(data.abilityGrowth.revision,before.revision);
 defaults(data,'parent-task',true);const active=structuredClone(data.abilityGrowth);assert.deepEqual(active.taskDefaults,[{taskId:'parent-task',inheritAbilities:true}]);defaults(data,'parent-task',true);assert.equal(data.abilityGrowth.revision,active.revision);
 assert.throws(()=>D.execute(data,{command:'defaults',taskId:'parent-task',inheritAbilities:false,expectedVersion:before.revision}),/更新/);assert.throws(()=>defaults(data,'parent-task','true'),/格式/);assert.deepEqual(data.abilityGrowth,active);
 defaults(data,'parent-task',false);assert.deepEqual(data.abilityGrowth.taskDefaults,[]);assert(data.abilityGrowth.revision>active.revision);
});
test('new direct children inherit only when enabled, explicit empty wins, and editing never reinherits',()=>{
 const data=setup();save(data,'parent-task');link(data,'parent-task',['ability-one','ability-two']);save(data,'child-disabled','parent-task');assert.deepEqual(linked(data,'child-disabled'),[]);
 defaults(data,'parent-task',true);save(data,'child-inherited','parent-task');assert.deepEqual(linked(data,'child-inherited'),['ability-one','ability-two']);save(data,'child-explicit','parent-task',{abilityIds:[],abilityRevision:data.abilityGrowth.revision});assert.deepEqual(linked(data,'child-explicit'),[]);
 save(data,'child-disabled','parent-task');assert.deepEqual(linked(data,'child-disabled'),[]);assert.throws(()=>save(data,'grandchild-task','child-inherited'),/子任务不能再创建子任务/);
 link(data,'parent-task',['ability-one','ability-two','ability-three']);save(data,'child-inherited','parent-task');assert.deepEqual(linked(data,'child-inherited'),['ability-one','ability-two']);
});
test('ancestor restrictions intersect nonempty sets across unlinked intermediate parents',()=>{
 const tasks=[{id:'grandparent'},{id:'parent',parentId:'grandparent'},{id:'middle',parentId:'parent'},{id:'child',parentId:'middle'}],snapshot={links:[{taskId:'grandparent',abilityId:'ability-one'},{taskId:'grandparent',abilityId:'ability-two'},{taskId:'parent',abilityId:'ability-two'},{taskId:'parent',abilityId:'ability-three'}]};
 assert.deepEqual(D.parentChoices(snapshot,tasks,'middle'),['ability-two']);assert.equal(D.parentChoices(snapshot,tasks,''),null);assert.equal(D.parentChoices({links:[]},tasks,'middle'),null);assert.deepEqual(D.parentChoices({links:[{taskId:'grandparent',abilityId:'ability-one'},{taskId:'parent',abilityId:'ability-two'}]},tasks,'middle'),[]);
 const data=setup();save(data,'grandparent');save(data,'parent','grandparent');legacy(data,'child','parent');link(data,'grandparent',['ability-one']);assert.throws(()=>link(data,'child',['ability-two']),/超出父任务范围/);assert.deepEqual(linked(data,'child'),[]);link(data,'child',['ability-one']);
});
test('shrinking a parent scope rejects invalid descendants without removing any links',()=>{
 const data=setup();save(data,'parent-task');save(data,'child-task','parent-task');legacy(data,'grandchild-task','child-task');link(data,'parent-task',['ability-one','ability-two']);link(data,'grandchild-task',['ability-two']);const before=structuredClone(data.abilityGrowth);
 assert.throws(()=>link(data,'parent-task',['ability-one']),/先调整子任务/);assert.deepEqual(data.abilityGrowth,before);link(data,'parent-task',[]);assert.deepEqual(linked(data,'grandchild-task'),['ability-two'],'an unlinked ancestor adds no restriction');
});
test('preview reparent validates all descendants and the caller persists nothing on failure',()=>{
 let persisted=setup();save(persisted,'parent-one');save(persisted,'parent-two');save(persisted,'moving-task','parent-one');legacy(persisted,'descendant-task','moving-task');link(persisted,'parent-one',['ability-one']);link(persisted,'parent-two',['ability-two']);link(persisted,'descendant-task',['ability-one']);const before=structuredClone(persisted);
 const transact=fn=>{const candidate=structuredClone(persisted);const result=fn(candidate);persisted=candidate;return result;};assert.throws(()=>transact(data=>save(data,'moving-task','parent-two')),/子任务|超出父任务范围/);assert.deepEqual(persisted,before);
 const priorRevision=persisted.abilityGrowth.revision;transact(data=>save(data,'moving-task',''));assert(persisted.abilityGrowth.revision>priorRevision);const unchanged=persisted.abilityGrowth.revision;transact(data=>save(data,'moving-task',''));assert.equal(persisted.abilityGrowth.revision,unchanged);
});
test('preview batch supports inheritance and coordinated parent/child updates using one starting revision',()=>{
 const data=setup();save(data,'parent-task');link(data,'parent-task',['ability-one','ability-two']);defaults(data,'parent-task',true);
 dispatch(data,{command:'batch',commands:[{command:'save',item:item('child-one','parent-task'),expectedVersion:null},{command:'save',item:item('child-two','parent-task'),expectedVersion:null,abilityIds:[],abilityRevision:data.abilityGrowth.revision}]},{execute:G.execute},D);assert.deepEqual(linked(data,'child-one'),['ability-one','ability-two']);assert.deepEqual(linked(data,'child-two'),[]);
 const revision=data.abilityGrowth.revision,command=(id,ids)=>({command:'save',item:item(id,id==='parent-task'?'':'parent-task'),expectedVersion:data.goalTasks.find(t=>t.id===id).updatedAt,abilityIds:ids,abilityRevision:revision});
 dispatch(data,{command:'batch',commands:[command('parent-task',['ability-one']),command('child-one',['ability-one'])]},{execute:G.execute},D);assert.deepEqual(linked(data,'parent-task'),['ability-one']);assert.deepEqual(linked(data,'child-one'),['ability-one']);
 const before=structuredClone(data);assert.throws(()=>dispatch(structuredClone(data),{command:'batch',commands:[{...command('child-one',['ability-one']),abilityRevision:revision}]},{execute:G.execute},D),/更新/);assert.deepEqual(data,before);
});
test('defaults backup is compatible with old schema and restored atomically with task scopes',()=>{
 const data=setup();save(data,'parent-task');save(data,'child-task','parent-task');const old={schemaVersion:1,nodes:[],links:[]};assert.equal(D.restore(data,old),0);assert.deepEqual(data.abilityGrowth.taskDefaults,[]);
 D.restore(data,{...old,taskDefaults:[{taskId:'parent-task',inheritAbilities:true},{taskId:'child-task',inheritAbilities:false}]},300);assert.deepEqual(data.abilityGrowth.taskDefaults,[{taskId:'parent-task',inheritAbilities:true}]);const version=data.abilityGrowth.revision;D.restore(data,{...old,taskDefaults:[{taskId:'parent-task',inheritAbilities:true}]},400);assert.equal(data.abilityGrowth.revision,version);
 const before=structuredClone(data.abilityGrowth);for(const invalid of [[{taskId:'missing-task',inheritAbilities:true}],[{taskId:'parent-task',inheritAbilities:1}],[{taskId:'parent-task',inheritAbilities:true},{taskId:'parent-task',inheritAbilities:false}]]){assert.throws(()=>D.restore(data,{...old,taskDefaults:invalid}));assert.deepEqual(data.abilityGrowth,before);}
 assert.throws(()=>D.restore(data,{...old,links:[{taskId:'parent-task',abilityId:'ability-one'},{taskId:'child-task',abilityId:'ability-two'}]}),/超出父任务范围/);assert.deepEqual(data.abilityGrowth,before);
});
test('unrelated legacy scope conflicts do not block other subtrees or defaults',()=>{
 const data=setup();save(data,'old-parent');save(data,'old-child','old-parent');save(data,'new-parent');data.abilityGrowth.links.push({taskId:'old-parent',abilityId:'ability-one'},{taskId:'old-child',abilityId:'ability-two'});
 defaults(data,'old-parent',true);link(data,'new-parent',['ability-three']);save(data,'new-child','new-parent');save(data,'new-parent');assert.deepEqual(linked(data,'old-child'),['ability-two']);
 assert.throws(()=>save(data,'old-parent'),/超出父任务范围/);assert.throws(()=>link(data,'old-parent',['ability-one']),/超出父任务范围/);link(data,'old-child',['ability-one']);assert.deepEqual(linked(data,'old-child'),['ability-one']);
});

test('child cannot create descendants or configure defaults; moving a parent cannot introduce a third level',()=>{
 const data=setup();save(data,'parent-task');save(data,'child-task','parent-task');const before=structuredClone(data);
 assert.throws(()=>save(data,'grandchild-new','child-task'),/子任务不能再创建子任务/);
 assert.throws(()=>defaults(data,'child-task',true),/只有主任务/);
 assert.throws(()=>defaults(data,'child-task',false),/只有主任务/);
 assert.deepEqual(data,before);
 save(data,'other-parent');assert.throws(()=>save(data,'parent-task','other-parent'),/已有子任务/);
 const batch={command:'batch',commands:[{command:'save',item:item('batch-child','parent-task'),expectedVersion:null},{command:'save',item:item('batch-grandchild','batch-child'),expectedVersion:null}]};
 const intact=structuredClone(data);assert.throws(()=>dispatch(data,batch,{execute:G.execute},D),/子任务不能再创建子任务/);assert.deepEqual(data,intact);
});
test('legacy child defaults are hidden and ignored during backup restore',()=>{
 const data=setup();save(data,'parent-task');save(data,'child-task','parent-task');
 data.abilityGrowth.taskDefaults=[{taskId:'child-task',inheritAbilities:true}];assert.deepEqual(D.execute(data,{}).taskDefaults,[]);
 D.restore(data,{schemaVersion:1,nodes:[],links:[],taskDefaults:[{taskId:'child-task',inheritAbilities:true}]});assert.deepEqual(data.abilityGrowth.taskDefaults,[]);
});
