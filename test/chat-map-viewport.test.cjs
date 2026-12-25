const {test}=require('node:test');
const assert=require('node:assert/strict');
const {initialView,snapshot,placement,mount}=require('../app/src/main/assets/chat-map-viewport.js');
const destination='113.324964,23.150588';
const route=['113.290000,23.120000;113.314000,23.134000;'+destination];

test('initial fit uses the complete route and maps viewport dimensions to a high resolution request',()=>{
 const fitted=initialView(destination,route,320,200);
 const centered=initialView(destination,[],320,200);
 assert.ok(fitted.z<centered.z);
 assert.deepEqual(snapshot(centered,320,200).request,{center:destination,zoom:15,width:320,height:200,scale:2});
 assert.deepEqual(placement(fitted,snapshot(fitted,320,200)),{left:0,top:0,scale:1});
 assert.equal(snapshot(centered,780,300).request.scale,1);
});

test('pinch retains the earlier picture while requesting a new zoom level, then pan requests a new center',async()=>{
 const listeners={},requests=[],pending=[];
 const image={style:{},hidden:true},status={};
 const frame={dataset:{},isConnected:true,clientWidth:320,clientHeight:200,closest:()=>null,
  getBoundingClientRect:()=>({left:0,top:0}),addEventListener:(name,fn)=>listeners[name]=fn};
 const map=mount(frame,image,status,destination,route,request=>{
  requests.push(request);
  return new Promise(resolve=>pending.push(resolve));
 });
 const complete=async data=>{pending.shift()(data);await Promise.resolve();};
 const emit=(event,pointerId,clientX)=>listeners['pointer'+event]({pointerId,clientX,clientY:100,button:0,target:{closest:()=>null}});
 map.show();await complete('preview');
 assert.equal(image.src,'preview');
 emit('down',1,110);emit('down',2,210);emit('move',1,60);emit('move',2,260);
 assert.match(image.style.transform,/scale\(2\)$/);
 emit('up',2,260);emit('up',1,60);
 assert.equal(requests.length,2);
 assert.equal(requests[1].zoom,requests[0].zoom+1);
 assert.equal(image.src,'preview');
 await complete('detail');
 assert.equal(image.src,'detail');
 assert.match(image.style.transform,/scale\(1\)$/);
 emit('down',1,100);emit('move',1,175);emit('up',1,175);
 assert.equal(requests[2].zoom,requests[1].zoom);
 assert.notEqual(requests[2].center,requests[1].center);
 await complete('panned');
 assert.equal(image.src,'panned');
});
