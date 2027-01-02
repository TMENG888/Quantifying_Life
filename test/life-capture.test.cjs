const {test}=require('node:test'),assert=require('node:assert/strict');
const Capture=require('../app/src/main/assets/life-capture.js');
const D=require('../app/src/main/assets/domain.js');
const Intent=require('../app/src/main/assets/assistant-intent.js');
const now=new Date(2026,11,14,20,5),img={id:'a'.repeat(64),name:'本轮照片.jpg'};
const photo={kind:'image',name:'本轮照片.jpg',data:'data:image/jpeg;base64,AAAA'};
const user={id:'message-2',chatImages:[img]};

test('photo capture keeps the exact caption and records visual observations separately',async()=>{
 const text='我在这家店用餐',related=[{id:'valid',sourceId:'older',at:now.getTime()-1800000,title:'出了地铁',statement:'已经出站',scene:'地铁站入口'}];
 const {record,reviewed}=await Capture.prepare({text,attachments:[photo],materials:[photo],user,now,related,context:{located:true,comparisons:{valid:'moved'},lat:23.01,lon:113.23},api:async(action,request)=>{
  assert.equal(action,'ask');assert.equal(request.tool.name,'prepare_life_capture');
  const parts=request.messages[1].content;
  assert.ok(parts.some(p=>p.type==='image_url'));
  assert.doesNotMatch(JSON.stringify(parts),/23\.01|113\.23/);
  return {text:JSON.stringify({title:'外出用餐',date:'2026-12-14',occurredAt:'2026-12-14T20:31:00',observations:[{attachment:1,text:'室内餐桌和烤盘'},{attachment:2,text:'不存在'}],question:'这顿饭是和谁一起吃的？',previousId:'valid',connection:'possible'})};
 }});
 assert.equal(reviewed,true);
 assert.equal(record.capture.statement,text);
 assert.ok(record.note.startsWith(text+'\n\n## 附件观察（AI）'));
 assert.match(record.note,/室内餐桌和烤盘/);assert.doesNotMatch(record.note,/不存在/);
 assert.equal(record.occurredAt,'');assert.equal(record.timePrecision,'date');
 assert.equal(record.capture.previousId,'valid');assert.equal(record.capture.located,true);
 assert.equal(record.capture.question,'这顿饭是和谁一起吃的？');
 assert.deepEqual(record.images,[img]);D.validate(record);
});

test('a parser failure retains the caption and image, and skip suppresses a question',async()=>{
 const args={text:'我吃完了，就记这些',attachments:[photo],materials:[photo],user,now,noQuestions:true};
 assert.equal(Capture.immediate(args.text),true);
 assert.equal(Capture.immediate('要不要就记这些？'),false);
 assert.equal(Capture.immediate('不要保存，就记这些'),false);
 const fallback=await Capture.prepare({...args,api:async()=>{throw Error('provider timeout');}});
 assert.equal(fallback.reviewed,false);assert.match(fallback.record.note,/我吃完了，就记这些/);assert.deepEqual(fallback.record.images,[img]);
 const {record}=await Capture.prepare({...args,api:async()=>({text:'{"observations":[],"question":"去哪吃的？","previousId":"invented","connection":"possible"}'})});
 assert.equal(record.capture.question,'');assert.equal(record.capture.previousId,undefined);
});

test('a reply augments a current draft, preserves earlier edits and never reassigns its source',()=>{
 const capture={statement:'正在吃烧烤',sourceId:'message-1',question:'你和谁一起吃的？',observations:[],files:[]};
 const draft={id:'capture-1',note:'我改过的正文',image:img,capture};
 const messages=[{role:'assistant',sessionId:'a',lifeCaptureDraft:draft},{role:'assistant',sessionId:'a',recordEvent:{kind:'saved'}}];
 assert.equal(Capture.pending(messages,'a'),draft);assert.equal(Capture.pending(messages,'b'),null);
 const result=Capture.supplement(draft,'和小王一起。','reply-1');
 assert.equal(result.capture.sourceId,'message-1');assert.equal(result.capture.replyId,'reply-1');
 assert.match(result.note,/我改过的正文\n\n和小王一起/);assert.equal(result.capture.question,'');
});

