const fs=require('node:fs'),path=require('node:path');
const root=path.resolve(__dirname,'..'),base=path.join(root,'knowledge/meihua'),catalog=JSON.parse(fs.readFileSync(path.join(base,'catalog.json'),'utf8'));
const ids=new Set(catalog.pages.map(p=>p.id));if(ids.size!==catalog.pages.length)throw Error('Duplicate knowledge page');
fs.mkdirSync(path.join(base,'wiki'),{recursive:true});
for(const page of catalog.pages){page.sourceId=page.sourceId||'zhihu-695975959';if(!page.text||!catalog.sources.some(s=>s.id===page.sourceId)||page.links.some(id=>!ids.has(id)))throw Error('Invalid knowledge page '+page.id);page.path='wiki/'+page.id+'.md';const source=catalog.sources.find(s=>s.id===page.sourceId);fs.writeFileSync(path.join(base,page.path),'# '+page.title+'\n\n整理摘要：'+page.text+'\n\n来源：['+source.title+']('+source.url+') · '+page.location+'\n\n关联：'+page.links.map(id=>'['+id+']('+id+'.md)').join('、')+'\n');}
const target=path.join(root,'app/src/main/assets/external-knowledge/meihua');fs.mkdirSync(target,{recursive:true});fs.writeFileSync(path.join(target,'index.json'),JSON.stringify(catalog,null,2)+'\n');console.log('Built '+catalog.pages.length+' verified Meihua reference pages');
