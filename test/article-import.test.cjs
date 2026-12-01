const {test}=require('node:test'),assert=require('node:assert/strict');
const P=require('../app/src/main/assets/article-parser.js');
test('article identity strips share tracking but retains actual query identifiers',()=>{
 assert.equal(P.canonical('https://zhuanlan.zhihu.com/p/1929919470589161854?utm_source=x#comment'),'https://zhuanlan.zhihu.com/p/1929919470589161854');
 assert.equal(P.canonical('https://mp.weixin.qq.com/s/example?scene=21'),'https://mp.weixin.qq.com/s/example');
 assert.equal(P.canonical('https://mp.weixin.qq.com/s?__biz=x&mid=1&idx=2&sn=a&scene=21'),'https://mp.weixin.qq.com/s?__biz=x&mid=1&idx=2&sn=a');
 for(const s of ['javascript:alert(1)','file:///data/a','https://u:p@example.com/a','https://example.com:8000/a','http://example.com/a'])assert.equal(P.canonical(s),null);
});
test('explicit article import and bare links route locally; questions and Feishu keep original paths',()=>{
 const u='https://mp.weixin.qq.com/s/example';assert.deepEqual(P.intent(u),[u]);assert.deepEqual(P.intent('请保存到学习 '+u),[u]);assert.deepEqual(P.intent('解释这篇的关键概念 '+u),[]);
 assert.deepEqual(P.intent('[原文]('+u+')\nhttps://zhuanlan.zhihu.com/p/123'),[u,'https://zhuanlan.zhihu.com/p/123']);
 assert.deepEqual(P.intent('https://a.feishu.cn/docx/abcdefghijkl'),[]);
 assert.deepEqual(P.links(u+'。'+u),[u]);
});
test('reader fallback localizes actual images but leaves code examples intact',()=>{
 const data={url:'https://zhuanlan.zhihu.com/p/123',title:'文章标题',markdown:'正文内容需要有足够长度，用来说明本次读取的是一篇实际文章。'.repeat(5)+'\n![示意图](https://pic1.zhimg.com/a.jpg)\n```md\n![代码例子](https://example.org/a.png)\n```\n[自治性](https://zhida.zhihu.com/search?q=a)'};
 const p=P.fromReader(data);assert.equal(p.remoteImages.length,1);assert.equal(p.remoteImages[0].url,'https://pic1.zhimg.com/a.jpg');assert.match(p.note,/```md\n!\[代码例子\]/);assert.doesNotMatch(p.note,/zhida.zhihu.com/);assert.equal(p.method,'jina-reader');assert.ok(p.warnings.length);
 assert.throws(()=>P.fromReader({...data,title:'安全验证'}));assert.throws(()=>P.fromReader({...data,markdown:'短摘要'}));
});
