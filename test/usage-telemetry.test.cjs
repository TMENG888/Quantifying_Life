const test=require('node:test'),assert=require('node:assert/strict'),U=require('../app/src/main/assets/usage-telemetry.js');
test('restart within thirty minutes preserves session boundary without a tracking ID',()=>{let saved,now=Date.parse('2026-10-27T10:00:00');const store={getItem:()=>saved||null,setItem:(k,v)=>saved=v};let t=U.create(store,()=>now);t.session();t.enter('chat');now+=10000;t.interact();t.flush();t=U.create(store,()=>now);t.session();assert.equal(t.summary().sessions,1);now+=31*60000;t.session();assert.equal(t.summary().sessions,2);});
function setup(raw){let now=Date.parse('2026-10-27T10:00:00'),saved=raw;const t=U.create({getItem:()=>saved||null,setItem:(k,v)=>saved=v},()=>now);return {t,advance:n=>now+=n,stored:()=>saved};}
test('record navigation uses recent local taps and keeps the original order on ties',()=>{
 const initial=['notes','work','thoughts','learning','xinyi','people','vault'];
 const s=setup(),t=s.t;
 assert.deepEqual(t.recordMenuOrder(),initial);
 t.tapRecordMenu('vault');t.tapRecordMenu('vault');t.tapRecordMenu('thoughts');t.tapRecordMenu('work');
 t.tapRecordMenu('private-text');
 const ranked=['vault','work','thoughts','notes','learning','xinyi','people'];
 assert.deepEqual(t.recordMenuOrder(),ranked);
 assert.deepEqual(setup(s.stored()).t.recordMenuOrder(),ranked);
 assert.doesNotMatch(s.stored(),/private-text/);
 t.enabled(false);
 for(let i=0;i<5;i++)t.tapRecordMenu('people');
 assert.deepEqual(t.recordMenuOrder(),ranked);
 s.advance(30*86400000);
 assert.deepEqual(t.recordMenuOrder(),initial);
 t.enabled(true);t.tapRecordMenu('people');t.clear();
 assert.deepEqual(t.recordMenuOrder(),initial);
});
test('local aggregation uses fixed IDs, no arbitrary click text or payload',()=>{const s=setup(),t=s.t;t.session();t.enter('chat');t.event('chat_send');t.event('sk-private-secret');t.event('chat_reply','failure');const x=t.summary();assert.equal(x.sessions,1);assert.equal(x.events.length,2);assert.equal(x.pages[0].label,'AI 助手');assert.ok(!s.stored().includes('sk-private'));assert.ok(!s.stored().includes('userId'));});
test('foreground active dwell excludes idle beyond 60 seconds and all hidden time',()=>{const s=setup(),t=s.t;t.enter('chat');s.advance(120000);t.flush();assert.equal(t.summary().pages[0].ms,60000);t.visibility(false);s.advance(60000);t.visibility(true);s.advance(20000);t.flush();assert.equal(t.summary().pages[0].ms,80000);});
test('render of same page does not inflate visits; transition counts are aggregated',()=>{const s=setup(),t=s.t;t.enter('today');s.advance(5000);t.enter('chat');t.enter('chat');t.enter('chat');const x=t.summary();assert.equal(x.pages.find(x=>x.id==='chat').visits,1);assert.equal(x.paths[0].count,1);assert.equal(x.paths[0].label,'首页 → AI 助手');});
test('pause stops recording, clear affects usage only, resumes without counting paused time',()=>{const s=setup(),t=s.t;t.enter('chat');s.advance(1000);t.enabled(false);const a=t.summary();s.advance(30000);t.event('chat_send');t.enter('meditation');assert.deepEqual(t.summary().events,[]);assert.equal(t.summary().pages.reduce((n,x)=>n+x.ms,0),1000);t.clear();assert.equal(t.summary().since,'');assert.equal(t.summary().enabled,false);t.enabled(true);t.enter('chat');s.advance(1000);assert.equal(t.summary().pages[0].ms,1000);});
test('midnight dwell splits by local day; selected range and retention are bounded',()=>{const s=setup(),t=s.t;s.advance(14*3600000-10000);t.interact();t.enter('chat');s.advance(20000);t.flush();const raw=JSON.parse(s.stored());assert.equal(Object.keys(raw.days).length,2);assert.equal(raw.days['2026-10-27'].pages.chat.ms,10000);assert.equal(raw.days['2026-10-28'].pages.chat.ms,10000);s.advance(190*86400000);t.event('chat_send');assert.equal(Object.keys(JSON.parse(s.stored()).days).length,1);});
test('new session uses 30 minutes inactivity, not simply elapsed wall time',()=>{const s=setup(),t=s.t;t.session();for(let i=0;i<70;i++){s.advance(60000);t.interact();}assert.equal(t.summary().sessions,1);s.advance(31*60000);t.interact();assert.equal(t.summary().sessions,2);});
test('storage failure stays nonfatal and visible; malformed store is repaired',()=>{const t=U.create({getItem:()=>'{bad',setItem:()=>{throw Error('quota exceeded');}});t.enter('chat');t.event('chat_send');assert.equal(t.summary().fault,true);assert.equal(t.summary().events[0].tap,1);});
test('recommendations require exposure and show evidence; never recommend deleting a feature',()=>{const s={activeDays:6,sessions:100,pages:[],events:[]};assert.match(U.recommendations(s)[0],/观察期不足/);s.activeDays=8;s.events=[{id:'ai_learning_saved',success:18,tap:0,failure:0},{id:'manual_learning_saved',success:2,tap:0,failure:0},{id:'image_request',success:2,failure:2,tap:0}];s.pages=[{id:'chat',visits:30,ms:100000},{id:'today',visits:5,ms:5000}];const notes=U.recommendations(s).join(' ');assert.match(notes,/AI 18 次、手写 2 次/);assert.match(notes,/2 \/ 4/);assert.match(notes,/低频不等于无用/);assert.match(notes,/不要直接删除/);});
