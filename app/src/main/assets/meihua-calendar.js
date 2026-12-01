(function(root){
 'use strict';
 const lib=typeof module==='object'&&module.exports?require('./vendor/lunar-1.7.8'):root;
 const stems='甲乙丙丁戊己庚辛壬癸',branches='子丑寅卯辰巳午未申酉戌亥';
 const stemElements=['木','木','火','火','土','土','金','金','水','水'],branchElements=['水','土','木','木','土','火','火','土','金','金','土','水'];
 const generate={木:'火',火:'土',土:'金',金:'水',水:'木'},control={木:'土',土:'水',水:'火',火:'金',金:'木'};
 const cache=new Map();
 function pillar(name){
  const gan=stems.indexOf(name[0]),zhi=branches.indexOf(name[1]);if(gan<0||zhi<0)throw Error('干支数据无效');
  return {name,stem:name[0],branch:name[1],stemElement:stemElements[gan],branchElement:branchElements[zhi]};
 }
 function snapshot(timestamp){
  if(!Number.isSafeInteger(timestamp)||timestamp<0)throw Error('历法时间无效');
  const key=timestamp;if(cache.has(key))return JSON.parse(JSON.stringify(cache.get(key)));
  // Feed Beijing wall-clock fields explicitly: never use host/phone timezone.
  const d=new Date(timestamp+8*3600000),year=d.getUTCFullYear();if(year<1901||year>2100)throw Error('历法支持1901至2100年');
  const lunar=lib.Solar.fromYmdHms(year,d.getUTCMonth()+1,d.getUTCDate(),d.getUTCHours(),d.getUTCMinutes(),d.getUTCSeconds()).getLunar();
  const day=pillar(lunar.getDayInGanZhiExact2()),hourBranch=Math.floor((d.getUTCHours()+1)/2)%12;
  // Zero-hour day convention is also used for the time stem (including 23h).
  const hourStem=(stems.indexOf(day.stem)%5*2+hourBranch)%10;
  const boundary=term=>({name:term.getName(),solarTime:term.getSolar().toYmdHms()});
  const month=pillar(lunar.getMonthInGanZhiExact());
  const value={version:1,engine:'lunar-javascript@1.7.8',timestamp,timeZone:'Asia/Shanghai',
   conventions:{year:'立春交接时刻换干支年（解卦背景）；起卦年数仍按春节换农历年。',month:'按十二节的交接时刻换月令，不按农历初一。',day:'北京时间零点换干支日。',hour:'23:00起为子时；时干以零点换日口径的日干推算，不用真太阳时。',strength:'按月支五行列旺相休囚死；辰戌丑未整月按土，不细分土旺十八日。'},
   year:pillar(lunar.getYearInGanZhiExact()),month,day,hour:pillar(stems[hourStem]+branches[hourBranch]),
   monthOrder:{branch:month.branch,element:month.branchElement,start:boundary(lunar.getPrevJie(false)),end:boundary(lunar.getNextJie(false))}};
  if(cache.size>=128)cache.delete(cache.keys().next().value);cache.set(key,value);return JSON.parse(JSON.stringify(value));
 }
 function strength(element,season){
  if(!Object.hasOwn(generate,element)||!Object.hasOwn(generate,season))throw Error('五行数据无效');
  return element===season?'旺':generate[season]===element?'相':generate[element]===season?'休':control[element]===season?'囚':'死';
 }
 function relation(element,other,label){
  return element===other?label+'与体比和':generate[other]===element?label+'生体':generate[element]===other?'体生'+label:control[element]===other?'体克'+label:label+'克体';
 }
 function context(calendar,body,use){
  if(!calendar||calendar.version!==1)return null;
  const c=JSON.parse(JSON.stringify(calendar)),season=c.monthOrder.element;
  c.bodyStrength={element:body,status:strength(body,season)};c.useStrength={element:use,status:strength(use,season)};
  c.temporalRelations=Object.fromEntries([['year','年'],['month','月'],['day','日'],['hour','时']].map(([key,label])=>[key,{stem:relation(body,c[key].stemElement,label+'干'),branch:relation(body,c[key].branchElement,label+'支')}]));
  c.priority='本互变及卦辞、固定体用生克为主；月令旺衰为季节参照，年日时干支仅作辅助。不含纳音、藏干、纳甲、旬空或确定应期。';
  return c;
 }
 function text(c){
  if(!c)return '';
  const label={year:'年',month:'月',day:'日',hour:'时'};
  return ['解卦时间背景（事件时刻）：'+Object.keys(label).map(k=>`${c[k].name}${label[k]}（${c[k].stem}${c[k].stemElement}／${c[k].branch}${c[k].branchElement}）`).join('；'),
   `节气月令：${c.monthOrder.branch}${c.monthOrder.element}，${c.monthOrder.start.name} ${c.monthOrder.start.solarTime} 至 ${c.monthOrder.end.name} ${c.monthOrder.end.solarTime}（北京时间）。`,
   `体${c.bodyStrength.element}：${c.bodyStrength.status}；用${c.useStrength.element}：${c.useStrength.status}。旺相休囚死仅为传统季节强弱术语。`,
   ...Object.values(c.conventions),c.priority].join('\n');
 }
 const api={snapshot,pillar,strength,context,text};if(typeof module==='object'&&module.exports)module.exports=api;else root.MeihuaCalendar=api;
})(typeof window!=='undefined'?window:globalThis);