test('an ambiguous identity in a photo caption can be clarified after saving the draft',async()=>{
 const text='今天和姐姐还有阿兰聊了新店，前面说的姐姐是用昵称叫的。';
 const args={text,attachments:[photo],materials:[photo],user,now};
 const relationshipQuestion={question:'你说的姐姐和阿兰是同一个人吗？',mentions:['姐姐','阿兰']};
 const api=async(_action,request)=>{
  assert.ok(request.tool.parameters.properties.relationshipQuestion);
  return {text:JSON.stringify({observations:[],question:'是哪家店？',relationshipQuestion})};
 };
 const prepared=await Capture.prepare({...args,api});
 assert.deepEqual(prepared.relationshipQuestion,relationshipQuestion);
 assert.equal(prepared.record.capture.question,'');
 const source={...user,role:'user'};
 const message={id:'q',role:'assistant',lifeCaptureDraft:prepared.record,relationshipQuestion:{...relationshipQuestion,sourceMessageId:user.id}};
 const saved={role:'assistant',recordEvent:{kind:'saved'}};
 assert.equal(Intent.context({messages:[source,message,saved]}).pendingRelationshipQuestion.id,'q');
 assert.equal(Intent.context({messages:[source,message,saved,{role:'assistant',resolvedRelationshipQuestion:'q'}]}).pendingRelationshipQuestion,null);
 assert.equal((await Capture.prepare({...args,noQuestions:true,api})).relationshipQuestion,undefined);
 assert.equal((await Capture.prepare({...args,text:'只说了和姐姐见面',api})).relationshipQuestion,undefined);
});

test('the save receipt resumes its own draft even when a different capture intervened',()=>{
 const first={id:'a',capture:{sourceId:'a1'}},second={id:'b',capture:{sourceId:'b1'}};
 const messages=[
  {role:'assistant',sessionId:'s',lifeCaptureDraft:first},
  {role:'assistant',sessionId:'s',lifeCaptureDraft:second},
  {role:'assistant',sessionId:'s',recordEvent:{kind:'saved',recordId:'a'}}
 ];
 assert.equal(Capture.pending(messages,'s'),first);
 assert.equal(Capture.pending(messages.concat({role:'assistant',sessionId:'s',recordEvent:{kind:'saved',recordId:'unknown'}}),'s'),null);
});

test('capture can ask about a grounded speaker and supplies approximate current location separately',async()=>{
 const transcript={kind:'text',name:'测试导出.txt',text:'我：\n你好\n\n陈南：\n在的\n\n我：\n收到\n\n陈南：\n好'};
 const caption='帮我整理前面说的那位同学的关系';
 const result=await Capture.prepare({text:caption,attachments:[transcript],materials:[transcript],user,now,
  context:{located:true,currentArea:'海棠市 南岸区',locatedAt:now.getTime(),lat:23.01,lon:113.23},api:async(action,request)=>{
   const payload=request.messages[1].content;
   assert.match(payload,/海棠市 南岸区/);assert.match(payload,/utcOffsetMinutes/);
   assert.doesNotMatch(payload,/23\.01|113\.23/);
   assert.match(payload,/"transcriptSpeakers":\["我","陈南"\]/);
   return {text:JSON.stringify({observations:[],relationshipQuestion:{question:'那位同学是陈南吗？',mentions:['同学','陈南']}})};
  }});
 assert.equal(result.record.capture.statement,caption);
 assert.equal(result.record.capture.location.area,'海棠市 南岸区');
 assert.equal(result.relationshipQuestion.question,'那位同学是陈南吗？');
 assert.equal(Intent.relationshipQuestion({question:'那位同学是林北吗？',mentions:['同学','林北']},caption,['陈南','我']),undefined);
 assert.equal(Intent.relationshipQuestion({question:'你说的同学叫什么？',mentions:['同学']},caption).question,'你说的同学叫什么？');
 assert.equal(Intent.relationshipQuestion({question:'那位同学就是陈南吗？',mentions:['同学','陈南']},'我说的同学就是陈南（小木）。',['电工班陈南(小木)','我']),undefined);
});

test('a purpose clarification can reuse only the transcript that was offered in the same chat',()=>{
 const source={id:'tx',sessionId:'s',role:'user',chatAttachments:[{kind:'text',name:'原文件.txt',
  text:'我：\n你好\n\n小林：\n在\n\n我：\n好\n\n小林：\n嗯'}]};
 const reply={sessionId:'s',role:'assistant',transcriptQuestion:'tx'};
 const options={sessionId:'s',messages:[source,reply],text:'只看摘要'};
 assert.equal(Intent.context(options).pendingTranscript.id,'tx');
 assert.equal(Intent.validate({action:'attachment_analysis',destination:'',clarification:'',urls:[],transcriptSourceId:'tx'},options).transcriptSourceId,'tx');
 assert.throws(()=>Intent.validate({action:'attachment_analysis',destination:'',clarification:'',urls:[],transcriptSourceId:'unrelated'},options),/没有可继续处理/);
});
