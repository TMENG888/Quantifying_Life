const test=require('node:test'),assert=require('node:assert/strict'),A=require('../app/src/main/assets/agent-actions.js');
const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
A.init({esc});const now=new Date('2026-10-21T23:00:00');
test('daily attendance card shows a date and confirm/cancel without clock fields',()=>{const a=A.prepare([{kind:'start_work',date:'2026-10-21'}],[],[],now)[0],html=A.card(a,3);assert.match(html,/上班打卡/);assert.match(html,/2026-10-21/);assert.match(html,/确认打卡/);assert.match(html,/data-confirm-change="3"/);assert.match(html,/data-drop-change="3"[^>]*data-glyph="close"[^>]*><span class="action-caption">取消/);assert.doesNotMatch(html,/09:00|clock-card-time|工时|休息|查看修改前后|尚未写入/);assert.equal(A.changeReply([a]),'请确认上班打卡。');});

test('removed break and checkout commands do not create cards or mutate history',()=>{const r={id:'s',type:'work',date:'2026-10-20',title:'班次',note:'',workStart:'2026-10-20T22:00:00',workEnd:'',breaks:[{start:'2026-10-20T23:00:00',end:''}],tags:[],durationMinutes:0},before=JSON.stringify(r);for(const kind of ['start_break','end_break','end_work'])assert.throws(()=>A.prepare([{kind,at:'2026-10-21T01:00:00'}],[r],['s'],now));assert.equal(JSON.stringify(r),before);});

test('ordinary edits and deletion retain before-after disclosure and delete safeguards',()=>{
 const r={id:'l',type:'learning',date:'2026-10-21',title:'<b>原文</b>',note:'原笔记',tags:[],durationMinutes:20};
 const a=A.prepare([{kind:'update_record',recordId:'l',appendNote:'新笔记'}],[r],['l'],now)[0],html=A.card(a,0);
 assert.match(html,/<details>/);assert.match(html,/原笔记/);assert.match(html,/新笔记/);assert.match(html,/&lt;b&gt;/);assert.doesNotMatch(html,/<b>原文/);
 const del=A.prepare([{kind:'delete_record',recordId:'l'}],[r],['l'],now)[0];assert.match(A.card(del,1),/删除需再次确认/);assert.match(A.card(del,1),/确认删除/);assert.match(A.changeReply([a,del]),/2项变更/);
});
