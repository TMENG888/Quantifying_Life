(function(root){
 'use strict';
 function canonical(value){try{const u=new URL(value);if(u.protocol!=='https:'||u.username||u.password||(u.port&&u.port!=='443')||!u.hostname.includes('.'))return null;u.hash='';if(u.hostname==='zhuanlan.zhihu.com'&&/^\/p\/\d+\/?$/.test(u.pathname))u.search='';if(u.hostname==='mp.weixin.qq.com'&&/^\/s\/[\w-]+$/.test(u.pathname))u.search='';for(const k of [...u.searchParams.keys()])if(/^utm_|^(from|from_source|share_token|scene|subscene|clicktime|enterid|isappinstalled)$/.test(k))u.searchParams.delete(k);return u.href;}catch{return null;}}
 function links(text){return [...new Set((String(text).replace(/\[[^\]]*\]\((https:\/\/[^)]+)\)/g,'$1').match(/https:\/\/[^\s<>"\u4e00-\u9fff。，；（）]+/g)||[]).map(v=>canonical(v.replace(/[)\]）。，,;；]+$/g,''))).filter(Boolean))];}
 function intent(text){const urls=links(text);if(!urls.length||urls.some(u=>/\.(feishu\.cn|larksuite\.com|larkoffice\.com)\//.test(u)))return [];const rest=String(text).replace(/\[[^\]]*\]\((https:\/\/[^)]+)\)/g,'$1').replace(/https:\/\/[^\s<>"\u4e00-\u9fff]+/g,'').replace(/[\s\[\]()（）。，,;；]/g,'');return !rest||/导入|收藏|存入|保存|记录到|转.{0,8}(学习|笔记|记录)/.test(rest)?urls:[];}
 function sohuImages(doc,body,url){
  // Sohu's raw data-src can be an opaque token, not a relative URL. Read the
  // public ordered image metadata as data only; never execute page scripts.
  let list=[];for(const script of doc.querySelectorAll('script')){const text=script.textContent;if(!/\b(?:var|let|const)\s+cfgs\s*=\s*\{/.test(text))continue;const m=/\bimageList\s*:\s*(\[[\s\S]*?\])\s*[,}]/.exec(text);if(m)try{const data=JSON.parse(m[1].replace(/("(?:\\.|[^"\\])*")|,\s*(?=[}\]])/g,(all,string)=>string||''));if(Array.isArray(data))list=data;}catch{}break;}
  const images=[...body.querySelectorAll('img')],mapped=images.length===list.length&&images.every((n,i)=>list[i]&&['width','height'].every(k=>Number(n.getAttribute(k))>0&&Number(n.getAttribute(k))===Number(list[i][k])));
  const usable=value=>{const raw=String(value||'').trim();if(!raw||/^[A-Za-z0-9+/]{64,}={0,2}$/.test(raw))return null;try{const u=new URL(raw,url);if(u.protocol==='http:')u.protocol='https:';return canonical(u.href);}catch{return null;}};
  images.forEach((n,i)=>{const source=['data-src','data-original','data-actualsrc','src'].map(k=>usable(n.getAttribute(k))).find(Boolean)||(mapped?usable(list[i].url):null);if(source)n.setAttribute('data-src',source);else for(const k of ['data-src','data-original','data-actualsrc','src'])n.removeAttribute(k);});
 }
 function extract(html,url){
  url=canonical(url);if(!url)throw Error('请使用有效的 HTTPS 文章链接');if(typeof html!=='string'||html.length>12*1024*1024)throw Error('页面超过读取上限');
  const doc=new DOMParser().parseFromString(html,'text/html'),host=new URL(url).hostname,meta=(...keys)=>{for(const key of keys){const v=doc.querySelector(`meta[property="${key}"],meta[name="${key}"]`)?.getAttribute('content');if(v?.trim())return v.trim();}return '';},txt=sel=>doc.querySelector(sel)?.textContent.trim()||'';
  let body,title,author=meta('author'),publishedAt=meta('article:published_time','datePublished'),platform='网页',method='readability';const warnings=[];
  if(host==='mp.weixin.qq.com'){body=doc.querySelector('#js_content');title=txt('#activity-name')||meta('og:title');author=txt('#js_name')||author;platform='微信公众号';method='wechat';const stamp=html.match(/(?:var\s+)?(?:create_time|ct)\s*=\s*['"]?(\d{10})/);if(stamp)publishedAt=new Date(Number(stamp[1])*1000).toISOString();}
  else if(host==='zhuanlan.zhihu.com'||host==='www.zhihu.com'){body=doc.querySelector('.Post-RichTextContainer .RichText,.Post-RichText,.RichText.ztext');title=txt('.Post-Title')||meta('og:title');author=txt('.AuthorInfo-name')||author;platform='知乎';method='zhihu';}
  else if(host==='m.sohu.com'||host==='www.sohu.com'){body=doc.querySelector('#articleContent,#mp-editor');title=meta('og:title')||txt('h1');author=meta('author','mediaid')||author;publishedAt=meta('og:release_date')||publishedAt;platform='搜狐';method='sohu';if(body)sohuImages(doc,body,url);}
  else if(host==='juejin.cn'){body=doc.querySelector('.article-content');title=txt('.article-title')||meta('og:title');platform='掘金';method='juejin';}
  else if(host==='blog.csdn.net'){body=doc.querySelector('#content_views');title=txt('#articleContentId')||meta('og:title');platform='CSDN';method='csdn';}
  if(method!=='readability'&&!body)throw Error('没有读到文章正文，可能需要登录、验证或页面已失效。请打开原文，加载完整后再读取。');
  doc.querySelectorAll('script,style,noscript,form,button,nav,footer,aside,input,textarea,select,object,embed').forEach(n=>n.remove());
  if(!body){const article=new ArticleLibraries.Readability(doc.cloneNode(true),{charThreshold:100}).parse();if(!article||article.textContent.trim().length<80)throw Error('未能识别可靠正文，请打开原文后重试');body=new DOMParser().parseFromString(article.content,'text/html').body;title=article.title;author=author||article.byline||'';warnings.push('通用网页提取，请核对正文是否完整。');}
  title=(title||meta('og:title')||txt('h1')||doc.title).trim().slice(0,300);if(!title||/^(安全验证|访问验证|登录|验证码|Just a moment|Access Denied)/i.test(title))throw Error('当前页面是登录或访问验证页，未导入');
  body=body.cloneNode(true);body.querySelectorAll('script,style,noscript,form,button,nav,footer,aside,input,textarea,select,object,embed,.copy-code-btn,.hljs-button,.code-tools,.article-catalog').forEach(n=>n.remove());
  body.querySelectorAll('svg').forEach(n=>{if(!n.children.length)n.remove();});
  if(body.querySelector('iframe,video,audio,canvas'))warnings.push('内嵌视频、音频或画板不能完整转成记录，请通过来源链接查看。');body.querySelectorAll('iframe,video,audio,canvas').forEach(n=>n.replaceWith(doc.createTextNode('[内嵌内容请查看原文]')));
  body.querySelectorAll('strong strong,b b,strong b,b strong').forEach(n=>n.replaceWith(...n.childNodes));
  const absolute=v=>{try{const u=new URL(v,url);if(u.protocol==='http:')u.protocol='https:';return canonical(u.href);}catch{return null;}};
  body.querySelectorAll('a').forEach(n=>{const href=absolute(n.getAttribute('href')||'');if(href)n.setAttribute('href',href);else n.removeAttribute('href');});
  body.querySelectorAll('a').forEach(n=>{if(n.querySelector('img')&&!n.textContent.trim())n.replaceWith(...n.childNodes);});
  const remoteImages=[],prefix='ZHISHIARTICLE'+Math.random().toString(36).slice(2).toUpperCase();
  // MagicMD-style platform selectors and lazy-image normalization; HTML never enters the live DOM.
  body.querySelectorAll('img,svg').forEach(n=>{if(n.parentElement?.closest('svg'))return;const vector=n.localName==='svg';const src=vector?'':absolute(n.getAttribute('data-src')||n.getAttribute('data-original')||n.getAttribute('data-actualsrc')||n.getAttribute('src')||'');if(!vector&&(!src||!(n.getAttribute('src')||n.getAttribute('data-src')||n.getAttribute('data-original')||n.getAttribute('data-actualsrc')))){n.replaceWith(doc.createTextNode('[图片地址不可用]'));warnings.push('存在无法读取地址的图片。');return;}if(remoteImages.length>=100)throw Error('本文超过 100 张图片，请拆分后导入');const marker=prefix+'IMAGE'+remoteImages.length+'END',alt=(n.getAttribute('alt')||n.getAttribute('aria-label')||'文章插图').replace(/[\[\]\n]/g,' ').slice(0,100);let displayWidth=0;for(let a=n,depth=0;a&&a!==body&&depth<4;a=a.parentElement,depth++){const m=/(?:^|;)\s*width\s*:\s*([0-9.]+)px(?:;|$)/i.exec(a.getAttribute('style')||'');if(m){displayWidth=Number(m[1]);break;}}if(vector&&n.outerHTML.length>2*1024*1024)throw Error('SVG 图片过大，请拆分后导入');if(vector&&!displayWidth){const w=Number(n.getAttribute('width'));if(w>=8&&w<=600)displayWidth=w;}remoteImages.push({...vector?{svg:n.outerHTML}:{url:src},marker,alt,...(displayWidth>=8&&displayWidth<=600?{displayWidth}:{})});n.replaceWith(doc.createTextNode(marker));});
  body.querySelectorAll('pre').forEach(n=>{n.querySelectorAll('.hljs-ln-numbers,.line-numbers-rows').forEach(x=>x.remove());n.querySelectorAll('br').forEach(x=>x.replaceWith(doc.createTextNode('\n')));});
  const td=new ArticleLibraries.TurndownService({headingStyle:'atx',codeBlockStyle:'fenced',bulletListMarker:'-',emDelimiter:'*'});td.use(ArticleLibraries.gfm);
  // WeChat editors use heading/strong elements as layout containers. Keep
  // emphasis within each text line so block breaks cannot leak ** into prose.
  td.addRule('articleStrong',{filter:['strong','b'],replacement:(content,n)=>{
   if(/^(normal|[1-5]00)$/.test(n.style.fontWeight))return content;
   return content.split(/(\n+)/).map(part=>/^\n+$/.test(part)?part:part.replace(/^(\s*)(.*?)(\s*)$/,(all,left,text,right)=>text?left+'**'+text+'**'+right:all)).join('');
  }});
  td.addRule('articleHeading',{filter:['h1','h2','h3','h4','h5','h6'],replacement:(content,n)=>{
   const text=n.textContent.trim(),normal=/^(normal|[1-5]00)$/.test(n.style.fontWeight);
   // A long, multi-sentence WeChat introduction is prose even when its editor
   // exported it in a heading tag. Do not classify from bold text alone.
   const prose=method==='wechat'&&text.length>=80&&(text.match(/[。！？!?；;]/g)||[]).length>=2&&!/^(?:第[一二三四五六七八九十\d]+[章节]|[一二三四五六七八九十\d]+[、.．])/.test(text);
   if(normal||prose||n.querySelector('p,div,section,h1,h2,h3,h4,h5,h6'))return '\n\n'+content.trim()+'\n\n';
   return '\n\n'+'#'.repeat(Number(n.nodeName[1]))+' '+content.trim().replace(/\n+/g,' ')+'\n\n';
  }});
  td.addRule('wechatCode',{filter:n=>n.nodeName==='PRE',replacement:(content,n)=>{const lines=n.querySelectorAll('code');let text=lines.length>1?[...lines].map(x=>x.textContent).join('\n'):n.textContent;const lang=(n.className+' '+(lines[0]?.className||'')).match(/(?:language-|lang-)([\w+-]+)/)?.[1]||'';const fence='`'.repeat(Math.max(3,...(text.match(/`+/g)||[]).map(v=>v.length+1)));return '\n\n'+fence+lang+'\n'+text.replace(/\n+$/,'')+'\n'+fence+'\n\n';}});
  let note=td.turndown(body).trim();let inFence=null,empty=false;note=note.split('\n').filter(line=>{const f=/^\s*(`{3,}|~{3,})/.exec(line);if(f){if(!inFence)inFence=f[1];else if(f[1][0]===inFence[0]&&f[1].length>=inFence.length)inFence=null;empty=false;return true;}if(inFence)return true;if(!line.trim()){if(empty)return false;empty=true;return true;}empty=false;return true;}).map(line=>line.trim()?line:'').join('\n');if(note.replace(new RegExp(prefix+'IMAGE\\d+END','g'),'').replace(/[\s#*_`>~-]/g,'').length<20)throw Error('没有足够的正文内容，未把空页面或摘要保存为文章');if(note.length>1000000)throw Error('正文超过 100 万字符，请拆分后导入');
  if(/(付费阅读|购买后阅读|订阅后阅读|试看结束|此内容为付费内容)/.test(body.textContent))warnings.push('页面可能包含付费或试看限制，当前仅能导入实际显示的部分。');
  return {url,title,author,publishedAt,platform,method,note,remoteImages,warnings:[...new Set(warnings)],blocks:body.querySelectorAll('p,h1,h2,h3,h4,pre,li').length};
 }
 function fromReader(data){
  const url=canonical(data?.url),title=String(data?.title||'').trim().slice(0,300);if(!url||!title||/^(安全验证|访问验证|登录|验证码|Just a moment|Access Denied)/i.test(title))throw Error('联网提取未返回有效文章');let note=String(data.markdown||'');if(note.length<80||note.length>1000000)throw Error('联网提取的正文为空或超过上限');
  const remoteImages=[],prefix='ZHISHIARTICLE'+Math.random().toString(36).slice(2).toUpperCase();let fence=null;
  note=note.split('\n').map(line=>{const m=/^\s*(`{3,}|~{3,})/.exec(line);if(m){if(!fence)fence=m[1];else if(m[1][0]===fence[0]&&m[1].length>=fence.length)fence=null;return line;}if(fence)return line;
   line=line.replace(/\[([^\]\n]+)\]\(https:\/\/zhida\.zhihu\.com\/[^\s)]+\)/g,'$1');
   return line.replace(/!\[([^\]\n]*)\]\((https?:\/\/[^\s)]+)(?:\s+"[^"\n]*")?\)/g,(match,alt,src)=>{if(remoteImages.length>=100)throw Error('本文超过 100 张图片，请拆分后导入');const image=canonical(src.replace(/^http:/,'https:'));if(!image)return '[图片地址不可用]';const marker=prefix+'IMAGE'+remoteImages.length+'END';remoteImages.push({url:image,marker,alt:alt.slice(0,100)});return marker;});
  }).join('\n');
  return {url,title,author:String(data.author||''),publishedAt:String(data.publishedAt||''),platform:new URL(url).hostname.endsWith('zhihu.com')?'知乎':'网页',method:'jina-reader',note,remoteImages,blocks:0,warnings:['通过 Jina 联网提取，请核对正文与原文是否一致。']};
 }
 const api={canonical,links,intent,extract,fromReader};root.ArticleParser=api;if(typeof module!=='undefined')module.exports=api;
})(typeof window==='undefined'?globalThis:window);
