const test=require('node:test'),assert=require('node:assert/strict');
const G=require('../app/src/main/assets/goal-domain.js'),Daily=require('../app/src/main/assets/goal-daily.js');
const at=s=>new Date(s).getTime(),first=at('2026-11-30T23:58:00'),next=at('2026-12-01T00:00:01');
const row=(id='daily-task',extra={})=>({id,kind:'task',parentId:'',title:'反手引体向上',area:'life',targetAmount:15,targetUnit:'个',plannedMinutes:0,repeatDaily:true,...extra});
const get=(d,id='daily-task',now=first)=>G.execute(d,{},now).items.find(t=>t.id===id);
const save=(d,r,now=first)=>G.execute(d,{command:'save',item:r,expectedVersion:d.goalTasks?.find(t=>t.id===r.id)?.updatedAt??null},now).saved;
const act=(d,command,id='daily-task',extra={},now=first)=>G.execute(d,{command,id,expectedVersion:get(d,id,now).updatedAt,...extra},now).saved;
const progress=(d,amount,id='daily-task',entryId='entry-one',now=first)=>act(d,'progress',id,{entryId,amount,minutes:0,note:''},now);
test('yesterday 7/15 becomes today 0/15 without losing evidence or resetting twice',()=>{
 const d={};save(d,row());progress(d,7);const today=get(d,'daily-task',next);assert.equal(today.actualAmount,0);assert.equal(today.ownLifetimeAmount,7);assert.equal(today.entries.length,1);assert.equal(today.status,'active');assert.equal(today.routineDate,'2026-12-01');assert.equal(get(d,'daily-task',next).updatedAt,today.updatedAt);
 const days=Daily.days(today,[today],14,next);assert.equal(days[0].amount,0);assert.equal(days[1].amount,7);assert.equal(days[1].targetAmount,15);
});
test('enable an existing task preserves dated progress and target snapshots',()=>{
 const d={};save(d,row('daily-task',{repeatDaily:false}));progress(d,7);save(d,{...get(d),repeatDaily:true},next);assert.equal(get(d,'daily-task',next).actualAmount,0);const current=save(d,{...get(d,'daily-task',next),targetAmount:20},next);assert.equal(Daily.days(current,[current],14,next)[1].targetAmount,15);assert.equal(current.targetAmount,20);
});
test('completed daily quantity reopens and a stale midnight submission cannot land on the new day',()=>{
 const d={};save(d,row());const done=progress(d,15);assert.equal(done.status,'completed');assert.equal(get(d,'daily-task',next).status,'active');assert.throws(()=>G.execute(d,{command:'progress',id:done.id,expectedVersion:done.updatedAt,entryId:'late-entry',amount:1,minutes:0,routineDate:'2026-11-30'},next),/变化|切换/);assert.equal(get(d,'daily-task',next).actualAmount,0);
});
test('ordinary parent accumulates daily child across resets and stopping recurrence',()=>{
 const d={};save(d,row('root-goal',{repeatDaily:false,targetAmount:100}));save(d,row('child-task',{parentId:'root-goal'}));progress(d,7,'child-task');assert.equal(get(d,'root-goal',next).actualAmount,7);progress(d,3,'child-task','entry-two',next);assert.equal(get(d,'root-goal',next).actualAmount,10);save(d,{...get(d,'child-task',next),repeatDaily:false},next);assert.equal(get(d,'root-goal',next).actualAmount,10);assert.equal(get(d,'child-task',next).actualAmount,3);
});
test('daily parent does not reset ordinary children and only counts today contributions',()=>{
 const d={};save(d,row('root-goal'));save(d,row('child-task',{parentId:'root-goal',repeatDaily:false}));progress(d,7,'child-task');assert.equal(get(d,'root-goal').actualAmount,7);assert.ok(!get(d,'child-task').dailyEffective);assert.equal(get(d,'child-task',next).actualAmount,7);assert.equal(get(d,'root-goal',next).actualAmount,0);progress(d,2,'child-task','entry-two',next);assert.equal(get(d,'root-goal',next).actualAmount,2);assert.equal(Daily.days(get(d,'root-goal',next),G.execute(d,{},next).items,14,next)[1].amount,7);
});
test('multiple missed days show zero quantities and reopening does not create task copies',()=>{
 const d={};save(d,row());progress(d,7);const later=at('2026-12-04T09:00:00'),t=get(d,'daily-task',later),days=Daily.days(t,[t],14,later);assert.equal(days.length,5);assert.deepEqual(days.map(v=>v.amount),[0,0,0,0,7]);assert.equal(d.goalTasks.length,1);
});
test('unquantified daily completion is per date, with no invented quantity',()=>{
 const d={};save(d,row('daily-task',{targetAmount:0,targetUnit:''}));act(d,'complete');assert.equal(get(d).status,'completed');assert.equal(get(d,'daily-task',next).status,'active');assert.equal(Daily.days(get(d,'daily-task',next),d.goalTasks,14,next)[1].completed,true);const stopped=save(d,{...get(d,'daily-task',next),repeatDaily:false},next);assert.equal(stopped.status,'active');assert.deepEqual(stopped.entries,[]);
});
test('old entry corrections change its own day, not current-day count',()=>{
 const d={};save(d,row());progress(d,7);progress(d,2,'daily-task','entry-two',next);act(d,'updateProgress','daily-task',{entryId:'entry-one',editId:'edit-old',amount:5,minutes:0,note:''},next);assert.equal(get(d,'daily-task',next).actualAmount,2);assert.equal(Daily.days(get(d,'daily-task',next),d.goalTasks,14,next)[1].amount,5);act(d,'deleteProgress','daily-task',{entryId:'entry-one'},next);assert.equal(get(d,'daily-task',next).actualAmount,2);
});
test('backup roundtrip keeps full evidence and daily settings',()=>{
 const d={};save(d,row());progress(d,7);const items=G.execute(d,{},next).items,backup=G.backup(items,next);assert.equal(backup[0].actualAmount,7);const dest={};G.restore(dest,backup);assert.equal(get(dest,'daily-task',next).actualAmount,0);assert.equal(get(dest,'daily-task',next).entries[0].amount,7);assert.equal(dest.goalTasks[0].repeatDaily,true);
});
test('stopping and restarting creates no empty days in the inactive interval',()=>{
 const d={};save(d,row());progress(d,7);save(d,{...get(d),repeatDaily:false},first);const later=at('2026-12-04T09:00:00');save(d,{...get(d,'daily-task',later),repeatDaily:true},later);assert.deepEqual(Daily.days(get(d,'daily-task',later),d.goalTasks,14,later).map(v=>v.date),['2026-12-04','2026-11-30']);
});
test('invalid recurrence data is rejected instead of corrupting backup history',()=>{
 for(const bad of [{repeatDaily:'yes'},{routinePeriods:[{start:'2026-02-30',end:''}]},{routineTargets:[{date:'2026-12-01',targetAmount:-1,targetUnit:'个',title:'任务'}]}])assert.throws(()=>Daily.validate(bad));
});

