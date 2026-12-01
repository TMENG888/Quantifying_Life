(function(root){
 'use strict';const node=typeof module==='object'&&module.exports,F=node?require('./meihua-methods'):root.MeihuaMethods;
 function explicit(source){return /(?:农历|时间|时分|三数|两数|二数|数字串|笔画|物象|取象)起卦|按(?:现在|当前|此刻)时间|报数|我报|用.{0,16}(?:的笔画|两个字|三个字|两字|三字)|[上下]卦.{0,4}[乾兑离震巽坎艮坤]|[乾兑离震巽坎艮坤].{0,4}[上下]卦/.test(source);}
 function textOption(option,question){return {...option,description:'默认使用已发送的完整原文，不限字数；仅按汉字笔画计算，标点、空格、数字、英文不计。',need:F.textMaterial(question).characterCount>=2?'':'起卦文字'};}
 function current(list,question){return (list||[]).map(option=>option.id==='text'?textOption(option,question):option);}
 function options(source,base,preferred){
  if(explicit(source))return [];
  const list=[{id:preferred.method,label:F.labels[preferred.method],description:preferred.method==='image'?'使用描述中的主事件物象与位置关系，事件时辰定动爻。':preferred.method==='lunar'?'使用本条问题发送时刻的农历年月日时。':'使用你描述中已确认的起卦材料。',need:'',plan:preferred}];
  if(preferred.method!=='lunar')list.push({id:'lunar',label:F.labels.lunar,description:'采用本条问题发送时刻，不取事件物象；选择此法可能得到不同的卦。',need:'',plan:F.validate({method:'lunar',reason:'用户选择按本次提问发送时刻，以农历年月日时起卦。'},'',base)});
  if(preferred.method!=='clock'&&!/明天|明早|后天|下周/.test(source)&&/\d{1,2}[:：]\d{2}|[零一二三四五六七八九十两\d]+点[零一二三四五六七八九十两\d]+分/.test(source))try{list.push({id:'clock',label:F.labels.clock,description:'按描述中明确的小时、分钟分别取上下卦。',need:'',plan:F.validate({method:'clock',reason:'用户选择所述明确时分取卦。'},source,base)});}catch{}
  for(const [id,need,description] of [['numbers2','两个数字','你报两个数字，分别定上下卦，两数之和定动爻。'],['numbers3','三个数字','你报三个数字，前两数定上下卦，第三数单独定动爻。'],['text','','默认使用已发送的完整原文。']])if(!list.some(x=>x.id===id))list.push({id,label:F.labels[id],description,need});
  return current(list,source);
 }
 function plan(option,material,question,base){
  if(!option)throw Error('请选择一种起卦方法');material=String(material||'').trim();
  if(option.id==='text'){const chosen=material||String(question||'');return F.validate({method:'text',text:chosen,reason:material?'用户明确改用所填文字，以汉字笔画起卦。':'用户选择文字法，使用已发送的完整原文，不截取关键词或摘要。'},material?question+'\n确认：'+material:question,base);}
  if(option.plan)return JSON.parse(JSON.stringify(option.plan));
  const n=option.id==='numbers3'?3:option.id==='numbers2'?2:0,token='[0-9零〇一二两三四五六七八九十百千万亿]+';
  if(!n||!new RegExp('^'+token+'(?:[、，,\\s和]+'+token+'){'+(n-1)+'}$').test(material))throw Error('请填写'+(n||'有效的')+'个非负整数，用逗号隔开');
  const numbers=material.match(new RegExp(token,'g'));return F.validate({method:option.id,numbers,reason:'用户在选择卡中报数，明确选择'+option.label+'。'},question+'\n确认：'+material,base);
 }
 function methodId(text){
  const value=String(text||'').trim().replace(/[。！!\s]+$/,'').replace(/^(?:我)?(?:选择|选|改用|换用|想用|用|按)\s*/,'');
  if(/^(?:字占|文字占|文字起卦|笔画起卦|文字笔画(?:起卦)?)$/.test(value))return 'text';
  if(/^(?:两数|二数|两个数)(?:起卦)?$/.test(value))return 'numbers2';
  if(/^(?:三数|三个数)(?:起卦)?$/.test(value))return 'numbers3';
  if(/^(?:农历年月日时|农历时间|当前时间|现在时间|时间)(?:起卦)?$/.test(value))return 'lunar';
  return '';
 }
 function match(text,list){text=String(text||'').trim();let m=text.match(/^(?:我)?(?:选择?|用|按|第)?\s*([1-6一二三四五六])(?:种|个|项)?[。！!\s]*$/);if(m){const at=/\d/.test(m[1])?+m[1]:'一二三四五六'.indexOf(m[1])+1;return list[at-1]||null;}const method=methodId(text);return list.find(x=>text===x.label||text===x.id||x.id===method)||null;}
 const api={explicit,current,options,plan,match,methodId};if(node)module.exports=api;else root.MeihuaOptions=api;
})(typeof window!=='undefined'?window:globalThis);
