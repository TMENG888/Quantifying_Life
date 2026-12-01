const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
function harness(){
 const state={page:'tasks'},editor={open:true,addEventListener(){},classList:{add(){},remove(){}}},error={hidden:true,isConnected:true,focus(){}};
 const form={querySelectorAll:()=>[],querySelector:()=>error},registry={editor,'growth-picker-form':form,'growth-picker-close':{},'growth-picker-search':{},'growth-picker-none':{}};let renders=0,response={nodes:[],links:[],revision:0},failure=null;
 const document={getElementById:id=>registry[id],querySelectorAll:()=>[],addEventListener(){},body:{appendChild:node=>{registry[node.id]=node;node.isConnected=true;}},createElement:()=>({setAttribute(){},addEventListener(){},showModal(){this.open=true;},close(){this.open=false;},remove(){delete registry[this.id];this.isConnected=false;},querySelectorAll:()=>[]})};
 const window={GoalTasksUI:{open(){}},LifeDomain:{uid:()=> 'new-ability'},scrollTo(){}};
 const context={window,document,Date,Set,Map};for(const name of ['goal-domain','ability-growth-domain','ability-growth'])vm.runInNewContext(fs.readFileSync('app/src/main/assets/'+name+'.js','utf8'),context);
 window.AbilityGrowthUI.init({state,esc:v=>String(v??'').replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/"/g,'&quot;'),render:()=>renders++,api:async(name)=>{if(failure)throw failure;return name==='goalTasks'?{items:[]}:response;},editorFrame(){throw Error('must not replace the task editor');},go:page=>state.page=page,toast(){}});
 return {ui:window.AbilityGrowthUI,state,editor,form,registry,setResponse:r=>response=r,setFailure:f=>failure=f,renders:()=>renders};
}
test('loading failure propagates to the task editor and does not mark an empty snapshot loaded',async()=>{
 const h=harness();h.setFailure(Error('offline'));await assert.rejects(h.ui.load({render:false}),/offline/);assert.equal(h.state.abilityGrowthLoaded,undefined);h.setFailure(null);await h.ui.load({render:false});assert.equal(h.state.abilityGrowthLoaded,true);
});
test('optional picker preserves the open task form and permits leaf abilities at any depth',async()=>{
 const h=harness();h.setResponse({nodes:[{id:'domain',title:'Domain',parentId:''},{id:'branch',title:'Branch',parentId:'domain'},{id:'leaf',title:'<Leaf>',parentId:'branch'},{id:'empty-domain',title:'Empty domain',parentId:''}],links:[],revision:77});await h.ui.load({render:false});let result;
 h.ui.choose(['leaf'],(ids,revision)=>result={ids,revision});const html=h.registry['ability-picker'].innerHTML;assert.match(html,/name="ability" value="leaf" checked/);assert.doesNotMatch(html,/name="ability" value="(?:domain|branch)"/);assert.match(html,/name="ability" value="empty-domain"/);assert.match(html,/&lt;Leaf>/);assert.equal(h.registry.editor,h.editor);assert.equal(h.editor.open,true);
 await h.form.onsubmit({preventDefault(){}});assert.equal(result.revision,77);assert.equal(result.ids.length,0,'the user may clear every association');assert.equal(h.registry['ability-picker'],undefined);assert.equal(h.editor.open,true);
});
test('hardware back closes the optional picker before the underlying task editor',async()=>{
 const h=harness();await h.ui.load({render:false});h.ui.choose([],()=>{});assert.equal(h.ui.back(),true);assert.equal(h.registry['ability-picker'],undefined);assert.equal(h.editor.open,true);assert.equal(h.ui.back(),false);
});
