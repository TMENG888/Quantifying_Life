const test=require('node:test'),assert=require('node:assert/strict');
const M=require('../app/src/main/assets/meihua'),X=require('../app/src/main/assets/xinyi-ui');
const time=M.previewTime(Date.parse('2025-01-16T15:30:00+08:00'));
function message(){return {id:'answer',sessionId:'qa',role:'assistant',text:'结合面试问题，先准备具体案例，再核实岗位要求。',divination:{status:'complete',question:'这次面试需要注意什么？',time,sourceMessageId:'cast-root'}};}
function setup(options={}){
 const m=message(),state={busy:false,chatSession:{id:'qa'},messages:[m],records:[]},stored=[],calls=[];
 global.document={createElement:()=>({getContext:()=>({fillRect(){},fillText(){}}),toDataURL:()=>{if(options.canvasFailure)throw Error('卦图失败');return 'data:image/png;base64,synthetic';}})};
 X.init({state,render(){},toast(){},api:async(action,p)=>{calls.push({action,p});if(action==='getRecords')return structuredClone(stored);if(action==='storeRecordImage'){if(options.imageFailure)throw Error('图片存储失败');return {id:'qa-image',name:'本互变三卦',width:1200,height:540};}if(action==='saveDocument'){assert.equal(p.expectedVersion,null);const r=structuredClone(p.record);stored.push(r);if(options.timeout)throw Error('桥接超时');return r;}throw Error(action);}});
 return {m,state,stored,calls};
}
test('finished interpretation waits for explicit confirmation; record preserves full diagram and text',async()=>{
 const {m,state,calls,stored}=setup();assert.ok(X.confirmation(m).includes('确认保存'));assert.equal(calls.length,0);
 const saved=await X.save(m.id);assert.equal(stored.length,1);assert.equal(saved.type,'xinyi');assert.equal(saved.durationMinutes,0);assert.equal(saved.occurredAt,'2025-01-16T15:30:00');
 for(const text of ['## 所问之事','## 解卦','泽火革','天风姤','泽山咸',m.text,'zhishi-media:qa-image'])assert.ok(saved.note.includes(text),text);
 assert.ok(saved.note.includes('\n\n'));assert.deepEqual(saved.meihuaSnapshot.time,time);assert.equal(saved.meihuaSnapshot.interpretation,m.text);assert.equal(saved.images.length,1);
 assert.equal(state.records.length,1);assert.ok(X.confirmation(m).includes('查看记录'));
});
test('failed or pending answers cannot be saved and do not offer a confirmation',async()=>{
 const {m,calls}=setup();for(const status of ['needs_input','failed','interpreting']){m.divination.status=status;assert.equal(X.confirmation(m),'');await assert.rejects(X.save(m.id),/全部完成/);}assert.equal(calls.length,0);
});
test('repeat confirmation and follow-up reuse cast ID without overwriting edited record',async()=>{
 const {m,state,calls,stored}=setup();await X.save(m.id);stored[0].title='用户手动修改';const followup={...message(),id:'followup',text:'新的追问解读'};state.messages.push(followup);await X.save(followup.id);await X.save(m.id);
 assert.equal(stored.length,1);assert.equal(stored[0].title,'用户手动修改');assert.equal(stored[0].meihuaSnapshot.interpretation,m.text);assert.equal(calls.filter(x=>x.action==='saveDocument').length,1);
});
test('transaction timeout reconciles committed record before a retry',async()=>{
 const {m,calls,stored}=setup({timeout:true});await X.save(m.id);await X.save(m.id);assert.equal(stored.length,1);assert.equal(calls.filter(x=>x.action==='saveDocument').length,1);
});
test('image failure never commits an incomplete text-only record; busy and other sessions do not write',async()=>{
 for(const options of [{imageFailure:true},{canvasFailure:true}]){const {m,calls,stored}=setup(options);await assert.rejects(X.save(m.id),/失败/);assert.equal(stored.length,0);assert.ok(!calls.some(x=>x.action==='saveDocument'));}
 const {m,state,calls}=setup();state.busy=true;await X.save(m.id);state.busy=false;state.chatSession.id='other';await X.save(m.id);assert.equal(calls.length,0);
});
test('list reconstructs diagrams from cast inputs and survives malformed imported snapshots',()=>{
 const {m}=setup(),r=X.prepare(m);r.meihuaSnapshot.result={base:{name:'损坏的缓存'}};
 assert.ok(X.card(r).includes('泽火革'));r.meihuaSnapshot.time={};assert.doesNotThrow(()=>X.card(r));assert.ok(X.card({...r,title:'<script>alert(1)</script>'}).includes('&lt;script&gt;'));
});
