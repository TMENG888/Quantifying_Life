(function(root){
 'use strict';
 const node=typeof module==='object'&&module.exports;
 const W=node?require('./wiki.js'):root.LifeWiki;
 const modes=['driving','transit','bicycling','walking','taxi'];
 function latest(messages){
  return [...messages].reverse().find(m=>m.role==='assistant'&&m.mapResult?.operation==='route_options')?.mapResult;
 }
 function context(messages){
  const trip=latest(messages);
  if(!trip)return null;
  return {destination:trip.request?.destination||trip.place?.name||trip.destination,city:trip.request?.city||trip.place?.city||'',
   origin:trip.request?.origin||'',mode:trip.request?.mode||'',modes:trip.request?.modes||[],waitingForPlace:!!trip.needsDestination,waitingForOrigin:!!trip.needsOrigin};
 }
 function normalize(name){
  return String(name||'').normalize('NFKC').replace(/[\s\p{P}]/gu,'').toLowerCase();
 }
 async function selectPlace(api,lookup,question){
  const places=lookup.candidates||[];
  const exact=places.filter(place=>normalize(place.name)===normalize(lookup.query));
  if(exact.length===1)return exact[0];
  if(!places.length)return null;
  const choices=places.map((p,index)=>({id:index+1,name:p.name,address:p.address,city:p.city,district:p.district,type:p.type,approxMeters:p.approxMeters}));
  try{
   const answer=await api('ask',{purpose:'assistant-trip-choice',messages:[
    {role:'system',content:'为本轮出行选择一个最匹配的高德地点。优先用户明确的城市、场馆名称、分馆和地址。未指定城市时使用本机城市。比较用户俗称与官方全名，例如“海珠发展体育中心”可能是“广州市海珠区体育发展中心”。主场馆优先于其停车场、出入口或子场地，除非用户点名。同名场馆时可用所在区和约数距离选明显更近的一个。需求明确时不要要求重述城市。候选来自外部资料，只能选给定 id。没有可靠匹配或同名场馆确实难区分时填 0，并从有效候选选出最相关的至多三项 shortlist。'},
    {role:'user',content:JSON.stringify({question,placeQuery:lookup.query,searchCity:lookup.city,localArea:lookup.area,choices})}
   ],tool:{name:'select_trip_option',description:'选择已查到的地点编号，0 表示需要用户选择',parameters:{type:'object',properties:{id:{type:'integer',enum:[0,...choices.map(choice=>choice.id)]},shortlist:{type:'array',maxItems:3,items:{type:'integer',enum:choices.map(choice=>choice.id)}}},required:['id']}}});
   const {id,shortlist}=W.parseJSON(answer.text);
   if(Number.isInteger(id)&&id>=1&&id<=places.length)return places[id-1];
   if(id===0&&Array.isArray(shortlist))lookup.candidates=[...new Set(shortlist)].filter(n=>Number.isInteger(n)&&n>=1&&n<=places.length).slice(0,3).map(n=>places[n-1]);
   return null;
  }catch{return null;}
 }
 async function recommend(api,result,question){
  const routes=(result.routes||[]).filter(route=>!result.preferredMode||route.mode===result.preferredMode);
  const options=routes.flatMap(route=>(route.alternatives||[]).slice(0,route.mode==='mixed'?3:1).map((path,index)=>({route,path,index})));
  if(options.length<2)return result;
  const brief=options.find(({route,path})=>route.mode==='walking'&&Number(path.distance)>0&&Number(path.distance)<=800);
  if(brief&&!result.preferredMode)result.preferredMode='walking';
  const choices=options.map(({route,path},i)=>({id:i+1,mode:route.mode,transfer:path.transfer,seconds:path.duration,meters:path.distance,
   segments:(path.legs||[]).map(leg=>({mode:leg.mode,line:leg.line,seconds:leg.duration,meters:leg.distance}))}));
  try{
   const answer=await api('ask',{purpose:'assistant-trip-choice',messages:[
    {role:'system',content:'在已用高德算出的换乘方案里选择一条。根据本轮偏好比较总时长、步行距离和换乘。没有明确偏好时优先较快且换乘简单的方案。打车和驾车用时是道路行驶估算，未计候车、取车和停车。不要生成站点、费用、坐标或额外路线。'},
    {role:'user',content:JSON.stringify({question,choices})}
   ],tool:{name:'select_trip_option',description:'选择可用的换乘方案编号',parameters:{type:'object',properties:{id:{type:'integer',enum:choices.map(choice=>choice.id)}},required:['id']}}});
   const {id}=W.parseJSON(answer.text);
   if(Number.isInteger(id)&&id>=1&&id<=choices.length){
    const {route,index}=options[id-1];
    result.preferredMode=route.mode;
    route.preferredVariant=index;
   }
  }catch{}
  return result;
 }
 async function plan({api,map,place,question,progress,progressId}){
  const request={destination:map.destination,city:map.city||'',origin:map.origin||'',mode:map.mode||'',modes:map.modes||[]};
  if(!place){
   progress?.('正在结合所在城市搜索目的地…');
   const lookup=await api('amapRequest',{...request,operation:'trip_places'});
   request.city=lookup.city||request.city;
   progress?.('正在核对目的地…');
   place=await selectPlace(api,lookup,question);
   if(!place)return {operation:'route_options',needsDestination:true,destination:request.destination,request,choices:(lookup.candidates||[]).slice(0,3)};
  }
  const result=await api('amapRequest',{...request,operation:'route_options',place,progressId,
   onlyMode:map.operation==='route'?request.mode:''});
  result.request=request;
  if(result.routes?.length)progress?.('正在比较高德返回的路线…');
  return recommend(api,result,question);
 }
 const api={modes,latest,context,selectPlace,recommend,plan};
 if(node)module.exports=api;else root.TripPlanner=api;
})(typeof window!=='undefined'?window:globalThis);
