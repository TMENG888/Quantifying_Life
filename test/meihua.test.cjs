const test=require('node:test'),assert=require('node:assert/strict');
const M=require('../app/src/main/assets/meihua.js'),A=require('../app/src/main/assets/meihua-assistant.js');
const time=(y,m,d,h)=>({timestamp:1737012600000,solarTime:'2025-01-16 15:30:00',timeZone:'Asia/Shanghai',lunar:{year:2024,yearName:'甲辰',yearBranch:'辰',yearNumber:y,month:m,day:d,hourBranch:'申',hourNumber:h,isLeapMonth:false}});
require('./helpers/meihua-auto-choice.cjs')(A);

test('user example: correct remainder, bottom-up moving line and mutual extraction',()=>{
 const r=M.cast(time(5,12,17,9));assert.deepEqual([r.base.name,r.mutual.name,r.changed.name,r.moving],['泽火革','天风姤','泽山咸',1]);
 assert.equal(r.upperSum,34);assert.equal(r.total,43);assert.equal(r.body.name,'兑');assert.equal(r.use.name,'离');assert.equal(r.relations.base,'用克体');assert.equal(r.relations.changed,'用生体');
});
test('zero remainders are eight and six, including sixth-line rather than zero',()=>{
 const r=M.cast(time(1,1,6,4));assert.equal(r.base.upper,8);assert.equal(r.moving,6);assert.equal(r.changed.bits^r.base.bits,32);
});
test('all 64 combinations have distinct King Wen identities and nonempty guaci',()=>{
 const ids=new Set();for(let bits=0;bits<64;bits++){const h=M.hexagram(bits);ids.add(h.number);assert.ok(h.name&&h.statement);assert.equal(h.bits,(M.trigrams[h.upper].bits<<3)|M.trigrams[h.lower].bits);}
 assert.equal(ids.size,64);assert.equal(M.statements.length,64);assert.equal(M.hexagram(63).name,'乾为天');assert.equal(M.hexagram(0).name,'坤为地');
});
test('exhaustive dates obey all formulas and change exactly one bottom-indexed line',()=>{
 for(let y=1;y<=12;y++)for(let m=1;m<=12;m++)for(let d=1;d<=30;d++)for(let h=1;h<=12;h++){
  const r=M.cast(time(y,m,d,h)),b=r.base.bits;
  assert.equal(r.base.upper,(y+m+d-1)%8+1);assert.equal(r.base.lower,(y+m+d+h-1)%8+1);assert.equal(r.moving,(y+m+d+h-1)%6+1);
  assert.equal(r.mutual.bits,(((b>>2)&7)<<3)|((b>>1)&7));assert.equal(r.base.bits^r.changed.bits,1<<(r.moving-1));assert.equal(r.body.number,r.changed[r.body.position]);
 }
});
test('lunar year follows Chinese New Year, not Gregorian year or Lichun',()=>{
 const before=M.previewTime(Date.parse('2025-01-28T12:00:00+08:00')).lunar,after=M.previewTime(Date.parse('2025-01-29T12:00:00+08:00')).lunar;
 assert.deepEqual([before.year,before.yearNumber,before.month,before.day],[2024,5,12,29]);assert.deepEqual([after.year,after.yearNumber,after.month,after.day],[2025,6,1,1]);
 const lunar=M.previewTime(Date.parse('2026-02-17T12:00:00+08:00')).lunar;assert.deepEqual([lunar.yearNumber,lunar.month,lunar.day],[7,1,1]);
});
test('23:00 starts Zi while the civil-day lunar date changes at midnight',()=>{
 const get=s=>M.previewTime(Date.parse('2025-01-'+s+'+08:00')).lunar,a=get('16T22:59:59'),b=get('16T23:00:00'),c=get('17T00:00:00');
 assert.equal(a.hourNumber,12);assert.equal(b.hourNumber,1);assert.equal(b.day,17);assert.equal(c.hourNumber,1);assert.equal(c.day,18);
});
test('leap month uses its named month, preserves leap flag, and rejects invalid input',()=>{
 const l=M.previewTime(Date.parse('2025-07-25T12:00:00+08:00')).lunar;assert.equal(l.isLeapMonth,true);assert.equal(l.month,6);assert.equal(l.day,1);
 assert.equal(M.cast({...time(6,6,1,7),lunar:{...time(6,6,1,7).lunar,isLeapMonth:true}}).total,20);
 for(const value of [null,{},time(0,1,1,1),time(1,13,1,1),time(1,1,31,1),time(1,1,1,0)])assert.throws(()=>M.cast(value));
});
test('five element relations include every ordered element pair',()=>{
 for(const b of ['金','木','水','火','土'])for(const u of ['金','木','水','火','土'])assert.ok(['体用比和','用生体','体生用','体克用','用克体'].includes(M.relation(b,u)));
 assert.equal(M.relation('水','土'),'用克体');assert.equal(M.relation('水','木'),'体生用');assert.equal(M.relation('金','土'),'用生体');
});
test('explicit cast, ordinary questions, and follow-up use distinct routes',()=>{
 const previous={id:'original',role:'assistant',divination:{version:1,time:time(5,12,17,9)}};
 assert.equal(A.route('用梅花易数起卦：这次面试如何？').kind,'new');assert.equal(A.route('帮我起卦，看看考试').kind,'new');
 for(const text of ['今天上班多久','不要占卜，直接给建议','不要用梅花易数分析'])assert.equal(A.route(text),null);
 assert.equal(A.route('解释梅花易数的原理').kind,'knowledge');
 assert.equal(A.route('怎么起卦').kind,'help');
 assert.equal(A.route('用梅花易数起卦：这个学习方法是否合适？').kind,'new');
 assert.equal(A.route('继续解读这个卦',[previous]).source,previous);assert.equal(A.route('重新起卦，解读明天的情况',[previous]).kind,'new');
});
test('three SVG images, moving line and guaci render without untrusted HTML',()=>{
 const r=M.cast(time(5,12,17,9)),d={time:r.time,messageId:'" onclick="x',status:'failed',error:'<img src=x onerror=x>'},html=M.card(d);
 assert.equal((html.match(/<svg /g)||[]).length,3);assert.equal((html.match(/class="meihua-moving"/g)||[]).length,1);assert.ok(html.includes('己日乃孚'));assert.ok(html.includes('data-meihua-retry='));assert.ok(!html.includes('<img'));assert.ok(!html.includes('" onclick='));
 assert.equal(M.card({time:{}}),'');assert.ok(M.svg(r.base,1).indexOf('y="98"')>0);
});
test('interpretation schema and prompt anchor three guaci to the actual question',()=>{
 assert.deepEqual(A.schema.required,['present','process','outcome','advice']);for(const word of ['固定体卦','卦辞','问题','禁止重新起卦','未计算节气月令'])assert.ok(A.system().includes(word));
 assert.throws(()=>A.answer({present:'只有现状'}));assert.ok(A.answer({present:'现状',process:'过程',outcome:'倾向',advice:'建议'}).includes('### 行动建议'));
});
