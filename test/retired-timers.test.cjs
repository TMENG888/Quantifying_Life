const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const D=require('../app/src/main/assets/goal-domain.js'),A=require('../app/src/main/assets/goal-assistant.js');
function ui(){
 const nodes={editor:{addEventListener(){}}};const document={getElementById:id=>nodes[id],querySelectorAll:()=>[],addEventListener(){}};
 const window={GoalDomain:D,LifeDomain:{uid:()=> 'new-task-test'}};
 vm.runInNewContext(fs.readFileSync('app/src/main/assets/goal-tasks.js','utf8'),{window,document,Date,setTimeout:()=>1,clearTimeout(){}});
 let editor='';const record={id:'legacy-task',kind:'task',title:'阅读第1章',area:'learning',targetAmount:3,targetUnit:'章',actualAmount:1,plannedMinutes:55,actualMinutes:25,timerStartedAt:0,updatedAt:1,status:'active',createdAt:1,deadline:'',scheduledStart:'',scheduledEnd:'',entries:[]};
 window.GoalTasksUI.init({state:{page:'tasks',goalTasksLoaded:true,goalTasks:[record]},esc:String,editorFrame:(_,html)=>{editor=html;nodes.editor.classList={add(){}};nodes['goal-form']={};},api:()=>Promise.resolve({items:[record]})});
 return {ui:window.GoalTasksUI,record,editor:()=>editor,nodes};
}
test('goal list and detail show quantities without minute summaries or stopwatch controls',()=>{
 const h=ui(),page=h.ui.page();assert.match(page,/1|0/);assert.doesNotMatch(page,/计划用时|实际用时|计时|分钟/);assert.match(page,/3 章/);
});
test('AI task plans retain quantity and optional calendar windows while ignoring stopwatch fields',()=>{
 const p=A.prepare([{ref:'t',kind:'task',title:'读一章',area:'learning',targetAmount:1,targetUnit:'章',plannedMinutes:99,actualMinutes:999,timerStartedAt:123}],[],()=> 'task-no-stopwatch')[0].item;
 assert.equal(p.targetAmount,1);assert.equal(p.plannedMinutes,0);assert.equal(p.actualMinutes,undefined);assert.equal(p.timerStartedAt,undefined);assert.equal(A.schema.properties.items.items.properties.plannedMinutes,undefined);
});
test('old task timing fields do not change deadline labels or force future tasks into today',()=>{
 const future={id:'old-task',kind:'task',title:'旧计时',status:'active',timerStartedAt:1,actualMinutes:20,scheduledStart:'2099-01-01T09:00',scheduledEnd:'2099-01-01T10:00'};
 assert.equal(D.isToday(future,new Date('2026-11-18T12:00').getTime()),false);assert.notEqual(D.timing(future),'计时中');
});
