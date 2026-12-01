const test=require('node:test'),assert=require('node:assert/strict');
const D=require('../app/src/main/assets/goal-domain.js');
const now=1795000000000;
const item=(id,parentId='',unit='项',targetAmount=3)=>({id,parentId,kind:'task',title:id,area:'life',targetAmount,targetUnit:unit,plannedMinutes:0});
const create=(data,r)=>D.execute(data,{command:'save',item:r,expectedVersion:null},now).saved;
const action=(data,command,id,extra={})=>D.execute(data,{command,id,expectedVersion:data.goalTasks.find(t=>t.id===id).updatedAt,...extra},now);
const get=(data,id)=>D.execute(data,{command:'list'},now).items.find(t=>t.id===id);
test('quantity is the only completion control; legacy flags never manufacture progress',()=>{
 const data={};create(data,item('test-one'));assert.throws(()=>action(data,'check','test-one'),/数量/);
 Object.assign(data.goalTasks[0],{manualCompleted:true,status:'completed',completedAt:now});
 const r=get(data,'test-one');assert.equal(r.status,'active');assert.equal(r.actualAmount,0);assert.equal(r.manualCompleted,undefined);assert.equal(r.completedAt,undefined);assert.deepEqual(r.entries,[]);
 action(data,'progress','test-one',{entryId:'entry-one',amount:3,minutes:0});assert.equal(get(data,'test-one').status,'completed');assert.equal(data.goalTasks.length,1);
 action(data,'updateProgress','test-one',{entryId:'entry-one',editId:'edit-one',amount:1,minutes:0});assert.equal(get(data,'test-one').status,'active');assert.equal(get(data,'test-one').actualAmount,1);
});
test('descendant quantities propagate once and corrections reopen all ancestors',()=>{
 const data={};create(data,item('root-task','','项成果'));create(data,item('child-task','root-task'));create(data,item('leaf-task'));data.goalTasks.find(t=>t.id==='leaf-task').parentId='child-task'; // Legacy three-level fixture remains readable.

 const version=get(data,'root-task').updatedAt;
 const p={entryId:'entry-leaf',amount:3,minutes:0};action(data,'progress','leaf-task',p);action(data,'progress','leaf-task',p);
 for(const id of ['root-task','child-task','leaf-task']){const t=get(data,id);assert.equal(t.actualAmount,3);assert.equal(t.status,'completed');}
 assert(get(data,'root-task').updatedAt>version);assert.equal(data.goalTasks[0].actualAmount,0);
 assert.equal(D.rollup(get(data,'root-task'),D.execute(data,{command:'list'},now).items).actualAmount,3);
 const restored={};assert.equal(D.restore(restored,D.backup(D.execute(data,{command:'list'},now).items)),3);assert.equal(get(restored,'root-task').actualAmount,3);
 action(data,'updateProgress','leaf-task',{entryId:'entry-leaf',editId:'edit-leaf',amount:1,minutes:0});
 for(const id of ['root-task','child-task','leaf-task'])assert.equal(get(data,id).status,'active');
 action(data,'deleteProgress','leaf-task',{entryId:'entry-leaf'});assert.equal(get(data,'root-task').actualAmount,0);
});
test('cycles are rejected atomically; deleting a parent retains descendants and their ledger',()=>{
 const data={};create(data,item('root-task'));create(data,item('child-task','root-task'));
 action(data,'progress','child-task',{entryId:'entry-child',amount:1,minutes:0});const snapshot=JSON.stringify(data);
 assert.throws(()=>D.execute(data,{command:'save',item:{...data.goalTasks[0],parentId:'child-task'},expectedVersion:data.goalTasks[0].updatedAt},now),/循环|子任务/);assert.equal(JSON.stringify(data),snapshot);
 action(data,'delete','root-task',{detachChildren:true,stopTimer:true});assert.equal(data.goalTasks.length,1);assert.equal(get(data,'child-task').parentId,'');assert.equal(get(data,'child-task').actualAmount,1);
});
test('unrelated units never add; decimals and old backup flags do not invent entries',()=>{
 const data={};create(data,item('root-task','','章',0.3));create(data,item('child-task','root-task','次'));
 action(data,'progress','child-task',{entryId:'entry-child',amount:1,minutes:0});assert.equal(get(data,'root-task').actualAmount,0);assert.equal(get(data,'root-task').excludedQuantityChildren,1);
 action(data,'progress','root-task',{entryId:'entry-root',amount:0.1+0.2,minutes:0});assert.equal(get(data,'root-task').status,'completed');
 const old={...item('legacy-task'),actualAmount:0,actualMinutes:0,status:'completed',manualCompleted:true,createdAt:now,updatedAt:now,entries:[]};const restored={};D.restore(restored,[old]);assert.equal(get(restored,'legacy-task').status,'active');assert.equal(get(restored,'legacy-task').entries.length,0);
});
