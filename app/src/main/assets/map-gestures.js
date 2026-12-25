(function(root){
  'use strict';
  const clamp=(z,maxZoom)=>Math.max(2,Math.min(maxZoom,z));
  // Coordinates are local CSS pixels, not physical screen pixels.
  function zoomAt(view,z,anchor,width,height,maxZoom=18){
    z=clamp(z,maxZoom);const factor=2**(z-view.z),dx=anchor.x-width/2,dy=anchor.y-height/2;
    return {z,x:(view.x+dx)*factor-dx,y:(view.y+dy)*factor-dy};
  }
  class Gesture {
    constructor(maxZoom=18){this.points=new Map();this.base=null;this.suppressTap=false;this.maxZoom=maxZoom;}
    get active(){return this.points.size>0;}
    reset(view){
      const p=[...this.points.values()];if(!p.length){this.base=null;return;}
      this.base={view:{...view},mid:p.length>1?{x:(p[0].x+p[1].x)/2,y:(p[0].y+p[1].y)/2}:{...p[0]},distance:p.length>1?Math.max(1,Math.hypot(p[0].x-p[1].x,p[0].y-p[1].y)):0};
    }
    down(id,p,view){if(this.points.size>=2)return false;if(!this.active)this.suppressTap=false;this.points.set(id,{...p});if(this.points.size>1)this.suppressTap=true;this.reset(view);return true;}
    move(id,p,width,height){
      if(!this.points.has(id)||!this.base)return null;this.points.set(id,{...p});
      const points=[...this.points.values()],b=this.base;
      if(points.length===1){const dx=p.x-b.mid.x,dy=p.y-b.mid.y;if(Math.hypot(dx,dy)>5)this.suppressTap=true;return {...b.view,x:b.view.x-dx,y:b.view.y-dy};}
      const mid={x:(points[0].x+points[1].x)/2,y:(points[0].y+points[1].y)/2},distance=Math.max(1,Math.hypot(points[0].x-points[1].x,points[0].y-points[1].y));
      const view=zoomAt(b.view,b.view.z+Math.log2(distance/b.distance),b.mid,width,height,this.maxZoom);
      return {...view,x:view.x+b.mid.x-mid.x,y:view.y+b.mid.y-mid.y};
    }
    up(id,view,cancel=false){
      if(!this.points.has(id))return false;
      const tap=!cancel&&!this.suppressTap&&this.points.size===1;
      this.points.delete(id);if(cancel)this.suppressTap=true;this.reset(view);return tap;
    }
  }
  function bindImage(frame,image){
    const maxZoom=4,gesture=new Gesture(maxZoom);
    let view={x:0,y:0,z:2};
    const size=()=>({width:frame.clientWidth,height:frame.clientHeight});
    const point=event=>{const bounds=frame.getBoundingClientRect();return {x:event.clientX-bounds.left,y:event.clientY-bounds.top};};
    const render=next=>{
      const scale=2**(next.z-2),{width,height}=size();
      const limitX=width*(scale-1)/2,limitY=height*(scale-1)/2;
      view={z:next.z,x:Math.max(-limitX,Math.min(limitX,next.x)),y:Math.max(-limitY,Math.min(limitY,next.y))};
      image.style.transform=`translate(${-view.x}px,${-view.y}px) scale(${scale})`;
    };
    frame.addEventListener('pointerdown',event=>{
      if(event.button>0||!gesture.down(event.pointerId,point(event),view))return;
      frame.setPointerCapture?.(event.pointerId);
    });
    frame.addEventListener('pointermove',event=>{
      const {width,height}=size(),next=gesture.move(event.pointerId,point(event),width,height);
      if(next)render(next);
    });
    frame.addEventListener('pointerup',event=>gesture.up(event.pointerId,view));
    for(const type of ['pointercancel','lostpointercapture'])frame.addEventListener(type,event=>gesture.up(event.pointerId,view,true));
    frame.dataset.mapInteractive='true';
    return {
      suppressClick:event=>event?.detail>0&&gesture.suppressTap,
      zoom:delta=>{
        const {width,height}=size();
        render(zoomAt(view,view.z+delta,{x:width/2,y:height/2},width,height,maxZoom));
      }
    };
  }
  const api={Gesture,zoomAt,bindImage};if(typeof module==='object'&&module.exports)module.exports=api;else root.LifeMapGestures=api;
})(typeof window!=='undefined'?window:globalThis);
