(function(root){
 'use strict';
 const methods=typeof module==='object'&&module.exports?require('./meihua-methods.js'):root.MeihuaMethods;
 const options=typeof module==='object'&&module.exports?require('./meihua-options.js'):root.MeihuaOptions;
 const calendar=typeof module==='object'&&module.exports?require('./meihua-calendar.js'):root.MeihuaCalendar;
 const trigrams=[null,
  {name:'乾',image:'天',element:'金',bits:7},{name:'兑',image:'泽',element:'金',bits:3},
  {name:'离',image:'火',element:'火',bits:5},{name:'震',image:'雷',element:'木',bits:1},
  {name:'巽',image:'风',element:'木',bits:6},{name:'坎',image:'水',element:'水',bits:2},
  {name:'艮',image:'山',element:'土',bits:4},{name:'坤',image:'地',element:'土',bits:0}];
 const numbers=[[1,10,13,25,44,6,33,12],[43,58,49,17,28,47,31,45],[14,38,30,21,50,64,56,35],[34,54,55,51,32,40,62,16],[9,61,37,42,57,59,53,20],[5,60,63,3,48,29,39,8],[26,41,22,27,18,4,52,23],[11,19,36,24,46,7,15,2]];
 const shortNames='乾 坤 屯 蒙 需 讼 师 比 小畜 履 泰 否 同人 大有 谦 豫 随 蛊 临 观 噬嗑 贲 剥 复 无妄 大畜 颐 大过 坎 离 咸 恒 遁 大壮 晋 明夷 家人 睽 蹇 解 损 益 夬 姤 萃 升 困 井 革 鼎 震 艮 渐 归妹 丰 旅 巽 兑 涣 节 中孚 小过 既济 未济'.split(' ');
 // Public-domain Zhouyi hexagram statements, simplified characters. These are
 // guaci, not line statements; model interpretation must never rewrite quotes.
 const statements=[
  '元亨利贞。','元亨，利牝马之贞。君子有攸往，先迷后得主，利。西南得朋，东北丧朋。安贞吉。',
  '元亨利贞，勿用有攸往，利建侯。','亨。匪我求童蒙，童蒙求我。初筮告，再三渎，渎则不告。利贞。',
  '有孚，光亨，贞吉。利涉大川。','有孚，窒惕，中吉，终凶。利见大人，不利涉大川。',
  '贞，丈人吉，无咎。','吉。原筮，元永贞，无咎。不宁方来，后夫凶。',
  '亨。密云不雨，自我西郊。','履虎尾，不咥人，亨。','小往大来，吉亨。','否之匪人，不利君子贞，大往小来。',
  '同人于野，亨。利涉大川，利君子贞。','元亨。','亨，君子有终。','利建侯行师。','元亨利贞，无咎。',
  '元亨，利涉大川。先甲三日，后甲三日。','元亨利贞。至于八月有凶。','盥而不荐，有孚颙若。',
  '亨。利用狱。','亨。小利有攸往。','不利有攸往。','亨。出入无疾，朋来无咎。反复其道，七日来复。利有攸往。',
  '元亨利贞。其匪正有眚，不利有攸往。','利贞。不家食吉，利涉大川。','贞吉。观颐，自求口实。','栋桡，利有攸往，亨。',
  '习坎，有孚，维心亨，行有尚。','利贞，亨。畜牝牛，吉。','亨，利贞。取女吉。','亨，无咎，利贞。利有攸往。',
  '亨，小利贞。','利贞。','康侯用锡马蕃庶，昼日三接。','利艰贞。','利女贞。','小事吉。',
  '利西南，不利东北。利见大人，贞吉。','利西南。无所往，其来复吉。有攸往，夙吉。',
  '有孚，元吉，无咎，可贞，利有攸往。曷之用？二簋可用享。','利有攸往，利涉大川。',
  '扬于王庭，孚号，有厉。告自邑，不利即戎，利有攸往。','女壮，勿用取女。',
  '亨。王假有庙，利见大人，亨，利贞。用大牲吉，利有攸往。','元亨，用见大人，勿恤。南征吉。',
  '亨，贞，大人吉，无咎。有言不信。','改邑不改井，无丧无得，往来井井。汔至亦未繘井，羸其瓶，凶。',
  '己日乃孚，元亨利贞，悔亡。','元吉，亨。','亨。震来虩虩，笑言哑哑。震惊百里，不丧匕鬯。',
  '艮其背，不获其身；行其庭，不见其人，无咎。','女归吉，利贞。','征凶，无攸利。','亨，王假之。勿忧，宜日中。',
  '小亨，旅贞吉。','小亨，利有攸往，利见大人。','亨，利贞。','亨。王假有庙，利涉大川，利贞。','亨。苦节不可贞。',
  '豚鱼吉，利涉大川，利贞。','亨，利贞。可小事，不可大事。飞鸟遗之音，不宜上，宜下，大吉。','亨小，利贞。初吉终乱。','亨。小狐汔济，濡其尾，无攸利。'];
 const branches='子丑寅卯辰巳午未申酉戌亥',stems='甲乙丙丁戊己庚辛壬癸';
 const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 const remainder=(n,divisor)=>(n%divisor)||divisor;
 const trigram=bits=>trigrams.findIndex(t=>t&&t.bits===bits);
 function hexagram(bits){
  if(!Number.isInteger(bits)||bits<0||bits>63)throw Error('六爻数据无效');
  const lower=trigram(bits&7),upper=trigram(bits>>3),number=numbers[upper-1][lower-1];
  const u=trigrams[upper],l=trigrams[lower],shortName=shortNames[number-1];
  return {bits,upper,lower,number,shortName,name:upper===lower?u.name+'为'+u.image:u.image+l.image+shortName,statement:statements[number-1]};
 }
 function relation(body,other){
  if(body===other)return '体用比和';
  const generate={木:'火',火:'土',土:'金',金:'水',水:'木'},control={木:'土',土:'水',水:'火',火:'金',金:'木'};
  if(generate[other]===body)return '用生体';if(generate[body]===other)return '体生用';
  return control[body]===other?'体克用':'用克体';
 }
 function cast(time,plan){
  const l=time?.lunar;
  if(!l||![[l.yearNumber,1,12],[l.month,1,12],[l.day,1,30],[l.hourNumber,1,12]].every(([v,a,b])=>Number.isInteger(v)&&v>=a&&v<=b))throw Error('农历时间不完整，未起卦');
  const {upper,lower,moving,upperSum,total,method}=methods.calculate(time,plan);
  const bits=(trigrams[upper].bits<<3)|trigrams[lower].bits;
  const base=hexagram(bits),mutual=hexagram((((bits>>2)&7)<<3)|((bits>>1)&7)),changed=hexagram(bits^(1<<(moving-1)));
  const bodyPosition=moving<=3?'upper':'lower',usePosition=moving<=3?'lower':'upper',body=base[bodyPosition],use=base[usePosition],bodyElement=trigrams[body].element;
  return {version:1,time:JSON.parse(JSON.stringify(time)),method,upperSum,total,moving,movingLabel:['初爻','二爻','三爻','四爻','五爻','上爻'][moving-1],base,mutual,changed,
   body:{position:bodyPosition,number:body,name:trigrams[body].name,element:bodyElement},
   use:{position:usePosition,number:use,name:trigrams[use].name,element:trigrams[use].element},
   relations:{base:relation(bodyElement,trigrams[use].element),mutualUpper:relation(bodyElement,trigrams[mutual.upper].element),mutualLower:relation(bodyElement,trigrams[mutual.lower].element),changed:relation(bodyElement,trigrams[changed[usePosition]].element)},calendarContext:calendar.context(time.calendar,bodyElement,trigrams[use].element)};
 }
 // Browser preview only; Android uses its offline ICU ChineseCalendar bridge.
 function previewTime(timestamp){
  const date=new Date(timestamp);if(!Number.isFinite(date.getTime()))throw Error('起卦时间无效');
  const zone='Asia/Shanghai',parts=new Intl.DateTimeFormat('zh-CN-u-ca-chinese',{timeZone:zone,year:'numeric',month:'numeric',day:'numeric'}).formatToParts(date),get=t=>parts.find(p=>p.type===t)?.value;
  const year=Number(get('relatedYear')),monthText=get('month')||'',named=['正月','二月','三月','四月','五月','六月','七月','八月','九月','十月','冬月','腊月'];
  const month=Number(monthText.replace(/[^0-9]/g,''))||named.indexOf(monthText.replace('闰',''))+1;
  const hour=Number(new Intl.DateTimeFormat('en-GB',{timeZone:zone,hour:'2-digit',hourCycle:'h23'}).format(date)),yearNumber=((year-4)%12+12)%12+1,hourNumber=Math.floor((hour+1)/2)%12+1;
  if(year<1901||year>2100)throw Error('农历起卦支持1901至2100年');
  return {timestamp,timeZone:zone,solarTime:new Intl.DateTimeFormat('sv-SE',{timeZone:zone,year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hourCycle:'h23'}).format(date),lunar:{year,yearName:stems[((year-4)%10+10)%10]+branches[yearNumber-1],yearBranch:branches[yearNumber-1],yearNumber,month,day:Number(get('day')),isLeapMonth:monthText.includes('闰'),hourBranch:branches[hourNumber-1],hourNumber}};
 }
 function svg(h,moving=0){
  return `<svg class="meihua-figure" viewBox="0 0 112 108" role="img" aria-label="${esc(h.name)}，自下向上六爻${moving?'，第'+moving+'爻动':''}"><title>${esc(h.name)}</title>${Array.from({length:6},(_,row)=>{
   const line=6-row,y=8+row*18,solid=(h.bits>>(line-1))&1;
   return `<g${line===moving?' class="meihua-moving"':''}>${solid?`<rect x="8" y="${y}" width="96" height="9"/>`:`<rect x="8" y="${y}" width="39" height="9"/><rect x="65" y="${y}" width="39" height="9"/>`}</g>`;
  }).join('')}</svg>`;
 }
 function text(result){const l=result.time.lunar;return `起卦方法：${result.method.label}。${result.method.reason||''}\n${result.method.timeNote||''}北京时间 ${result.time.solarTime}；农历${l.yearName}年${l.isLeapMonth?'闰':''}${l.month}月${l.day}日${l.hourBranch}时。\n${result.method.formulas.join('；')}\n本卦：${result.base.name}；互卦：${result.mutual.name}；变卦：${result.changed.name}；${result.movingLabel}动。\n体卦${result.body.name}${result.body.element}，用卦${result.use.name}${result.use.element}；本卦${result.relations.base}，变卦${result.relations.changed}。`+(result.calendarContext?'\n'+calendar.text(result.calendarContext):'');}
 function calendarHTML(c){
  if(!c)return '';
  return `<details class="meihua-calendar"><summary>节气月令与干支</summary><table><caption class="sr-only">事件时刻的干支五行</caption><thead><tr><th scope="col">时间</th><th scope="col">干支</th><th scope="col">天干五行</th><th scope="col">地支五行</th></tr></thead><tbody>${[['year','年'],['month','月'],['day','日'],['hour','时']].map(([k,label])=>`<tr><th scope="row">${label}</th><td>${esc(c[k].name)}</td><td>${esc(c[k].stemElement)}</td><td>${esc(c[k].branchElement)}</td></tr>`).join('')}</tbody></table><p>月令 ${esc(c.monthOrder.branch+c.monthOrder.element)} · 体${esc(c.bodyStrength.element+c.bodyStrength.status)}，用${esc(c.useStrength.element+c.useStrength.status)}</p><p>${esc(c.monthOrder.start.name)} ${esc(c.monthOrder.start.solarTime)} 起<br>${esc(c.monthOrder.end.name)} ${esc(c.monthOrder.end.solarTime)} 止（北京时间）</p><p>${Object.values(c.conventions).map(esc).join('<br>')}</p><p>旺相休囚死仅为传统季节强弱术语，不按字面判断人事吉凶。${esc(c.priority)}</p></details>`;
 }
 function retryHTML(d){return d.status==='failed'||d.status==='pending'?`<div class="meihua-retry"><p>${d.status==='failed'?'未完成：'+esc(d.error||'请重试'):'正在处理…'}</p><button type="button" class="secondary" data-meihua-retry="${esc(d.messageId)}">${d.result?'继续解读':'重试起卦'}</button></div>`:'';}
 function card(d){
  if(d.status==='needs_method')return `<section class="meihua-card meihua-method-picker" aria-label="选择起卦方法"><header><strong>选择起卦方法</strong><span>待确认</span></header><details class="meihua-question"><summary>本次问题（已保留）</summary><p>${esc(d.question||'')}</p></details><p class="meihua-note">文字起卦直接使用本次原文，无需重复描述；报数法只补充数字。</p><form data-meihua-method-form="${esc(d.messageId)}"><fieldset><legend class="sr-only">本次采用哪种起卦方法</legend>${options.current(d.methodOptions,d.question).map((o,i)=>`<label class="meihua-method-option"><input type="radio" name="method-${esc(d.messageId)}" value="${esc(o.id)}"><span><b>${i+1}. ${esc(o.label)}</b><small>${esc(o.description)}${o.need?' 需补充：'+esc(o.need)+'。':''}</small></span></label>`).join('')}</fieldset><label data-method-material-label for="method-material-${esc(d.messageId)}" hidden></label><textarea id="method-material-${esc(d.messageId)}" rows="2" hidden></textarea><details data-method-text-edit hidden><summary>改用其他文字 · 选填</summary><label for="method-text-${esc(d.messageId)}">起卦文字</label><textarea id="method-text-${esc(d.messageId)}" data-method-text rows="3" placeholder="留空使用已发送的完整原文"></textarea></details><p class="meihua-field-error" role="status" aria-live="polite"></p><div class="meihua-confirm-actions"><button type="button" class="secondary" data-method-cancel title="取消" data-glyph="close"><span class="action-caption">取消</span></button><button type="submit" class="primary" title="确认起卦" data-glyph="magic"><span class="action-caption">确认起卦</span></button></div></form></section>`;

  if(d.status==='needs_input'){
   const question=d.clarification||d.error||'你想了解什么事情？',options=/上午还是晚上/.test(question)?['上午','晚上']:[];
   return `<section class="meihua-card meihua-clarification" aria-label="待确认的起卦信息"><header><strong>补充起卦信息</strong><span>待确认</span></header><p>${esc(question)}</p><form data-meihua-form="${esc(d.messageId)}">${options.length?`<div class="meihua-choices" role="group" aria-label="选择事件时段">${options.map(x=>`<button type="button" class="secondary" data-meihua-choice="${esc(x)}" aria-pressed="false">${esc(x)}</button>`).join('')}</div>`:''}<label for="meihua-input-${esc(d.messageId)}">${options.length?'补充说明（可选）':'补充内容'}</label><textarea id="meihua-input-${esc(d.messageId)}" data-meihua-input rows="3" maxlength="2000" placeholder="${options.length?'也可以补充具体时间':'用日常说法描述即可'}"></textarea><p class="meihua-field-error" role="status" aria-live="polite"></p><div class="meihua-confirm-actions"><button type="button" class="secondary" data-meihua-cancel title="取消" data-glyph="close"><span class="action-caption">取消</span></button><button type="submit" class="primary" title="确认起卦" data-glyph="magic"><span class="action-caption">确认起卦</span></button></div></form></section>`;
  }
  if(d.status==='answered'||d.status==='cancelled')return `<section class="meihua-card meihua-resolved" aria-label="起卦补充状态">${d.status==='answered'?'已确认：'+esc(d.confirmedAnswer):'已取消本次起卦'}</section>`;
  if(!d.time)return `<section class="meihua-card" aria-label="起卦状态">${retryHTML(d)}</section>`;
  let r;try{r=cast(d.time,d.method);}catch{return '';}
  const l=r.time.lunar;
  return `<section class="meihua-card" aria-label="梅花易数起卦结果"><header><strong>梅花易数</strong><span>${esc(r.movingLabel)}动</span></header><p class="meihua-method"><b>${esc(r.method.label)}</b><br>${esc(r.method.reason||'按已保存的起卦规则计算。')}</p><p class="meihua-time">${esc(r.method.timeNote||'')}<br>${esc(r.time.solarTime)} · 北京时间<br>农历${esc(l.yearName)}年${l.isLeapMonth?'闰':''}${l.month}月${l.day}日 · ${esc(l.hourBranch)}时</p><div class="meihua-hexagrams">${[['base','本卦','当前状态'],['mutual','互卦','发展过程'],['changed','变卦','结果倾向']].map(([key,label,purpose])=>`<figure><figcaption><b>${label}</b><span>${purpose}</span></figcaption>${svg(r[key],key==='base'?r.moving:0)}<strong>${esc(r[key].name)}</strong></figure>`).join('')}</div><div class="meihua-body">体：${esc(r.body.name+r.body.element)} · 用：${esc(r.use.name+r.use.element)} · ${esc(r.relations.base)}</div><details><summary>卦辞与起卦依据</summary>${[['base','本卦'],['mutual','互卦'],['changed','变卦']].map(([key,label])=>`<p><b>${label} · ${esc(r[key].name)}</b><br>《周易》卦辞：${esc(r[key].statement)}</p>`).join('')}<p>${r.method.formulas.map(esc).join('<br>')}<br>互卦：三四五爻为上卦，二三四爻为下卦。</p><p>按北京时间零点换农历日；23:00起为子时。闰月按同名月份数。体卦沿用本卦未动的一侧，解读不重新起卦。</p></details>${calendarHTML(r.calendarContext)}${(typeof module==='object'&&module.exports?require('./meihua-knowledge'):root.MeihuaKnowledge).sourcesHTML(d.knowledge,esc)}<p class="meihua-note">传统象征解读，不代表确定结果。</p>${retryHTML(d)}</section>`;
 }

 const api={trigrams,numbers,statements,hexagram,relation,cast,previewTime,svg,text,card,calendarHTML,esc};
 if(typeof module==='object'&&module.exports)module.exports=api;else root.Meihua=api;
})(typeof window!=='undefined'?window:globalThis);
