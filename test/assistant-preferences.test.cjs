const {test}=require('node:test');
const assert=require('node:assert/strict');
const Preferences=require('../app/src/main/assets/assistant-preferences.js');
const Intent=require('../app/src/main/assets/assistant-intent.js');
const Trips=require('../app/src/main/assets/trip-planner.js');

test('only active open-topic entries relevant to the task enter the model context',()=>{
 const items=[
  {state:'active',topic:'周末作息',value:'上午读书',scope:'休息日',evidence:[{quote:'原聊天'}]},
  {state:'candidate',topic:'出行',value:'喜欢骑行',scope:'短途出行'},
  {state:'active',topic:'饮食',value:'午餐偏清淡',scope:''}
 ];
 assert.deepEqual(Preferences.select(items,['出行']),[]);
 assert.deepEqual(Preferences.select(items,['作息']),[{topic:'周末作息',value:'上午读书',scope:'休息日'}]);
 assert.deepEqual(Preferences.select(items,['午餐']),[{topic:'饮食',value:'午餐偏清淡',scope:''}]);
});

test('assistant suggestions are sourced only to the current user message',()=>{
 const response={action:'preferences',destination:'',clarification:'',urls:[],
  preferenceObservation:{topic:'出行',value:'喜欢骑行',scope:'短途出行',quote:'短途喜欢骑行',explicit:true}};
 assert.equal(Intent.validate(structuredClone(response),{text:'记住，我短途喜欢骑行'}).preferenceObservation.quote,'短途喜欢骑行');
 const prior=[{role:'user',text:'短途喜欢骑行'}];
 assert.equal(Intent.validate(structuredClone(response),{text:'你能记什么',messages:prior}).preferenceObservation,undefined);
 assert.equal(Intent.validate(structuredClone(response),{text:'看附件',attachment:{text:'短途喜欢骑行'}}).preferenceObservation,undefined);
});

test('a current travel mode takes priority and confirmed preferences apply to other trips',async()=>{
 const preferences=[{topic:'出行',value:'喜欢骑行',scope:'短途出行'}];
 const routes=[{mode:'metro',alternatives:[{duration:400,distance:2000}]},{mode:'bicycling',alternatives:[{duration:300,distance:1800}]}];
 const requests=[];
 const api=async(name,payload)=>{
  requests.push({name,payload});
  if(name==='amapRequest')return {routes,preferredMode:payload.mode};
  assert.deepEqual(JSON.parse(payload.messages[1].content).preferences,preferences);
  return {text:'{"id":2}'};
 };
 const args={api,preferences,question:'我想去体育馆',place:{name:'体育馆'},map:{operation:'route_options',destination:'体育馆'}};
 assert.equal((await Trips.plan(args)).preferredMode,'bicycling');
 requests.length=0;
 assert.equal((await Trips.plan({...args,map:{...args.map,mode:'metro'}})).preferredMode,'metro');
 assert.deepEqual(requests.map(request=>request.name),['amapRequest']);
});
