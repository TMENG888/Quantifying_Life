(function(root){
 'use strict';
 const node=typeof module==='object'&&module.exports;
 const tracks=node?require('./tracks.js'):root.LifeTracks;
 const {Gesture}=node?require('./map-gestures.js'):root.LifeMapGestures;
 const maxZoom=17;

 function coordinate(value){
  if(typeof value!=='string'||!/^[-\d.]+,[-\d.]+$/.test(value))return null;
  const [lon,lat]=value.split(',').map(Number);
  return Math.abs(lon)<=180&&Math.abs(lat)<=90?{lon,lat}:null;
 }
 function initialView(destination,geometry,width,height){
  const points=geometry.flatMap(line=>line.split(';').map(coordinate));
  points.push(coordinate(destination));
  return tracks.fitLocations(points,width,height);
 }
 function snapshot(view,width,height){
  const z=Math.round(view.z),factor=2**(z-view.z),x=view.x*factor,y=view.y*factor,world=256*2**z;
  const lon=x/world*360-180,lat=Math.atan(Math.sinh(Math.PI*(1-2*y/world)))*180/Math.PI;
  const size=value=>Math.max(64,Math.min(1024,Math.round(value*factor)));
  const w=size(width),h=size(height);
  // AMap's static image uses 512 logical pixels per world tile at the same level.
  const request={center:lon.toFixed(6)+','+lat.toFixed(6),zoom:z-1,width:w,height:h,scale:Math.max(w,h)<=512?2:1};
  return {request,key:JSON.stringify(request),x,y,z,w,h};
 }
 function placement(view,image){
  const factor=2**(view.z-image.z);
  return {left:image.x*factor-view.x,top:image.y*factor-view.y,scale:factor};
 }

 function mount(frame,image,status,destination,geometry,fetch){
  const gesture=new Gesture(maxZoom);
  let view,drawn,loading=false,failed,timer=0;
  const visible=()=>frame.isConnected&&!frame.closest('[hidden]')&&frame.clientWidth>0&&frame.clientHeight>0;
  const desired=()=>snapshot(view,frame.clientWidth,frame.clientHeight);
  const point=event=>{const bounds=frame.getBoundingClientRect();return {x:event.clientX-bounds.left,y:event.clientY-bounds.top};};
  function paint(){
   if(!drawn)return;
   const {left,top,scale}=placement(view,drawn);
   image.style.transform=`translate(calc(-50% + ${left}px), calc(-50% + ${top}px)) scale(${scale})`;
  }
  function schedule(){clearTimeout(timer);timer=setTimeout(refresh,125);}
  async function refresh(){
   if(loading||!visible())return;
   view??=initialView(destination,geometry,frame.clientWidth,frame.clientHeight);
   const next=desired();
   if(next.key===drawn?.key){status.hidden=true;return;}
   if(next.key===failed)return;
   loading=true;
   status.hidden=!!drawn;
   status.textContent='加载地图…';
   status.disabled=true;
   try{
    const data=await fetch(next.request);
    if(!visible()||desired().key!==next.key)return;
    drawn=next;
    image.style.width=next.w+'px';image.style.height=next.h+'px';
    image.src=data;image.hidden=false;status.hidden=true;
    frame.dataset.mapInteractive='true';
    frame.dataset.mapZoom=String(next.request.zoom);
    paint();
   }catch{
    if(!visible()||desired().key!==next.key)return;
    failed=next.key;
    status.textContent=drawn?'加载细节失败，点按重试':'地图加载失败，点按重试';
    status.disabled=false;status.hidden=false;
   }finally{
    loading=false;
    if(visible()&&desired().key!==next.key)schedule();
   }
  }
  frame.addEventListener('pointerdown',event=>{
   if(!drawn||event.button!==0||event.target.closest('button')||!gesture.down(event.pointerId,point(event),view))return;
   frame.setPointerCapture?.(event.pointerId);
  });
  frame.addEventListener('pointermove',event=>{
   const next=gesture.move(event.pointerId,point(event),frame.clientWidth,frame.clientHeight);
   if(!next)return;
   const world=256*2**next.z;
   view={z:next.z,x:Math.max(0,Math.min(world,next.x)),y:Math.max(0,Math.min(world,next.y))};
   paint();schedule();
  });
  frame.addEventListener('pointerup',event=>{
   if(!gesture.points.has(event.pointerId))return;
   gesture.up(event.pointerId,view);
   if(!gesture.active){clearTimeout(timer);refresh();}
  });
  for(const type of ['pointercancel','lostpointercapture'])frame.addEventListener(type,event=>gesture.up(event.pointerId,view,true));
  status.onclick=()=>{failed=null;refresh();};
  return {show:refresh};
 }
 const api={initialView,snapshot,placement,mount};
 if(node)module.exports=api;else root.ChatMapViewport=api;
})(typeof window!=='undefined'?window:globalThis);
