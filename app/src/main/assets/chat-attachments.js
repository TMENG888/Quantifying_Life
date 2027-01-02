(function(root){
 'use strict';
 const maxItems=10,maxFileText=30000,maxTurnText=60000,maxImageData=16*1024*1024;
 const list=value=>Array.isArray(value)?value:value?[value]:[];
 const images=message=>Array.isArray(message.chatImages)?message.chatImages:list(message.chatImage);
 const texts=items=>list(items).filter(item=>item.kind==='text');
 const officialAddress=/^https:\/\/api\.deepseek\.com(?:\/v1)?\/?$/i;
 function hasOfficial(settings){
  return Object.values(settings?.profiles||{}).some(p=>p?.keyConfigured&&officialAddress.test(p.baseUrl||''));
 }
 function validate(value){
  const items=list(value);
  if(items.length>maxItems)throw Error(`每条消息最多添加 ${maxItems} 个附件`);
  if(texts(items).some(item=>item.text.length>maxFileText))throw Error('单个文本附件最多 30000 字，请截取相关部分');
  if(texts(items).reduce((n,item)=>n+item.text.length,0)>maxTurnText)throw Error('本轮文本附件合计超过 60000 字，请分批发送');
  if(items.reduce((n,item)=>n+(item.kind==='image'?item.data?.length||0:0),0)>maxImageData)throw Error('本轮图片合计过大，请分批发送');
  return items;
 }
 function documentText(value){
  const docs=texts(value);
  return docs.length===1?docs[0].text:docs.map(item=>`\n【${item.name||'文本附件'}】\n${item.text}`).join('\n');
 }
 function metadata(value){
  return list(value).map(({kind,name,text})=>({kind,name,...(kind==='text'?{text}:{})}));
 }
 function transcriptSpeakers(items){
  const labels=new Set();
  for(const item of texts(items)){
   const counts=new Map();
   for(const match of item.text.matchAll(/(?:^|\r?\n[ \t]*\r?\n)([^\s:：][^\r\n:：]{0,55})[:：][ \t]*(?=\S|\r?\n\S)/gu)){
    const label=match[1].trim();
    counts.set(label,(counts.get(label)||0)+1);
   }
   const repeated=[...counts].filter(([,count])=>count>=2);
   if(repeated.length>=2&&repeated.length<=12)for(const [label] of repeated)labels.add(label);
  }
  return [...labels].slice(0,12);
 }
 function originalTexts(message){
  const items=texts(message?.chatAttachments);
  if(items.length)return items;
  if(!message?.attachmentText||!message.chatFiles?.some(file=>file.kind==='text'))return [];
  return [{kind:'text',name:message.chatFiles.find(file=>file.kind==='text').name,text:message.attachmentText}];
 }
 function saved(items){
  return list(items).map(item=>{
   if(item.kind==='image')return {kind:'image',name:item.name,imageId:item.imageId};
   if(item.kind==='document')return {kind:'document',name:item.name,localId:item.localId};
   return {kind:'text',name:item.name,text:item.text};
  });
 }
 async function original(message,api){
  let items=message.chatAttachments?.map(item=>({...item}));
  if(!items){
   const files=message.chatFiles||[],separator='\n附件文本（对话资料）：\n';
   const context=message.contextText||'';
   const text=message.attachmentText??(context.includes(separator)?context.slice(context.indexOf(separator)+separator.length):'');
   if(files.some(item=>item.kind!=='text'))throw Error('这条旧消息的文档正文未保留，无法连同原附件重新发送');
   items=[...images(message).map(image=>({kind:'image',name:image.name,imageId:image.id})),
    ...(files.length||text?[{kind:'text',name:files[0]?.name||'原文本附件',text}]:[])];
  }
  const documents=items.filter(item=>item.kind==='document');
  if(documents.length)await api('verifyChatAttachments',{files:documents});
  return validate(await Promise.all(items.map(async item=>{
   if(item.kind!=='image')return item;
   const {data}=await api('readChatImage',{id:item.imageId});
   if(typeof data!=='string'||!data.startsWith('data:image/'))throw Error('原图片无法读取，原消息仍然保留');
   return {...item,data};
  })));
 }
 function content(prompt,value){
  const items=list(value);
  if(!items.length)return prompt;
  const parts=[{type:'text',text:prompt}];
  for(const [i,item] of items.entries()){
   const label=`附件 ${i+1} · ${item.name||'未命名'}`;
   if(item.kind==='text')parts.push({type:'text',text:label+'（用户提供的资料）\n'+item.text});
   else if(item.kind==='image'&&item.data)parts.push({type:'text',text:label},{type:'image_url',image_url:{url:item.data}});
   else if(item.kind==='document'&&item.fileId)parts.push({type:'text',text:label},{type:'file',file_id:item.fileId});
  }
  if(parts.every(part=>part.type==='text'))return parts.map(part=>part.text).join('\n\n');
  return parts;
 }
 async function readText(item,api){
  if(item.kind!=='document'&&item.kind!=='pdf')return item;
  const data=item.kind==='pdf'?item:await api('readChatDocument',{localId:item.localId,name:item.name});
  if(data.kind!=='pdf')return data;
  const bytes=Uint8Array.from(atob(data.data),c=>c.charCodeAt(0));
  root.pdfjsLib.GlobalWorkerOptions.workerSrc='vendor/pdf.worker.min.js';
  const doc=await root.pdfjsLib.getDocument({data:bytes,isEvalSupported:false,useWorkerFetch:false,stopAtErrors:true}).promise;
  try{
   if(doc.numPages>80)throw Error('本机提取最多支持 80 页 PDF，请使用 DeepSeek 官方解析');
   let text='';
   for(let i=1;i<=doc.numPages;i++){
    const page=await doc.getPage(i),body=await page.getTextContent();
    text+=body.items.map(x=>x.str).join(' ')+'\n';
    if(text.length>maxFileText)throw Error('PDF 文本超过 30000 字，请使用 DeepSeek 官方解析');
   }
   if(!text.trim())throw Error('此 PDF 无法在本机提取文字，请使用 DeepSeek 官方解析扫描件');
   return {kind:'text',name:item.name,text};
  }finally{await doc.destroy();}
 }
 async function resolve(value,{api,official=false,onUpload=()=>{},progress=()=>{}}){
  const resolved=list(value).slice();
  const documents=resolved.map((item,index)=>({item,index})).filter(({item})=>['document','pdf'].includes(item.kind));
  let cursor=0,finished=0,failure;
  async function readNext(){
   while(!failure&&cursor<documents.length){
    const {item,index}=documents[cursor++];
    try{
     if(official&&item.kind==='document'){
      const {fileId}=await api('uploadChatDocument',{localId:item.localId,name:item.name});
      if(typeof fileId!=='string'||!fileId)throw Error('没有得到文件编号');
      onUpload(fileId);
      resolved[index]={...item,fileId};
     }else resolved[index]=await readText(item,api);
     if(!failure)progress(`已读取 ${++finished} / ${documents.length} 个文件…`);
    }catch(error){failure??=Error(`「${item.name||'附件'}」读取失败，${error.message}`);}
   }
  }
  if(documents.length){
   progress(`正在读取 ${documents.length} 个文件…`);
   await Promise.all([readNext(),readNext()]);
  }
  if(failure)throw failure;
  return validate(resolved);
 }
 const api={maxItems,list,images,hasOfficial,validate,documentText,metadata,transcriptSpeakers,originalTexts,saved,original,content,readText,resolve};
 if(typeof module==='object'&&module.exports)module.exports=api;else root.ChatAttachments=api;
})(typeof window!=='undefined'?window:globalThis);
