const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const source=fs.readFileSync(__dirname+'/../app/src/main/assets/chat-message-actions.js','utf8');
const window={};vm.runInNewContext(source,{window});
test('message menu has no share action or sharing API',()=>{assert.ok(!/shareText|navigator.share|分享|\['share'/.test(source));});
test('editable prompt preserves exact original text and ignores assistant internals',()=>{assert.equal(window.ChatMessageActions.text({promptText:'<b>原文</b>\n第二行',text:'其他显示内容'}),'<b>原文</b>\n第二行');});
test('legacy attachment marker is removed only when attachment provenance exists',()=>{assert.equal(window.ChatMessageActions.text({text:'识别图片\n[附件：照片.jpg]',contextText:'识别图片\n[附件：照片.jpg；原图不长期保存]'}),'识别图片');assert.equal(window.ChatMessageActions.text({text:'正文\n[附件：仅仅是用户文字]'}),'正文\n[附件：仅仅是用户文字]');});
test('inline textarea uses plain text and hands the edited turn to send only on submit',()=>{assert.ok(source.includes('input.value=editing.text'));assert.ok(source.includes('form.onsubmit'));assert.ok(source.includes('env.send(null,{...editing,text:input.value})'));assert.ok(!/saveMessage|saveRecord|applyRecordAction/.test(source));});
test('long press cancels on drag and has keyboard alternative and cancelable draft',()=>{assert.ok(source.includes('>8'));assert.ok(source.includes('onpointercancel'));assert.ok(source.includes("event.key==='ContextMenu'"));assert.ok(source.includes("querySelector('button').onclick=cancel"));});
test('selection uses plain safe text and native selection instead of custom copying',()=>{assert.ok(source.includes("$('chat-select-text').textContent=text(message)"));assert.ok(!/chat-copy-selection|复制所选文字|input\.select\(\)|<textarea id="chat-select-text"/.test(source));assert.ok(source.includes('removeAllRanges()'));});
test('touch messages have no editing frame but keyboard focus stays visible',()=>{const css=fs.readFileSync(__dirname+'/../app/src/main/assets/chat-message-actions.css','utf8');assert.ok(!/is-editing/.test(css));assert.ok(css.includes('.chat-keyboard-navigation'));assert.ok(css.includes('-webkit-tap-highlight-color:transparent'));assert.ok(css.includes('inset:auto 0 0'));assert.ok(css.includes('overscroll-behavior:contain'));});
test('long-press menu date uses the message timestamp, with full date, weekday and Beijing time',()=>{
 const value=Date.parse('2026-11-18T10:26:00+08:00'),label=window.ChatMessageActions.dateLabel(value);
 assert.equal(label.iso,'2026-11-18T02:26:00.000Z');for(const word of ['2026','11','18','星期三','10:26'])assert.ok(label.text.includes(word));
 for(const value of [null,undefined,0,-1,'not-a-time',Infinity])assert.equal(window.ChatMessageActions.dateLabel(value),null);
 assert.ok(source.includes('time.textContent=date.text'));assert.ok(source.includes("message.role==='user'&&!message.delivery?[['edit','修改']]:[]"));
});
