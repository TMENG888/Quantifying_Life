(function(root){
 'use strict';
 const DAY=86400000;
 const fail=m=>{throw Error(m);};
 function iso(d){return d.toISOString().slice(0,10);}
 function parse(s){if(typeof s!=='string'||!/^\d{4}-\d{2}-\d{2}$/.test(s))fail('日期须为 YYYY-MM-DD');const d=new Date(s+'T00:00:00Z');if(!Number.isFinite(+d)||iso(d)!==s||s<'1900-01-01'||s>'2200-12-31')fail('日期不存在或超出1900—2200范围');return d;}
 function integer(n,min,max){if(!Number.isSafeInteger(n)||n<min||n>max)fail('整数参数超出范围');return n;}
 function point(p,today){
  if(!p||!['day','week','month','year','date'].includes(p.base)||!['start','end','index'].includes(p.position))fail('日期锚点参数无效');
  integer(p.offset,-1200,1200);integer(p.index,1,366);let d=parse(today),y=d.getUTCFullYear(),m=d.getUTCMonth();
  if(p.base==='date'){if(p.offset!==0)fail('绝对日期不能再偏移');return parse(p.date);}
  if(p.base==='day'){d.setUTCDate(d.getUTCDate()+p.offset);return d;}
  if(p.base==='week'){d.setUTCDate(d.getUTCDate()-((d.getUTCDay()+6)%7)+p.offset*7+(p.position==='end'?6:p.position==='index'?integer(p.index,1,7)-1:0));return d;}
  if(p.base==='month'){const start=new Date(Date.UTC(y,m+p.offset,1)),end=new Date(Date.UTC(y,m+p.offset+1,0));if(p.position==='end')return end;if(p.position==='index'){integer(p.index,1,end.getUTCDate());start.setUTCDate(p.index);}return start;}
  const start=new Date(Date.UTC(y+p.offset,0,1)),end=new Date(Date.UTC(y+p.offset,11,31));if(p.position==='end')return end;if(p.position==='index'){integer(p.index,1,(+end-+start)/DAY+1);start.setUTCDate(p.index);}return start;
 }
 function range(p,today){let a=point(p.start,today),b=point(p.end,today);const reversed=a>b;if(reversed)[a,b]=[b,a];const start=iso(a),end=iso(b);parse(start);parse(end);if((+b-+a)/DAY>3660)fail('一次最多查询十年，请拆分范围');return {start,end,effectiveEnd:end>today?today:end,reversed,includesToday:start<=today&&end>=today,includesFuture:end>today,timezone:'Asia/Shanghai',inclusive:true};}
 function reference(today){const p=(base,offset,position,index=1)=>({base,offset,position,index,date:''});return {today,yesterday:iso(point(p('day',-1,'start'),today)),weeks:[-2,-1,0,1].map(offset=>({offset,meaning:({'-2':'上上周','-1':'上周','0':'本周','1':'下周'})[offset],mondayToSunday:Array.from({length:7},(_,i)=>iso(point(p('week',offset,'index',i+1),today)))})),months:[-2,-1,0,1].map(offset=>({offset,start:iso(point(p('month',offset,'start'),today)),end:iso(point(p('month',offset,'end'),today))}))};}
 function cents(s){if(typeof s!=='string'||!/^\d{1,9}(?:\.\d{1,2})?$/.test(s))fail('金额须为非负数字字符串，最多两位小数');const [a,b='']=s.split('.');return BigInt(a)*100n+BigInt(b.padEnd(2,'0'));}
 function decimal(n){const v=cents(n);if(v<=0n)fail('折算除数必须大于0');return v;}
 function gcd(a,b){while(b){[a,b]=[b,a%b];}return a;}
 function add(a,b){const n=a[0]*b[1]+b[0]*a[1],d=a[1]*b[1],g=gcd(n,d);return [n/g,d/g];}
 function round(n,d){return (n*2n+d)/(d*2n);}
 function money(c){return (c/100n).toString()+'.'+(c%100n).toString().padStart(2,'0');}
 function calculate(p,r,attendance){
  if(!['day','month','year'].includes(p.rateUnit)||!['attendance_days','whole_periods','calendar_prorata','fixed_divisor','equal_months'].includes(p.basis))fail('计薪单位或折算方式无效');
  const rate=cents(p.rate);let total=[0n,1n],parts=[];
  if(p.basis==='attendance_days'||p.basis==='fixed_divisor'){
   if(!attendance||attendance.start!==r.start||attendance.end!==r.effectiveEnd)fail('需要先查询此范围最新出勤，再按返回的 attendanceId 计算');
   if(!attendance.dayCount)fail('没有已保存打卡，无法确认实际出勤工资；不能将缺失记录当作零工资');
   if(p.basis==='attendance_days'&&p.rateUnit!=='day')fail('按出勤天数直接相乘只适用于日薪');
   if(p.basis==='fixed_divisor'&&p.rateUnit==='day')fail('日薪不需要月薪或年薪折算除数');
   total=p.basis==='attendance_days'?[rate*BigInt(attendance.dayCount),1n]:[rate*BigInt(attendance.dayCount)*100n,decimal(p.divisor)];
   parts=[{days:attendance.dayCount,rate:p.rate,divisor:p.basis==='fixed_divisor'?p.divisor:'1'}];
  }else{
   if(p.basis==='equal_months'&&p.rateUnit!=='year')fail('按12个月平摊只适用于年薪');
   if(p.rateUnit==='day')fail('日薪使用实际出勤天数；若按自然日另有约定，请先澄清');
   if(r.includesFuture)fail('范围含未来日期，只能明确另询合同金额或缩小到已发生范围，不能称为已赚工资');
   let cursor=parse(r.start),end=parse(r.end);while(cursor<=end){const y=cursor.getUTCFullYear(),m=cursor.getUTCMonth(),a=(p.rateUnit==='month'||p.basis==='equal_months')?new Date(Date.UTC(y,m,1)):new Date(Date.UTC(y,0,1)),b=(p.rateUnit==='month'||p.basis==='equal_months')?new Date(Date.UTC(y,m+1,0)):new Date(Date.UTC(y,11,31)),last=b<end?b:end,days=(+last-+cursor)/DAY+1,length=(+b-+a)/DAY+1;
    if(['whole_periods','equal_months'].includes(p.basis)&&(iso(cursor)!==iso(a)||iso(last)!==iso(b)))fail('范围不是完整计薪月/年，请先询问不足整期的折算口径');
    total=add(total,[rate*BigInt(days),BigInt(length)*(p.basis==='equal_months'?12n:1n)]);parts.push({start:iso(cursor),end:iso(last),coveredCalendarDays:days,periodCalendarDays:length});cursor=new Date(+last+DAY);
   }
  }
  const value=round(...total);if(value>9007199254740991n)fail('金额超出安全范围');return {rate:p.rate,rateUnit:p.rateUnit,basis:p.basis,totalCents:Number(value),amount:money(value),currency:'CNY',rounding:'最后一步四舍五入到分',parts,scope:{start:r.start,end:r.effectiveEnd},assumption:'按用户提供的计薪口径估算；未自动加入奖金、扣款或税费'};
 }
 root.FinanceTools={parse,point,range,reference,cents,calculate};if(typeof module==='object'&&module.exports)module.exports=root.FinanceTools;
})(typeof window==='undefined'?globalThis:window);
