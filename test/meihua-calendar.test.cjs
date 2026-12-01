const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const C=require('../app/src/main/assets/meihua-calendar'),M=require('../app/src/main/assets/meihua'),F=require('../app/src/main/assets/meihua-methods'),A=require('../app/src/main/assets/meihua-assistant');
const stamp=s=>Date.parse(s+'+08:00'),now=stamp('2026-11-18T10:09:00');
const scene='现在外边多云，而且风向是南风',question='起卦：'+scene+'，请问下明早九点多时候的天气，还有明天的天气情况如何呢';
function weather(event=scene){return {method:'image',upper:'巽',lower:'离',upperEvidence:'风',lowerEvidence:'南',eventText:event,timeText:'现在',reason:'测试夹具：风取巽、南取离，映射为解释性选择。'};}
test('screenshot current weather event uses captured send time and retains the future query separately',()=>{
 assert.equal(F.select(question,now),null);
 for(const event of [scene,question]){const p=F.validate(weather(event),question,now);assert.equal(p.timestamp,now);assert.equal(p.timeSource,'event');assert.match(p.timeNote,/当前观察/);}
 assert.equal(F.timeOf('此刻外面下雨，想知道明天9点会不会下雨',now).timestamp,now);
 assert.throws(()=>F.validate({...weather(),eventText:'外边多云，而且风向是南风',timeText:''},question,now),/主事件/,'omitting the original current marker is not silently treated as confirmed');
 assert.throws(()=>F.timeOf('昨天多云且南风',now),/时辰/);
 assert.throws(()=>F.timeOf('不是现在，是昨天的事',now),/时辰/);
 assert.equal(F.timeOf('按现在时分起卦',now,true).timestamp,now);
});
test('fixed historical calendar fixture has correct four pillars and separate stem/branch elements',()=>{
 const c=C.snapshot(stamp('2005-12-23T08:37:00'));assert.deepEqual([c.year.name,c.month.name,c.day.name,c.hour.name],['乙酉','戊子','辛巳','壬辰']);
 assert.deepEqual([c.year.stemElement,c.year.branchElement,c.month.stemElement,c.month.branchElement],['木','金','土','水']);
 assert.equal(C.snapshot(stamp('2000-01-07T12:00:00')).day.name,'甲子');
});
test('solar month changes exactly at Jie, not midnight or lunar first day',()=>{
 const before=C.snapshot(stamp('2012-09-07T13:29:00')),after=C.snapshot(stamp('2012-09-07T13:29:01'));
 assert.equal(before.month.branch,'申');assert.equal(after.month.branch,'酉');assert.equal(after.monthOrder.start.name,'白露');assert.equal(after.monthOrder.start.solarTime,'2012-09-07 13:29:01');
 const a=C.snapshot(stamp('2026-11-07T17:52:04')),b=C.snapshot(stamp('2026-11-07T17:52:05'));assert.equal(a.month.branch,'戌');assert.equal(b.month.branch,'亥');assert.equal(b.monthOrder.element,'水');
 const l=M.previewTime(stamp('2025-07-25T12:00:00')).lunar;assert.equal(l.isLeapMonth,true);assert.equal(C.snapshot(stamp('2025-07-25T12:00:00')).month.branch,'未');
});
test('interpretation year follows Lichun while numeric cast year retains Spring Festival',()=>{
 const before=C.snapshot(stamp('2026-02-04T04:02:07')),after=C.snapshot(stamp('2026-02-04T04:02:08'));
 assert.equal(before.year.name,'乙巳');assert.equal(after.year.name,'丙午');
 assert.equal(M.previewTime(stamp('2026-02-05T12:00:00')).lunar.yearName,'乙巳');assert.equal(C.snapshot(stamp('2026-02-05T12:00:00')).year.name,'丙午');
});
test('23h changes hour branch only; midnight changes day and the hour stem follows the documented civil-day rule',()=>{
 const a=C.snapshot(stamp('1988-02-15T22:59:59')),b=C.snapshot(stamp('1988-02-15T23:00:00')),c=C.snapshot(stamp('1988-02-16T00:00:00'));
 assert.equal(a.day.name,'庚子');assert.equal(b.day.name,'庚子');assert.equal(c.day.name,'辛丑');assert.equal(a.hour.name,'丁亥');assert.equal(b.hour.name,'丙子');assert.equal(c.hour.name,'戊子');
 assert.match(b.conventions.hour,/零点换日/);
});
test('month-element strength has five distinct states for all five seasonal elements',()=>{
 const elements=['木','火','土','金','水'];for(const season of elements){assert.equal(new Set(elements.map(e=>C.strength(e,season))).size,5);assert.equal(C.strength(season,season),'旺');}
 assert.deepEqual(elements.map(e=>C.strength(e,'水')),['相','死','囚','休','旺']);assert.throws(()=>C.strength('风','水'));
 const c=C.context(C.snapshot(now),'木','火');assert.equal(c.bodyStrength.status,'相');assert.equal(c.useStrength.status,'死');assert.equal(c.temporalRelations.month.branch,'月支生体');assert.match(c.priority,/辅助/);
});
test('timestamps are fixed, host-zone independent, cached data cannot be mutated by callers',()=>{
 const first=C.snapshot(now);first.month.name='<script>';assert.equal(C.snapshot(now).month.name,'己亥');
 const old=process.env.TZ;try{process.env.TZ='America/New_York';assert.deepEqual(C.snapshot(now+1000).day,C.snapshot(now).day);}finally{if(old===undefined)delete process.env.TZ;else process.env.TZ=old;}
 for(const value of [-1,NaN,Infinity,null,stamp('2101-01-01T00:00:00')])assert.throws(()=>C.snapshot(value));
 assert.equal(C.snapshot(now+500).timestamp,now+500);
});
test('calendar context is additional evidence and does not change any hexagram or moving line',()=>{
 const time=M.previewTime(now),p=F.validate(weather(),question,now),plain=M.cast(time,p),enriched=M.cast({...time,calendar:C.snapshot(now)},p);
 for(const key of ['base','mutual','changed','moving','body','use','relations'])assert.deepEqual(enriched[key],plain[key]);
 const html=M.card({time:enriched.time,method:enriched.method,status:'complete'});assert.match(html,/节气月令与干支/);assert.match(html,/己亥/);assert.match(html,/体木相/);assert.match(html,/用火死/);assert.match(M.text(enriched),/解卦时间背景/);
 assert.equal(M.cast(time,p).calendarContext,null,'old snapshots remain readable without inventing formerly used calendar evidence');
 const c=structuredClone(enriched.calendarContext);c.year.name='<img src=x>';assert.ok(!M.calendarHTML(c).includes('<img'));
});
test('browser bundle and Node use the same offline calendar engine without a network request',()=>{
 const win={};win.window=win;vm.runInNewContext(fs.readFileSync(__dirname+'/../app/src/main/assets/vendor/lunar-1.7.8.js','utf8'),win);vm.runInNewContext(fs.readFileSync(__dirname+'/../app/src/main/assets/meihua-calendar.js','utf8'),win);
 assert.deepEqual(JSON.parse(JSON.stringify(win.MeihuaCalendar.snapshot(now))),C.snapshot(now));
});
require('./helpers/meihua-auto-choice.cjs')(A);

