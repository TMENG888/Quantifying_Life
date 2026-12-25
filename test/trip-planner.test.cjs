const test=require('node:test'),assert=require('node:assert/strict');
const Trips=require('../app/src/main/assets/trip-planner.js');
const Intent=require('../app/src/main/assets/assistant-intent.js');

const place={name:'广州市海珠区体育发展中心',location:'113.280,23.100',city:'广州市',district:'海珠区',address:'仲恺路628号',approxMeters:500};
const other={name:'海珠体育馆',location:'113.270,23.080',city:'广州市',district:'海珠区',address:'燕子岗路251号',approxMeters:4000};
test('uses current area and real candidate IDs without sending coordinates to the model',async()=>{
 const calls=[];
 const result=await Trips.plan({map:{operation:'route_options',destination:'海珠发展体育中心',modes:['bicycling','taxi']},question:'去海珠发展体育中心，先骑行再打车',api:async(action,p)=>{
  calls.push([action,p]);
  if(action==='ask'){
   const query=JSON.parse(p.messages[1].content);
   assert.deepEqual(query.localArea,{city:'广州市',district:'海珠区'});
   assert.equal(query.choices[1].approxMeters,500);
   assert.doesNotMatch(p.messages[1].content,/113\.280|113\.270/);
   return {text:'{"id":2}'};
  }
  if(p.operation==='trip_places')return {query:p.destination,city:'广州市',area:{city:'广州市',district:'海珠区'},candidates:[other,place]};
  assert.deepEqual(p.place,place);
  assert.deepEqual(p.modes,['bicycling','taxi']);
  return {operation:'route_options',place,routes:[{mode:'mixed',alternatives:[{duration:'700'}]}],preferredMode:'mixed'};
 }});
 assert.equal(result.request.city,'广州市');
 assert.equal(result.preferredMode,'mixed');
 assert.equal(calls.length,3);
});
test('an exact venue skips the model selector; unresolved candidates can stay as two concrete choices',async()=>{
 const exact=await Trips.selectPlace(()=>{throw Error('must not require another model call');},{query:'海珠体育馆',candidates:[other,place]},'去海珠体育馆');
 assert.equal(exact,other);
 const lookup={query:'体育馆',candidates:[other,place,{...place,name:'停车场'}]};
 assert.equal(await Trips.selectPlace(async()=>({text:'{"id":0,"shortlist":[2,1,99]}' }),lookup,'体育馆'),null);
 assert.deepEqual(lookup.candidates,[place,other]);
});
test('city-only correction inherits the existing destination and origin in the current conversation',()=>{
 const prior={id:'route',role:'assistant',sessionId:'current',mapResult:{operation:'route_options',needsDestination:true,request:{destination:'海珠体育馆',origin:'万寿路',city:''}}};
 const output={action:'map',destination:'',clarification:'',urls:[],map:{operation:'route_options',city:'广州',continueTrip:true}};
 const options={text:'广州的',sessionId:'current',messages:[prior]};
 assert.equal(Intent.context(options).trip.destination,'海珠体育馆');
 assert.deepEqual(Intent.validate(structuredClone(output),options).map,{...output.map,destination:'海珠体育馆',origin:'万寿路'});
 assert.throws(()=>Intent.validate(structuredClone(output),{...options,sessionId:'different'}),/没有可延续/);
});
test('an origin follow-up keeps the selected address and a different city triggers a fresh lookup',async()=>{
 const message={role:'assistant',sessionId:'current',mapResult:{operation:'route_options',place,needsOrigin:true,
  request:{destination:'海珠发展体育中心',city:'广州市',modes:['bicycling','taxi']}}};
 const input={action:'map',destination:'',clarification:'',urls:[],map:{operation:'route_options',origin:'广州东站',continueTrip:true}};
 const options={text:'从广州东站出发',sessionId:'current',messages:[message]};
 const decision=Intent.validate(structuredClone(input),options);
 assert.deepEqual(decision.tripPlace,place);
 assert.deepEqual(decision.map.modes,['bicycling','taxi']);
 await Trips.plan({map:decision.map,place:decision.tripPlace,question:options.text,api:async(action,request)=>{
  assert.equal(action,'amapRequest');
  assert.equal(request.operation,'route_options');
  assert.equal(request.origin,'广州东站');
  assert.deepEqual(request.place,place);
  return {place,routes:[]};
 }});
 assert.equal(Intent.validate({...input,map:{...input.map,city:'佛山'}},options).tripPlace,undefined);
});
test('mixed recommendation can select only a real evaluated plan',async()=>{
 const result={preferredMode:'mixed',routes:[{mode:'mixed',alternatives:[{transfer:'车站',duration:'700',geometry:['hidden-geometry']},{transfer:'停车场',duration:'815'}]}]};
 await Trips.recommend(async(action,p)=>{
  assert.doesNotMatch(p.messages[1].content,/hidden-geometry/);
  return {text:'{"id":2}'};
 },result,'偏好停车场换乘');
 assert.equal(result.routes[0].preferredVariant,1);
});
