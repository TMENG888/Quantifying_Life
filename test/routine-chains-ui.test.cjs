const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const Domain=require('../app/src/main/assets/routine-chain-domain.js');
const source=fs.readFileSync(__dirname+'/../app/src/main/assets/routine-chains.js','utf8');
const chain=(id='weekday',name='工作日')=>Domain.validate({...Domain.templates[0],id,name,updatedAt:100});
const settle=async()=>{for(let i=0;i<5;i++)await new Promise(setImmediate);};

function harness(initial={schemaVersion:1,defaultId:'',items:[]},now='2026-12-10T10:00:00'){
 let nodes=[],html='',epoch=Date.parse(now),serial=0,renders=0,fail='',gate=null,answer=true;
 const calls=[],toasts=[],confirmations=[],timers=new Map(),events={},windowEvents={},db={routineChains:structuredClone(initial)};
 function query(selector){const attr=/^\[([^=\]]+)(?:="([^"]*)")?\]$/.exec(selector);if(attr)return nodes.filter(n=>n.attributes[attr[1]]!==undefined&&(attr[2]===undefined||n.attributes[attr[1]]===attr[2]));if(selector.startsWith('#'))return nodes.filter(n=>n.id===selector.slice(1));return nodes.filter(n=>selector.split(',').includes(n.tagName.toLowerCase()));}
 function node(tag,attrs){const attributes={};for(const a of attrs.matchAll(/([\w-]+)(?:="([^"]*)")?/g))attributes[a[1]]=a[2]??'';const dataset={};for(const [k,v]of Object.entries(attributes))if(k.startsWith('data-'))dataset[k.slice(5).replace(/-([a-z])/g,(_,c)=>c.toUpperCase())]=v;
  const n={id:attributes.id||'',tagName:tag.toUpperCase(),attributes,dataset,value:attributes.value||'',disabled:Object.hasOwn(attributes,'disabled'),hidden:Object.hasOwn(attributes,'hidden'),textContent:'',writes:0,querySelectorAll:query,focus(){doc.activeElement=n;}};
  Object.defineProperty(n,'innerHTML',{get:()=>n.content||'',set(value){n.content=value;n.writes++;}});return n;
 }
 const doc={hidden:false,activeElement:null,getElementById:id=>nodes.find(n=>n.id===id)||null,querySelectorAll:query,querySelector:s=>query(s)[0]||null,addEventListener:(name,fn)=>events[name]=fn};
 const state={page:'routines',routines:structuredClone(initial)},root={RoutineChainDomain:Domain,LifeDomain:{uid:()=>'routine-'+(++serial)},addEventListener:(name,fn)=>windowEvents[name]=fn};
 const context={window:root,document:doc,Date:class extends Date{constructor(...args){super(...(args.length?args:[epoch]));}static now(){return epoch;}},setTimeout:(fn,ms)=>{const id=++serial;timers.set(id,{fn,ms});return id;},clearTimeout:id=>timers.delete(id)};
 vm.runInNewContext(source,context);const ui=root.RoutineChains;
 function render(){renders++;html=state.page==='routines'?ui.page():state.page==='today'?ui.home():'';nodes=[...html.matchAll(/<([A-Za-z][\w-]*)\b([^>]*)>/g)].map(m=>node(m[1],m[2]));ui.bind();}
 const env={state,render,safe:fn=>Promise.resolve().then(fn),toast:t=>toasts.push(t),confirm:async(...args)=>{confirmations.push(args);return answer;},go:page=>{state.page=page;render();},api:async(action,payload)=>{assert.equal(action,'routineChains');calls.push(structuredClone(payload));if(gate)await gate;if(fail){const message=fail;fail='';throw Error(message);}return structuredClone(Domain.execute(db,payload));}};
 ui.init(env);render();
 const find=selector=>doc.querySelector(selector),change=(selector,value)=>{const n=find(selector);assert.ok(n,selector);n.value=value;n.oninput?.({target:n});};
 return {ui,state,db,calls,toasts,confirmations,timers,events,windowEvents,find,change,render,get html(){return html;},get renders(){return renders;},async click(selector){const n=find(selector);assert.ok(n,selector);assert.equal(n.disabled,false,selector+' should be enabled');await n.onclick?.();await settle();},async submit(){await find('#routine-edit-form').onsubmit({preventDefault(){}});await settle();},navigate(page){state.page=page;render();},setConfirm:value=>answer=value,failNext:message=>fail=message,setGate:value=>gate=value,advance(minutes){epoch+=minutes*60000;},async runTimer(){const next=[...timers.entries()][0];assert.ok(next,'minute timer must exist');timers.delete(next[0]);next[1].fn();await settle();},async background(hidden){doc.hidden=hidden;events.visibilitychange();await settle();}};
}

test('first plan is an isolated draft; blank nodes save sorted and first saved plan becomes default',async()=>{
 const h=harness();assert.match(h.html,/创建时间链/);await h.click('#routine-create-empty');assert.match(h.html,/从一个模板开始/);assert.equal(h.calls.length,0);
 h.change('#routine-name','我的作息');await h.submit();const first=h.find('[data-routine-time]').dataset.routineTime;
 h.change(`[data-routine-time="${first}"]`,'22:00');h.change(`[data-routine-title="${first}"]`,'睡觉');await h.click('#routine-add-event');
 const rows=h.find('#routine-page').querySelectorAll('[data-routine-time]'),second=rows[1].dataset.routineTime;h.change(`[data-routine-time="${second}"]`,'09:00');h.change(`[data-routine-title="${second}"]`,'起床');assert.equal(h.state.routines.items.length,0);
 await h.submit();assert.equal(h.calls.length,1);assert.equal(h.calls[0].command,'save');assert.deepEqual(h.calls[0].chain.events.map(event=>event.time),['09:00','22:00']);assert.equal(h.state.routines.defaultId,h.state.routines.items[0].id);assert.match(h.html,/我的作息/);assert.equal(h.find('#routine-edit-form'),null);
});

test('template selection clones events and never changes the shared template or writes before save',async()=>{
 const before=JSON.stringify(Domain.templates),h=harness();await h.click('#routine-create-empty');await h.click('[data-routine-template="travel"]');assert.equal(h.find('#routine-name').value,'出差');await h.click('[data-routine-template="weekday"]');assert.equal(h.find('#routine-name').value,'工作日');await h.submit();
 assert.equal(h.find('#routine-page').querySelectorAll('[data-routine-time]').length,7);const id=h.find('[data-routine-title]').dataset.routineTitle;h.change(`[data-routine-title="${id}"]`,'自定义起床');assert.equal(JSON.stringify(Domain.templates),before);assert.equal(h.calls.length,0);
});

test('browsing another plan never changes home default; cancelling and selecting default are explicit operations',async()=>{
 const first=chain(),second=chain('travel','出差'),h=harness({schemaVersion:1,defaultId:first.id,items:[first,second]});await h.click('[data-routine-select="travel"]');assert.match(h.html,/正在浏览此方案/);assert.equal(h.state.routines.defaultId,first.id);assert.match(h.ui.home(),/工作日/);assert.equal(h.calls.length,0);
 await h.click('#routine-default');assert.equal(h.state.routines.defaultId,'travel');assert.match(h.ui.home(),/出差/);await h.click('#routine-default');assert.equal(h.state.routines.defaultId,'');assert.match(h.ui.home(),/选择一个方案/);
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
 const first=chain(),h=harness({schemaVersion:1,defaultId:first.id,items:[first]});await h.click('#routine-edit');const rows=h.find('#routine-page').querySelectorAll('[data-routine-time]');h.change(`[data-routine-time="${rows[1].dataset.routineTime}"]`,'09:00');await h.submit();assert.match(h.find('#routine-edit-error').textContent,/同一时间/);assert.equal(h.calls.length,0);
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
 const first=chain(),h=harness({schemaVersion:1,defaultId:first.id,items:[first]});await h.click('#routine-edit');h.setConfirm(false);await h.click('#routine-delete');assert.equal(h.calls.length,0);h.setConfirm(true);await h.click('#routine-delete');assert.equal(h.calls.at(-1).expectedVersion,100);assert.equal(h.state.routines.items.length,0);assert.equal(h.state.routines.defaultId,'');
});
