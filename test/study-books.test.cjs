const test=require('node:test'),assert=require('node:assert/strict');
const {books,percent}=require('../app/src/main/assets/study-books.js');
const book={id:'b',topic:'LlamaIndex',seeds:['llamaindex'],updatedAt:'2026-11-19',units:[{id:'a',title:'入门'},{id:'b',title:'索引'},{id:'c',title:'检索'}],unitId:'b'};
const record=(id,unit='b',change={})=>({id,type:'creation',title:id,learningBook:{...book,unitId:unit,...change}});
test('book retains all planned units and ordered empty chapters',()=>{const b=books([record('r')])[0];assert.equal(b.units.length,3);assert.equal(b.imported,1);assert.equal(b.units[0].records.length,0);assert.equal(b.units[1].records[0].id,'r');assert.equal(b.progress,0);});
test('progress denominator includes articles not yet imported',()=>{const b=books([record('r')],{r:{fraction:1,page:4,pages:5}})[0];assert.equal(percent(b.progress),33);assert.equal(b.completed,1);});
test('latest reading position can move backward rather than preserve maximum',()=>{const rows=[record('r','a')];assert.equal(percent(books(rows,{r:{fraction:1}})[0].progress),33);assert.equal(percent(books(rows,{r:{fraction:.5}})[0].progress),17);});
test('multiple versions in a chapter do not duplicate planned progress',()=>{const b=books([record('r'),record('r2')],{r:{fraction:.5,savedAt:1},r2:{fraction:1,savedAt:2}})[0];assert.equal(b.units[1].records.length,2);assert.equal(b.imported,1);assert.equal(percent(b.progress),33);assert.equal(b.last.id,'r2');});
test('newest plan controls book order even when imported out of order',()=>{const b=books([record('new','c',{updatedAt:'2026-11-20',units:[{id:'c',title:'检索'},{id:'a',title:'入门'}]}),record('old','a')])[0];assert.deepEqual(b.units.map(u=>u.id),['c','a']);assert.equal(b.records.length,2);});
test('separate root topics remain separate and ordinary records remain visible outside shelf',()=>{assert.equal(books([record('a'),record('b','b',{id:'other'}),{id:'ordinary',type:'creation'}]).length,2);assert.equal(percent(NaN),0);assert.equal(percent(2),100);});

test("older imported chapters remain as supplements after curriculum changes",()=>{const b=books([record("new","c",{updatedAt:"2026-11-20",units:[{id:"c",title:"检索"}]}),record("old","a")])[0];assert.deepEqual(b.units.map(u=>u.id),["c","a"]);assert.equal(b.units[1].records[0].id,"old");});

test('standalone keyword packages stay loose while cognition imports form books',()=>{const rows=[record('planned'),record('single','b',{id:'keyword-abc'}),{id:'loose',type:'creation'}];const grouped=books(rows);assert.equal(grouped.length,1);assert.deepEqual(grouped[0].records.map(r=>r.id),['planned']);assert.deepEqual(rows.filter(r=>!grouped.some(b=>b.records.includes(r))).map(r=>r.id),['single','loose']);});
