const test=require('node:test'),assert=require('node:assert/strict'),D=require('../app/src/main/assets/domain'),T=require('../app/src/main/assets/work-attendance'),A=require('../app/src/main/assets/agent-actions'),C=require('../app/src/main/assets/conversation'),F=require('../app/src/main/assets/work-facts'),P=require('../app/src/main/assets/work-calendar');
const now=new Date('2026-11-18T12:00:00'),date='2026-11-18';
test('daily check-in has no clock, preserves date and prevents duplicates against legacy shifts',()=>{const r=T.draft(date);assert.equal(r.attendance,true);assert.equal(r.durationMinutes,0);assert.equal(r.workStart,'');assert.deepEqual(D.workMinutes(r),{gross:0,rest:0,net:0});assert.equal(D.validate(r),r);assert.throws(()=>D.validate({...r,workStart:date+'T09:00:00'}));assert.equal(D.duplicate(r,[{...r,id:'old',attendance:undefined,workStart:date+'T09:00:00'}]).id,'old');});
test('assistant check-in needs a date only and rejects timer actions',()=>{const q=A.clockRequest('我今天上班了',now);assert.deepEqual(q,{kind:'start_work',date});const actions=A.prepare(A.clockActions(q,[],now),[],[],now);assert.equal(actions.length,1);assert.equal(actions[0].after.attendance,true);assert.equal(actions[0].after.workStart,'');assert.equal(A.clockRequest('昨天上班了',now).date,'2026-11-17');for(const text of ['我没有上班','明天上班','上班了吗？','开始午休','现在下班'])assert.equal(A.clockRequest(text,now),null,text);assert.throws(()=>A.prepare([{kind:'end_work'}],[],[],now));assert.throws(()=>A.prepare([{kind:'start_work',date}], [T.draft(date)],[],now),/已有上班打卡/);assert.equal(A.schema.items.properties.kind.enum.includes('start_break'),false);});
test('AI work candidates no longer fabricate ongoing shifts and split logs without losing text',()=>{const input={type:'work',date,title:'',note:'完成项目需求文档',workStart:date+'T09:00:00',workEnd:'',durationMinutes:50};const result=D.aiRecords([input]);assert.equal(result[0].attendance,true);assert.equal(result[0].workStart,'');assert.equal(result[0].durationMinutes,0);assert.equal(result[1].type,'work_note');assert.equal(result[1].note,input.note);assert.equal(input.workStart,date+'T09:00:00');});
test('check-in facts answer attendance and never infer hours or require a checkout',()=>{const r=T.draft(date),q=F.query('今天上班了吗？',now),reply=F.reply(q,[r],now);assert.match(reply.answer,/已记录.*1.*天上班/);assert.doesNotMatch(reply.answer,/尚未记录下班|0 分钟|进行中/);const context=F.context([r],[r],D.questionPeriod('今天',now),now);assert.equal(context.totals.ongoingShiftCount,0);assert.equal(context.shifts[0].state,'attended');assert.equal(D.localContext([r],'今天',now).records[0].id,r.id);});
test('work prompt exposes only date check-ins and independent logs',()=>{const prompt=C.prompt({intent:'update'},'上班了',D.localTime(now),{});assert.match(prompt,/start_work只需date/);assert.doesNotMatch(prompt,/start_break|end_break|end_work|工作班次必须有workStart|询问.*上班时间/);assert.equal(C.directPlan('我上班了',null).purpose,'work_attendance');});
test('work page consists of attendance, date and logs with no old timer controls',()=>{globalThis.RecordList={section:()=>'<section>日志</section>'};globalThis.WorkNotes={card:()=>''};const state={records:[],workDay:D.localDate()};P.init({state,esc:s=>String(s),minutes:()=>'',render:()=>{}});const html=P.page();assert.match(html,/上班打卡/);assert.match(html,/aria-label="写工作日志"/);assert.match(html,/工作记录日期/);assert.doesNotMatch(html,/工时|下班|休息|work-clock"|data-action="add-work"|work-view-tabs|work-calendar-grid/);});

function toggleEnv(initial=[]){
 let db=structuredClone(initial);const calls=[],renders=[],toasts=[],state={records:structuredClone(initial),workDay:'2020-01-01'};
 const env={state,esc:String,render:opts=>renders.push(opts),toast:s=>toasts.push(s),kickWiki:()=>{},
  async api(name,p){calls.push({name,p});if(name==='getRecords')return structuredClone(db);if(name==='applyRecordAction'){const r=db.find(r=>r.id===p.recordId);if(!r||r.updatedAt!==p.expectedVersion)throw Error('记录已被修改');db=db.filter(r=>r.id!==p.recordId);return true;}throw Error(name);},
  async save(r){assert.equal(state.records.some(x=>x.type==='work'&&x.date===r.date),false);db.push({...r,updatedAt:123});state.records=structuredClone(db);return r;}};
 T.init(env);return {env,calls,renders,toasts,state,get db(){return structuredClone(db)},set db(rows){db=structuredClone(rows)}};
}
test('home attendance toggles repeatedly and preserves journals, learning and other dates',async()=>{
 const today=D.localDate(),initial=[{id:'log',type:'work_note',date:today,note:'日志不能删除'},{id:'learn',type:'learning',date:today,note:'正文'},{id:'old',type:'work',date:'2020-01-01',updatedAt:40}],q=toggleEnv(initial);
 await T.toggleToday();assert.equal(q.db.filter(r=>r.type==='work'&&r.date===today).length,1);assert.equal(q.state.workDay,today);
 await T.toggleToday();assert.deepEqual(q.db,initial);assert.equal(q.calls.find(c=>c.name==='applyRecordAction').p.expectedVersion,123);assert.equal(q.toasts.at(-1),'已取消今日打卡');
 await T.toggleToday();assert.equal(q.db.filter(r=>r.type==='work'&&r.date===today).length,1);assert.equal(q.renders.length,3);assert.equal(T.isBusy(),false);
});
test('pending double click performs only one operation and unlocks after completion',async()=>{
 const q=toggleEnv();let release;const gate=new Promise(r=>release=r),api=q.env.api;q.env.api=async(...args)=>{await gate;return api(...args)};
 const first=T.toggleToday();assert.equal(T.isBusy(),true);await T.toggleToday();assert.equal(q.calls.length,0);release();await first;assert.equal(q.db.length,1);assert.equal(q.renders.length,1);assert.equal(T.isBusy(),false);
});
test('failed or conflicting delete keeps actual attendance and can be retried',async()=>{
 const initial=[{id:'today',type:'work',date:D.localDate(),updatedAt:22}],q=toggleEnv(initial),api=q.env.api;
 q.env.api=async(name,p)=>{if(name==='applyRecordAction')throw Error('记录已被修改');return api(name,p)};
 await assert.rejects(T.toggleToday(),/记录已被修改/);assert.deepEqual(q.state.records,initial);assert.equal(T.isBusy(),false);assert.deepEqual(q.toasts,[]);
 q.env.api=api;await T.toggleToday();assert.deepEqual(q.db,[]);assert.equal(T.isBusy(),false);
});
test('read failure does not write or claim success, and stale cached attendance is refreshed',async()=>{
 const q=toggleEnv(),api=q.env.api;q.env.api=async()=>{throw Error('读取失败')};await assert.rejects(T.toggleToday(),/读取失败/);assert.deepEqual(q.db,[]);assert.deepEqual(q.toasts,[]);assert.equal(T.isBusy(),false);
 q.env.api=api;q.state.records=[{id:'stale',type:'work',date:D.localDate()}];await T.toggleToday();assert.equal(q.db.length,1);assert.notEqual(q.db[0].id,'stale');
});
test('a lost delete reply reconciles saved state before the next click',async()=>{
 const q=toggleEnv([{id:'today',type:'work',date:D.localDate(),updatedAt:22}]),api=q.env.api;q.env.api=async(name,p)=>{const value=await api(name,p);if(name==='applyRecordAction')throw Error('回执丢失');return value;};
 await assert.rejects(T.toggleToday(),/回执丢失/);assert.deepEqual(q.state.records,[]);assert.equal(T.isBusy(),false);q.env.api=api;await T.toggleToday();assert.equal(q.db.length,1);
});
test('legacy duplicate shifts for today are all cancelled without touching other records',async()=>{
 const q=toggleEnv([{id:'a',type:'work',date:D.localDate(),updatedAt:10},{id:'b',type:'work',date:D.localDate(),updatedAt:11},{id:'log',type:'work_note',date:D.localDate()}]);await T.toggleToday();assert.deepEqual(q.db,[{id:'log',type:'work_note',date:D.localDate()}]);assert.equal(q.calls.filter(c=>c.name==='applyRecordAction').length,2);
});
test('backdated toggle saves the requested date and leaves today and its journals alone',async()=>{
 const today={id:'today',type:'work',date:D.localDate(),updatedAt:20},log={id:'log',type:'work_note',date:'2024-02-29',note:'当天日志'},q=toggleEnv([today,log]);await T.toggle('2024-02-29');assert.equal(q.db.filter(r=>r.date==='2024-02-29'&&r.type==='work').length,1);assert.equal(q.state.workDay,'2024-02-29');assert.equal(q.state.workMonth,'2024-02');assert.match(q.toasts.at(-1),/已补卡 2024-02-29/);await T.toggle('2024-02-29');assert.deepEqual(q.db,[today,log]);assert.match(q.toasts.at(-1),/已取消 2024-02-29/);
});
test('future and invalid backdates reject without native calls',async()=>{const q=toggleEnv();for(const date of ['2099-01-01','2024-02-30','invalid'])await assert.rejects(T.toggle(date));assert.equal(q.calls.length,0);assert.equal(T.isBusy(),false);});
test('changing the selected date during save never moves the check-in to the new date',async()=>{const q=toggleEnv();let release;const gate=new Promise(r=>release=r),save=q.env.save;q.env.save=async r=>{await gate;return save(r)};q.state.workDay='2024-02-29';const pending=T.toggle('2024-02-29');await new Promise(r=>setImmediate(r));q.state.workDay='2024-03-01';q.state.workMonth='2024-03';release();await pending;assert.equal(q.db[0].date,'2024-02-29');assert.equal(q.state.workDay,'2024-03-01');assert.equal(q.state.workMonth,'2024-03');});
