const test=require('node:test'),assert=require('node:assert/strict'),{spawnSync}=require('node:child_process'),R=require('../app/src/main/assets/routine-chain-domain.js');
const chain=(id='routine')=>({id,name:'日常',events:[{id:'sleep',time:'22:00',title:'睡觉'},{id:'wake',time:'09:00',title:'起床'},{id:'work',time:'09:30',title:'工作'}],updatedAt:0});
const local=(h,m=0,s=0)=>new Date(2026,11,10,h,m,s),state=(items=[],defaultId='')=>({schemaVersion:1,defaultId,items});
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
