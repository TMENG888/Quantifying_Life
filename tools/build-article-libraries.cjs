// Rebuild the phone-only extraction bundle from pinned upstream packages.
// npm install --prefix E:/Codex/work/<task>/deps @mozilla/readability@0.6.0 turndown@7.2.0 turndown-plugin-gfm@1.0.2
// node tools/build-article-libraries.cjs E:/Codex/work/<task>/deps/node_modules
const fs=require('fs'),path=require('path'),esbuild=require('esbuild');
if(!process.argv[2])throw Error('Pass the external node_modules directory');
const modules=path.resolve(process.argv[2]),assets=path.resolve(__dirname,'../app/src/main/assets');
for(const [name,version] of [['@mozilla/readability','0.6.0'],['turndown','7.2.0'],['turndown-plugin-gfm','1.0.2']]){
 const pkg=JSON.parse(fs.readFileSync(path.join(modules,name,'package.json'),'utf8'));if(pkg.version!==version)throw Error(name+' must be '+version);
}
const source=(name)=>JSON.stringify(path.join(modules,name).replaceAll('\\','/'));
esbuild.buildSync({stdin:{contents:`export {Readability} from ${source('@mozilla/readability/index.js')};export {default as TurndownService} from ${source('turndown/lib/turndown.browser.es.js')};export {gfm} from ${source('turndown-plugin-gfm/lib/turndown-plugin-gfm.es.js')};`,resolveDir:process.cwd()},bundle:true,format:'iife',globalName:'ArticleLibraries',platform:'browser',target:'chrome100',minify:true,outfile:path.join(assets,'vendor/article-libraries.js')});
for(const [name,file] of [['readability','@mozilla/readability/LICENSE.md'],['turndown','turndown/LICENSE'],['turndown-gfm','turndown-plugin-gfm/LICENSE']])fs.copyFileSync(path.join(modules,file),path.join(assets,'licenses',name+'.txt'));