test('unquantified completion made while disabled survives re-enabling on the same day',()=>{const d={};save(d,row('daily-task',{targetAmount:0,targetUnit:''}));save(d,{...get(d),repeatDaily:false});act(d,'complete');const t=save(d,{...get(d),repeatDaily:true});assert.equal(t.status,'completed');assert.equal(Daily.days(t,[t],14,first)[0].completed,true);});

test('ordinary child keeps completion across midnight and parent toggles',()=>{
 const d={};save(d,row('root-goal'));save(d,row('child-task',{parentId:'root-goal',repeatDaily:false,targetAmount:1}));progress(d,1,'child-task');
 assert.equal(get(d,'child-task',next).status,'completed');assert.equal(get(d,'root-goal',next).actualAmount,0);
 save(d,{...get(d,'root-goal',next),repeatDaily:false},next);save(d,{...get(d,'root-goal',next),repeatDaily:true},next);
 assert.equal(get(d,'child-task',next).actualAmount,1);assert.ok(!get(d,'child-task',next).dailyEffective);
 save(d,{...get(d,'child-task',next),repeatDaily:true},next);assert.equal(get(d,'child-task',next).actualAmount,0);
 save(d,{...get(d,'child-task',next),repeatDaily:false},next);assert.ok(!get(d,'child-task',next).dailyEffective);
});
test('legacy inherited children migrate to lifetime completion without losing or duplicating history',()=>{
 const d={};save(d,row('root-goal'));save(d,row('child-task',{parentId:'root-goal',repeatDaily:false,targetAmount:1}));progress(d,1,'child-task');
 const raw=d.goalTasks.find(t=>t.id==='child-task');Object.assign(raw,{dailyEffective:true,routinePeriods:[{start:'2026-11-30',end:''}],routineDate:'2026-11-30'});delete raw.routineIndependent;
 const child=get(d,'child-task',next);assert.equal(child.actualAmount,1);assert.equal(child.status,'completed');assert.equal(child.dailyEffective,false);assert.ok(!child.routineStoppedOn);assert.equal(child.entries.length,1);
 assert.equal(Daily.days(child,d.goalTasks,14,next).find(d=>d.date==='2026-11-30').amount,1);
 const later=get(d,'child-task',next+86400000);assert.equal(later.actualAmount,1);assert.equal(later.updatedAt,child.updatedAt);
 const backup=G.backup(G.execute(d,{},next).items,next),restored={};G.restore(restored,backup);assert.equal(get(restored,'child-task',next).actualAmount,1);
});
test('unquantified ordinary child remains completed while daily parent reopens',()=>{
 const d={};save(d,row('root-goal',{targetAmount:0,targetUnit:''}));save(d,row('child-task',{parentId:'root-goal',repeatDaily:false,targetAmount:0,targetUnit:''}));act(d,'complete','child-task');
 assert.equal(get(d,'root-goal').status,'completed');assert.equal(get(d,'root-goal',next).status,'active');assert.equal(get(d,'child-task',next).status,'completed');
 const raw=d.goalTasks.find(t=>t.id==='child-task');delete raw.routineIndependent;Object.assign(raw,{dailyEffective:true,routinePeriods:[{start:'2026-11-30',end:''}],routineCompletions:['2026-11-30']});delete raw.manualCompleted;
 assert.equal(get(d,'child-task',next).status,'completed');assert.equal(get(d,'root-goal',next).status,'active');
});
