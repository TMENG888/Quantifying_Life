const test=require('node:test'),assert=require('node:assert/strict');
require('../app/src/main/assets/ability-growth-domain.js');
const D=globalThis.AbilityGrowthDomain;
function setup(){const data={goalTasks:[{id:'task-one'},{id:'task-two'}]};let now=100;const run=p=>D.execute(data,p,now++),save=(id,parentId='',title=id)=>run({command:'save',node:{id,parentId,title},expectedVersion:null});save('domain-one');save('ability-one','domain-one');save('ability-two','domain-one');return {data,run,save};}
test('snapshot references tasks without changing their facts and links only concrete leaves',()=>{
 const {data,run}=setup(),tasks=structuredClone(data.goalTasks),before=run({});assert.throws(()=>run({command:'link',taskId:'task-one',abilityIds:['domain-one'],expectedVersion:before.revision}),/末级/);
 const linked=run({command:'link',taskId:'task-one',abilityIds:['ability-one','ability-two','ability-one'],expectedVersion:before.revision});assert.equal(linked.links.length,2);assert.deepEqual(data.goalTasks,tasks);
 const repeated=run({command:'link',taskId:'task-one',abilityIds:['ability-two','ability-one'],expectedVersion:linked.revision});assert.equal(repeated.revision,linked.revision);
 assert.throws(()=>run({command:'link',taskId:'task-two',abilityIds:[],expectedVersion:before.revision}),/更新/);
});
test('hierarchy writes are atomic and reject cycles, normalized sibling duplicates, and stale versions',()=>{
 const {data,run,save}=setup(),before=structuredClone(data.abilityGrowth),domain=before.nodes[0];
 assert.throws(()=>run({command:'save',node:{...domain,parentId:'ability-one'},expectedVersion:domain.updatedAt}),/循环/);assert.deepEqual(data.abilityGrowth,before);
 save('ability-name','domain-one','Ｍｏｄｅｌ  Skill');assert.throws(()=>save('ability-duplicate','domain-one','model skill'),/同名/);
 assert.throws(()=>run({command:'save',node:{...domain,title:'changed'},expectedVersion:0}),/更新/);
});
test('linked leaf can move to root but cannot become a branch; deleting keeps tasks and requires detach',()=>{
 const {data,run,save}=setup();const linked=run({command:'link',taskId:'task-one',abilityIds:['ability-one'],expectedVersion:data.abilityGrowth.revision}),node=linked.nodes.find(n=>n.id==='ability-one');
 assert.throws(()=>save('ability-child','ability-one'),/末级/);
 const moved=run({command:'save',node:{...node,parentId:''},expectedVersion:node.updatedAt}).nodes.find(n=>n.id===node.id);assert.equal(moved.parentId,'');assert.equal(data.abilityGrowth.links.length,1);
 assert.throws(()=>run({command:'delete',id:'domain-one',expectedVersion:linked.nodes[0].updatedAt}),/下级/);assert.throws(()=>run({command:'delete',id:node.id,expectedVersion:moved.updatedAt}),/确认/);
 run({command:'delete',id:node.id,expectedVersion:moved.updatedAt,detachLinks:true});assert.equal(data.abilityGrowth.links.length,0);assert.equal(data.goalTasks.length,2);
});
test('independent top-level abilities can link tasks and retain leaf integrity through backup restore',()=>{
 const {data,run,save}=setup();save('independent-one');save('independent-two');
 const tasks=structuredClone(data.goalTasks),linked=run({command:'link',taskId:'task-one',abilityIds:['independent-one','independent-two'],expectedVersion:data.abilityGrowth.revision});
 assert.equal(linked.links.length,2);assert.deepEqual(data.goalTasks,tasks);
 assert.throws(()=>save('new-child','independent-one'),/末级/);assert.deepEqual(data.abilityGrowth,linked);
 const sibling=linked.nodes.find(n=>n.id==='ability-one');assert.throws(()=>run({command:'save',node:{...sibling,parentId:'independent-one'},expectedVersion:sibling.updatedAt}),/末级/);assert.deepEqual(data.abilityGrowth,linked);
 const backup={schemaVersion:1,...structuredClone(linked)},restored={goalTasks:structuredClone(tasks)};
 assert.equal(D.restore(restored,backup,300),linked.nodes.length);assert.deepEqual(restored.abilityGrowth.links,linked.links);
 const saved=structuredClone(restored.abilityGrowth);assert.equal(D.restore(restored,backup,400),0);assert.deepEqual(restored.abilityGrowth,saved);
 const promotion={schemaVersion:1,nodes:[{id:'restore-child',parentId:'independent-one',title:'Child',description:'',createdAt:1,updatedAt:1}],links:[]};
 assert.throws(()=>D.restore(restored,promotion,500),/末级/);assert.deepEqual(restored.abilityGrowth,saved);
 const newTask=restored.goalTasks[1];assert.throws(()=>D.execute(restored,{command:'link',taskId:newTask.id,abilityIds:['domain-one'],expectedVersion:saved.revision},500),/末级/);assert.deepEqual(restored.abilityGrowth,saved);
});
test('list hides dangling task links without changing revision and path choices exclude descendants',()=>{
 const {data,run,save}=setup();save('ability-child','ability-one');const choices=D.choices(data.abilityGrowth.nodes,'ability-one');assert(!choices.some(n=>['ability-one','ability-child'].includes(n.id)));
 data.abilityGrowth.links=[{taskId:'missing-task',abilityId:'ability-two'}];const version=data.abilityGrowth.revision;assert.equal(run({}).links.length,0);assert.equal(data.abilityGrowth.revision,version);
});
test('summary deduplicates overlapping ability/task descendants without summing rolled-up quantities',()=>{
 const now=new Date(2026,10,29,12).getTime(),snapshot={nodes:[{id:'domain',parentId:''},{id:'leaf-a',parentId:'domain'},{id:'leaf-b',parentId:'domain'}],links:[{taskId:'parent',abilityId:'leaf-a'},{taskId:'child',abilityId:'leaf-a'},{taskId:'child',abilityId:'leaf-b'}]};
 const tasks=[{id:'parent',title:'Parent',targetAmount:20,actualAmount:20,status:'completed',completedAt:now,entries:[]},{id:'child',parentId:'parent',title:'Child',targetAmount:10,targetUnit:'页',actualAmount:10,status:'completed',entries:[{id:'entry',amount:10,at:now}]},{id:'manual',parentId:'parent',title:'Practice',status:'completed',completedAt:now,entries:[]}];
 const result=D.summary(snapshot,tasks,'domain','all',now);assert.equal(result.total,2);assert.equal(result.completed,2);assert.equal(result.events.length,2);assert.deepEqual(result.events.map(e=>e.taskId).sort(),['child','manual']);assert.equal(result.events.find(e=>e.taskId==='child').amount,10);assert.equal(result.actualAmount,undefined);assert.equal(result.score,undefined);
});
test('week/month filters use local calendar boundaries and never filter current task totals',()=>{
 const now=new Date(2026,10,29,12).getTime(),week=new Date(2026,10,23).getTime(),snapshot={nodes:[{id:'ability'}],links:[{taskId:'task',abilityId:'ability'}]},tasks=[{id:'task',status:'active',targetUnit:'次',entries:[{id:'old',at:new Date(2026,9,31).getTime(),amount:1},{id:'month',at:new Date(2026,10,1).getTime(),amount:2},{id:'week',at:week,amount:3},{id:'future',at:now+1000,amount:100}]}];
 assert.equal(D.startOf('week',now),week);assert.equal(D.summary(snapshot,tasks,'ability','week',now).events.length,1);assert.equal(D.summary(snapshot,tasks,'ability','month',now).events.length,2);assert.equal(D.summary(snapshot,tasks,'ability','all',now).events.length,3);assert.equal(D.summary(snapshot,tasks,'ability','week',now).active,1);
});
test('backup restores unordered trees additively, retains current nodes, and rejects invalid data atomically',()=>{
 const {data,run}=setup(),before=structuredClone(data.abilityGrowth),backup={schemaVersion:1,nodes:[{id:'new-leaf',parentId:'new-root',title:'New leaf',description:'',createdAt:50,updatedAt:60},{id:'new-root',parentId:'',title:'New domain',description:'',createdAt:40,updatedAt:60},{...before.nodes[0],title:'Do not replace'}],links:[{taskId:'task-one',abilityId:'new-leaf'}]};
 assert.equal(D.restore(data,backup,200),2);assert.equal(data.abilityGrowth.nodes.find(n=>n.id==='domain-one').title,'domain-one');assert.equal(data.abilityGrowth.nodes.find(n=>n.id==='new-leaf').updatedAt,200);assert.equal(data.abilityGrowth.links.length,1);
 const saved=structuredClone(data.abilityGrowth);assert.equal(D.restore(data,backup,300),0);assert.equal(data.abilityGrowth.revision,200);
 assert.throws(()=>D.restore(data,{schemaVersion:1,nodes:[],links:[{taskId:'task-one',abilityId:'new-root'}]},400),/末级/);assert.deepEqual(data.abilityGrowth,saved);
 assert.throws(()=>D.restore(data,{...backup,links:[backup.links[0],backup.links[0]]}),/重复/);assert.deepEqual(data.abilityGrowth,saved);
 assert.throws(()=>D.restore(data,{...backup,nodes:[{...backup.nodes[0],id:'missing-parent',parentId:'unavailable'}]}),/上级/);assert.deepEqual(data.abilityGrowth,saved);
 assert.equal(run({}).links.length,1);
});
