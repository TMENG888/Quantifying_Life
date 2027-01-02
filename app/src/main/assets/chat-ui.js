(function(root){
 'use strict';let e,tail=true,scroll=0,draft='',sessionId='',viewportHeight=0,searchRevision=0,inputFocus=false,cursorStart=0,cursorEnd=0,pendingBox=null,composerObserver=null,renderRevision=0,followUpPending=false,followUpDraft=null,historyDrawer=null;
 const $=id=>document.getElementById(id);
 let inputMeasure=null,measureCache=null,layoutFrame=0,layoutNative=false,expanded=false;
 const messageCache=new Map();let cacheSession='',extrasHTML='',citationPosition=null;
 const historyBatch=60;let historySession='',historyFirst=null,historyAnchor=null;
 const transcript=()=>[...e.state.messages,...(e.state.chatTail||[])];
 function visibleMessages(){const all=transcript(),key=e.state.chatSession?.id||'';let start=historySession===key&&historyFirst?all.findIndex(m=>m.id===historyFirst):-1;if(start<0)start=Math.max(0,all.length-historyBatch);historySession=key;historyFirst=all[start]?.id||null;return all.slice(start);}
 function hasEarlier(){return !!historyFirst&&e.state.messages[0]?.id!==historyFirst;}
 function syncOlder(){const b=$('chat-older');if(b){b.hidden=!hasEarlier();b.onclick=older;}}
 function older(){const box=$('chat-scroll');if(!box||box===pendingBox||!hasEarlier())return;const all=transcript(),first=$('chat-messages').firstElementChild,anchor=first?{node:first,top:first.getBoundingClientRect().top}:null,start=all.findIndex(m=>m.id===historyFirst);historyFirst=all[Math.max(0,start-historyBatch)]?.id||null;refresh(anchor);}
 // Clearing a multiline/composing input changes the caret and composer after
 // send() has already rendered. Sync native bounds after that layout, without
 // blurring/restarting the IME or replacing the textarea. Coalesce observers.
 function settleLayout(){viewport();}
 function viewport(event){
  layoutNative=layoutNative||event?.type!=='lifeviewportchange';
  if(layoutFrame)return;
  if(!root.requestAnimationFrame){const native=layoutNative;layoutNative=false;flushViewport({type:native?'scheduled':'lifeviewportchange'});return;}
  layoutFrame=root.requestAnimationFrame(()=>{layoutFrame=0;const native=layoutNative;layoutNative=false;flushViewport({type:native?'scheduled':'lifeviewportchange'});});
 }
 const attachmentItems=value=>Array.isArray(value)?value:value?[value]:[];
 function attachmentPreviewHTML(value,loading=false){
  const items=attachmentItems(value);
  if(!items.length&&!loading)return '';
  const previews=items.map((item,index)=>{
   const image=item.kind==='image',name=item.name||('附件 '+(index+1));
   const content=image?`<img src="${e.esc(item.data)}" alt="待发送图片 ${index+1}">`:`<span title="${e.esc(name)}">${e.esc(name)}</span>`;
   const removeLabel=image?'移除图片 '+(index+1):'移除 '+name;
   return `<div class="attachment ${image?'attachment-image':'attachment-file'}">${content}<button type="button" data-action="remove-attachment" data-attachment-index="${index}" aria-label="${e.esc(removeLabel)}" title="移除附件" data-glyph="close"><span class="action-caption">×</span></button></div>`;
  }).join('');
  return `<div class="chat-attachments" aria-label="待发送附件">${previews}${loading?'<span class="chat-attachment-loading" role="status">正在读取附件…</span>':''}</div>`;
 }

 const paths={expand:'M14 4h6v6M20 4l-6 6M10 20H4v-6M4 20l6-6',collapse:'M20 10h-6V4M14 10l6-6M4 14h6v6M10 14l-6 6',menu:'M4 7h16M4 16h10',new:'M12 8v8M8 12h8M21 12a9 9 0 1 1-9-9',more:'M5 12h.01M12 12h.01M19 12h.01',plus:'M12 5v14M5 12h14',send:'M12 19V5M5 12l7-7 7 7',close:'M6 6l12 12M18 6L6 18',search:'M21 21l-5-5M18 10a8 8 0 1 1-16 0 8 8 0 0 1 16 0',trash:'M3 6h18M9 6V3h6v3M6 6l1 15h10l1-15M10 10v7M14 10v7',down:'M12 5v14M5 12l7 7 7-7',model:'M4 7h16M4 17h16M8 4v6M16 14v6'};
 paths.navigation='M3 11l18-8-8 18-2-8-8-2Z';
 const icon=name=>`<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="${paths[name]}"></path></svg>`;
 const button=(name,action,label,disabled=false)=>`<button class="chat-icon" data-action="${action}" aria-label="${label}" ${disabled?'disabled':''}>${icon(name)}</button>`;
 function greeting(hour=new Date().getHours()){return hour<6?'夜深了':hour<12?'早上好':hour<18?'下午好':'晚上好';}
 function groupLabel(time,now=Date.now()){const day=t=>new Date(new Date(t).getFullYear(),new Date(t).getMonth(),new Date(t).getDate()).getTime(),days=Math.round((day(now)-day(time))/86400000);return days<=0?'今天':days===1?'昨天':days<7?'7 天内':days<30?'30 天内':'更早';}
 function remember(){if(!$('chat-input')||sessionId!==e.state.chatSession?.id)return;draft=$('chat-input').value;inputFocus=document.activeElement===$('chat-input');cursorStart=$('chat-input').selectionStart;cursorEnd=$('chat-input').selectionEnd;const box=$('chat-scroll');if(box===pendingBox)return;scroll=box.scrollTop;tail=box.scrollHeight-box.clientHeight-scroll<90;}
 function followUps(values){return [...new Set((Array.isArray(values)?values:[]).filter(v=>typeof v==='string').map(v=>v.trim().replace(/\s+/g,' ')).filter(v=>v.length>=4&&v.length<=64))].slice(0,3);}
 function timeLabel(value){const date=new Date(Number(value));return Number(value)>0&&Number.isFinite(date.getTime())?{iso:date.toISOString(),text:date.toLocaleTimeString('zh-CN',{hour:'2-digit',minute:'2-digit',hour12:false})}:null;}
 function cachedMessage(m){
  const key=e.state.chatSession?.id||'';if(cacheSession!==key){messageCache.clear();cacheSession=key;}
  const sig=[m.role,m.text,m.createdAt,m.delivery,m.deliveryError,m.divination?root.XinyiUI?.confirmation(m):'',m.recordUpdate?root.RecordMountUI?.renderKey?.(m):'',JSON.stringify([m.chatImage,m.chatImages,m.chatFiles,m.divination,m.recordUpdate,m.recordUpdateError,m.linkDiagnostics,m.citations,m.knowledgeCitations,m.workStatistics,m.financeAgent,m.credentialVault,m.mapResult,m.mapProgress]),(m.citations||[]).map(id=>e.state.records.find(r=>r.id===id)?.title||'').join('\n')],old=messageCache.get(m.id);
  if(old&&sig.every((x,i)=>x===old.sig[i]))return old;
  const next={sig,html:messageHTML(m)};messageCache.set(m.id,next);return next;
 }
 function reconcileMessages(container){
  const nodes=new Map([...container.children].map(n=>[n.dataset.messageId,n])),keep=new Set();let cursor=container.firstElementChild,changed=false;
  for(const m of visibleMessages()){keep.add(m.id);const cached=cachedMessage(m);let node=nodes.get(m.id);
   if(!node||node.__chatHTML!==cached.html){if(node&&!node.__chatHTML&&node.outerHTML===cached.html)node.__chatHTML=cached.html;else{const template=document.createElement('template');template.innerHTML=cached.html;const next=template.content.firstElementChild;next.__chatHTML=cached.html;if(node){if(cursor===node)cursor=next;node.replaceWith(next);}node=next;changed=true;}}
   if(node!==cursor){container.insertBefore(node,cursor);changed=true;}cursor=node.nextElementSibling;
  }
  for(const [id,node] of nodes)if(!keep.has(id)){node.remove();changed=true;}
  for(const id of messageCache.keys())if(!keep.has(id))messageCache.delete(id);return changed;
 }
 const mapModes=[['driving','驾车'],['transit','公交'],['metro','地铁'],['bicycling','骑行'],['walking','步行']];
 const modeLabel=mode=>mapModes.find(([key])=>key===mode)?.[1]||'接驳';
 function mapPlaceHTML(place,index){
  const name=place.name||place.formattedAddress||'地点',address=place.address||place.level||'';
  return '<div class="chat-map-place"><div><strong>'+e.esc(name)+'</strong><span>'+e.esc(address)+'</span></div>'
   +(place.location?'<button type="button" class="secondary" data-map-select-place="'+index+'">规划路线</button>':'')+'</div>';
 }
 const hasDistance=route=>route?.distance!==undefined&&route.distance!==null&&route.distance!==''&&Number.isFinite(Number(route.distance))&&Number(route.distance)>=0;
 function routeMetrics(route){
  const distance=Number(route.distance),seconds=Number(route.duration),walking=Number(route.walkingDistance);
  const parts=[];
  if(seconds>0&&Number.isFinite(seconds))parts.push('约 '+Math.ceil(seconds/60)+' 分钟');
  if(hasDistance(route))parts.push(distance<1000?distance+' 米':(distance/1000).toFixed(1)+' 公里');
  if(walking>0&&Number.isFinite(walking))parts.push('步行 '+walking+' 米');
  return parts.join(' · ')||'暂无路线估算';
 }
 function routeVariants(route){
  if(Array.isArray(route.alternatives))return route.alternatives.filter(Boolean).slice(0,3);
  return hasDistance(route)||route.geometry?.length?[route]:[];
 }
 function mapPreview(place,geometry=[]){
  if(typeof place?.location!=='string'||!/^[-\d.]+,[-\d.]+$/.test(place.location))return '';
  const name=place.name||place.formattedAddress||'目的地';
  return '<div class="chat-map-preview" data-map-preview="'+e.esc(place.location)+'" data-map-geometry="'+e.esc(JSON.stringify(geometry||[]))+'" aria-label="地图 '+e.esc(name)+'"><img hidden draggable="false" alt="'+e.esc(geometry?.length?'路线与起终点':'目的地位置')+'"><button class="chat-map-load text-button" type="button" disabled>加载地图…</button></div>';
 }
 function legChips(path){
  if(!Array.isArray(path.legs)||!path.legs.length)return '';
  return '<ol class="chat-trip-legs" aria-label="行程分段">'+path.legs.map(leg=>'<li>'+e.esc(leg.line||modeLabel(leg.mode))+'</li>').join('')+'</ol>';
 }
 function navigationButton(mode){
  const name=modeLabel(mode)+'导航';
  return `<div class="chat-route-nav-row"><button type="button" class="chat-icon chat-route-nav" aria-label="${name}" title="${name}" data-route-nav>${icon('navigation')}</button></div>`;
 }
 function displayRoutes(routes){
  let available=routes.filter(route=>mapModes.some(([mode])=>route.mode===mode));
  const oldRoad=routes.find(route=>route.mode==='taxi'&&routeVariants(route).length);
  if(oldRoad&&!available.some(route=>route.mode==='driving'&&routeVariants(route).length)){
   available=[...available.filter(route=>route.mode!=='driving'),{...oldRoad,mode:'driving'}];
  }
  const transit=available.find(route=>route.mode==='transit');
  if(transit&&!available.some(route=>route.mode==='metro')){
   const paths=routeVariants(transit),metro=paths.filter(containsMetro);
   if(metro.length){
    const bus=paths.filter(variant=>!containsMetro(variant));
    available=available.filter(route=>route!==transit);
    available.push({...transit,mode:'metro',alternatives:metro,preferredVariant:0});
    if(bus.length)available.push({...transit,alternatives:bus,preferredVariant:0});
   }
  }
  return available;
 }
 const containsMetro=variant=>variant.hasMetro===true||variant.legs?.some(leg=>leg.mode==='metro'||/^地铁(?:\d|[a-z]|广佛)/i.test(leg.line||''));
 function routeOptions(place,routes,preferredMode){
  const available=displayRoutes(routes);
  if(!available.length)return mapPreview(place);
  const preferred=preferredMode==='taxi'?'driving':preferredMode;
  const selected=available.find(r=>r.mode===preferred)||(preferred==='transit'?available.find(r=>r.mode==='metro'):null)
   ||available.find(r=>routeVariants(r).length)||available[0];
  const tabs='<div class="chat-map-modes" role="group" aria-label="出行方式">'+mapModes.map(([mode,label])=>{
   if(!available.some(r=>r.mode===mode))return '';
   return '<button type="button" data-route-mode="'+mode+'" aria-pressed="'+(selected.mode===mode)+'">'+label+'</button>';
  }).join('')+'</div>';
  const panels=available.map(route=>{
   const variants=routeVariants(route);
   const current=variants[route.preferredVariant]?route.preferredVariant:0;
   const maps=variants.map((variant,i)=>`<div data-route-path="${i}" ${i===current?'':'hidden'}>${mapPreview(place,variant.geometry)}${legChips(variant)}</div>`).join('');
   const metrics=variants.length>1?'<div class="chat-map-paths" role="group" aria-label="备选路线">'+variants.map((variant,i)=>`<button type="button" data-route-choice="${i}" aria-pressed="${i===current}"><strong>方案 ${i+1}</strong><span>${e.esc(routeMetrics(variant))}</span></button>`).join('')+'</div>':variants.length===1?'<p class="chat-map-metrics">'+e.esc(routeMetrics(variants[0]))+'</p>'
    :'<p class="chat-map-note">'+(route.mode==='metro'?'高德当前未返回地铁方案':'暂无可用路线')+'</p>';
   const navigation=place?.location&&variants.length?navigationButton(route.mode):'';
   return `<div data-route-option="${e.esc(route.mode)}" ${route===selected?'':'hidden'}>${maps||mapPreview(place)}${metrics}${navigation}</div>`;
  }).join('');
  return tabs+panels;
 }
 function mapHTML(m){
  const r=m.mapResult;
  if(!r||typeof r!=='object')return '';
  let title,content;
  if(r.operation==='route_options'&&r.needsDestination&&r.choices?.length){
   title='选择目的地';content=r.choices.slice(0,3).map(mapPlaceHTML).join('');
  }else if(r.operation==='route_options'&&r.place){
   title='前往'+(r.place.name||r.destination||'目的地');
   content=routeOptions(r.place,Array.isArray(r.routes)?r.routes:[],r.preferredMode)+(r.place.address?'<p>'+e.esc(r.place.address)+'</p>':'');
   if(r.needsOrigin)content+='<p>填写出发地点后可查看路线</p>';
  }else if(r.operation==='route'){
   title=r.place?.name?'前往'+r.place.name:'路线结果';content=routeOptions(r.place,[r],r.mode);
  }else if(r.operation==='regeocode'){
   title='坐标位置';content=mapPreview(r)+'<p>'+e.esc(r.formattedAddress||'未识别地址')+'</p>';
  }else if(['search_poi','geocode'].includes(r.operation)){
   const places=(r.operation==='search_poi'?r.pois:r.geocodes)||[];
   title=r.operation==='search_poi'?'地图结果':'地址位置';
   content=mapPreview(places[0])+(places.slice(0,3).map(mapPlaceHTML).join('')||'<p>没有找到匹配地点。</p>');
  }else return '';
  return '<section class="chat-map-card" aria-label="'+e.esc(title)+'"><header><strong>'+e.esc(title)+'</strong><span>高德地图</span></header>'+content+'</section>';
 }
 function messageHTML(m){
  const s=e.state,isUser=m.role==='user',time=isUser&&timeLabel(m.createdAt);
  const routeOnly=!isUser&&['route','route_options'].includes(m.mapResult?.operation)&&!m.mapResult.needsOrigin&&!m.mapResult.needsDestination;
  const markdown=isUser||routeOnly?'':ChatMarkdown.render(['needs_input','answered','cancelled'].includes(m.divination?.status)?'':m.text),body=root.ChatCitations?.decorate(markdown,m)||markdown;
  const userText=isUser?String(m.text||'').replace(/(?:^|\r?\n)\[附件：[^\]\r\n]+\]\s*$/u,''):'';
  const images=isUser?attachmentItems(m.chatImages||m.chatImage):[];
  const userMedia=images.length?`<div class="chat-user-media${images.length>1?' chat-user-gallery':''}">${images.map(image=>root.RecordMountUI?.imageHTML(image)||'').join('')}</div>`:'';
  const userFiles=isUser&&Array.isArray(m.chatFiles)&&m.chatFiles.length?`<ul class="chat-user-files" aria-label="文件附件">${m.chatFiles.map(file=>`<li title="${e.esc(file.name||'文件')}">${e.esc(file.name||'文件')}</li>`).join('')}</ul>`:'';
  const userBubble=isUser&&userText?`<div class="message-content plain">${e.esc(userText)}</div>`:'';
  const assistantContent=routeOnly?'':`<div class="message-content markdown">${!isUser&&m.divination?Meihua.card(m.divination):''}${isUser?'':body}${!isUser&&m.divination?root.XinyiUI?.confirmation(m)||'':''}${!isUser?root.RecordMountUI?.card(m)||'':''}${!isUser?(root.FinanceAgent?.details(m,e.esc)||root.WorkStatistics?.details(m,e.esc))||'':''}</div>`;
  return `<article class="chat-message ${isUser?'user':''}" data-message-id="${e.esc(m.id)}">${time?`<div class="chat-turn-time sr-only"><time datetime="${e.esc(time.iso)}">${e.esc(time.text)}</time></div>`:''}<div class="message-role">${isUser?'我':'<span class="assistant-mark" aria-hidden="true">知</span><span class="assistant-caption">知时</span>'}</div>${userMedia}${userFiles}${isUser?userBubble:assistantContent}${!isUser?finishedTools(m)+mapHTML(m):''}${!isUser&&m.credentialVault&&m.credentialVault.id?'<div class="chat-vault-link"><p>已定位账号：<strong>'+e.esc(m.credentialVault.label||'指定平台')+'</strong></p><button type="button" class="primary" data-vault-id="'+e.esc(m.credentialVault.id)+'" data-vault-label="'+e.esc(m.credentialVault.label||'')+'">查看账号和密码</button></div>':''}${m.linkDiagnostics?.length?e.linkDiagnosticsHTML(m.linkDiagnostics):''}${!Array.isArray(m.knowledgeCitations)&&m.citations?.length?'<footer>'+m.citations.filter(id=>s.records.some(r=>r.id===id)).map(id=>`<button class="citation" data-record="${e.esc(id)}">↗ ${e.esc(s.records.find(r=>r.id===id).title)}</button>`).join('')+'</footer>':''}${m.delivery?`<div class="chat-delivery ${m.delivery==='failed'?'is-failed':''}" role="status">${m.delivery==='failed'?`<span>发送未完成：${e.esc(m.deliveryError||'消息未保存')}</span><button type="button" data-send-retry="${e.esc(m.id)}" title="重试" data-glyph="reload"><span class="action-caption">重试</span></button>`:'发送中…'}</div>`:''}</article>`;
 }
 function stage(label){return /高德|路线|目的地|起点坐标|出发地点/.test(label)?'调用高德地图':/理解意图|理解你的消息/.test(label)?'理解你的问题':/读取|链接|搜索|检索|查找/.test(label)?'查阅相关资料':/压缩|上下文/.test(label)?'整理对话上下文':/准备|确认|保存|更新/.test(label)?'准备记录内容':'组织回答';}
 let progressEntries=[];
 function progressList(labels){return labels.map(label=>'<li>'+e.esc(label)+'</li>').join('');}
 function finishedTools(m){
  if(!Array.isArray(m.mapProgress)||!m.mapProgress.length)return '';
  const labels=m.mapProgress.filter(step=>typeof step==='string').slice(0,12).map(step=>step.replace(/^正在/,'').replace(/…$/,''));
  return '<details class="chat-tool-progress completed"><summary>工具调用过程</summary><ol>'+progressList(labels)+'</ol></details>';
 }
 function progress(label){
  if(label&&progressEntries.at(-1)!==label)progressEntries=[...progressEntries.slice(-11),label];
  const heading=document.querySelector('[data-chat-stage]'),detail=document.querySelector('[data-chat-progress]'),list=document.querySelector('[data-tool-progress]');
  if(heading)heading.textContent=stage(label);
  if(detail)detail.textContent=label;
  if(list)list.innerHTML=progressList(progressEntries);
 }
 function processing(){return `<div class="loading chat-processing"><span class="assistant-mark is-working" aria-hidden="true">知</span><details class="chat-tool-progress"><summary><strong data-chat-stage>${e.esc(stage(e.state.busyLabel||''))}</strong></summary><ol data-tool-progress>${progressList(progressEntries)}</ol></details><p role="status" aria-live="polite" data-chat-progress>${e.esc(e.state.busyLabel||'正在处理你的消息…')}</p></div>`;}
 function suggestions(){const s=e.state,last=s.messages[s.messages.length-1],values=!s.busy&&!s.attachment&&!s.candidates.length&&!s.changes.length&&last?.role==='assistant'?followUps(last.followUps):[];return values.length?`<section class="chat-followups" aria-label="继续提问"><p>继续提问</p><div>${values.map(text=>`<button type="button" data-followup="${e.esc(text)}"><span>${e.esc(text)}</span></button>`).join('')}</div></section>`:'';}
 function bindSuggestions(){document.querySelectorAll('[data-followup]').forEach(button=>button.onclick=()=>e.safe(async()=>{
  if(e.state.busy||followUpPending||e.state.attachment||root.ChatMessageActions?.active())return;
  const input=$('chat-input');if(!input)return;
  // Reuse the real send path: persistence, tool calls and failures remain the
  // same as typing and pressing Send. Lock before its first async save.
  followUpPending=true;document.querySelectorAll('[data-followup]').forEach(b=>b.disabled=true);
  const previous=input.value?{text:input.value,start:input.selectionStart,end:input.selectionEnd,session:sessionId}:null;followUpDraft=previous;
  input.value=button.dataset.followup;input.dispatchEvent(new Event('input'));
  try{await e.send();}finally{
   // A failure before sent() must not discard an unrelated, unsent draft.
   if(previous&&followUpDraft===previous){followUpDraft=null;if(previous.session===sessionId&&$('chat-input')===input&&input.value===button.dataset.followup){input.value=previous.text;input.setSelectionRange(previous.start,previous.end);resize();remember();}}
   followUpPending=false;document.querySelectorAll('[data-followup]').forEach(b=>b.disabled=!!e.state.busy);
  }
 }));}
 const previewCache=new Map();
 const mapViewports=new WeakMap();
 let previewObserver;
 function mapImage(point,geometry,viewport){
  const key=JSON.stringify([point,geometry,viewport]);
  let pending=previewCache.get(key);
  if(!pending){
   pending=e.api('amapPreview',{location:point,geometry,viewport}).then(data=>{
    if(!/^data:image\/(png|jpeg);base64,[a-z0-9+/=]+$/i.test(data))throw Error('地图图片暂不可用');
    return data;
   }).catch(error=>{previewCache.delete(key);throw error;});
   previewCache.set(key,pending);
   if(previewCache.size>16)previewCache.delete(previewCache.keys().next().value);
  }
  return pending;
 }
 function loadMapPreview(frame){
  let controller=mapViewports.get(frame);
  if(!controller){
   const img=frame.querySelector('img'),status=frame.querySelector('.chat-map-load');
   const point=frame.dataset.mapPreview,geometry=JSON.parse(frame.dataset.mapGeometry);
   controller=root.ChatMapViewport.mount(frame,img,status,point,geometry,viewport=>mapImage(point,geometry,viewport));
   mapViewports.set(frame,controller);
  }
  return controller.show();
 }
 function selectRoute(button){
  const card=button.closest('.chat-map-card'),mode=button.dataset.routeMode;
  card.querySelectorAll('[data-route-mode]').forEach(tab=>tab.setAttribute('aria-pressed',String(tab===button)));
  card.querySelectorAll('[data-route-option]').forEach(panel=>{
   panel.hidden=panel.dataset.routeOption!==mode;
   const preview=panel.querySelector('[data-route-path]:not([hidden]) [data-map-preview], :scope > [data-map-preview]');
   if(!panel.hidden&&preview)loadMapPreview(preview);
  });
 }
 function selectRoutePath(button){
  const panel=button.closest('[data-route-option]');
  panel.querySelectorAll('[data-route-choice]').forEach(choice=>choice.setAttribute('aria-pressed',String(choice===button)));
  panel.querySelectorAll('[data-route-path]').forEach(path=>{
   path.hidden=path.dataset.routePath!==button.dataset.routeChoice;
   const preview=path.querySelector('[data-map-preview]');
   if(!path.hidden&&preview)loadMapPreview(preview);
  });
 }
 const pendingTrips=new Set();
 function cardMessage(node){
  const id=node.closest('[data-message-id]')?.dataset.messageId;
  return e.state.messages.find(message=>message.id===id);
 }
 function openRouteNavigation(button){
  const result=cardMessage(button)?.mapResult,panel=button.closest('[data-route-option]');
  if(!result?.place?.location||!panel||panel.hidden)return;
  const mode=panel.dataset.routeOption;
  const route=displayRoutes(result.routes||[result]).find(option=>option.mode===mode);
  const active=panel.querySelector('[data-route-path]:not([hidden])');
  if(!route||!active)return;
  const variant=routeVariants(route)[Number(active.dataset.routePath)];
  if(!variant)return;
  const origin=result.origin||(variant.geometry?.[0]?{location:variant.geometry[0].split(';')[0],name:result.request?.origin||''}:null);
  const destination=result.place;
  return e.api('openRouteNavigation',{mode:mode==='metro'?'transit':mode,origin,destination:{location:destination.location,name:destination.name}});
 }
 async function updateTrip(message,result,session){
  if(e.state.chatSession?.id!==session||!e.state.messages.includes(message))return;
  const next={...message,text:result.needsOrigin?'请告诉我从哪里出发。':'前往'+result.place.name+'的路线',mapResult:result};
  await e.api('saveMessage',{message:next});
  if(e.state.chatSession?.id===session&&e.state.messages.includes(message)){
   e.state.messages=e.state.messages.map(item=>item===message?next:item);
   e.render();
   const preview=messageNode(next.id)?.querySelector('[data-route-option]:not([hidden]) [data-route-path]:not([hidden]) [data-map-preview], .chat-map-card > [data-map-preview]');
   if(preview)loadMapPreview(preview);
  }
 }
 async function selectTripPlace(button){
  const message=cardMessage(button),r=message?.mapResult;
  const place=(r?.choices||r?.pois||r?.geocodes||[])[Number(button.dataset.mapSelectPlace)];
  if(!place||pendingTrips.has(message.id)||e.state.busy)return;
  const session=e.state.chatSession.id;
  const request=r.request||{city:place.city||'',destination:place.name||place.formattedAddress};
  pendingTrips.add(message.id);
  button.disabled=true;
  button.textContent='规划中…';
  try{
   const result=await root.TripPlanner.plan({api:e.api,map:{...request,operation:'route_options'},
    place:{...place,name:place.name||place.formattedAddress},question:'前往'+(place.name||place.formattedAddress)});
   await updateTrip(message,result,session);
  }finally{
   pendingTrips.delete(message.id);
   if(button.isConnected){button.disabled=false;button.textContent='规划路线';}
  }
 }
 function bindMapRoutes(){
  document.querySelectorAll('[data-route-mode]').forEach(button=>button.onclick=()=>selectRoute(button));
  document.querySelectorAll('[data-route-choice]').forEach(button=>button.onclick=()=>selectRoutePath(button));
  document.querySelectorAll('[data-route-nav]').forEach(button=>button.onclick=()=>e.safe(()=>openRouteNavigation(button)));
  document.querySelectorAll('[data-map-select-place]').forEach(button=>button.onclick=()=>e.safe(()=>selectTripPlace(button)));
  if(root.IntersectionObserver){
   previewObserver?.disconnect();
   previewObserver=new root.IntersectionObserver((entries,observer)=>{
    for(const {target,isIntersecting} of entries)if(isIntersecting){
     observer.unobserve(target);
     loadMapPreview(target);
    }
   },{root:$('chat-scroll')});
  }
  document.querySelectorAll('[data-map-preview]').forEach(button=>{
   if(button.closest('[hidden]')||!button.querySelector('img').hidden)return;
   if(previewObserver)previewObserver.observe(button);else loadMapPreview(button);
  });
 }
 function extraHTML(){const s=e.state;return `${s.busy?processing():''}
    ${s.candidates.length?'<div class="section-title"><h2>待确认的记录</h2><span class="count">'+s.candidates.length+' 条</span></div>'+s.candidates.map(e.candidateHTML).join(''):''}
    ${s.changes.length?(s.changes.every(LifeAgent.isClock)?'':'<div class="section-title"><h2>待确认的变更</h2></div>')+s.changes.map(LifeAgent.card).join(''):''}
    ${root.GoalAssistant?.cards()||''}${suggestions()}`;}
 function page(){
  const s=e.state,p=e.profile(),empty=!s.messages.length,visible=visibleMessages();
  return `<section class="chat-shell"><div class="chat-surface"><div class="chat-toolbar">${button('menu','chat-history','历史会话',s.busy||s.attachmentsLoading)}<span class="chat-toolbar-spacer" id="chat-session-title">${e.esc(s.chatSession?.title || '新对话')}</span>${button('new','chat-new','新建对话',s.busy||s.attachmentsLoading)}${button('more','chat-tools','助手工具')}</div>
   <div id="chat-scroll" class="chat-scroll ${empty?'is-empty':''}" role="log" aria-label="本次对话">
    ${empty?`<div class="chat-welcome"><span class="welcome-mark" aria-hidden="true">知</span><h2>${greeting()}，有什么我能帮你的吗？</h2><p>记下今天，也找回过去。</p></div>`:''}
    <button type="button" id="chat-older" class="chat-older" ${hasEarlier()?'':'hidden'} title="查看更早消息" data-glyph="up"><span class="action-caption">查看更早消息</span></button><div id="chat-messages">${visible.map(m=>cachedMessage(m).html).join('')}</div>
    <div id="chat-extras">${extrasHTML=extraHTML()}</div><div id="chat-end"></div>
   </div>
   <button id="chat-bottom" class="chat-bottom" aria-label="直接跳到最新对话" hidden>${icon('down')}</button>
   <div class="composer">${attachmentPreviewHTML(s.attachment,s.attachmentsLoading)}
    <label class="sr-only" for="chat-input">发送消息，可继续追问</label>
    <div class="composer-writing"><textarea id="chat-input" rows="1" placeholder="发送消息"></textarea></div><div class="composer-row composer-main">${button('plus','attach','添加图片或文件',s.busy||s.attachmentsLoading)}<span class="composer-spacer" aria-hidden="true"></span><button type="button" class="chat-icon chat-expand" id="chat-expand" hidden aria-label="展开输入框" aria-expanded="false" aria-controls="chat-input">${icon('expand')}</button><span class="chat-model-name sr-only">${e.esc(p.model||'未配置模型')}</span>${root.RecordMountUI?.strip()||''}<button class="chat-send" data-action="send" aria-label="发送消息" disabled>${icon('send')}</button></div>
   </div><p class="chat-footnote">AI 生成内容请核对，记录变更需确认</p>
   </div><dialog id="chat-history-drawer" class="chat-drawer" aria-label="历史会话" tabindex="-1"><button type="button" class="chat-history-scrim" aria-label="关闭历史会话" tabindex="-1"></button><div class="chat-history-panel"><div class="drawer-top"><label class="drawer-search">${icon('search')}<input id="chat-history-search" type="search" placeholder="搜索对话内容…" aria-label="搜索对话内容" autocomplete="off"></label><button class="chat-icon" id="chat-history-close" autofocus aria-label="关闭历史会话">${icon('close')}</button></div><button id="drawer-new" data-icon-hint title="开启新对话" class="drawer-new">${icon('new')}<span class="action-caption">开启新对话</span></button><div class="drawer-list-top"><span>历史会话</span><button id="drawer-manage" aria-pressed="false" title="管理" data-glyph="settings"><span class="action-caption">管理</span></button></div><div id="chat-history-results" class="drawer-results" aria-live="polite"></div><div class="drawer-footer"><button id="drawer-model">${icon('model')}<span>模型配置<small>${e.esc(p.label||p.model||'选择厂商与模型')}</small></span></button></div></div></dialog>
  </section>`;
 }
 function bottom(smooth=false){tail=true;const box=$('chat-scroll');if(box)box.scrollTo({top:box.scrollHeight,behavior:smooth?'smooth':'auto'});update();}
 // A removed chat container may still dispatch a queued scroll event. Never let
 // it read the new container's initial top=0 and erase the saved follow state.
 function update(event){const box=$('chat-scroll');if(!box||!box.isConnected||box===pendingBox||event&&event.currentTarget!==box)return;tail=box.scrollHeight-box.clientHeight-box.scrollTop<90;$('chat-bottom').hidden=tail;scroll=box.scrollTop;if(event&&scroll<24&&hasEarlier())older();}
 function positionBottom(){const button=$('chat-bottom'),shell=document.querySelector('.chat-surface')||document.querySelector('.chat-shell'),composer=shell?.querySelector('.composer');if(!button||!shell||!composer)return;const a=shell.getBoundingClientRect(),b=composer.getBoundingClientRect();button.style.bottom=Math.max(0,a.bottom-b.top+12)+'px';}
 function inputHeight(input){
  if(!document.createElement||!root.getComputedStyle||!input.getBoundingClientRect)return input.scrollHeight;
  const width=input.getBoundingClientRect().width;if(!width)return input.scrollHeight;
  const css=root.getComputedStyle(input),properties=['font','lineHeight','letterSpacing','paddingTop','paddingBottom','paddingLeft','paddingRight','boxSizing','textIndent','tabSize','direction'],metrics=properties.map(k=>css[k]).join('|');
  if(measureCache?.input===input&&measureCache.value===input.value&&measureCache.width===width&&measureCache.metrics===metrics)return measureCache.height;
  if(!inputMeasure?.isConnected){
   inputMeasure=document.createElement('textarea');inputMeasure.id='chat-input-measure';inputMeasure.tabIndex=-1;inputMeasure.readOnly=true;inputMeasure.inert=true;inputMeasure.setAttribute('aria-hidden','true');
   Object.assign(inputMeasure.style,{position:'fixed',left:'-10000px',top:'0',visibility:'hidden',pointerEvents:'none',height:'0',minHeight:'0',maxHeight:'none',margin:'0',border:'0',overflow:'hidden',whiteSpace:'pre-wrap',overflowWrap:'break-word'});document.body.appendChild(inputMeasure);
  }
  for(const key of properties)inputMeasure.style[key]=css[key];inputMeasure.style.width=width+'px';inputMeasure.value=input.value;
  const height=inputMeasure.scrollHeight;measureCache={input,value:input.value,width,metrics,height};return height;
 }
 function resizeNow(){const input=$('chat-input');if(!input)return;const natural=inputHeight(input),height=expanded?'100%':Math.min(144,Math.max(44,natural))+'px';if(input.style.height!==height)input.style.height=height;
  const control=$('chat-expand');if(control){const css=root.getComputedStyle(input),line=parseFloat(css.lineHeight)||27.2,padding=(parseFloat(css.paddingTop)||0)+(parseFloat(css.paddingBottom)||0);control.hidden=!expanded&&(!input.value||natural-padding<=line*4+1);}
  positionBottom();document.querySelector('.chat-send').disabled=e.state.busy||e.state.attachmentsLoading||!(input.value.trim()||e.state.attachment);}

 // Resize the attached textarea, never move/recreate it or restart the IME.
 function expandComposer(value){
  const input=$('chat-input'),shell=document.querySelector('.chat-surface'),control=$('chat-expand');if(!input||!shell||!control)return false;
  expanded=!!value;const top=input.scrollTop;
  shell.classList.toggle('composer-expanded',expanded);control.innerHTML=icon(expanded?'collapse':'expand');control.setAttribute('aria-expanded',String(expanded));control.setAttribute('aria-label',expanded?'收起输入框':'展开输入框');
  resizeNow();input.scrollTop=top;settleLayout();return true;
 }
 function collapseComposer(){return expanded?expandComposer(false):false;}
 function resize(){const input=$('chat-input'),send=document.querySelector('.chat-send');if(input&&send)send.disabled=e.state.busy||e.state.attachmentsLoading||root.ChatMessageActions?.active()||!(input.value.trim()||e.state.attachment);viewport();}
 // overflow:hidden still permits focus/IME-driven scrolling. Only the message
 // list and textarea may scroll; nested chrome must never retain a caret pan.
 function pinChrome(event){
  if(!document.body.classList.contains('chat-mode')||document.body.classList.contains('document-open'))return;
  const selector='.app,#main,.chat-shell,.chat-surface';
  const nodes=event?.target?.matches?.(selector)?[event.target]:event?[]:document.querySelectorAll?.(selector)||[];
  for(const node of nodes){if(node.scrollTop)node.scrollTop=0;if(node.scrollLeft)node.scrollLeft=0;}
 }
 function flushViewport(event){
  const active=document.body.classList.contains('chat-mode')&&!document.body.classList.contains('document-open');
  document.documentElement?.classList.toggle('chat-viewport',active);
  // Request a fresh native measurement after focus, restoration or a reply.
  // The native acknowledgement must not schedule itself indefinitely.
  if(event?.type!=='lifeviewportchange')root.LifeNative?.chatViewport?.(active);
  if(!active){document.body.classList.remove('chat-keyboard');return;}
  pinChrome();
  const native=root.__lifeViewport?.resizesContent===true;
  document.body.classList.toggle('chat-native-viewport',native);
  if(native){
   // The native inset/layout pass has already made room for the keyboard.
   // A lagging visualViewport must not shrink the content box a second time.
   const host=root.__lifeViewport,cssWidth=root.innerWidth;
   if(host.width>0&&host.height>0&&cssWidth>0)document.body.style?.setProperty('--chat-visible-height',Math.round(host.height*cssWidth/host.width)+'px');
   else document.body.style?.removeProperty('--chat-visible-height');
   document.body.classList.toggle('chat-keyboard',!!root.__lifeViewport.keyboard);
  }else{
   const height=Math.round(root.visualViewport?.height||innerHeight);
   // innerHeight is the current layout viewport, never a lifetime maximum
   // (rotation or split screen can permanently lower the available height).
   viewportHeight=innerHeight;
   const typing=document.activeElement?.id==='chat-input';
   document.body.classList.toggle('chat-keyboard',height<viewportHeight-140&&(typing||document.body.classList.contains('chat-keyboard')));
   document.body.style?.setProperty('--chat-visible-height',height+'px');
  }
  if(root.scrollY)root.scrollTo({top:0,left:0,behavior:'instant'});
  resizeNow();if(tail&&!pendingBox)bottom();
 }
 // Keep the textarea attached for the entire session. Removing it cancels the
 // Android input connection (including Chinese composition) before focus can
 // be restored. A reply or a background refresh only changes the transcript.
 function refresh(anchor=null){
  const box=$('chat-scroll'),input=$('chat-input');if(!box||!input||sessionId!==e.state.chatSession?.id)return false;
  const heading=$('chat-session-title'), title=e.state.chatSession?.title || '新对话';
  if(heading && heading.textContent!==title)heading.textContent=title;
  anchor=anchor||historyAnchor;historyAnchor=anchor;remember();if(anchor)tail=false;const before=scroll;pendingBox=box;
  const changed=reconcileMessages($('chat-messages')),extra=$('chat-extras'),html=extraHTML();let contentChanged=changed;
  if(extrasHTML!==html){extra.innerHTML=html;extrasHTML=html;contentChanged=true;}
  const empty=!e.state.messages.length,welcome=box.querySelector('.chat-welcome');box.classList.toggle('is-empty',empty);
  if(!empty)welcome?.remove();else if(!welcome){const t=document.createElement('template');t.innerHTML='<div class="chat-welcome"><span class="welcome-mark" aria-hidden="true">知</span><h2>'+greeting()+'，有什么我能帮你的吗？</h2><p>记下今天，也找回过去。</p></div>';box.prepend(t.content.firstElementChild);}
  if(contentChanged){e.bindChatContent();bindCitations();bindSuggestions();bindMapRoutes();root.MeihuaAssistant?.bind();root.RecordMountUI?.bind();document.querySelectorAll('[data-chat-url]').forEach(b=>b.onclick=()=>e.safe(()=>e.api('openUrl',{url:b.dataset.chatUrl})));root.ChatMessageActions?.bind({...e,remember,resize});bindRetry();}
  syncOlder();const revision=++renderRevision;requestAnimationFrame(()=>{if(revision!==renderRevision||!box.isConnected||box!==$('chat-scroll'))return;historyAnchor=null;pendingBox=null;if(anchor?.node.isConnected){box.scrollTop+=anchor.node.getBoundingClientRect().top-anchor.top;update();}else if(tail)bottom();else{box.scrollTop=before;update();}});
  const composer=input.closest('.composer'),attachment=composer.querySelector('.chat-attachments');
  const attachmentHTML=attachmentPreviewHTML(e.state.attachment,e.state.attachmentsLoading);
  if(!attachmentHTML)attachment?.remove();
  else if(!attachment||attachment.outerHTML!==attachmentHTML){
   const template=document.createElement('template');template.innerHTML=attachmentHTML;
   const incoming=template.content.firstElementChild;attachment?.remove();composer.insertBefore(incoming,composer.querySelector('label'));
   incoming.querySelectorAll('[data-attachment-index]').forEach(button=>button.onclick=()=>e.safe(()=>e.action('remove-attachment',button.dataset.attachmentIndex)));
  }
  document.querySelectorAll('.chat-toolbar [data-action=chat-history],.chat-toolbar [data-action=chat-new],.composer [data-action=attach]').forEach(b=>b.disabled=!!(e.state.busy||e.state.attachmentsLoading));
  root.RecordMountUI?.sync?.();root.RecordMountUI?.bind();root.ChatMessageActions?.paint();
  document.querySelector('.chat-model-name').textContent=e.profile().model||'未配置模型';resize();return true;
 }
 function bindCitations(){root.ChatCitations?.bind($('chat-messages'),{messages:()=>e.state.messages,safe:e.safe,open:openCitation});}
 function messageNode(id){return [...($('chat-messages')?.children||[])].find(n=>n.dataset.messageId===id);}
 async function openCitation(citation,message,button){
  if(citationPosition?.opening)return;
  const box=$('chat-scroll');if(!box||typeof e.showRecord!=='function')return;
  remember();const node=messageNode(message.id);
  citationPosition={session:e.state.chatSession?.id,scroll:box.scrollTop,messageId:message.id,number:citation.number,offset:node?node.getBoundingClientRect().top-box.getBoundingClientRect().top:null,opening:true};
  tail=false;inputFocus=false;button?.blur();
   try{if(citation.sourceType&&citation.sourceType!=='record'&&root.LifeMemoryUI){root.LifeMemoryUI.init(e);await root.LifeMemoryUI.openCitation(citation);}else await e.showRecord(citation.recordId,citation);}catch(error){restoreCitationPosition();throw error;}finally{if(citationPosition)citationPosition.opening=false;}
 }
 function restoreCitationPosition(){
  const saved=citationPosition;if(!saved)return false;
  if(saved.session!==e.state.chatSession?.id||e.state.page&&e.state.page!=='chat'){citationPosition=null;return false;}
  const box=$('chat-scroll');if(!box)return false;
  tail=false;scroll=saved.scroll;inputFocus=false;
  const restore=()=>{if(citationPosition!==saved||saved.session!==e.state.chatSession?.id||box!==$('chat-scroll'))return;
   const node=messageNode(saved.messageId);box.scrollTop=node&&saved.offset!==null?box.scrollTop+node.getBoundingClientRect().top-box.getBoundingClientRect().top-saved.offset:saved.scroll;scroll=box.scrollTop;tail=false;
   const control=[...(node?.querySelectorAll?.('[data-knowledge-citation]')||[])].find(b=>Number(b.dataset.knowledgeCitation)===saved.number);control?.focus({preventScroll:true});
   if($('chat-bottom'))$('chat-bottom').hidden=box.scrollHeight-box.clientHeight-scroll<90;
  };
  restore();const frame=fn=>root.requestAnimationFrame?root.requestAnimationFrame(fn):fn();frame(()=>{restore();frame(()=>{restore();if(citationPosition===saved)citationPosition=null;});});return true;
 }
 function bindVaultLinks(){
  document.querySelectorAll('[data-vault-id]').forEach(button=>button.onclick=()=>e.safe(
    ()=>e.api('openCredentialVault',{id:button.dataset.vaultId||'',direct:true})));
 }
 function bindRetry(){bindVaultLinks();document.querySelectorAll('[data-send-retry]').forEach(b=>{b.disabled=!!e.state.busy;b.onclick=()=>e.safe(()=>e.retrySend(b.dataset.sendRetry));});}

 function bind(){expanded=false;const expand=$('chat-expand');if(expand){expand.onpointerdown=x=>x.preventDefault();expand.onclick=()=>expandComposer(!expanded);}syncOlder();document.querySelectorAll('#chat-messages > [data-message-id]').forEach(n=>{const c=messageCache.get(n.dataset.messageId);if(c)n.__chatHTML=c.html;});bindRetry();bindCitations();composerObserver?.disconnect();if(!$('chat-scroll'))return;const revision=++renderRevision;if(root.ResizeObserver){composerObserver=new root.ResizeObserver(settleLayout);composerObserver.observe(document.querySelector('.chat-shell'));composerObserver.observe(document.querySelector('.chat-shell .composer'));composerObserver.observe(document.querySelector('.chat-footnote'));}if(sessionId!==e.state.chatSession?.id){sessionId=e.state.chatSession?.id;draft='';scroll=0;tail=true;}$('chat-input').value=draft;$('chat-input').oninput=()=>{draft=$('chat-input').value;resize();};$('chat-input').oncompositionend=settleLayout;$('chat-input').onkeydown=x=>{if(x.key==='Enter'&&!x.isComposing&&(x.ctrlKey||x.metaKey)){x.preventDefault();e.safe(e.send);}};$('chat-input').onfocus=viewport;const box=$('chat-scroll'),boundSession=sessionId;pendingBox=box;box.addEventListener('scroll',update,{passive:true});$('chat-bottom').onclick=()=>bottom(true);document.querySelectorAll('[data-chat-url]').forEach(b=>b.onclick=()=>e.safe(()=>e.api('openUrl',{url:b.dataset.chatUrl})));bindDrawer();bindSuggestions();bindMapRoutes();root.MeihuaAssistant?.bind();root.RecordMountUI?.bind();root.ChatMessageActions?.bind({...e,remember,resize});viewport();document.querySelector('.chat-send').onpointerdown=x=>x.preventDefault();requestAnimationFrame(()=>{if(revision!==renderRevision||!box.isConnected||box!==$('chat-scroll')||boundSession!==sessionId)return;const follow=tail,position=scroll;if(inputFocus){$('chat-input').focus({preventScroll:true});$('chat-input').setSelectionRange(cursorStart,cursorEnd);}pendingBox=null;if(follow)bottom();else{box.scrollTop=position;update();}});}
 function closeHistory(){if(!historyDrawer?.isOpen())return false;searchRevision++;return historyDrawer.close();}
 async function switchTo(id){if(e.state.busy||e.state.attachmentsLoading)throw Error('请等待当前操作完成');if(id===e.state.chatSession?.id){closeHistory();return true;}remember();if(e.state.candidates.length||e.state.changes.length||draft.trim()||e.state.attachment){if(!await e.confirm('切换对话？','生活随笔草稿会随会话保留。输入草稿、未发送附件和其他待确认条目将清空。','切换'))return false;}const data=await e.api(id?'getChat':'newChat',id?{sessionId:id}:{});closeHistory();Object.assign(e.state,{messages:data.messages,chatSession:data.session,chatSessions:data.sessions,candidates:root.LifeCapture?.restore(data.messages,e.state.records,data.session.id)||[],changes:[],attachment:null});draft='';inputFocus=false;scroll=0;tail=true;sessionId='';e.closeEditor();e.render();return true;}
 function historyRows(sessions){let previous='';return sessions.map(s=>{const group=groupLabel(s.updatedAt||s.createdAt),heading=group===previous?'':`<h3>${group}</h3>`;previous=group;return `${heading}<div class="drawer-session ${s.id===e.state.chatSession.id?'current':''}"><button data-session="${e.esc(s.id)}" ${e.state.busy?'disabled':''}><span>${e.esc(s.title)}</span>${s.matchPreview?`<small>${e.esc(s.matchPreview)}</small>`:''}</button><button data-delete-session="${e.esc(s.id)}" aria-label="删除会话 ${e.esc(s.title)}" ${e.state.busy?'disabled':''}>${icon('trash')}</button></div>`;}).join('')||'<p class="drawer-empty">没有找到相关对话</p>';}
 async function searchHistory(query=''){const revision=++searchRevision,rows=await e.api('searchChats',{query});if(revision!==searchRevision||!$('chat-history-drawer')?.open)return;$('chat-history-results').innerHTML=historyRows(rows);bindRows();}
 function bindRows(){document.querySelectorAll('[data-session]').forEach(b=>b.onclick=()=>e.safe(()=>switchTo(b.dataset.session)));document.querySelectorAll('[data-delete-session]').forEach(b=>b.onclick=()=>e.safe(async()=>{if(e.state.busy)throw Error('请等待当前回复完成');if(!await e.confirm('删除此会话？','只删除这个会话及其压缩记忆，不删除生活记录或 Wiki。','删除会话'))return;const active=b.dataset.deleteSession===e.state.chatSession.id,data=await e.api('deleteChat',{sessionId:b.dataset.deleteSession});if(active){Object.assign(e.state,{messages:data.messages,chatSession:data.session,chatSessions:data.sessions,candidates:root.LifeCapture?.restore(data.messages,e.state.records,data.session.id)||[],changes:[],attachment:null});draft='';sessionId='';tail=true;closeHistory();e.render();history();}else{e.state.chatSessions=data.sessions;await searchHistory($('chat-history-search').value);}}));}
 function prepareHistory(){remember();document.activeElement?.blur();const drawer=$('chat-history-drawer');drawer.classList.remove('manage');$('drawer-manage').textContent='管理';$('drawer-manage').setAttribute('aria-pressed','false');$('chat-history-results').innerHTML=historyRows(e.state.chatSessions);bindRows();$('chat-history-search').value='';requestAnimationFrame(()=>{if(drawer.open)e.safe(()=>searchHistory());});}
 function bindDrawer(){historyDrawer?.dispose();const drawer=$('chat-history-drawer');historyDrawer=root.ChatDrawer.create({surface:document.querySelector('.chat-surface'),dialog:drawer,panel:drawer.querySelector('.chat-history-panel'),scrim:drawer.querySelector('.chat-history-scrim'),canOpen:()=>!e.state.busy&&!expanded,prepare:prepareHistory,closed:()=>{searchRevision++;document.querySelector('[data-action="chat-history"]')?.focus({preventScroll:true});}});$('chat-history-close').onclick=closeHistory;$('drawer-new').onclick=()=>e.safe(()=>switchTo(null));$('drawer-manage').onclick=()=>{const manage=drawer.classList.toggle('manage');ActionIcons.set($('drawer-manage'),manage?'check':'settings',manage?'完成':'管理');$('drawer-manage').setAttribute('aria-pressed',String(manage));};$('drawer-model').onclick=()=>{closeHistory();e.go('settings');};let timer;$('chat-history-search').oninput=()=>{clearTimeout(timer);searchRevision++;timer=setTimeout(()=>e.safe(()=>searchHistory($('chat-history-search')?.value||'')),180);};}
 function history(){if(e.state.busy)throw Error('请等待当前回复完成');historyDrawer?.open();}
 function leave(){expanded=false;historyDrawer?.dispose();historyDrawer=null;composerObserver?.disconnect();if(layoutFrame){root.cancelAnimationFrame(layoutFrame);layoutFrame=0;}inputMeasure?.remove();inputMeasure=null;measureCache=null;searchRevision++;viewportHeight=0;root.LifeNative?.chatViewport?.(false);document.documentElement?.classList.remove('chat-viewport');document.body.classList.remove('chat-keyboard','chat-native-viewport');document.body.style.removeProperty('--chat-visible-height');}
 function tools(){
  e.editorFrame('工具',`<nav class="chat-tool-list" aria-label="助手工具"><div class="chat-tool-group"><button type="button" id="chat-preferences" data-glyph="settings" title="我的偏好" aria-label="我的偏好"><span class="action-caption">我的偏好</span></button><button type="button" id="chat-capture-location" data-glyph="map" title="生活记录定位"><span class="action-caption">生活记录定位</span></button></div>
   <div class="chat-tool-group"><button type="button" id="chat-article" data-icon-hint title="导入文章"><svg class="chat-tool-icon" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M10 13a5 5 0 0 0 7 .3l3-3a5 5 0 0 0-7-7l-2 2M14 11a5 5 0 0 0-7-.3l-3 3a5 5 0 0 0 7 7l2-2"/></svg><span class="action-caption">导入文章</span></button><button type="button" id="chat-feishu" data-icon-hint title="导入飞书笔记"><svg class="chat-tool-icon" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M14 3H5v18h14V8l-5-5v5h5M8 12h8M8 16h6"/></svg><span class="action-caption">导入飞书笔记</span></button></div>
   <div class="chat-tool-group"><button type="button" id="chat-wiki" data-icon-hint title="知识库"><svg class="chat-tool-icon" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M12 5v16M12 5C9 3 5 3 3 4v15c3-1 6-1 9 2 3-3 6-3 9-2V4c-2-1-6-1-9 1"/></svg><span class="action-caption">知识库</span></button></div>
   <div class="chat-tool-group"><button type="button" id="chat-record-tools" data-icon-hint title="记录与备份"><svg class="chat-tool-icon" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M4 9h16v12H4V9M3 3h18v6H3V3M9 13h6"/></svg><span class="action-caption">记录与备份</span></button><button type="button" id="chat-user-guide" data-icon-hint title="使用说明"><svg class="chat-tool-icon" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20M9.1 9a3 3 0 0 1 5.8 1c0 2-3 2-3 4M12 17h.01"/></svg><span class="action-caption">使用说明</span></button></div>
  </nav>`);
  const routes={'chat-capture-location':()=>e.action('life-capture-location'),'chat-preferences':()=>root.AssistantPreferences.open(),'chat-article':()=>root.ArticleImportUI.open(''),'chat-feishu':()=>root.FeishuUI.open(''),'chat-wiki':()=>e.showWiki(),'chat-record-tools':()=>e.action('record-tools'),'chat-user-guide':()=>e.action('user-guide')};
  for(const [id,open] of Object.entries(routes))$(id).onclick=()=>e.safe(async()=>{await e.closeEditor();await open();});
 }
 async function outcome(kind,record,source){
  if(!e.state.chatSession||e.state.page!=='chat')return;
  const target=source&&e.state.messages.find(message=>message.id===source&&message.role==='user');
  const m={id:LifeDomain.uid(),sessionId:e.state.chatSession.id,role:'assistant',turnId:target?.id,recordEvent:{kind,recordId:record.id,version:record.updatedAt||0},text:(kind==='deleted'?'已确认删除':'已确认保存')+'「'+record.title+'」。',contextText:'应用实际执行回执（用户确认后成功执行）：'+JSON.stringify({kind,recordId:record.id,date:record.date,title:record.title,durationMinutes:record.durationMinutes,note:record.note?.slice(0,6000),updatedAt:record.updatedAt}),createdAt:Date.now()};
  try{
   await e.api('saveMessage',{message:m});
   const at=target?e.state.messages.indexOf(target):-1;
   if(at<0)e.state.messages.push(m);
   else{let end=at+1;while(e.state.messages[end]?.role==='assistant')end++;e.state.messages.splice(end,0,m);}
  }catch{e.toast('记录操作已完成，但聊天回执未保存；请在记录页核对');}
 }
 function sent(){collapseComposer();const previous=followUpDraft;followUpDraft=null;root.ChatMessageActions?.sent();draft=previous?.session===sessionId?previous.text:'';const input=$('chat-input');if(input){input.value=draft;if(previous&&draft)input.setSelectionRange(previous.start,previous.end);else{input.setSelectionRange(0,0);input.scrollTop=0;}}resize();bottom();tail=true;settleLayout();}
 function restoreAttachmentDraft(text,items){
  const input=$('chat-input');
  if(!input||input.value||e.state.attachment)return;
  draft=text;input.value=text;e.state.attachment=items.slice();resize();
 }
 root.ChatUI={init:env=>{e=env;document.addEventListener?.('scroll',pinChrome,true);window.addEventListener('resize',viewport);window.addEventListener('scroll',viewport,{passive:true});window.addEventListener('lifeviewportchange',viewport);window.addEventListener('pageshow',viewport);document.addEventListener?.('visibilitychange',()=>{if(!document.hidden)viewport();});document.addEventListener?.('focusin',viewport);if(root.MutationObserver){let active=false;new root.MutationObserver(()=>{const next=document.body.classList.contains('chat-mode')&&!document.body.classList.contains('document-open');if(next!==active){active=next;viewport();}}).observe(document.body,{attributes:true,attributeFilter:['class']});}root.visualViewport?.addEventListener('resize',viewport);root.visualViewport?.addEventListener('scroll',viewport);},page,bind,refresh,progress,resetProgress:()=>{progressEntries=[];},progressSteps:()=>progressEntries.slice(),followUps,timeLabel,stage,remember,restoreCitationPosition,bottom,history,tools,outcome,greeting,groupLabel,historyRows,closeHistory,collapseComposer,leave,newChat:()=>switchTo(null),sent,restoreAttachmentDraft,compact:()=>ChatMemory.compact(e)};
})(window);
