const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const Domain=require('../app/src/main/assets/routine-chain-domain.js');
const source=fs.readFileSync(__dirname+'/../app/src/main/assets/routine-chains.js','utf8');
const chain=(id='weekday',name='工作日')=>Domain.validate({...Domain.templates[0],id,name,updatedAt:100});
const settle=async()=>{for(let i=0;i<5;i++)await new Promise(setImmediate);};

function harness(initial={schemaVersion:1,defaultId:'',items:[]},now='2026-12-10T10:00:00'){
 let nodes=[],html='',epoch=Date.parse(now),serial=0,renders=0,fail='',gate=null,answer=true,historyGate=null,historyFail='';
 const calls=[],toasts=[],confirmations=[],timers=new Map(),events={},windowEvents={},db={routineChains:structuredClone(initial)};
 function query(selector){const attr=/^\[([^=\]]+)(?:="([^"]*)")?\]$/.exec(selector);if(attr)return nodes.filter(n=>n.attributes[attr[1]]!==undefined&&(attr[2]===undefined||n.attributes[attr[1]]===attr[2]));if(selector.startsWith('#'))return nodes.filter(n=>n.id===selector.slice(1));return nodes.filter(n=>selector.split(',').includes(n.tagName.toLowerCase()));}
 function parse(markup,parent=null){const result=[],stack=[parent];for(const match of markup.matchAll(/<(\/?)([A-Za-z][\w-]*)\b([^>]*)>/g)){const [,close,tag,attrs]=match;if(close){if(stack.length>1)stack.pop();continue;}const n=node(tag,attrs);n.parent=stack.at(-1);result.push(n);if(!['input','img','br','hr','path','circle'].includes(tag))stack.push(n);}return result;}
 function node(tag,attrs){const attributes={};for(const a of attrs.matchAll(/([\w-]+)(?:="([^"]*)")?/g))attributes[a[1]]=a[2]??'';const dataset={};for(const [k,v]of Object.entries(attributes))if(k.startsWith('data-'))dataset[k.slice(5).replace(/-([a-z])/g,(_,c)=>c.toUpperCase())]=v;
  const n={id:attributes.id||'',tagName:tag.toUpperCase(),attributes,dataset,value:attributes.value||'',disabled:Object.hasOwn(attributes,'disabled'),hidden:Object.hasOwn(attributes,'hidden'),textContent:'',writes:0,querySelectorAll:query,focus(){doc.activeElement=n;}};
  Object.defineProperty(n,'innerHTML',{get:()=>n.content||'',set(value){n.content=value;n.writes++;nodes=nodes.filter(v=>{let p=v.parent;while(p){if(p===n)return false;p=p.parent;}return true;});nodes.push(...parse(value,n));}});return n;
 }
 const doc={hidden:false,activeElement:null,getElementById:id=>nodes.find(n=>n.id===id)||null,querySelectorAll:query,querySelector:s=>query(s)[0]||null,addEventListener:(name,fn)=>events[name]=fn};
 const state={page:'routines',routines:structuredClone(initial)},root={RoutineChainDomain:Domain,LifeDomain:{uid:()=>'routine-'+(++serial)},addEventListener:(name,fn)=>windowEvents[name]=fn};
 const context={window:root,document:doc,Date:class extends Date{constructor(...args){super(...(args.length?args:[epoch]));}static now(){return epoch;}},setTimeout:(fn,ms)=>{const id=++serial;timers.set(id,{fn,ms});return id;},clearTimeout:id=>timers.delete(id)};
 vm.runInNewContext(source,context);const ui=root.RoutineChains;
 function render(){renders++;html=state.page==='routines'?ui.page():state.page==='today'?ui.home():'';nodes=parse(html);ui.bind();}
 const env={state,render,safe:fn=>Promise.resolve().then(fn),toast:t=>toasts.push(t),confirm:async(...args)=>{confirmations.push(args);return answer;},go:page=>{state.page=page;render();},api:async(action,payload)=>{assert.equal(action,'routineChains');calls.push(structuredClone(payload));if(payload.command==='history'){const result=structuredClone(Domain.execute(db,payload,epoch));if(historyGate)await historyGate;if(historyFail){const message=historyFail;historyFail='';throw Error(message);}return result;}if(gate)await gate;if(fail){const message=fail;fail='';throw Error(message);}return structuredClone(Domain.execute(db,payload,epoch));}};
 ui.init(env);render();
 const find=selector=>doc.querySelector(selector),change=(selector,value)=>{const n=find(selector);assert.ok(n,selector);n.value=value;n.oninput?.({target:n});};
 return {ui,state,db,calls,toasts,confirmations,timers,events,windowEvents,find,change,render,get html(){return html;},get renders(){return renders;},async click(selector){const n=find(selector);assert.ok(n,selector);assert.equal(n.disabled,false,selector+' should be enabled');await n.onclick?.();await settle();},async submit(){await find('#routine-edit-form').onsubmit({preventDefault(){}});await settle();},navigate(page){state.page=page;render();},setConfirm:value=>answer=value,failNext:message=>fail=message,failHistory:message=>historyFail=message,setGate:value=>gate=value,setHistoryGate:value=>historyGate=value,advance(minutes){epoch+=minutes*60000;},async runTimer(){const next=[...timers.entries()][0];assert.ok(next,'minute timer must exist');timers.delete(next[0]);next[1].fn();await settle();},async background(hidden){doc.hidden=hidden;events.visibilitychange();await settle();}};
}

test('first plan is an isolated draft; blank nodes save sorted and first saved plan becomes default',async()=>{
 const h=harness();assert.match(h.html,/创建时间链/);await h.click('#routine-create-empty');assert.match(h.html,/创建时间链/);assert.doesNotMatch(h.html,/模板/);assert.equal(h.calls.filter(v=>v.command==='save').length,0);
 h.change('#routine-name','我的作息');const first=h.find('[data-routine-time]').dataset.routineTime;
 h.change(`[data-routine-time="${first}"]`,'22:00');h.change(`[data-routine-title="${first}"]`,'睡觉');await h.click('#routine-add-event');
 const rows=h.find('#routine-page').querySelectorAll('[data-routine-time]'),second=rows[1].dataset.routineTime;h.change(`[data-routine-time="${second}"]`,'09:00');h.change(`[data-routine-title="${second}"]`,'起床');assert.equal(h.state.routines.items.length,0);
 await h.submit();const save=h.calls.find(v=>v.command==='save');assert.deepEqual(save.chain.events.map(event=>event.time),['09:00','22:00']);assert.equal(h.state.routines.defaultId,h.state.routines.items[0].id);assert.match(h.html,/我的作息/);assert.equal(h.find('#routine-edit-form'),null);
});

test('creation immediately opens one empty editable node and never writes before explicit save',async()=>{
 const h=harness();await h.click('#routine-create-empty');assert.equal(h.find('#routine-page').querySelectorAll('[data-routine-time]').length,1);assert.equal(h.find('[data-routine-time]').value,'');assert.equal(h.find('[data-routine-title]').value,'');assert.equal(h.find('#routine-name').value,'');await h.ui.back();assert.equal(h.calls.filter(v=>v.command==='save').length,0);assert.equal(h.confirmations.length,0);
});

test('browsing another plan never changes home default; cancelling and selecting default are explicit operations',async()=>{
 const first=chain(),second=chain('travel','出差'),h=harness({schemaVersion:1,defaultId:first.id,items:[first,second]});await h.click('[data-routine-select="travel"]');assert.equal(h.state.routines.defaultId,first.id);assert.match(h.ui.home(),/工作日/);assert.equal(h.calls.filter(v=>v.command==='default').length,0);
 await h.click('#routine-default');assert.equal(h.state.routines.defaultId,'travel');assert.match(h.ui.home(),/出差/);await h.click('#routine-default');assert.equal(h.state.routines.defaultId,'');assert.match(h.ui.home(),/data-routine-open[^>]*data-glyph="list"[^>]*aria-label="选择方案"/);
});

test('minute updates, list refresh and foreground events preserve edited values, focus, DOM and old version',async()=>{
 const first=chain(),h=harness({schemaVersion:1,defaultId:first.id,items:[first]});await h.click('#routine-edit');h.change('#routine-name','我正在输入');const input=h.find('#routine-name');input.focus();const rendered=h.renders;
 h.advance(10);h.ui.tick();assert.equal(h.timers.size,0);h.db.routineChains.items[0].updatedAt=200;await h.ui.refresh();await h.background(true);await h.background(false);h.windowEvents.pageshow();
 assert.equal(h.renders,rendered);assert.equal(h.find('#routine-name'),input);assert.equal(input.value,'我正在输入');await h.submit();assert.match(h.find('#routine-edit-error').textContent,/方案已更新/);assert.equal(h.calls.at(-1).chain.updatedAt,100);assert.equal(h.find('#routine-name').value,'我正在输入');
});

test('unchanged editor exits quietly; changed draft asks once and cancellation preserves typed content',async()=>{
 const first=chain(),h=harness({schemaVersion:1,defaultId:first.id,items:[first]});await h.click('#routine-edit');assert.equal(await h.ui.back(),true);assert.equal(h.confirmations.length,0);await h.click('#routine-edit');h.change('#routine-name','修改未保存');h.setConfirm(false);
 assert.equal(await h.ui.canLeave(),false);assert.equal(h.find('#routine-name').value,'修改未保存');assert.equal(h.confirmations.length,1);h.setConfirm(true);assert.equal(await h.ui.back(),true);assert.equal(h.find('#routine-name'),null);assert.equal(h.state.routines.items[0].name,'工作日');
});

test('validation and failed API save keep draft; repeated save is disabled while in flight',async()=>{
 const first=chain(),h=harness({schemaVersion:1,defaultId:first.id,items:[first]});await h.click('#routine-edit');const rows=h.find('#routine-page').querySelectorAll('[data-routine-time]');h.change(`[data-routine-time="${rows[1].dataset.routineTime}"]`,'09:00');await h.submit();assert.match(h.find('#routine-edit-error').textContent,/同一时间/);assert.equal(h.calls.filter(v=>v.command==='save').length,0);
 h.change(`[data-routine-time="${rows[1].dataset.routineTime}"]`,'09:31');h.failNext('网络中断，请重试');await h.submit();assert.match(h.find('#routine-edit-error').textContent,/网络中断/);assert.equal(h.find('#routine-save').disabled,false);
 let release;h.setGate(new Promise(resolve=>release=resolve));const saving=h.submit();await settle();assert.equal(h.find('#routine-save').disabled,true);assert.equal(await h.ui.canLeave(),false);await h.submit();assert.equal(h.calls.filter(c=>c.command==='save').length,2);release();await saving;assert.equal(h.find('#routine-edit-form'),null);
});

test('minute timer restarts when returning from chat, pauses hidden and updates home without replacing navigation',async()=>{
 const first=chain(),h=harness({schemaVersion:1,defaultId:first.id,items:[first]});h.navigate('today');const button=h.find('[data-routine-open]'),content=h.find('#routine-home-content'),rendered=h.renders;h.advance(1);await h.runTimer();assert.equal(h.find('[data-routine-open]'),button);assert.ok(content.writes>0);assert.equal(h.renders,rendered);
 h.navigate('chat');assert.equal(h.timers.size,0);h.advance(5);h.navigate('today');assert.equal(h.timers.size,1);await h.runTimer();await h.background(true);assert.equal(h.timers.size,0);await h.background(false);assert.equal(h.timers.size,1);
});

test('midnight shows yesterday continuation clearly and single-node chains continue to tomorrow',()=>{
 const first=chain(),h=harness({schemaVersion:1,defaultId:first.id,items:[first]},'2026-12-10T01:00:00');assert.match(h.html,/昨日延续/);assert.match(h.html,/昨日 22:00/);assert.match(h.html,/延续至今日 09:00/);assert.equal((h.html.match(/aria-current="step"/g)||[]).length,1);
 const single={id:'single',name:'全天',events:[{id:'one',time:'09:00',title:'自主安排'}],updatedAt:1},s=harness({schemaVersion:1,defaultId:'single',items:[single]},'2026-12-10T10:00:00');assert.match(s.html,/明日 09:00/);assert.match(s.ui.home(),/自主安排/);
});

test('deleting a plan needs confirmation and cancelling never removes it',async()=>{
 const first=chain(),h=harness({schemaVersion:1,defaultId:first.id,items:[first]});h.setConfirm(false);await h.click('#routine-delete-plan');assert.equal(h.calls.filter(v=>v.command==='delete').length,0);h.setConfirm(true);await h.click('#routine-delete-plan');assert.equal(h.calls.at(-1).expectedVersion,100);assert.equal(h.state.routines.items.length,0);assert.equal(h.state.routines.defaultId,'');assert.match(h.confirmations.at(-1)[1],/历史仍保留/);
});

const day=(c,date,checked={})=>({chainId:c.id,chainName:c.name,date,events:c.events.map(event=>({...event,checkedAt:checked[event.id]??null}))});
test('home has separate navigation and real check controls; only check starts current event and undo asks confirmation',async()=>{
 const c=chain(),h=harness({schemaVersion:1,defaultId:c.id,items:[c]},'2026-12-10T10:00:37');await settle();h.navigate('today');let depth=0;for(const tag of h.ui.home().matchAll(/<(\/?)button\b/g)){depth+=tag[1]?-1:1;assert.ok(depth<=1,'buttons must not be nested');}assert.match(h.ui.home(),/待打卡/);assert.doesNotMatch(h.ui.home(),/进行中/);
 await h.click('[data-routine-check]');assert.equal(h.calls.find(v=>v.command==='check').eventId,'weekday-1');assert.match(h.find('#routine-home-content').innerHTML,/进行中 · 10:00:37/);assert.equal(h.find('[data-routine-check]').dataset.routineAction,'uncheck');assert.equal(h.find('[data-routine-check]').attributes['data-action'],undefined);
 h.setConfirm(false);await h.click('[data-routine-check]');assert.equal(h.calls.filter(v=>v.command==='uncheck').length,0);h.setConfirm(true);await h.click('[data-routine-check]');assert.match(h.find('#routine-home-content').innerHTML,/待打卡/);assert.equal(h.db.routineChains.days[0].events[1].checkedAt,null);
});

test('calendar displays day snapshots and seconds, retains deleted plan history as read-only, hides live timeline',async()=>{
 const c=chain(),record=day(c,'2026-12-09',{'weekday-1':Date.parse('2026-12-09T09:32:17')}),h=harness({schemaVersion:1,defaultId:c.id,items:[c],days:[record]});await settle();await h.click('#routine-calendar-toggle');await h.click('[data-routine-day="2026-12-09"]');
 assert.equal(h.find('#routine-timeline').hidden,true);assert.equal(h.find('#routine-now').hidden,true);assert.match(h.find('#routine-history').innerHTML,/09:32:17/);assert.match(h.find('[data-routine-day="2026-12-09"]').attributes['aria-label'],/1 项已打卡/);
 await h.click('#routine-delete-plan');assert.equal(h.state.routines.items.length,0);assert.match(h.html,/已删除方案/);await h.click('[data-routine-day="2026-12-09"]');assert.match(h.find('#routine-history').innerHTML,/工作日/);assert.equal(h.find('[data-routine-check]'),null);assert.equal(h.db.routineChains.days.length,1);
});

test('saving updates the cached day immediately instead of retaining an old daily plan',async()=>{
 const original=chain(),changed=chain();changed.events[1].id='new-work';changed.events[1].title='新计划';changed.events[1].time='10:30';const h=harness({schemaVersion:1,defaultId:changed.id,items:[changed],days:[day(original,'2026-12-10')]});await settle();h.navigate('today');assert.match(h.ui.home(),/工作/);assert.doesNotMatch(h.ui.home(),/新计划/);assert.equal(h.find('[data-routine-check]').dataset.event,'weekday-1');await h.click('[data-routine-check]');assert.equal(h.calls.find(v=>v.command==='check').eventId,'weekday-1');
 h.navigate('routines');await h.click('#routine-edit');h.change('#routine-name','重新命名');await h.submit();assert.match(h.toasts.at(-1),/立即生效/);assert.match(h.ui.page(),/新计划/);assert.doesNotMatch(h.ui.page(),/明日起/);assert.equal(h.db.routineChains.days[0].chainName,'重新命名');assert.match(h.ui.home(),/重新命名/);assert.equal(h.db.routineChains.days[0].archivedEvents[0].id,'weekday-1');
});

test('moving today first event earlier ends yesterday carry at the new boundary',async()=>{
 const original=chain(),changed=chain();changed.events[0].time='07:00';changed.events[1].time='08:30';const h=harness({schemaVersion:1,defaultId:changed.id,items:[changed],days:[day(original,'2026-11-30',{'weekday-6':Date.parse('2026-11-30T22:03:41')})]},'2026-12-01T08:00:00');await settle();h.navigate('today');
 assert.match(h.ui.home(),/起床/);assert.match(h.ui.home(),/08:30 工作/);assert.match(h.ui.home(),/还剩 30分钟/);assert.doesNotMatch(h.ui.home(),/昨日延续|22:03:41/);assert.equal(h.find('[data-routine-check]').dataset.date,'2026-12-01');assert.deepEqual([...new Set(h.calls.filter(v=>v.command==='history').map(v=>v.month))],['2026-12','2026-11']);
});

test('forced refresh ignores a stale month reply and backup import refresh while inactive invalidates cached history',async()=>{
 const c=chain(),h=harness({schemaVersion:1,defaultId:c.id,items:[c]});await settle();let release;h.setHistoryGate(new Promise(resolve=>release=resolve));const old=h.ui.refresh();await settle();
 h.db.routineChains.days=[day(c,'2026-12-10',{'weekday-1':Date.parse('2026-12-10T09:59:21')})];h.setHistoryGate(null);h.navigate('settings');release();await old;await h.ui.refresh();h.navigate('today');await settle();assert.match(h.find('#routine-home-content').innerHTML,/09:59:21/);
});

test('unknown refreshed history blocks stale check controls; unrelated historical month failure does not disable today',async()=>{
 const c=chain(),h=harness({schemaVersion:1,defaultId:c.id,items:[c]});await settle();let release;h.setHistoryGate(new Promise(resolve=>release=resolve));const read=h.ui.refresh();await settle();await h.click('[data-event="weekday-1"]');assert.equal(h.calls.filter(v=>v.command==='check').length,0);h.setHistoryGate(null);release();await read;await h.click('[data-event="weekday-1"]');assert.match(h.ui.page(),/进行中/);
 await h.click('#routine-calendar-toggle');h.failHistory('旧月份暂不可读');const month=h.find('#routine-history-month');month.value='2026-11';await month.onchange({target:month});await settle();assert.match(h.find('#routine-history').innerHTML,/旧月份暂不可读/);h.navigate('today');assert.equal(h.find('[data-routine-check]').disabled,false);
});

test('history read failure blocks unknown check state and retry restores it; midnight tick loads new month',async()=>{
 const c=chain(),h=harness({schemaVersion:1,defaultId:c.id,items:[c]},'2026-12-31T23:59:00');await settle();h.failHistory('无法读取打卡记录');await h.ui.refresh();h.navigate('today');assert.equal(h.find('[data-routine-check]').disabled,true);assert.match(h.ui.home(),/读取失败/);await h.click('[data-routine-history-retry]');assert.equal(h.find('[data-routine-check]').disabled,false);
 h.advance(2);h.ui.tick();await settle();assert.ok(h.calls.some(v=>v.command==='history'&&v.month==='2027-01'));assert.equal(h.find('[data-routine-check]').dataset.date,'2026-12-31');
});

test('forced refresh replaces an older in-flight read instead of accepting pre-import snapshots',async()=>{
 const c=chain(),h=harness({schemaVersion:1,defaultId:c.id,items:[c]});await settle();let release;h.setHistoryGate(new Promise(resolve=>release=resolve));const old=h.ui.refresh();await settle();h.db.routineChains.days=[day(c,'2026-12-10',{'weekday-1':Date.parse('2026-12-10T09:59:03')})];h.setHistoryGate(null);await h.ui.refresh();assert.match(h.ui.page(),/09:59:03/);release();await old;assert.match(h.ui.page(),/09:59:03/);
});

test('minute refresh preserves the focused month selector and its picker state',async()=>{
 const c=chain(),h=harness({schemaVersion:1,defaultId:c.id,items:[c]});await settle();await h.click('#routine-calendar-toggle');const input=h.find('#routine-history-month');input.focus();h.advance(1);h.ui.tick();assert.equal(h.find('#routine-history-month'),input);assert.equal(input.value,'2026-12');input.onblur();
});

test('yesterday last event keeps its identity until today latest first time, then switches exactly',async()=>{
 const original=chain(),changed=chain();changed.events[0].time='10:00';changed.events[1].time='10:30';changed.events.at(-1).title='新末项';const h=harness({schemaVersion:1,defaultId:changed.id,items:[changed],days:[day(original,'2026-12-09',{'weekday-6':Date.parse('2026-12-09T22:03:41')})]},'2026-12-10T09:30:00');await settle();assert.match(h.ui.page(),/昨日延续/);assert.match(h.ui.home(),/睡觉/);assert.match(h.ui.home(),/还剩 30分钟/);assert.match(h.ui.home(),/10:00 起床/);assert.match(h.ui.home(),/22:03:41/);h.navigate('today');assert.equal(h.find('[data-routine-check]').dataset.date,'2026-12-09');h.advance(30);h.ui.tick();assert.doesNotMatch(h.ui.home(),/昨日延续|22:03:41/);assert.match(h.ui.home(),/起床/);assert.equal(h.find('[data-routine-check]').dataset.date,'2026-12-10');
});

test('compact plan hierarchy shows one current check and calendar restores the live view when closed',async()=>{
 const c=chain(),h=harness({schemaVersion:1,defaultId:c.id,items:[c]});await settle();
 assert.doesNotMatch(h.ui.page(),/class="routine-switch"|计划中/);assert.equal((h.ui.page().match(/data-event="weekday-1"/g)||[]).length,1);assert.doesNotMatch(h.find('#routine-now').innerHTML,/data-routine-check/);
 const home=h.ui.home();assert.equal((home.match(/工作日/g)||[]).length,1);assert.match(home,/id="routine-home-name"/);assert.doesNotMatch(home,/>查看<|data-action=/);
 await h.click('#routine-calendar-toggle');assert.equal(h.find('#routine-now').hidden,true);assert.equal(h.find('#routine-timeline').hidden,true);await h.click('#routine-calendar-toggle');assert.equal(h.find('#routine-now').hidden,false);assert.equal(h.find('#routine-timeline').hidden,false);
 await h.click('#routine-new');assert.doesNotMatch(h.ui.page(),/保存后按时间排序|最后一项持续/);assert.ok(h.find('[data-routine-time]'));assert.ok(h.find('[data-routine-title]'));
});

test('empty home opens creation directly after refresh and keeps the check-in calendar reachable',async()=>{
 const h=harness();await settle();h.navigate('today');assert.equal((h.ui.home().match(/data-routine-open/g)||[]).length,1);assert.equal(h.find('[data-routine-open]').tagName,'BUTTON');h.advance(1);h.ui.tick();await h.click('[data-routine-open]');assert.equal(h.state.page,'routines');assert.ok(h.find('#routine-edit-form'));await h.click('#routine-back');assert.equal(h.state.page,'today');await h.click('#routine-home-calendar');assert.ok(h.find('#routine-calendar-toggle'));assert.match(h.html,/aria-expanded="true"/);
});

test('adding an already-started node updates today and home immediately without creating a check day',async()=>{
 const c=chain(),h=harness({schemaVersion:1,defaultId:c.id,items:[c]},'2026-12-10T10:00:37');await settle();await h.click('#routine-edit');await h.click('#routine-add-event');const inputs=h.find('#routine-page').querySelectorAll('[data-routine-time]'),id=inputs.at(-1).dataset.routineTime;h.change(`[data-routine-time="${id}"]`,'09:45');h.change(`[data-routine-title="${id}"]`,'学习阅读');h.change('#routine-name','新学习日');await h.submit();
 assert.match(h.ui.home(),/新学习日|学习阅读/);assert.match(h.ui.page(),/当前<\/span><strong>学习阅读/);assert.equal(h.db.routineChains.days.length,0);assert.equal(h.state.routines.day,undefined);h.navigate('today');assert.equal(h.find('[data-routine-check]').dataset.event,id);
});

test('a checked node moved into the future retains its time and cancellation, unlike an unchecked future node',async()=>{
 const c=chain(),h=harness({schemaVersion:1,defaultId:c.id,items:[c]},'2026-12-10T10:00:37');await settle();await h.click('[data-event="weekday-1"]');await h.click('#routine-edit');h.change('[data-routine-time="weekday-1"]','10:30');h.change('[data-routine-title="weekday-1"]','稍后工作');await h.submit();
 assert.equal(h.db.routineChains.days[0].events.find(e=>e.id==='weekday-1').checkedAt,Date.parse('2026-12-10T10:00:37'));assert.equal(h.find('[data-event="weekday-1"]').dataset.routineAction,'uncheck');assert.equal(h.find('[data-event="weekday-2"]'),null);assert.match(h.ui.home(),/10:30 稍后工作/);
 await h.click('#routine-calendar-toggle');assert.match(h.find('#routine-history').innerHTML,/10:00:37/);assert.match(h.find('#routine-history').innerHTML,/data-event="weekday-1"[^>]+data-routine-action="uncheck"/);await h.click('#routine-calendar-toggle');await h.click('[data-event="weekday-1"]');assert.equal(h.find('[data-event="weekday-1"]'),null);
});

test('removing a checked node archives its original content and exact time as read-only calendar history',async()=>{
 const c=chain();c.events[1].title='旧学习任务';const h=harness({schemaVersion:1,defaultId:c.id,items:[c]},'2026-12-10T10:00:37');await settle();await h.click('[data-event="weekday-1"]');await h.click('#routine-edit');await h.click('[data-routine-remove="weekday-1"]');await h.submit();
 assert.doesNotMatch(h.ui.home(),/旧学习任务/);assert.doesNotMatch(h.ui.page(),/旧学习任务/);const archived=h.db.routineChains.days[0].archivedEvents[0];assert.equal(archived.title,'旧学习任务');assert.equal(archived.time,'09:30');assert.equal(archived.checkedAt,Date.parse('2026-12-10T10:00:37'));
 await h.click('#routine-calendar-toggle');const history=h.find('#routine-history').innerHTML;assert.match(history,/旧学习任务/);assert.match(history,/已移除/);assert.match(history,/09:30/);assert.match(history,/10:00:37/);assert.equal(h.find('[data-event="weekday-1"]'),null);assert.match(h.find('[data-routine-day="2026-12-10"]').attributes['aria-label'],/1 项已打卡/);
});

test('save day patches survive an older in-flight month reply and still load the complete month',async()=>{
 const c=chain(),h=harness({schemaVersion:1,defaultId:c.id,items:[c],days:[day(c,'2026-12-09'),day(c,'2026-12-10',{'weekday-1':Date.parse('2026-12-10T09:35:12')})]});await settle();let release;h.setHistoryGate(new Promise(resolve=>release=resolve));const stale=h.ui.refresh();await settle();await h.click('#routine-edit');h.change('[data-routine-title="weekday-1"]','即时更新');h.setHistoryGate(null);await h.submit();assert.match(h.ui.home(),/即时更新/);release();await stale;assert.match(h.ui.home(),/即时更新/);assert.match(h.ui.home(),/09:35:12/);
 await h.click('#routine-calendar-toggle');assert.match(h.find('[data-routine-day="2026-12-09"]').attributes['aria-label'],/0 项已打卡/);await h.click('[data-routine-day="2026-12-10"]');assert.match(h.find('#routine-history').innerHTML,/即时更新/);assert.doesNotMatch(h.find('#routine-history').innerHTML,/正在读取打卡记录/);
});

test('refreshing an initially empty homepage adds navigation when a default plan appears',async()=>{
 const h=harness();h.navigate('today');const c=chain();h.db.routineChains={schemaVersion:1,defaultId:c.id,items:[c]};await h.ui.refresh();assert.ok(h.find('[data-routine-open]'));assert.equal(h.find('#routine-home-slot').dataset.hasDefault,'true');await h.click('[data-routine-open]');assert.ok(h.find('#routine-edit'));
});
