const test=require('node:test'),assert=require('node:assert/strict'),K=require('../app/src/main/assets/meihua-knowledge'),index=require('../app/src/main/assets/external-knowledge/meihua/index.json');
test('external Wiki stays dormant for ordinary chat and retrieves bounded relevant pages',async()=>{
 assert.equal(await K.retrieve('今天学习了多少分钟'),null);assert.equal(K.select(index,'帮我写个Python程序'),null);
 const result=await K.retrieve('起卦问这次实习面试',{purpose:'interpretation',method:'lunar'});assert.ok(result.pages.some(p=>p.id==='affairs'));assert.ok(result.pages.some(p=>p.id==='conflicts'));assert.ok(result.pages.length<=8);assert.ok(!result.pages.some(p=>p.id==='birth'));assert.equal(result.sources[0].access,'user-supplied-screenshot');
});
test('topic-specific rules and source conflicts are traceable rather than replacing fixed calculations',async()=>{
 const weather=await K.retrieve('解卦明天的天气',{purpose:'interpretation',method:'image'});assert.ok(weather.pages.find(p=>p.id==='weather').summary.includes('不分体用'));
 const mutual=await K.retrieve('互卦是什么意思');assert.ok(mutual.pages.some(p=>p.id==='mutual'));assert.match(mutual.pages.find(p=>p.id==='conflicts').summary,/六爻顺序颠倒/);assert.match(index.pages.find(p=>p.id==='methods').text,/第三数单独/);
 for(const p of index.pages){assert.ok(p.sourceId&&p.location&&p.text);for(const linked of p.links)assert.ok(index.pages.some(x=>x.id===linked));}
});

test('interpretations include verified book reasoning while keeping method, topic and conflict pages',async()=>{
 const result=await K.retrieve('解卦问合作面试',{purpose:'interpretation',method:'image'});
 for(const id of ['book-interpretation','affairs','directions','conflicts'])assert.ok(result.pages.some(p=>p.id===id),id);
 const book=result.pages.find(p=>p.id==='book-interpretation');assert.equal(book.sourceId,'zhangyue-11342496');assert.match(book.summary,/推数又须明理/);assert.match(book.summary,/当前互卦仍只解释过程/);
 assert.equal(result.sources.find(s=>s.id===book.sourceId).access,'browser-full-text');assert.equal(result.pages.length,8);
 assert.ok(result.sources.every(s=>result.pages.some(p=>p.sourceId===s.id)));assert.equal(await K.retrieve('帮我改一下工作日志'),null);
 assert.match(K.sourcesHTML(result,String),/按已核对的来源整理/);
});
