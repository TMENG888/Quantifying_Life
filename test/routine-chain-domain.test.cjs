const test=require('node:test'),assert=require('node:assert/strict'),{spawnSync}=require('node:child_process'),R=require('../app/src/main/assets/routine-chain-domain.js');
const chain=(id='routine')=>({id,name:'日常',events:[{id:'sleep',time:'22:00',title:'睡觉'},{id:'wake',time:'09:00',title:'起床'},{id:'work',time:'09:30',title:'工作'}],updatedAt:0});
const local=(h,m=0,s=0)=>new Date(2026,11,10,h,m,s),state=(items=[],defaultId='')=>({schemaVersion:1,defaultId,items});
test('makeup can precede the scheduled time, but only after the node becomes due',()=>{
 const data={routineChains:state([chain()],'routine')},now=+local(11);
 const req={command:'makeup',id:'routine',eventId:'work',date:'2026-12-10',actualDate:'2026-12-10',actualTime:'09:10'};
 assert.throws(()=>R.execute(data,req,+local(9,29)),/计划/);
 for(const bad of [{actualTime:'11:01'},{actualDate:'2026-12-09'},{actualTime:'24:00'},{actualTime:null},{actualTime:'09:10:30'}])assert.throws(()=>R.execute(data,{...req,...bad},now));
 assert.equal(data.routineChains.days,undefined);
 const mark=(payload)=>R.execute(data,{...req,...payload},now).day.events[1];
 assert.deepEqual(mark({}),{...chain().events[2],checkedAt:+local(9,10)});
 assert.equal(mark({actualTime:'10:15'}).checkedAt,+local(9,10));
 const backup=R.execute(data,{command:'export'}),restored={};R.restore(restored,backup);
 assert.equal(restored.routineChains.days[0].events[1].checkedAt,+local(9,10));
 assert.equal(mark({command:'uncheck'}).checkedAt,null);
 assert.equal(mark({command:'check'}).checkedAt,now);
});
test('an active overnight node can be made up on either side of midnight',()=>{
 const req={command:'makeup',id:'routine',eventId:'sleep',date:'2026-12-09'};
 const data=()=>({routineChains:state([chain()],'routine')});
 for(const [actualDate,actualTime] of [['2026-12-09','21:45'],['2026-12-10','00:35']]){
  const args={...req,actualDate,actualTime};
  const {day}=R.execute(data(),args,+local(1));
  assert.equal(day.date,req.date);
  assert.equal(day.events[2].checkedAt,Date.parse(actualDate+'T'+actualTime));
  assert.throws(()=>R.execute(data(),args,+local(9)));
 }
});
test('validation returns a sorted independent clone without changing source',()=>{
 const source=chain(),before=JSON.stringify(source),result=R.validate(source);assert.equal(JSON.stringify(source),before);assert.deepEqual(result.events.map(e=>e.time),['09:00','09:30','22:00']);result.events[0].title='改变';assert.equal(source.events[1].title,'起床');
 for(const value of [null,{}, {...source,id:'bad id'},{...source,name:' '},{...source,name:'a'.repeat(41)},{...source,updatedAt:-1},{...source,events:[]},{...source,events:Array(97).fill(source.events[0])}])assert.throws(()=>R.validate(value));
 for(const event of [{time:'24:00'},{time:'9:00'},{time:'00:60'},{time:' 09:00 '},{title:''},{title:'a'.repeat(121)},{id:''},{id:'x/y'},{id:' space '}])assert.throws(()=>R.validate({...source,events:[{...source.events[0],...event}]}));
 for(const duplicate of [{...source.events[0],id:'different'},{...source.events[0],time:'08:00'}])assert.throws(()=>R.validate({...source,events:[source.events[0],duplicate]}));
 assert.equal(R.validate({...source,id:'a'.repeat(100)}).id.length,100);assert.throws(()=>R.validate({...source,id:'a'.repeat(101)}));
});
test('overnight cycle, exact boundaries and minute ceiling use current local date',()=>{
 const c=chain(),morning=R.status(c,local(8));assert.equal(morning.current.id,'sleep');assert.equal(morning.next.id,'wake');assert.equal(morning.currentPreviousDay,true);assert.equal(morning.nextDay,false);assert.equal(morning.remainingMinutes,60);assert.equal(morning.startAt,new Date(2026,11,9,22).getTime());
 const midnight=R.status(c,local(0));assert.equal(midnight.current.id,'sleep');assert.equal(midnight.remainingMinutes,540);
 const exact=R.status(c,local(9));assert.equal(exact.current.id,'wake');assert.equal(exact.progress,0);assert.equal(exact.remainingMinutes,30);assert.equal(exact.currentPreviousDay,false);
 assert.equal(R.status(c,local(9,29,59)).remainingMinutes,1);const night=R.status(c,local(22));assert.equal(night.nextDay,true);assert.equal(night.currentPreviousDay,false);assert.equal(night.progress,0);
 assert.equal(R.status(null),null);assert.equal(R.status({events:[]}),null);assert.throws(()=>R.status(c,new Date('invalid')));
});
test('one event covers a full local day until the next occurrence',()=>{
 const c={...chain(),events:[{id:'rest',time:'08:00',title:'自由安排'}]},r=R.status(c,local(8));assert.equal(r.current.id,'rest');assert.equal(r.next.id,'rest');assert.equal(r.nextDay,true);assert.equal(r.remainingMinutes,1440);assert.equal(r.progress,0);
 assert.equal(R.status(c,local(7)).currentPreviousDay,true);assert.equal(R.status(c,local(20)).progress,.5);
});
test('calendar month and year changes wrap without changing the schedule',()=>{
 const r=R.status(chain(),new Date(2026,11,31,23,59,59));assert.equal(r.current.id,'sleep');assert.equal(r.endAt,new Date(2027,0,1,9).getTime());assert.equal(r.remainingMinutes,541);assert.equal(r.nextDay,true);
 const first=R.status(chain(),new Date(2027,0,1,0));assert.equal(first.startAt,new Date(2026,11,31,22).getTime());assert.equal(first.currentPreviousDay,true);
});
test('local-time schedules honor DST lengths and timezone changes',()=>{
 const path=require.resolve('../app/src/main/assets/routine-chain-domain.js');
 const program=`const assert=require('node:assert/strict'),R=require(${JSON.stringify(path)});const c={id:'one',name:'一天',events:[{id:'start',time:'00:00',title:'开始'}]};let r=R.status(c,new Date(2026,2,8,0));assert.equal((r.endAt-r.startAt)/3600000,23);r=R.status(c,new Date(2026,10,1,0));assert.equal((r.endAt-r.startAt)/3600000,25);const pair={id:'pair',name:'作息',events:[{id:'wake',time:'09:00',title:'起床'},{id:'sleep',time:'22:00',title:'睡觉'}]};assert.equal(R.status(pair,new Date(2026,11,10,8)).current.id,'sleep');`;
 const run=spawnSync(process.execPath,['-e',program],{env:{...process.env,TZ:'America/New_York'},encoding:'utf8'});assert.equal(run.status,0,run.stderr);
 for(const zone of ['Asia/Shanghai','America/New_York','Pacific/Auckland']){const run=spawnSync(process.execPath,['-e',`const R=require(${JSON.stringify(path)}),c=${JSON.stringify(chain())},r=R.status(c,new Date(2026,11,10,8));if(r.current.id!=='sleep'||r.remainingMinutes!==60)process.exit(2);`],{env:{...process.env,TZ:zone},encoding:'utf8'});assert.equal(run.status,0,zone+run.stderr);}
});
test('save/list/default/delete isolate data and enforce optimistic versions',()=>{
 const data={};assert.deepEqual(R.execute(data,{command:'list'}),state());assert.equal(data.routineChains,undefined);
 let saved=R.execute(data,{command:'save',chain:chain()});assert.equal(saved.defaultId,'routine');assert.ok(saved.items[0].updatedAt>0);const first=saved.items[0];saved.items[0].name='outside';assert.equal(data.routineChains.items[0].name,'日常');
 assert.throws(()=>R.execute(data,{command:'save',chain:chain()}),/更新/);saved=R.execute(data,{command:'save',chain:{...first,name:'新版'}});assert.ok(saved.items[0].updatedAt>first.updatedAt);
 assert.throws(()=>R.execute(data,{command:'delete',id:'routine',expectedVersion:first.updatedAt}),/更新/);
 R.execute(data,{command:'default',id:''});assert.equal(data.routineChains.defaultId,'');R.execute(data,{command:'save',chain:chain('second')});assert.equal(data.routineChains.defaultId,'');R.execute(data,{command:'default',id:'second'});assert.equal(data.routineChains.defaultId,'second');
 assert.throws(()=>R.execute(data,{command:'default',id:'missing'}));R.execute(data,{command:'delete',id:'second'});assert.equal(data.routineChains.defaultId,'');
 R.execute(data,{command:'delete',id:'routine'});assert.throws(()=>R.execute(data,{command:'save',chain:first}),/删除/);assert.throws(()=>R.execute(data,{command:'delete',id:'missing'}));
});
test('invalid operations and limit overflow never partially mutate stored state',()=>{
 const data={routineChains:state(Array.from({length:32},(_,i)=>chain('c'+i)))};const before=JSON.stringify(data);
 for(const payload of [{command:'save',chain:chain('extra')},{command:'save',chain:{...chain('c0'),name:''}},{command:'unknown'},{command:'default',id:null}]){assert.throws(()=>R.execute(data,payload));assert.equal(JSON.stringify(data),before);}
});
test('missing, null and exhausted versions cannot bypass edit safety',()=>{
 const data={};assert.deepEqual(R.execute(data,{}),state());assert.throws(()=>R.execute(data,{command:'save',chain:{...chain(),updatedAt:null}}));
 R.execute(data,{command:'save',chain:chain()});const withoutVersion={...data.routineChains.items[0]};delete withoutVersion.updatedAt;assert.throws(()=>R.execute(data,{command:'save',chain:withoutVersion}));
 const max={...chain(),updatedAt:Number.MAX_SAFE_INTEGER},full={routineChains:state([max])},before=JSON.stringify(full);assert.throws(()=>R.execute(full,{command:'save',chain:max}));assert.equal(JSON.stringify(full),before);
 const bad={...chain()};delete bad.updatedAt;assert.throws(()=>R.restore(data,state([bad])));
});
test('backup restoration validates first, merges by ID without overwriting and preserves local default',()=>{
 const data={routineChains:state([chain('local')],'local')},incoming=state([{...chain('local'),name:'不覆盖'},chain('new')],'new');
 let restored=R.restore(data,{routineChains:incoming});assert.equal(restored.items.length,2);assert.equal(restored.items[0].name,'日常');assert.equal(restored.defaultId,'local');
 restored.items[0].name='outside';assert.equal(data.routineChains.items[0].name,'日常');assert.equal(R.restore({},incoming).defaultId,'new');assert.deepEqual(R.restore({},state()),state());
 const before=JSON.stringify(data);for(const invalid of [state([chain('ok'),{...chain('bad'),events:[]}]),state([chain('same'),chain('same')]),state([chain('ok')],'missing'),{schemaVersion:2,defaultId:'',items:[]}]){assert.throws(()=>R.restore(data,invalid));assert.equal(JSON.stringify(data),before);}
 const full={routineChains:state(Array.from({length:32},(_,i)=>chain('c'+i)))},snapshot=JSON.stringify(full);assert.throws(()=>R.restore(full,state([chain('extra')])));assert.equal(JSON.stringify(full),snapshot);
});
test('templates are valid immutable examples and editable clones are independent',()=>{assert.equal(R.templates.length,3);for(const template of R.templates){const copy=R.validate(template);copy.events[0].title='自定义';assert.notEqual(template.events[0].title,'自定义');assert.ok(Object.isFrozen(template.events));}});
const setup=()=>{const data={};R.execute(data,{command:'save',chain:chain()},local(7).getTime());return data;};
const punch=(command,eventId,date='2026-12-10')=>({command,id:'routine',eventId,date});
test('save immediately updates the checked day, archives removed checks and accepts new nodes',()=>{
 const data=setup(),now=local(9,5).getTime(),first=R.execute(data,punch('check','wake'),now).day;
 assert.equal(first.events.length,3);assert.equal(R.execute(data,punch('check','wake'),now+60000).day.events[0].checkedAt,now);
 const edited={...R.execute(data,{}).items[0],name:'新方案',events:[{id:'new',time:'08:00',title:'新安排'}]},saved=R.execute(data,{command:'save',chain:edited},now+1);
 assert.equal(saved.day.chainName,'新方案');assert.deepEqual(saved.day.events,[{id:'new',time:'08:00',title:'新安排',checkedAt:null}]);assert.deepEqual(saved.day.archivedEvents,[first.events[0]]);
 assert.throws(()=>R.execute(data,punch('check','work'),local(10).getTime()));assert.throws(()=>R.execute(data,punch('check','wake'),local(10).getTime()));
 assert.equal(R.execute(data,punch('check','new'),local(10).getTime()).day.events[0].checkedAt,local(10).getTime());
 R.execute(data,{command:'delete',id:'routine'},local(10).getTime());assert.equal(R.execute(data,punch('uncheck','new'),local(10).getTime()).day.events[0].checkedAt,null);assert.equal(data.routineChains.days[0].archivedEvents[0].checkedAt,now);
});
test('uncheck is reversible and an unchecked nonexistent day is not persisted',()=>{
 const data=setup(),day=R.execute(data,punch('uncheck','wake'),local(10).getTime()).day;assert.equal(day.events[0].checkedAt,null);assert.equal(data.routineChains.days.length,0);
 R.execute(data,punch('check','wake'),local(10).getTime());R.execute(data,punch('uncheck','wake'),local(11).getTime());assert.equal(data.routineChains.days[0].events[0].checkedAt,null);
 assert.equal(R.execute(data,punch('check','wake'),local(12).getTime()).day.events[0].checkedAt,local(12).getTime());
});
test('future nodes and arbitrary past dates cannot be checked or unchecked',()=>{
 const data=setup(),before=JSON.stringify(data);
 for(const command of ['check','uncheck'])for(const [eventId,date,now]of [['wake','2026-12-10',local(8)],['sleep','2026-12-11',local(23)],['wake','2026-12-09',local(8)],['sleep','2026-12-08',local(8)],['wake','2026-02-30',local(12)],['missing','2026-12-10',local(12)]]){assert.throws(()=>R.execute(data,punch(command,eventId,date),now.getTime()));assert.equal(JSON.stringify(data),before);}
 assert.equal(R.execute(data,punch('check','wake'),local(9).getTime()).day.events[0].checkedAt,local(9).getTime());
});
test('last node can be checked across midnight until the next first node boundary',()=>{
 const data=setup(),now=local(8).getTime();let day=R.execute(data,punch('check','sleep','2026-12-09'),now).day;assert.equal(day.date,'2026-12-09');assert.equal(day.events.at(-1).checkedAt,now);
 assert.equal(R.execute(data,punch('uncheck','sleep','2026-12-09'),local(8,59).getTime()).day.events.at(-1).checkedAt,null);
 assert.throws(()=>R.execute(data,punch('check','sleep','2026-12-09'),local(9).getTime()));
 const single={};R.execute(single,{command:'save',chain:{...chain(),events:[{id:'rest',time:'08:00',title:'日常'}]}},local(6).getTime());assert.equal(R.execute(single,punch('check','rest','2026-12-09'),local(7).getTime()).day.events[0].checkedAt,local(7).getTime());assert.throws(()=>R.execute(single,punch('check','rest','2026-12-09'),local(8).getTime()));
});
test('history filters months while ordinary responses never carry full history',()=>{
 const data=setup();R.execute(data,punch('check','wake','2026-11-30'),new Date(2026,10,30,10).getTime());R.execute(data,punch('check','wake'),local(10).getTime());
 assert.equal(R.execute(data,{command:'history',month:'2026-11'}).days.length,1);assert.equal(R.execute(data,{command:'history',month:'2027-01'}).days.length,0);
 for(const month of ['',null,'2026-1','2026-13','0000-01','2026-12-extra'])assert.throws(()=>R.execute(data,{command:'history',month}));
 assert.equal(R.execute(data,{}).days,undefined);assert.equal(R.execute(data,{command:'default',id:''}).days,undefined);assert.equal(R.execute(data,{command:'export'}).days.length,2);assert.equal(data.routineChains.days.length,2);
});
test('backup days merge without overwrite, retain deleted chains, and reject malformed batches atomically',()=>{
 const data=setup();R.execute(data,punch('check','wake'),local(10).getTime());const backup=R.execute(data,{command:'export'}),other=structuredClone(backup.days[0]);other.date='2026-12-09';other.chainId='deleted';backup.days[0].events[0].checkedAt=local(11).getTime();backup.days.push(other);
 R.restore(data,backup);assert.equal(data.routineChains.days.length,2);assert.equal(data.routineChains.days[0].events[0].checkedAt,local(10).getTime());
 const before=JSON.stringify(data),badDay=structuredClone(other);delete badDay.events[0].checkedAt;
 for(const invalid of [[other,other],[badDay],[{...other,date:'2026-02-30'}],[{...other,events:other.events.map((e,i)=>({...e,checkedAt:i===0?-1:null}))}]]){assert.throws(()=>R.restore(data,{...state(),days:invalid}));assert.equal(JSON.stringify(data),before);}
 const restored={};R.restore(restored,R.execute(data,{command:'export'}));assert.deepEqual(restored.routineChains.days,data.routineChains.days);
});