global.LifeDomain={uid:(()=>{let n=0;return()=>`calendar-${++n}`;})()};global.LifeWiki={parseJSON:JSON.parse};
test('full weather flow stores local calendar before interpretation; follow-up and retry retain the same event background',async()=>{
 const state={messages:[],chatSession:{id:'calendar'},busy:false},requests=[];let calendarCalls=0,fail=true;
 A.init({state,render(){},progress(){},profile:()=>({keyConfigured:true}),api:async(a,p)=>{
  if(a==='saveMessage')return true;if(a==='meihuaTime'){calendarCalls++;return M.previewTime(p.timestamp);}
  if(a==='ask'){requests.push(p);if(p.tool.name==='select_meihua_method')return {text:JSON.stringify(weather()),model:'fixture'};
   const fixed=JSON.parse(p.messages.at(-1).content).fixedCast;assert.ok(fixed.calendarContext);assert.equal(fixed.time.timestamp,now);assert.equal(fixed.calendarContext.month.name,'己亥');assert.equal(fixed.calendarContext.bodyStrength.status,'相');
   assert.ok(state.messages.find(m=>m.divination?.time?.calendar));if(fail)throw Error('合成断网');return {model:'fixture',text:JSON.stringify({present:'亥月水令，体木相。',process:'互卦与背景结合。',outcome:'变卦仅为象征。',advice:'核实天气预报。'})};}throw Error(a);
 }});
 await A.reply(question,{kind:'new'},{id:'u1',createdAt:now});let m=state.messages.at(-1);assert.equal(m.divination.status,'failed');const saved=structuredClone(m.divination.time);
 fail=false;await A.retry(m.id);m=state.messages.at(-1);assert.equal(m.divination.status,'complete');assert.deepEqual(m.divination.time,saved);
 await A.reply('继续解读这个卦',{kind:'followup',source:m},{id:'u2',createdAt:now+86400000});assert.equal(calendarCalls,1);assert.deepEqual(state.messages.at(-1).divination.time,saved);assert.match(A.system(),/不猜明天日柱/);
});
