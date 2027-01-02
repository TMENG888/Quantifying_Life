const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const read=p=>fs.readFileSync(__dirname+'/../app/src/main/assets/'+p,'utf8');
test('Visible message history caches Markdown and rerenders only changed or new answers',()=>{
 let converted=0;const state={messages:Array.from({length:60},(_,i)=>({id:'m'+i,role:i%2?'assistant':'user',text:'正文'.repeat(420)+i})),records:[],candidates:[],changes:[],chatSession:{id:'one'}},sandbox={window:{addEventListener(){}},document:{},ChatMarkdown:{render:s=>{converted++;return s;}}};vm.runInNewContext(read('chat-ui.js'),sandbox);const ui=sandbox.window.ChatUI;ui.init({state,profile:()=>({}),esc:s=>String(s??'')});ui.page();assert.equal(converted,30);ui.page();assert.equal(converted,30);state.busy=true;ui.page();assert.equal(converted,30);state.messages.push({id:'new',role:'assistant',text:'新增回答'});ui.page();assert.equal(converted,31);state.messages[1].text='修正旧回答';ui.page();assert.equal(converted,32);state.messages[0].delivery='failed';state.messages[0].deliveryError='断网';assert.match(ui.page(),/data-send-retry="m0"/);assert.equal(converted,32);state.chatSession.id='two';state.messages=[{id:'different',role:'assistant',text:'新会话'}];ui.page();assert.equal(converted,33);
});
// Exercise the current model-driven intent entry while holding only message persistence.
function sending(action='meihua'){const file=read('app.js'),from=file.indexOf('  const failedSendAttachments='),to=file.indexOf('  async function saveCandidate',from),state={busy:false,chatSession:{id:'one'},messages:[],candidates:[],changes:[],settings:{},attachment:null};let apiResolve,apiReject,replyCalls=0;const writes=[],renders=[],notices=[],requests=[],input={value:'请解释这个测试'},context={state,Date,Map,Error,console,$:()=>input,D:{...require('../app/src/main/assets/domain.js'),uid:()=> 'message-one'},AssistantIntent:require('../app/src/main/assets/assistant-intent.js'),TripPlanner:require('../app/src/main/assets/trip-planner.js'),ChatAttachments:require('../app/src/main/assets/chat-attachments.js'),LifeCapture:require('../app/src/main/assets/life-capture.js'),ChatMemory:require('../app/src/main/assets/chat-memory.js'),native:true,profile:()=>({keyConfigured:true}),RecordMountUI:{mount:()=>false},FeishuLinks:{intent:()=>false},ArticleParser:{intent:()=>[]},RecordDocument:{openIntent:()=>null},LifeAgent:{learningTimeRequest:()=>null},MeihuaAssistant:{route:()=>({}),reply:async()=>{replyCalls++;}},WorkFacts:{query:()=>null},WorkStatistics:require('../app/src/main/assets/work-statistics.js'),LifeLinks:{extract:()=>[],toolOptions:()=>({})},ChatUI:{compact:async()=>{},sent:()=>{input.value='';},bottom(){}},UsageTelemetry:{chatResult(){}},progress:label=>state.busyLabel=label,render:()=>renders.push(state.messages.map(m=>({id:m.id,delivery:m.delivery}))),api:(name,payload)=>{requests.push(name);if(name==='credentialVaultMetadata')return Promise.resolve([{id:'qq-personal',label:'QQ'}]);if(name==='ask'){assert.equal(payload.purpose,'assistant-intent');return Promise.resolve({model:'synthetic',text:JSON.stringify({action,destination:'',clarification:'',urls:[],credentialId:'qq-personal',divination:{kind:'help',sourceMessageId:'',correction:false}})});}if(name==='saveMessage'){writes.push(payload.message);if(payload.message.role==='assistant')return Promise.resolve({});return new Promise((resolve,reject)=>{apiResolve=resolve;apiReject=reject;});}if(name==='getChat')return Promise.resolve({session:state.chatSession,sessions:[]});throw Error(name);},toast(text){notices.push(text);}};vm.runInNewContext(file.slice(from,to)+'\nthis.send=send;this.retrySend=retrySend;',context);return{context,state,input,writes,renders,notices,requests,resolve:()=>apiResolve({}),reject:()=>apiReject(Error('数据库暂不可用')),replyCalls:()=>replyCalls};}
test('send inserts pending message and locks duplicate sends before database promise settles',async()=>{const h=sending(),p=h.context.send();assert.equal(h.state.busy,true);assert.equal(h.state.messages[0].delivery,'pending');assert.equal(h.input.value,'');assert.equal(h.renders.length,1);await h.context.send();assert.equal(h.writes.length,1);assert.equal(h.replyCalls(),0);h.resolve();await p;assert.equal(h.replyCalls(),1);assert.equal(h.state.busy,false);assert.equal(h.state.messages[0].delivery,undefined);assert.equal(h.writes[0].delivery,undefined);});
test('failed persistence shows a retryable message and retry keeps its ID without erasing a new draft',async()=>{const h=sending(),p=h.context.send();h.reject();await p;assert.equal(h.state.busy,false);assert.equal(h.state.messages[0].delivery,'failed');assert.match(h.state.messages[0].deliveryError,/数据库/);assert.equal(h.replyCalls(),0);h.input.value='另一条尚未发送草稿';const retry=h.context.retrySend('message-one');assert.equal(h.state.messages.length,1);assert.equal(h.writes.length,2);assert.equal(h.writes[0].id,h.writes[1].id);assert.equal(h.input.value,'另一条尚未发送草稿');h.resolve();await retry;assert.equal(h.replyCalls(),1);assert.equal(h.state.messages[0].delivery,undefined);});
test('edited send retains original files, replaces the same ID and preserves later turns outside model history',async()=>{
 const h=sending('attachment_analysis'),original={id:'old',sessionId:'one',role:'user',text:'原指令',createdAt:1,hasAttachment:true,
  chatAttachments:[{kind:'text',name:'来源.txt',text:'附件原文'},{kind:'image',name:'照片.jpg',imageId:'stored-photo'}]};
 const oldReply={id:'old-reply',role:'assistant'},later={id:'later',role:'user',text:'后来独立发送的内容'};
 h.state.messages=[original,oldReply,later];h.input.value='另一条未发送的输入';
 h.context.ChatMessageActions={active:()=>true,sent(){}};
 const requests=[];
 h.context.D.uid=()=> 'replacement-reply';
 h.context.api=async(name,payload)=>{
  requests.push(name);
  if(name==='readChatImage'){assert.equal(payload.id,'stored-photo');return {data:'data:image/jpeg;base64,AAAA'};}
  if(name==='replaceChatMessage'){
   assert.equal(h.state.messages[0],original);
   assert.equal(payload.expectedVersion,0);
   assert.equal(payload.messageId,original.id);
   const updated={...original,text:payload.text,editVersion:1};
   return {session:h.state.chatSession,message:updated,messages:[updated,later]};
  }
  if(name==='ask'&&payload.purpose==='assistant-intent')return {model:'mock',text:JSON.stringify({action:'attachment_analysis',destination:'',clarification:'',urls:[]})};
  if(name==='ask'){
   assert.match(JSON.stringify(payload.messages),/附件原文|AAAA/);
   assert.ok(!JSON.stringify(payload.messages).includes(later.text));
   return {model:'mock',text:'新答复'};
  }
  if(name==='getRecords'||name==='credentialVaultMetadata'||name==='memoryReviewOptions')return [];
  if(name==='saveMessage'){assert.equal(payload.message.role,'assistant');return true;}
  if(name==='getChat')return {session:h.state.chatSession,sessions:[]};
  throw Error(name);
 };
 await h.context.send(null,{id:'old',session:'one',version:0,text:'替换指令'});
 assert.equal(requests.filter(name=>name==='replaceChatMessage').length,1);
 assert.deepEqual(Array.from(h.state.messages,m=>m.id),['old','replacement-reply','later']);
 assert.equal(h.state.messages[0].text,'替换指令');
 assert.equal(h.input.value,'另一条未发送的输入');
});
test('a rejected replacement leaves original messages and pending changes intact',async()=>{
 const h=sending(),original={id:'old',sessionId:'one',role:'user',text:'原文',createdAt:1},reply={id:'reply',role:'assistant'};
 h.state.messages=[original,reply];h.state.changes=[{kind:'update_record',sourceMessageId:'old'}];
 h.context.api=async name=>{if(name==='getChat')return {session:h.state.chatSession,messages:[original,reply]};assert.equal(name,'replaceChatMessage');throw Error('记录已被后续修改');};
 await assert.rejects(h.context.send(null,{id:'old',session:'one',version:0,text:'编辑'}),/后续修改/);
 assert.equal(h.state.messages[0],original);assert.equal(h.state.messages[1],reply);
 assert.equal(h.state.changes.length,1);assert.equal(h.state.busy,false);
});
test('personal disclosures are queued for automatic memory even when the current reply asks for clarification',async()=>{
 const Intent=require('../app/src/main/assets/assistant-intent.js'),original=Intent.run;
 Intent.run=async()=>({action:'clarify',destination:'',clarification:'你是想记录还是聊聊？',urls:[],memorySource:true,model:'synthetic'});
 try{
  const h=sending('clarify'),api=h.context.api;
  h.context.api=async(name,payload)=>{if(name==='queueMessageMemory'){h.requests.push(name);return true;}return api(name,payload);};
  h.input.value='我在实验室认识了一个女生，后来基本没再联系，不过还留着微信。';
  const pending=h.context.send();h.resolve();await pending;
  assert.equal(h.requests.includes('queueMessageMemory'),true);
  assert.equal(h.writes.some(m=>m.role==='assistant'),true);
 }finally{Intent.run=original;}
});
test('memory corrections are executed through the AI chat entry with a selected local candidate',async()=>{
 const Intent=require('../app/src/main/assets/assistant-intent.js'),original=Intent.run;
 Intent.run=async()=>({action:'memory_review',destination:'',clarification:'',urls:[],memorySource:false,memoryReview:{targetType:'event',targetId:'event-1',operation:'correct',value:'见面沟通'},model:'synthetic'});
 try{
  const h=sending(),api=h.context.api;
  h.context.api=async(name,payload)=>{if(name==='memoryReviewOptions'){h.requests.push(name);return [{id:'event-1',type:'event',label:'向老师展示截图',value:'向老师展示截图'}];}if(name==='reviewLifeMemory'){h.requests.push(name);h.reviewPayload=payload;return {ok:true};}return api(name,payload);};
  h.input.value='把向老师展示截图那条事件改成见面沟通';
  const pending=h.context.send();h.resolve();await pending;
  assert.equal(h.reviewPayload.action,'correct');
  assert.equal(h.reviewPayload.targetType,'event');
  assert.equal(h.reviewPayload.targetId,'event-1');
  assert.equal(h.reviewPayload.value,'见面沟通');
  assert.equal(h.writes.at(-1).text,'已按你的说明纠正这条记忆。');
 }finally{Intent.run=original;}
});
test('unsaved pending/failed messages do not enter AI history',()=>{const M=require('../app/src/main/assets/chat-memory');const messages=[{id:'old',role:'assistant',text:'已保存'},{id:'bad',role:'user',text:'尚未保存',delivery:'failed'},{id:'sending',role:'user',text:'仍在保存',delivery:'pending'}];assert.deepEqual(M.context(messages,{},false),[{role:'assistant',content:'已保存'}]);});

