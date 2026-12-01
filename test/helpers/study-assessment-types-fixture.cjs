const old=require('./study-assessment-fixture.cjs'),copy=x=>JSON.parse(JSON.stringify(x));
const criterion=(id,description)=>({id,description,points:2,fullCredit:'准确体现题目要求',partialCredit:'只体现部分要点',acceptableAlternatives:'接受语义等价表达',criticalError:'将概念关系颠倒'});
const base=(id,type,prompt)=>({id,type,prompt,objectiveId:id==='single'||id==='fill'?'o1':'o2',options:[],correctOption:'',source:{ids:['p1']},referenceAnswer:'参考答案',criteria:[criterion('c1','核心要点')]});
const questions=[
 {...base('single','single','哪个组件保存共享数据？'),options:[{id:'a',text:'State'},{id:'b',text:'Node'},{id:'c',text:'Edge'}],correctOption:'a'},
 {...base('multiple','multiple','选择适合防止无限检索的做法。'),options:[{id:'a',text:'记录重试次数'},{id:'b',text:'设置次数上限'},{id:'c',text:'永远重试'},{id:'d',text:'编造结果'}],correctOptions:['a','b']},
 {...base('fill','fill','补全工作流的两个核心组件。'),blanks:[{id:'data',label:'保存共享数据的组件',answers:['State','状态']},{id:'operation',label:'执行操作的组件',answers:['Node','节点']}],criteria:[criterion('data','共享状态'),criterion('operation','执行节点')]},
 {...base('judge','judge','“遇到证据不足就应该无限检索”，判断正误并说明理由。'),judgment:false,criteria:[criterion('verdict','判断'),criterion('reason','理由')]},
 {...base('order','order','将一次检索问答的三个步骤排序。'),options:[{id:'reply',text:'依据证据回答'},{id:'search',text:'检索资料'},{id:'check',text:'检查证据'}],correctOrder:['search','check','reply']},
 {...base('match','match','匹配工作流组件与职责。'),prompts:[{id:'state',text:'State'},{id:'node',text:'Node'}],options:[{id:'execute',text:'执行具体操作'},{id:'share',text:'保存共享数据'}],correctPairs:[{leftId:'state',rightId:'share'},{leftId:'node',rightId:'execute'}],criteria:[criterion('state','状态职责'),criterion('node','节点职责')]},
 {...base('short','short','解释普通边与条件边的区别。')},
 {...base('scenario','scenario','检索达到三次仍没有证据，你会如何处理并向用户说明？')}
];
module.exports={source:{title:'多题型工作流考核测试',note:Array.from({length:36},()=>old.source.note).join('\n\n')},paper:{formatVersion:2,title:'多题型回归',plan:{contentKind:'mixed',reason:'本合成材料覆盖状态、节点、分支、重试等概念与流程，用八种题型检验输入与评分规则。',singleTypeReason:''},objectives:copy(old.paper.objectives).map(o=>({...o,source:{ids:['p1']}})),questions},answers:{single:'a',multiple:JSON.stringify(['a','b']),fill:JSON.stringify({data:'state',operation:'节点'}),judge:JSON.stringify({choice:'false',reason:'需要设置重试上限，达到上限停止并说明证据不足。'}),order:JSON.stringify(['search','check','reply']),match:JSON.stringify({state:'share',node:'execute'}),short:'普通边通向固定下一步，条件边根据状态选择不同的后续节点。',scenario:'达到上限就停止检索，并向用户说明证据不足，不能编造答案。'}};
