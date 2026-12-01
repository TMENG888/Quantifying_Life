(function(root){
 'use strict';
 // Keep the document type stable; collection is independent of the reader/editor schema.
 function key(r){return r?.type==='creation'?'learning':r?.type==='learning'?(r.recordCollection==='learning'?'learning':'notes'):r?.type;}
 function normalize(record){const r={...record};if(r.type==='creation'){r.type='learning';r.recordCollection='learning';if(!r.contentType)r.contentType='article';}else if(r.type==='learning'&&!r.recordCollection)r.recordCollection='notes';return r;}
 function label(r){return ({notes:'笔记',learning:'学习',work:'上班打卡',work_note:'工作日志',idea:'随笔',experience:'随笔',xinyi:'心易'})[key(r)]||'记录';}
 const api={key,normalize,label};if(typeof module==='object'&&module.exports)module.exports=api;else root.RecordCollections=api;
})(typeof window!=='undefined'?window:globalThis);