test('record-linked card cache changes when its external saved/mount state changes',()=>{
 let saved=false,mountRevision=0;const state={messages:[{id:'cast',role:'assistant',text:'解释',divination:{status:'complete'}},{id:'mount',role:'assistant',text:'已准备',recordUpdate:{status:'pending'}}],records:[],candidates:[],changes:[],chatSession:{id:'card-test'}},sandbox={window:{addEventListener(){},XinyiUI:{confirmation:()=>saved?'已保存到心易':'确认保存'},RecordMountUI:{renderKey:()=>mountRevision,card:m=>m.recordUpdate?'挂载版本'+mountRevision:'',strip:()=>''}},document:{},Meihua:{card:()=>''},ChatMarkdown:{render:s=>s}};vm.runInNewContext(read('chat-ui.js'),sandbox);const ui=sandbox.window.ChatUI;ui.init({state,profile:()=>({}),esc:s=>String(s??'')});let html=ui.page();assert.match(html,/确认保存/);assert.match(html,/挂载版本0/);saved=true;mountRevision++;html=ui.page();assert.match(html,/已保存到心易/);assert.match(html,/挂载版本1/);assert.doesNotMatch(html,/挂载版本0/);
});

test('explicitly pasted credential values stay out of chat persistence, attachments and model calls',async()=>{
 for(const [input,attachment] of [['微信密码：sample-test-value',null],['我的密码是  fake-pass',null],['这是附件',{kind:'text',text:'PIN=123456'}]]){
  const h=sending();
  h.input.value=input;
  h.state.attachment=attachment;
  await h.context.send();
  assert.deepEqual(h.requests,[]);
  assert.equal(h.notices.length,1);
  assert.equal(h.input.value,input);
 }
});
test('a mixed attachment turn sends all images and uploaded files together and releases the uploads',async()=>{
 const h=sending('attachment_analysis');
 h.state.settings.profiles={deepseek:{baseUrl:'https://api.deepseek.com/v1',keyConfigured:true}};
 h.state.attachment=[
  {kind:'image',name:'左图.jpg',data:'data:image/jpeg;base64,AAAA'},
  {kind:'document',name:'报告.pdf',localId:'pdf'},
  {kind:'image',name:'右图.jpg',data:'data:image/jpeg;base64,BBBB'},
  {kind:'document',name:'数据.xlsx',localId:'sheet'},
  {kind:'text',name:'说明.txt',text:'第 3 组是对照组。'}
 ];
 const calls=[];const original=h.context.api;
 h.context.api=async(name,payload)=>{
  calls.push({name,payload});
  if(name==='saveMessage')return {};
  if(name==='storeRecordImage')return {id:payload.name,name:payload.name};
  if(name==='uploadChatDocument')return {fileId:'file-api-'+payload.localId};
  if(name==='releaseChatDocument')return true;
  if(name==='ask'&&payload.purpose==='assistant-attachments')return {text:'对照结果',model:'deepseek-flash'};
  return original(name,payload);
 };
 h.input.value='对照两张图、报告和表格。';
 await h.context.send();
 const posts=calls.filter(call=>call.name==='saveMessage').map(call=>call.payload.message);
 assert.equal(posts[0].text,'对照两张图、报告和表格。');
 assert.deepEqual(Array.from(posts[0].chatImages,image=>image.name),['左图.jpg','右图.jpg']);
 assert.deepEqual(Array.from(posts[0].chatFiles,file=>file.name),['报告.pdf','数据.xlsx','说明.txt']);
 assert.doesNotMatch(JSON.stringify(posts[0]),/file-api-|base64/);
 const requests=calls.filter(call=>call.name==='ask').map(call=>call.payload);
 assert.equal(requests[0].officialAttachments,true);
 assert.equal(requests[0].messages.at(-1).content.filter(part=>part.type==='image_url').length,2);
 assert.equal(requests[1].officialAttachments,true);
 const parts=Array.from(requests[1].messages.at(-1).content);
 assert.deepEqual(parts.filter(part=>part.type!=='text').map(part=>part.file_id||part.image_url.url),[
  'data:image/jpeg;base64,AAAA','file-api-pdf','data:image/jpeg;base64,BBBB','file-api-sheet'
 ]);
 assert.ok(parts.some(part=>part.text?.includes('第 3 组是对照组。')));
 assert.deepEqual(calls.filter(call=>call.name==='releaseChatDocument').map(call=>call.payload.fileId).sort(),['file-api-pdf','file-api-sheet']);
 assert.equal(posts[1].text,'对照结果');
});

