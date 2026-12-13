(function(root){
 'use strict';
 const D=root.StudyAssessmentDomain,esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 let env,current;const jobs=new Map(),queues=new Map();
 const $=s=>current?.dialog.querySelector(s),date=t=>new Date(t).toLocaleString('zh-CN',{month:'numeric',day:'numeric',hour:'2-digit',minute:'2-digit'});
 const call=p=>env.api('studyAssessment',p),active=s=>current===s&&s.dialog.isConnected;
 const examIcons={prev:'back',next:'next',review:'review',retest:'reload',history:'history',create:'new-card',more:'down',stop:'stop',retry:'reload',result:'document',delete:'trash'};
 const button=(action,label,cls='')=>{
   const glyph=action==='next'&&label==='提交评阅'?'check':examIcons[action];
   const attrs=glyph?' data-glyph="'+glyph+'" title="'+esc(label)+'"':'';
   return `<button type="button" data-exam-action="${action}" class="${cls}"${attrs}>${glyph?'<span class="action-caption">'+esc(label)+'</span>':label}</button>`;
 };
 function tell(message){const node=$('[data-exam-status]');if(node){node.textContent=message;node.hidden=!message;}}
 function paintIf(exam){if(current?.exam?.id===exam.id&&current.exam.revision<=exam.revision){current.exam=exam;paint();}}
 function save(exam,patch){const run=async()=>{const value=typeof patch==='function'?patch(exam):patch;const beforeAnswers=JSON.stringify(exam.answers);const next=await call({command:'save',recordId:exam.recordId,id:exam.id,expectedRevision:exam.revision,exam:{...exam,...D.copy(value)}});const unsaved=JSON.stringify(exam.answers)!==beforeAnswers&&!next.submittedAt?exam.answers:null;Object.assign(exam,next);if(unsaved)exam.answers=unsaved;return exam;};const promise=(queues.get(exam.id)||Promise.resolve()).catch(()=>{}).then(run);queues.set(exam.id,promise);promise.finally(()=>{if(queues.get(exam.id)===promise)queues.delete(exam.id);}).catch(()=>{});return promise;}
 function draft(s){clearTimeout(s.timer);if(!s.exam||s.exam.submittedAt)return Promise.resolve();if(!s.dirty)return queues.get(s.exam.id)||Promise.resolve();const answers=D.copy(s.exam.answers);s.dirty=false;return save(s.exam,{answers}).then(()=>{if(active(s))tell('');}).catch(error=>{s.dirty=true;if(active(s))tell('作答未保存：'+error.message);throw error;});}
 async function close(){const s=current;if(!s)return false;try{await draft(s);}catch{return true;}if(!active(s))return true;s.dialog.close();s.dialog.remove();current=null;return true;}
 function back(){if(!current)return false;close();return true;}
 function dispose(){const s=current;if(!s)return;draft(s).catch(error=>env.toast('考核作答未保存：'+error.message));s.dialog.close();s.dialog.remove();current=null;}
 async function list(s,more=false){try{await draft(s);const data=await call({recordId:s.recordId,command:'list',offset:more?s.rows.length:0});if(!active(s))return;s.rows=more?s.rows.concat(data.items):data.items;s.hasMore=data.hasMore;s.exam=null;paint();}catch(error){if(active(s))tell(error.message);}}
 async function select(s,id){try{const exam=await call({recordId:s.recordId,command:'get',id});if(!active(s))return;if(['generating','grading'].includes(exam.status)&&!jobs.has(id)){await save(exam,{status:'failed',error:'上次操作已中断，已保存的试题与答案仍在，可重试'});}s.exam=exam;s.index=0;s.gradeIndex=undefined;paint();}catch(error){if(active(s))tell(error.message);}}
 function busy(exam){return jobs.has(exam.id)||['generating','grading'].includes(exam.status);}
 async function create(s,parentId){if(s.starting)return;s.starting=true;tell('正在准备文章…');try{await draft(s);const exam=await call({recordId:s.recordId,command:'create',id:'exam-'+Date.now().toString(36)+'-'+Math.random().toString(36).slice(2),...(parentId?{parentId}:{})});if(active(s)){s.exam=exam;s.index=0;s.gradeIndex=undefined;}await generate(exam);}catch(error){if(active(s))tell(error.message);}finally{s.starting=false;}}
 async function generate(exam){if(jobs.has(exam.id))return;const token={label:'正在提炼目标与出题…'};jobs.set(exam.id,token);try{
   D.sourceCheck(exam.source);await save(exam,{status:'generating',stage:'generate',error:''});paintIf(exam);
   let paper,candidate,response,problem,audit;
   for(let attempt=0;attempt<3;attempt++){
    const request=D.generationRequest(exam);if(problem)request.messages.push({role:'user',content:JSON.stringify({correctionRequest:'上一份试卷未通过检查，请按指出的问题重新生成完整试卷。不要照搬不合理的扣分项。',issues:problem,previousPaper:D.paperForModel(candidate||paper)})});
    token.label=attempt?'正在修订试题…':'正在提炼目标与出题…';paintIf(exam);
    response=await env.api('ask',request);if(jobs.get(exam.id)!==token)return;
    try{
     candidate=D.parse(response);if(candidate.formatVersion!==2)throw Error('新试卷必须使用formatVersion=2的多题型结构');paper=D.validatePaper(candidate,exam.source,exam.previousQuestions||[]);
     token.label='正在审查试题与评分依据…';paintIf(exam);
     const auditResponse=await env.api('ask',D.auditRequest(exam,paper));if(jobs.get(exam.id)!==token)return;audit=D.validateAudit(D.parse(auditResponse),paper);
     if(!audit.approved)throw Error('审题未通过：'+audit.issues.join('；'));
     break;
    }catch(error){problem=error.message;if(attempt===2)throw error;}
   }
   await save(exam,{status:'ready',paper,audit,model:response.model||'',answers:{},error:''});
  }catch(error){if(jobs.get(exam.id)===token){try{await save(exam,{status:'failed',error:error.message||'生成失败，请重试'});}catch(storeError){env.toast(storeError.message);}}}
  finally{if(jobs.get(exam.id)===token){jobs.delete(exam.id);paintIf(exam);}}
 }
 async function grade(exam,reviewRequest=''){
  if(jobs.has(exam.id))return;const token={label:reviewRequest?'正在按原标准复核…':'正在逐项评阅作答…'};jobs.set(exam.id,token);
  try{const answers=D.answersFor(exam.paper,exam.answers);await save(exam,{answers,submittedAt:exam.submittedAt||Date.now(),status:'grading',stage:'grade',reviewRequest,error:''});paintIf(exam);
   let result,model='本机判分',problem;
   if(!D.needsAI(exam.paper,answers).length)result=D.validateGrade({items:[]},exam.paper,answers);
   else for(let attempt=0;attempt<2;attempt++){
    const request=D.gradingRequest(exam);if(problem)request.messages.push({role:'user',content:'上次评卷校验失败，请按冻结标准重新完整评阅。校验问题：'+problem});
    const response=await env.api('ask',request);if(jobs.get(exam.id)!==token)return;model=response.model||'';
    try{result=D.validateGrade(D.parse(response),exam.paper,answers);break;}catch(error){problem=error.message;if(attempt===1)throw error;}
   }
   if(reviewRequest){token.label='正在核查题目与评分标准…';paintIf(exam);const auditResponse=await env.api('ask',D.auditRequest(exam,exam.paper));if(jobs.get(exam.id)!==token)return;result.reviewAudit=D.validateAudit(D.parse(auditResponse),exam.paper);if(!result.reviewAudit.approved){result.needsReview=true;result.objectives=result.objectives.map(o=>({...o,status:'待复核'}));}}
   const revision={...result,createdAt:Date.now(),model,reviewRequest};await save(exam,{status:'complete',grades:[...exam.grades,revision],error:''});
  }catch(error){if(jobs.get(exam.id)===token){try{await save(exam,{status:'failed',error:error.message||'评卷失败，请重试'});}catch(storeError){env.toast(storeError.message);}}}
  finally{if(jobs.get(exam.id)===token){jobs.delete(exam.id);if(current?.exam?.id===exam.id)current.gradeIndex=undefined;paintIf(exam);}}
 }
 function objectives(exam){return `<section id="exam-objectives" class="exam-objectives" aria-label="本次学习目标" hidden>${exam.paper.plan?`<p class="exam-note">${esc(exam.paper.plan.reason)}</p>`:''}${exam.paper.objectives.map(o=>`<p>${esc(o.description)}</p>`).join('')}</section>`;}
 function contextWarning(s,exam){const record=env.state.records.find(r=>r.id===s.recordId);return record&&(record._summary?Number(record.updatedAt||0)!==Number(exam.source.version||0):(record.title!==exam.source.title||record.note!==exam.source.note))?'<p class="exam-note">文章已修改。本次试题仍对应出题时的原文；新建考核将使用最新内容。</p>':'';}
 function sourceHTML(q){return `<details class="exam-source"><summary>原文依据</summary><blockquote>${esc(q.source.quote)}</blockquote></details>`;}
 function questionView(s,exam){const q=exam.paper.questions[s.index],answer=exam.answers[q.id]||'';return `<div class="exam-question-heading exam-question-toolbar"><span>第 ${s.index+1} / ${exam.paper.questions.length} 题</span><span>${D.types.labels[q.type]} · ${q.maxPoints} 分</span><button type="button" class="exam-goals-toggle" data-exam-action="goals" aria-expanded="false" aria-controls="exam-objectives" aria-label="查看 ${exam.paper.objectives.length} 个学习目标" title="查看 ${exam.paper.objectives.length} 个学习目标" data-glyph="flag"><span class="action-caption">目标</span></button></div>${objectives(exam)}<h2 id="exam-question">${esc(q.prompt)}</h2><p class="exam-note exam-scoring-rule">${esc(D.types.rule(q))}</p>${root.StudyAssessmentInputs.render(q,answer,esc)}<div class="exam-stepper">${button('prev','上一题')}${button('next',s.index===exam.paper.questions.length-1?'提交评阅':'下一题','exam-primary')}</div><p class="exam-note" data-exam-progress>已答 ${exam.paper.questions.filter(q=>D.types.hasAnswer(q,exam.answers[q.id]||'')).length} / ${exam.paper.questions.length} 题 · 作答自动保存</p>`;}
 function resultView(s,exam){const index=s.gradeIndex??exam.grades.length-1,g=exam.grades[index];return `<div class="exam-result-head"><span>${g.needsReview?'暂计得分 · 有待复核项':'本次得分'}</span><strong>${g.percent}<small> / 100</small></strong><p>${g.points} / ${g.maxPoints} 原始分 · 仅反映本次作答</p></div>${g.reviewAudit&&!g.reviewAudit.approved?`<aside class="exam-error"><h3>试卷有待复核</h3>${g.reviewAudit.issues.map(i=>`<p>${esc(i)}</p>`).join('')}<p>原标准与历史成绩保留。可换题再测，暂不据此判定掌握情况。</p></aside>`:''}${exam.grades.length>1?`<label class="exam-input-label">评阅版本<select data-grade-version>${exam.grades.map((v,i)=>`<option value="${i}" ${i===index?'selected':''}>${i===0?'初次评阅':'复核 '+i} · ${date(v.createdAt)}</option>`).join('')}</select></label>`:''}<details class="exam-mastery"><summary>学习目标表现 · ${g.objectives.filter(o=>o.status==='本次已答对').length} / ${g.objectives.length} 本次已答对</summary>${g.objectives.map(o=>`<div><p>${esc(exam.paper.objectives.find(x=>x.id===o.id)?.description)}</p><span>${esc(o.status)}</span></div>`).join('')}</details>${g.questions.map((v,i)=>{const q=exam.paper.questions.find(q=>q.id===v.questionId),answer=exam.answers[q.id],display=D.types.display(q,answer||'');return `<section class="exam-feedback"><div class="exam-question-heading"><span>第 ${i+1} 题</span><span>${v.needsReview?'待复核 · ':''}${v.points} / ${v.maxPoints} 分</span></div><h3>${esc(q.prompt)}</h3><details><summary>我的作答</summary><p class="exam-answer-copy">${esc(display||'未作答')}</p></details><p>${esc(v.feedback)}</p><div class="exam-hint"><strong>再想一步</strong><p>${esc(v.hint)}</p></div>${v.reviewReason?`<p class="exam-error">${esc(v.reviewReason)}</p>`:''}<details><summary>评分依据与参考答案</summary>${v.criteria.map(c=>{const rule=q.criteria.find(r=>r.id===c.criterionId);return `<div class="exam-criterion"><strong>${esc(rule.description)} · ${c.points} / ${c.maxPoints}</strong><p>${esc(c.reason)}</p>${c.quote?`<blockquote>${esc(c.quote)}</blockquote>`:''}<p class="exam-note">满分：${esc(rule.fullCredit)}<br>半分：${esc(rule.partialCredit)}<br>其他表达：${esc(rule.acceptableAlternatives)}<br>关键错误：${esc(rule.criticalError)}</p></div>`;}).join('')}<p class="exam-answer-copy">${esc(q.referenceAnswer)}</p></details>${sourceHTML(q)}</section>`;}).join('')}<details class="exam-review"><summary>对评卷有疑问？</summary><label class="exam-input-label" for="exam-review">指出题号或不同解法</label><textarea id="exam-review" maxlength="1000" rows="3" placeholder="例如：第2题用了另一种表达，请检查是否等价"></textarea>${button('review','按原标准复核')}<p class="exam-note">保留初次答案与历次评卷，不改动原评分标准。</p></details><div class="exam-bottom-actions">${button('retest','换题再测','exam-primary')}${button('history','返回历史')}</div>`;}
 function paint(){const s=current;if(!s)return;const exam=s.exam,main=$('.exam-main'),top=main.scrollTop;
  $('.exam-header-title').textContent=exam?exam.paper?.title||'文章考核':'文章考核';$('.exam-subtitle').textContent=s.title;
  let html='';if(!exam){html=`<div class="exam-intro"><h2>读懂了，试着用出来。</h2><p>AI 根据篇幅与内容，安排适合的题量和题型。</p>${s.policy?`<p class="exam-note">正文约 ${s.policy.characters} 字 · 建议 ${s.policy.suggestedMin}～${s.policy.maxQuestions} 题，按内容调整</p>`:''}${button('create','生成试题','exam-primary')}</div>${s.rows.length?'<h3 class="exam-history-title">这篇文章的考核</h3>':''}<div class="exam-history">${s.rows.map(x=>`<button type="button" data-exam-id="${esc(x.id)}"><span>${date(x.createdAt)}<small>${x.questionCount?x.questionCount+' 道题':'试题准备中'}</small></span><b>${x.status==='complete'?x.percent+' 分':({ready:'继续作答',failed:'重试',grading:'评阅中',generating:'出题中'})[x.status]||'查看'} ›</b></button>`).join('')}</div>${s.hasMore?button('more','加载更早考核'):''}`;}
  else{
   html=contextWarning(s,exam);if(exam.source.hasImages)html+='<p class="exam-note">本次考核基于文字正文，配图内容未纳入。</p>';
   if(busy(exam))html+=`<div class="exam-loading" role="status"><span class="exam-pulse" aria-hidden="true"></span><h2>${esc(jobs.get(exam.id)?.label||'正在处理…')}</h2><p>可以返回文章，稍后从考核历史继续。</p>${button('stop','停止本次处理')}</div>`;
   else if(exam.status==='failed')html+=`<div class="exam-loading"><h2>${exam.paper?'评阅未完成':'试题未生成'}</h2><p class="exam-error">${esc(exam.error)}</p>${button('retry','重试','exam-primary')}${exam.grades.length?button('result','查看上次评卷'):''}</div>`;
   else if(exam.status==='complete')html+=resultView(s,exam);
   else html+=questionView(s,exam);
   html+=`<div class="exam-tail">${button('history','考核历史')}${!busy(exam)?button('delete','删除本次考核'):''}</div>`;
  }
  main.innerHTML=html;main.scrollTop=s.keepScroll?top:0;s.keepScroll=false;tell('');
  if(exam?.status==='ready'&&!busy(exam)){const q=exam.paper.questions[s.index];const change=value=>{exam.answers[q.id]=value;const progress=$('[data-exam-progress]');if(progress)progress.textContent='已答 '+exam.paper.questions.filter(q=>D.types.hasAnswer(q,exam.answers[q.id]||'')).length+' / '+exam.paper.questions.length+' 题 · 作答自动保存';s.dirty=true;clearTimeout(s.timer);s.timer=setTimeout(()=>draft(s).catch(()=>{}),450);};root.StudyAssessmentInputs.bind(main,q,exam.answers[q.id]||'',change,esc);$('[data-exam-action="prev"]').disabled=s.index===0;}
  const versions=$('[data-grade-version]');if(versions)versions.onchange=()=>{s.gradeIndex=Number(versions.value);paint();};
 }
 async function handle(s,action){const exam=s.exam,nav=action==='next'||action==='prev';if(nav&&s.navigating)return;if(nav)s.navigating=true;try{
   if(action==='goals'){const panel=$('#exam-objectives'),toggle=$('[data-exam-action=goals]');if(panel&&toggle){panel.hidden=!panel.hidden;toggle.setAttribute('aria-expanded',String(!panel.hidden));}return;}
   if(action==='create')return create(s);
   if(action==='history')return list(s);
   if(action==='more')return list(s,true);
   if(action==='prev'||action==='next'){await draft(s);if(!active(s))return;if(action==='prev'){s.index=Math.max(0,s.index-1);paint();}else if(s.index<exam.paper.questions.length-1){s.index++;paint();}else{const missing=exam.paper.questions.filter(q=>!D.types.complete(q,exam.answers[q.id]||'')).length;if(missing&&!await env.confirm('还有 '+missing+' 道题尚未答完整','空白部分记0分；已答部分按各题规则评分，仍然提交吗？'))return;await grade(exam);}return;}
   if(action==='retry'){if(exam.submittedAt)return grade(exam,exam.reviewRequest||'');if(exam.paper){await save(exam,{status:'ready',error:''});paintIf(exam);return;}return generate(exam);}
   if(action==='result'){s.exam={...exam,status:'complete'};paint();return;}
   if(action==='review'){const text=$('#exam-review').value.trim();if(!text){tell('请说明希望复核哪一道题或哪一点');return;}return grade(exam,text);}
   if(action==='retest')return create(s,exam.id);
   if(action==='stop'){jobs.delete(exam.id);await save(exam,latest=>({status:latest.paper&&!latest.submittedAt?'ready':'failed',error:'已停止；可以重试，已有作答保留'}));paintIf(exam);return;}
   if(action==='delete'&&await env.confirm('删除本次考核？','只删除这份试卷和作答，文章保留。')){await draft(s);await call({command:'delete',recordId:s.recordId,id:exam.id,expectedRevision:exam.revision});return list(s);}
  }catch(error){if(active(s))tell(error.message);}finally{if(nav)s.navigating=false;}
 }
 async function open(){if(current)return;try{const target=root.RecordEditor.assessmentTarget();const dialog=document.createElement('dialog');dialog.id='study-assessment';dialog.className='study-assessment';dialog.setAttribute('aria-label','文章考核');dialog.innerHTML='<header class="exam-header"><button type="button" data-exam-close aria-label="返回文章" title="返回文章" data-glyph="back"><span class="action-caption">‹</span></button><div><strong class="exam-header-title">文章考核</strong><span class="exam-subtitle"></span></div></header><main class="exam-main"></main><p data-exam-status role="status" aria-live="polite" hidden></p>';(document.querySelector('#editor[open]')||document.body).append(dialog);const s={dialog,recordId:target.recordId,title:target.title,rows:[],exam:null,index:0};try{s.policy=D.questionPolicy(env.state.records.find(r=>r.id===s.recordId)||{});}catch{}current=s;dialog.addEventListener('cancel',event=>{event.preventDefault();close();});dialog.addEventListener('click',event=>{if(event.target.closest('[data-exam-close]')){close();return;}const item=event.target.closest('[data-exam-id]');if(item){select(s,item.dataset.examId);return;}const b=event.target.closest('[data-exam-action]');if(b&&!b.disabled)handle(s,b.dataset.examAction);});dialog.showModal();paint();tell('正在读取考核…');await list(s);}catch(error){env.toast(error.message);}}
 root.StudyAssessment={init:e=>{env=e;},open,back,dispose,active:()=>!!current};
})(window);
