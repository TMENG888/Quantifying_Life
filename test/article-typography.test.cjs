const test=require('node:test'),assert=require('node:assert/strict');
const M=require('../app/src/main/assets/chat-markdown.js');
test('soft line breaks inside emphasis do not leave author Markdown delimiters visible',()=>{
 assert.equal(M.render('**作者：测试作者\n**'),'<p><strong>作者：测试作者<br></strong></p>');
 assert.equal(M.render('__两行\n强调__'),'<p><strong>两行<br>强调</strong></p>');
});
test('multiline emphasis never consumes the next paragraph or changes source blocks',()=>{
 const note='**第一行\n第二行**\n\n普通正文。';
 assert.equal(M.render(note),'<p><strong>第一行<br>第二行</strong></p><p>普通正文。</p>');
 assert.equal(M.blocks(note).map(p=>p.source).join(''),note);
 assert.equal(M.render('**未闭合\n\n普通正文。'),'<p>**未闭合</p><p>普通正文。</p>');
});
test('multiline emphasis leaves code and escaping safe',()=>{
 assert.equal(M.render('```js\n**literal**\n\nnext\n```'),'<pre data-code-language="js"><code>**literal**\n\nnext</code></pre>');
 assert.equal(M.render('**<script>\nalert(1)</script>**'),'<p><strong>&lt;script&gt;<br>alert(1)&lt;/script&gt;</strong></p>');
 assert.equal(M.render('`**literal**`'),'<p><code>**literal**</code></p>');
});