test('a photo caption forms a saveable life draft and an explicit finish does not ask again',async()=>{
 const h=sending('records');
 const imageId='a'.repeat(64);
 h.state.records=[];
 h.state.attachment=[{kind:'image',name:'餐桌.jpg',data:'data:image/jpeg;base64,AAAA'}];
 h.input.value='我在这家烧烤店里用餐';
 const api=h.context.api,calls=[],saves=[];
 h.context.save=async(record)=>{saves.push(record);return record;};
 h.context.api=async(name,payload)=>{
  calls.push(name==='ask'?payload.purpose:name);
  if(name==='saveMessage')return true;
  if(name==='storeRecordImage')return {id:imageId,name:payload.name};
  if(name==='lifeCaptureContext')return {located:false};
  if(name==='ask'&&payload.purpose==='assistant-intent')return {text:JSON.stringify({action:'records',destination:'thoughts',memorySource:true,clarification:'',urls:[],plan:{intent:'record',purpose:'record',topic:'',keywords:[],dateStart:'',dateEnd:'',recordTypes:[],recordCollection:'',retrievalMode:'search',needsEvidence:false,allowGeneral:false}})};
  if(name==='ask'&&payload.purpose==='life-capture')return {text:JSON.stringify({title:'去吃烧烤',observations:[{attachment:1,text:'画面里有烤盘和餐桌'}],question:'你是和谁一起用餐的？'})};
  return api(name,payload);
 };
 await h.context.send();
 assert.equal(h.state.candidates.length,1);
 assert.match(h.state.candidates[0].note,/^我在这家烧烤店里用餐\n\n## 附件观察（AI）/);
 assert.equal(h.state.candidates[0].images[0].id,imageId);
 assert.match(h.state.messages.at(-1).text,/你是和谁一起用餐的/);
 assert.ok(!calls.includes('queueMessageMemory'));
 h.input.value='就记这些';
 await h.context.send();
 assert.equal(saves.length,1);
 assert.equal(h.state.candidates.length,0);
 assert.equal(calls.filter(call=>call==='assistant-intent').length,1);
});

test('a file error identifies the file, releases successful uploads and keeps the attachments available',async()=>{
 const h=sending('attachment_analysis');
 h.state.settings.profiles={deepseek:{baseUrl:'https://api.deepseek.com',keyConfigured:true}};
 const selection=[{kind:'document',name:'已读取.pdf',localId:'good'},{kind:'document',name:'读不了.docx',localId:'bad'}];
 h.state.attachment=selection;
 let restored;h.context.ChatUI.restoreAttachmentDraft=(text,items)=>{restored={text,items};};
 const calls=[];const original=h.context.api;
 h.context.api=async(name,payload)=>{
  calls.push({name,payload});
  if(name==='saveMessage'||name==='releaseChatDocument')return true;
  if(name==='uploadChatDocument'){
   if(payload.localId==='bad')throw Error('格式无效');
   return {fileId:'file-api-good'};
  }
  return original(name,payload);
 };
 await h.context.send();
 assert.ok(calls.some(call=>call.name==='releaseChatDocument'&&call.payload.fileId==='file-api-good'));
 assert.ok(!calls.some(call=>call.name==='ask'&&call.payload.purpose==='assistant-attachments'));
 assert.match(h.state.messages.at(-1).text,/读不了\.docx/);
 assert.equal(restored.items.length,2);
 assert.equal(restored.text,'请解释这个测试');
});
test('password lookup provides a vault link without launching it from a model response',async()=>{
 const h=sending('credential_vault');
 h.input.value='我的 QQ 密码是什么？';
 const result=h.context.send();
 h.resolve();
 await result;
 assert.deepEqual(h.requests,['saveMessage','credentialVaultMetadata','memoryReviewOptions','ask','saveMessage','getChat']);
 assert.equal(h.writes[1].credentialVault.id,'qq-personal');
 assert.equal(h.writes[1].credentialVault.label,'QQ');
 assert.equal(h.writes[1].role,'assistant');
 assert.equal(h.state.busy,false);
});

test('wanting to go to Guangzhou East dispatches one map request and saves its card on the same reply',async()=>{
 const h=sending();
 h.input.value='我想去广州东站';
 const original=h.context.api;
 const map={operation:'route_options',destination:'广州东站',city:'广州'};
 const result={operation:'route_options',place:{name:'广州东站',location:'113.324964,23.150588'},
  routes:[{mode:'walking',alternatives:[{distance:'963',geometry:['synthetic-geometry']},{distance:'983'}]},{mode:'bicycling',alternatives:[{distance:'1015'}]},{mode:'driving',alternatives:[{distance:'1570'}]},{mode:'transit',alternatives:[{distance:'1990'}]}]};
 let lookup=0,summaryCalls=0;
 h.context.api=async(name,payload)=>{
  if(name==='ask'&&payload.purpose==='assistant-intent'){
   assert.match(payload.messages[0].content,/我想去广州东站/);
   return {model:'synthetic',text:JSON.stringify({action:'map',destination:'',clarification:'',urls:[],map})};
  }
  if(name==='amapRequest'&&payload.operation==='trip_places')return {city:'广州',query:'广州东站',candidates:[result.place]};
  if(name==='amapRequest'){lookup++;assert.equal(payload.destination,'广州东站');assert.deepEqual(payload.place,result.place);return result;}
  if(name==='ask'&&payload.purpose==='assistant-trip-choice')return {text:'{"id":1}'};
  if(name==='ask'&&payload.purpose==='assistant-map'){
   summaryCalls++;
   return {text:'公交16元，打车13元。'};
  }
  return original(name,payload);
 };
 const turn=h.context.send();
 h.resolve();
 await turn;
 assert.equal(lookup,1);
 assert.equal(summaryCalls,0);
 assert.equal(h.writes.length,2);
 assert.equal(h.writes[1].mapResult,result);
 assert.equal(h.writes[1].text,'前往广州东站的路线');
});

test('an explicit fare question stops after intent routing without a quote or directions request',async()=>{
 const h=sending();
 h.input.value='去体育馆打车多少钱';
 const original=h.context.api,calls=[];
 h.context.api=async(name,payload)=>{
  calls.push(name);
  if(name==='ask'&&payload.purpose==='assistant-intent'){
   return {model:'synthetic',text:JSON.stringify({action:'map',destination:'',clarification:'',urls:[],map:{operation:'fare'}})};
  }
  return original(name,payload);
 };
 const turn=h.context.send();
 h.resolve();
 await turn;
 assert.deepEqual(calls,['saveMessage','credentialVaultMetadata','memoryReviewOptions','ask','saveMessage','getChat']);
 assert.equal(h.writes[1].text,'目前没有接入可核实的公交票价或打车报价。');
});