test('same-day edits preserve checks by id, apply additions now and never change earlier history',()=>{
 const data=setup(),morning=local(10).getTime();R.execute(data,punch('check','wake','2026-12-09'),new Date(2026,11,9,10).getTime());R.execute(data,punch('check','wake'),morning);
 const before=structuredClone(data.routineChains.days[0]),edit={...R.execute(data,{}).items[0]};edit.events=edit.events.map(e=>e.id==='wake'?{...e,time:'18:00',title:'改到晚上'}:e);edit.events.push({id:'new',time:'12:00',title:'新增学习'});
 const saved=R.execute(data,{command:'save',chain:edit},morning+1);assert.deepEqual(data.routineChains.days[0],before);assert.equal(saved.day.events.find(e=>e.id==='wake').checkedAt,morning);assert.equal(saved.day.events.find(e=>e.id==='new').checkedAt,null);
 assert.throws(()=>R.execute(data,punch('check','new'),morning+2));assert.equal(R.execute(data,punch('uncheck','wake'),morning+3).day.events.find(e=>e.id==='wake').checkedAt,null);
 assert.throws(()=>R.execute(data,punch('check','wake'),morning+4));assert.equal(R.execute(data,punch('check','new'),local(12).getTime()).day.events.find(e=>e.id==='new').checkedAt,local(12).getTime());
 const empty=setup();const result=R.execute(empty,{command:'save',chain:R.execute(empty,{}).items[0]},morning);assert.equal(result.day,null);assert.equal(empty.routineChains.days.length,0);
});
test('removed check archive survives backup, validates atomically and can restore the same id',()=>{
 const data=setup(),now=local(10).getTime();R.execute(data,punch('check','wake'),now);const saved=R.execute(data,{}).items[0];R.execute(data,{command:'save',chain:{...saved,events:saved.events.filter(e=>e.id!=='wake')}},now+1);
 const backup=R.execute(data,{command:'export'}),copy={};R.restore(copy,backup);assert.deepEqual(R.execute(copy,{command:'export'}),backup);
 const prior=JSON.stringify(data);for(const archive of [null,[{...backup.days[0].archivedEvents[0],checkedAt:null}],[{...backup.days[0].archivedEvents[0],id:'work'}]]){const bad=structuredClone(backup);bad.days[0].archivedEvents=archive;assert.throws(()=>R.restore(data,bad));assert.equal(JSON.stringify(data),prior);}
 const current=R.execute(data,{}).items[0];current.events.push({id:'wake',time:'10:00',title:'恢复'});const result=R.execute(data,{command:'save',chain:current},now+2);assert.equal(result.day.events.find(e=>e.id==='wake').checkedAt,now);assert.equal(result.day.archivedEvents,undefined);
});
test('previous-night carry ends at the newly saved first event without rewriting yesterday',()=>{
 const data=setup(),now=local(7).getTime();R.execute(data,punch('check','sleep','2026-12-09'),now);const yesterday=structuredClone(data.routineChains.days[0]),current=R.execute(data,{}).items[0];current.events[0].time='08:00';R.execute(data,{command:'save',chain:current},now+1);
 assert.deepEqual(data.routineChains.days[0],yesterday);R.execute(data,punch('uncheck','sleep','2026-12-09'),local(7,59).getTime());assert.throws(()=>R.execute(data,punch('check','sleep','2026-12-09'),local(8).getTime()));
});
