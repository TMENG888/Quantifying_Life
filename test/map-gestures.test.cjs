const test=require('node:test'),assert=require('node:assert/strict'),{Gesture,zoomAt,bindImage}=require('../app/src/main/assets/map-gestures.js'),M=require('../app/src/main/assets/map-tiles.js');
const view={z:12,x:100000,y:200000},near=(a,b)=>assert.ok(Math.abs(a-b)<1e-7,`${a} != ${b}`);
test('photo-only camera bounds center on EXIF coordinates without creating route points',()=>{const T=require('../app/src/main/assets/tracks.js'),photo={lat:31.23,lon:121.47},v=T.fitLocations([photo],375,320),p=T.project(photo,v.z);near(v.x,p.x);near(v.y,p.y);assert.equal(T.valid(photo),false);assert.equal(T.summary([photo]).meters,0);assert.equal(T.segments([photo]).length,0);});
test('pinch doubles zoom around finger midpoint, not viewport center',()=>{const g=new Gesture();g.down(1,{x:80,y:100},view);g.down(2,{x:180,y:100},view);g.move(1,{x:30,y:100},300,400);const v=g.move(2,{x:230,y:100},300,400);near(v.z,13);near((v.x+130-150)/2**v.z,(view.x+130-150)/2**view.z);near((v.y+100-200)/2**v.z,(view.y+100-200)/2**view.z);});
test('two fingers translate map while retaining scale',()=>{const g=new Gesture();g.down(1,{x:50,y:100},view);g.down(2,{x:150,y:100},view);g.move(1,{x:70,y:130},300,400);const v=g.move(2,{x:170,y:130},300,400);near(v.z,12);near(v.x,view.x-20);near(v.y,view.y-30);});
test('remaining finger smoothly pans after pinch without false point click',()=>{const g=new Gesture();g.down(1,{x:50,y:100},view);g.down(2,{x:150,y:100},view);const v=g.move(2,{x:250,y:100},300,400);assert.equal(g.up(2,v),false);const next=g.move(1,{x:60,y:105},300,400);near(next.x,v.x-10);near(next.y,v.y-5);assert.equal(g.up(1,next),false);assert.equal(g.active,false);});
test('tap survives; pan/cancel do not select points; next gesture recovers',()=>{const g=new Gesture();g.down(1,{x:50,y:50},view);assert.equal(g.up(1,view),true);g.down(1,{x:50,y:50},view);g.move(1,{x:80,y:50},300,400);assert.equal(g.up(1,view),false);g.down(2,{x:50,y:50},view);assert.equal(g.up(2,view,true),false);g.down(3,{x:50,y:50},view);assert.equal(g.up(3,view),true);});
test('chat map image pinches in and out without triggering the open action',()=>{
 const listeners={},captured=[],image={style:{}};
 const frame={dataset:{},clientWidth:320,clientHeight:200,getBoundingClientRect:()=>({left:0,top:0}),
  addEventListener:(type,fn)=>{listeners[type]=fn;},setPointerCapture:id=>captured.push(id)};
 const map=bindImage(frame,image);
 const emit=(type,id,x)=>listeners['pointer'+type]({pointerId:id,clientX:x,clientY:100,button:0});
 emit('down',1,110);emit('down',2,210);emit('move',1,60);emit('move',2,260);
 assert.match(image.style.transform,/scale\(2\)$/);
 emit('move',1,110);emit('move',2,210);assert.match(image.style.transform,/scale\(1\)$/);
 emit('up',2,210);emit('up',1,110);
 assert.equal(map.suppressClick({detail:1}),true);assert.equal(map.suppressClick({detail:0}),false);
 emit('down',3,160);emit('up',3,160);assert.equal(map.suppressClick({detail:1}),false);
 map.zoom(8);assert.match(image.style.transform,/scale\(4\)$/);
 assert.deepEqual(captured,[1,2,3]);assert.equal(frame.dataset.mapInteractive,'true');
});
test('min/max zoom bounded and clamp keeps anchor stable',()=>{for(const z of [-100,100]){const v=zoomAt(view,z,{x:40,y:50},300,400);assert.equal(v.z,z<0?2:18);near((v.x-110)/2**v.z,(view.x-110)/2**view.z);}});
test('fractional view renders integer tile requests at scaled destination size',()=>{for(const z of [2,7.25,12.7,17.99,18]){const v=zoomAt(view,z,{x:150,y:200},300,400),tiles=M.visible(v,300,400);assert.ok(tiles.length>0);for(const t of tiles){assert.equal(t.z,Math.floor(z));near(t.size,256*2**(z-Math.floor(z)));assert.ok(Number.isInteger(t.x)&&Number.isInteger(t.y));}}});
