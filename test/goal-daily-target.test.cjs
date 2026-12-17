const test=require('node:test'),a=require('node:assert/strict');
const G=require('../app/src/main/assets/goal-domain.js'),D=require('../app/src/main/assets/goal-daily.js');
const at=s=>new Date(s).getTime(),evening=at('2026-12-02T23:59:00'),midnight=at('2026-12-03T00:00:00');
const row=(id,target=7,repeatDaily=true,parentId='')=>({id,kind:'task',title:id,area:'life',targetAmount:target,targetUnit:target?'个':'',repeatDaily,parentId});
const get=(d,id,now)=>G.execute(d,{},now).items.find(t=>t.id===id);
const save=(d,item,now)=>G.execute(d,{command:'save',item,expectedVersion:d.goalTasks?.find(t=>t.id===item.id)?.updatedAt??null},now).saved;
const progress=(d,id,amount,now)=>G.execute(d,{command:'progress',id,entryId:id+'-'+now,amount,minutes:0,note:'',expectedVersion:get(d,id,now).updatedAt},now).saved;
test('9/7 stays 9/7 today, becomes 0/9 at midnight and preserves historical target',()=>{
 const d={};save(d,row('pullups'),evening);progress(d,'pullups',9,evening);
 a.equal(get(d,'pullups',evening).targetAmount,7);const next=get(d,'pullups',midnight);
 a.equal(next.actualAmount,0);a.equal(next.targetAmount,9);a.equal(next.status,'active');a.equal(next.ownLifetimeAmount,9);
 a.equal(D.onDay(next,[next],'2026-12-02').targetAmount,7);a.equal(D.onDay(next,[next],'2026-12-02').amount,9);
 a.equal(get(d,'pullups',midnight).updatedAt,next.updatedAt);a.equal(next.routineTargets.length,2);
});
test('shortfall, exact completion, ordinary tasks and unquantified routines do not increase targets',()=>{
 for(const [amount,daily] of [[6,true],[7,true],[9,false]]){const d={};save(d,row('routine',7,daily),evening);progress(d,'routine',amount,evening);a.equal(get(d,'routine',midnight).targetAmount,7);}
 const d={};save(d,row('routine',0),evening);a.equal(get(d,'routine',midnight).targetAmount,0);
});
test('late opening across month/year retains the next-day effective date and never sums different days',()=>{
 const d={},dec=at('2026-12-31T23:59:00'),jan=at('2027-01-04T08:00:00');save(d,row('routine'),dec);progress(d,'routine',9,dec);
 const next=get(d,'routine',jan);a.equal(next.targetAmount,9);a.equal(next.routineTargets.at(-1).date,'2027-01-01');
 progress(d,'routine',8,jan);a.equal(get(d,'routine',at('2027-01-05T00:00:00')).targetAmount,9);
});
test('only same-unit child progress contributes to daily parent target, child keeps its own repeat preference',()=>{
 const d={};save(d,row('parent'),evening);save(d,row('child',20,false,'parent'),evening);save(d,{...row('other',20,false,'parent'),targetUnit:'页'},evening);
 progress(d,'child',9,evening);progress(d,'other',12,evening);
 a.equal(get(d,'parent',midnight).targetAmount,9);a.equal(get(d,'child',midnight).targetAmount,20);a.equal(get(d,'child',midnight).repeatDaily,false);
});
test('final edited quantity drives tomorrow; historical edits do not repeatedly ratchet an already settled target',()=>{
 const d={};save(d,row('routine'),evening);progress(d,'routine',9,evening);let t=get(d,'routine',evening);
 G.execute(d,{command:'updateProgress',id:'routine',entryId:t.entries[0].id,editId:'fix-entry',amount:8,minutes:0,note:'',expectedVersion:t.updatedAt},evening);
 t=get(d,'routine',midnight);a.equal(t.targetAmount,8);
 save(d,{...t,targetAmount:6},midnight);a.equal(get(d,'routine',midnight+86400000).targetAmount,6);
});
test('daily backup restores increased target and original history',()=>{
 const d={};save(d,row('routine'),evening);progress(d,'routine',9,evening);get(d,'routine',midnight);
 const rows=G.backup(G.execute(d,{},midnight).items,midnight),restored={};G.restore(restored,rows);
 const t=get(restored,'routine',midnight);a.equal(t.targetAmount,9);a.equal(D.targetOn(t,'2026-12-02').targetAmount,7);
});
