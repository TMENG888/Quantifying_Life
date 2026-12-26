(function (root) {
  'use strict';
  let env,
    model,
    host,
    navObserver,
    shadow,
    a,
    dialog,
    sourceIntent,
    stack = [{ page: 'knowledge' }];
  const q = (selector) => shadow.querySelector(selector);
  const uid = () => root.LifeDomain.uid();
  const esc = (s) =>
    String(s).replace(
      /[&<>"']/g,
      (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c],
    );
  const b = (label, action, cl = '') =>
    '<button type="button" class="' + cl + '" data-action="' + esc(action) + '">' + label + '</button>';
  const row = (s, action) => b(s, action, 'entry');
  const sopCopy = (value) => JSON.parse(JSON.stringify(value));
  function sopStep(title, input = '', standard = '', product = '', evaluation = '') {
    return { id: uid(), title, input, standard, product, evaluation };
  }
  function makeSop(title, goal) {
    return {
      id: uid(),
      title,
      active: 1,
      versions: [{ number: 1, parent: null, goal, steps: [] }],
      history: [],
    };
  }
  const sopFields = [
    ['title', '环节名称'],
    ['input', '输入'],
    ['standard', '执行标准'],
    ['product', '工作产物'],
    ['evaluation', '评价'],
  ];
  const sopFormField = (key, label, value = '', required = false) =>
    '<label class="field"><span>' +
    label +
    '</span><textarea name="' +
    key +
    '" rows="2" ' +
    (required ? 'required' : '') +
    '>' +
    esc(value) +
    '</textarea></label>';
  const sopInputSource = (step) => '来自「' + step.title + '」的工作产物';
  const missingSopProduct = '上一步尚未填写工作产物';
  function sopStepDetails(steps, index, linked = true) {
    const step = steps[index];
    const input = linked ? root.PersonalKnowledgeData.sopStepInput(steps, index) : { value: step.input };
    const fields = [
      ['输入', input.value || (input.previous ? missingSopProduct : ''), input.previous ? sopInputSource(input.previous) : ''],
      ['补充输入', input.supplement],
      ...sopFields.slice(2).map(([key, label]) => [label, step[key]]),
    ];
    const details = fields.filter(([, text]) => text).map(([label, text, source]) =>
      '<div><dt>' + label + '</dt><dd>' +
      (source ? '<small class="sop-input-source">' + esc(source) + '</small>' : '') + esc(text) + '</dd></div>').join('');
    return details ? '<dl class="sop-petals">' + details + '</dl>' : '';
  }
  function sopForm(title, body, onSubmit) {
    if (dialog.open) dialog.close();
    overlay(
      title,
      '<form class="sop-form">' +
        body +
        '<div class="actions"><button class="primary" title="保存" data-glyph="check"><span class="action-caption">保存</span></button></div></form>',
    );
    q('dialog form').onsubmit = (e) => {
      e.preventDefault();
      const data = Object.fromEntries(new FormData(e.currentTarget));
      Object.keys(data).forEach((k) => (data[k] = String(data[k]).trim()));
      if (!onSubmit(data)) return;
      save();
      dialog.close();
      render();
    };
  }
  function sopPanel(title, body) {
    if (dialog.open) dialog.close();
    overlay(title, body);
  }
  function sopActive(sop) {
    return sop.versions.find((ver) => ver.number === sop.active);
  }
  function sopPage(sop, v) {
    const ver = sopActive(sop);
    const logs = sop.history.map((r, i) => ({ r, i })).filter(({ r }) => r.version === ver.number);
    const snapshots = new Map((sop.sessions || []).map(s => [s.id, s.snapshot]));
    const history = logs.length
      ? '<details class="sop-history"><summary>历次反馈 · ' + logs.length + '</summary>' +
        logs.reverse().map(({ r, i }) => {
          const step = snapshots.get(r.sessionId)?.steps.find(s => s.id === r.stepId);
          return row('<small>' + esc(step?.title || '整个流程') + ' · ' +
            esc(r.when ? new Date(r.when).toLocaleString('zh-CN') : '历史反馈') +
            '</small><span>' + esc(r.note || r.output || '实践反馈') + '</span>', 'sopHistory:' + i);
        }).join('') + '</details>'
      : '';
    const steps = ver.steps.map((step, index) => {
      const open = v.openStep === step.id;
      const detailsId = 'sop-step-details-' + index;
      const number = String(index + 1).padStart(2, '0');
      const fields = open ? sopStepDetails(ver.steps, index) : '';
      const cards = open ? stepCards(step) : '';
      const tools = open
        ? '<div class="sop-step-tools">' +
          icon('feedback', '记录反馈', 'sopLog', '反馈') +
          icon('link', '关联知识卡', 'sopCards:' + index, '关联') +
          icon('edit', '编辑环节', 'sopEdit:' + index, '编辑') +
          '</div>'
        : '';
      return '<li class="step">' +
        '<button class="step-toggle" type="button" data-action="sopStep:' + index + '" aria-expanded="' + open +
        '" aria-controls="' + detailsId + '"><span class="step-index">' + number + '</span>' +
        '<span class="step-caption"><strong>' + esc(step.title) + '</strong>' +
        (!open && step.product ? '<small>产物 · ' + esc(step.product) + '</small>' : '') + '</span></button>' +
        '<div id="' + detailsId + '"' + (open ? ' class="sop-spec">' : ' hidden>') +
        fields +
        (cards ? '<div class="sop-card-links">' + cards + '</div>' : '') + tools + '</div></li>';
    }).join('');
    return '<div class="sop-heading"><h1>' + esc(sop.title) + '</h1>' +
      (ver.goal ? '<p class="sop-goal">' + esc(ver.goal) + '</p>' : '') + '</div>' +
      (steps ? '<ol class="sop-route">' + steps + '</ol>' : '') +
      (ver.steps.length ? icon('add-circle','添加环节','sopAdd') : icon('add-circle','添加第一个环节','sopAdd')) +
      history;
  }
  function sopDiff(a, bv) {
    const lines = [];
    function add(label, left, right) {
      if (left === right) return;
      lines.push(
        '<div class="sop-diff"><strong>' +
          esc(label) +
          '</strong><p><small>V' +
          a.number +
          '</small> ' +
          esc(left || '未填写') +
          '</p><p><small>V' +
          bv.number +
          '</small> ' +
          esc(right || '未填写') +
          '</p></div>',
      );
    }
    add('流程目标', a.goal, bv.goal);
    const old = new Map(a.steps.map((s, index) => [s.id, index])),
      next = new Map(bv.steps.map((s) => [s.id, s]));
    const common = a.steps.filter((s) => next.has(s.id)),
      other = bv.steps.filter((s) => old.has(s.id));
    if (common.some((s, i) => s.id !== other[i]?.id))
      add('环节顺序', common.map((s) => s.title).join(' → '), other.map((s) => s.title).join(' → '));
    const cardNames = (step) =>
      (step.cardIds || []).map((id) => model.cards.find((c) => c.id === id)?.name || id).join('、');
    for (const [index, s] of bv.steps.entries()) {
      const priorIndex = old.get(s.id), prev = a.steps[priorIndex];
      if (!prev) {
        add('新增环节', '', s.title);
        continue;
      }
      add(s.title + ' · 关联知识卡', cardNames(prev), cardNames(s));
      const leftInput = root.PersonalKnowledgeData.sopStepInput(a.steps, priorIndex);
      const rightInput = root.PersonalKnowledgeData.sopStepInput(bv.steps, index);
      add(s.title + ' · 输入', leftInput.value, rightInput.value);
      add(s.title + ' · 输入来源', leftInput.previous?.title, rightInput.previous?.title);
      add(s.title + ' · 补充输入', leftInput.supplement, rightInput.supplement);
      for (const [key, label] of sopFields) if (key !== 'input') add(s.title + ' · ' + label, prev[key], s[key]);
    }
    for (const s of a.steps) if (!next.has(s.id)) add('移除环节', s.title, '');
    return lines.join('') || '<p>两个版本的目标和环节内容相同。</p>';
  }
  function sopStats(sop, ver, scope) {
    const rows = sop.history.filter((r) => r.version === ver.number && (!scope || r.stepId === scope)),
      timed = rows.filter((r) => r.minutes != null),
      batches = rows.filter((r) => r.sent != null && r.replies != null);
    const total = batches.reduce((n, r) => n + r.sent, 0),
      replies = batches.reduce((n, r) => n + r.replies, 0);
    let txt = 'V' + ver.number + ' · ' + rows.length + ' 条反馈';
    if (timed.length)
      txt += ' · 已填耗时 ' + timed.reduce((n, r) => n + r.minutes, 0) + ' 分钟（' + timed.length + ' 条）';
    if (total)
      txt += ' · 已填回复 ' + replies + ' / ' + total + '（' + ((100 * replies) / total).toFixed(1) + '%）';
    return '<p>' + esc(txt) + '</p>';
  }
  function compareSop(sop, left, right) {
    const opts = (sel) =>
      sop.versions
        .map(
          (v) =>
            '<option value="' +
            v.number +
            '" ' +
            (v.number === sel ? 'selected' : '') +
            '>V' +
            v.number +
            '</option>',
        )
        .join('');
    sopPanel(
      '版本对比',
      '<div class="sop-pair"><label>基准版本<select id="sop-left">' +
        opts(left) +
        '</select></label><label>对照版本<select id="sop-right">' +
        opts(right) +
        '</select></label></div><div id="sop-comparison"></div>',
    );
    function draw() {
      const l = sop.versions.find((v) => v.number === +q('#sop-left').value),
        r = sop.versions.find((v) => v.number === +q('#sop-right').value);
      const previous = q('#sop-scope')?.value || '',
        choices = new Map([...l.steps, ...r.steps].map((s) => [s.id, s.title])),
        scope = choices.has(previous) ? previous : '';
      q('#sop-comparison').innerHTML =
        l === r
          ? '<p>请选择两个不同版本。</p>'
          : sopDiff(l, r) +
            '<h2>执行结果</h2><select id="sop-scope" aria-label="按反馈环节比较"><option value="">所有反馈</option>' +
            [...choices]
              .map(
                ([id, title]) =>
                  '<option value="' +
                  esc(id) +
                  '" ' +
                  (id === scope ? 'selected' : '') +
                  '>' +
                  esc(title) +
                  '</option>',
              )
              .join('') +
            '</select>' +
            sopStats(sop, l, scope) +
            sopStats(sop, r, scope);
      if (q('#sop-scope')) q('#sop-scope').onchange = draw;
    }
    q('#sop-left').onchange = q('#sop-right').onchange = draw;
    draw();
  }
  function sopActions(cmd, k, v) {
    if (cmd === 'sopCreate') {
      sopForm(
        '新建 SOP',
        sopFormField('title', 'SOP 名称', '', true) +
          sopFormField('goal', '想达到什么结果？'),
        (d) => {
          if (!d.title) return false;
          if (model.sops.some(s => s.title.trim() === d.title)) {
            const input = q('dialog [name=title]');
            input.setCustomValidity('已有同名 SOP，可在其中添加版本');
            input.reportValidity();
            input.oninput = () => input.setCustomValidity('');
            return false;
          }
          const id = model.sops.push(makeSop(d.title, d.goal)) - 1;
          go('flow', { id });
          return true;
        },
      );
      return;
    }
    if (cmd === 'sopDropFlow' || cmd === 'sopDropFlowConfirm') {
      const item = model.sops[k];
      if (!item) return;
      if (cmd === 'sopDropFlow') {
        sopPanel('删除「' + esc(item.title) + '」？', '<p>将删除这个工作流的全部 ' + item.versions.length +
          ' 个版本和 ' + item.history.length + ' 条反馈。</p>' + b('取消','close') + b('删除工作流','sopDropFlowConfirm:' + k));
        return;
      }
      model.sops.splice(k, 1);
      stack = [{page:'knowledge', shelf:'flows'}];
      dialog.close(); save(); render(); return;
    }
    const sop = model.sops[v.id ?? 0],
      ver = sopActive(sop);
    if (cmd === 'sopStep') {
      const id = ver.steps[k].id;
      v.openStep = v.openStep === id ? null : id;
      render();
      q('[data-action="sopStep:' + k + '"]').focus({ preventScroll: true });
      return;
    }
    if (cmd === 'sopCards') {
      const item = ver.steps[k],
        live = model.cards.filter((c) => !c.deleted);
      sopForm(
        '关联知识卡',
        live.length
          ? live
              .map(
                (c) =>
                  '<label class="step-card-option"><input type="checkbox" name="' +
                  esc(c.id) +
                  '" ' +
                  ((item.cardIds || []).includes(c.id) ? 'checked' : '') +
                  '>' +
                  esc(c.name) +
                  '</label>',
              )
              .join('')
          : '<p>先在「卡片」中写下一个知识点。</p>',
        (d) => {
          item.cardIds = live.filter((c) => d[c.id]).map((c) => c.id);
          return true;
        },
      );
      return;
    }
    if (cmd === 'sopMoveUp' || cmd === 'sopMoveDown' || cmd === 'sopRemove') {
      const next = k + (cmd === 'sopMoveUp' ? -1 : 1);
      if (cmd === 'sopRemove') ver.steps.splice(k, 1);
      else if (next >= 0 && next < ver.steps.length)
        [ver.steps[k], ver.steps[next]] = [ver.steps[next], ver.steps[k]];
      dialog.close();
      save();
      render();
      return;
    }
    if (cmd === 'sopVersions') {
      sopPanel(
        'SOP 版本',
        '<div class="sop-versions">' + sop.versions.slice().reverse().map(version =>
          '<div class="sop-version-item"><button type="button" class="sop-version-row" data-action="sopSwitch:' + version.number +
          '" aria-pressed="' + (version.number === sop.active) + '"><strong>V' + version.number + '</strong><span>' +
          version.steps.length + ' 个环节' + (version.parent ? ' · 源自 V' + version.parent : '') +
          '</span></button>' + icon('trash','删除 V' + version.number,'sopDropVersion:' + version.number) +
          '</div>').join('') + '</div><div class="sop-version-tools">' +
          icon('new-card','新建空白版本','sopBlank') + icon('copy','复制 V' + ver.number,'sopCopy') +
          (sop.versions.length > 1 ? icon('compare','对比版本','sopCompare') : '') +
          icon('edit','编辑版本目标','sopGoal') + '</div>',
      );
      return;
    }
    if (cmd === 'sopDropVersion' || cmd === 'sopDropVersionConfirm') {
      if (!sop.versions.some(item => item.number === k)) return;
      if (sop.versions.length === 1) { sopActions('sopDropFlow',v.id,v); return; }
      if (cmd === 'sopDropVersion') {
        const count = sop.history.filter(item => item.version === k).length;
        sopPanel('删除 V' + k + '？', '<p>将删除这一版的环节和 ' + count + ' 条反馈。</p>' +
          b('取消','sopVersions') + b('删除版本','sopDropVersionConfirm:' + k));
        return;
      }
      PersonalKnowledgeData.removeVersion(sop,k);
      v.openStep = null;
      dialog.close(); save(); render(); sopActions('sopVersions',0,v); return;
    }
    if (cmd === 'sopCopy' || cmd === 'sopBlank') {
      const copying = cmd === 'sopCopy';
      const fresh = copying ? sopCopy(ver) : { goal: '', steps: [] };
      if (!copying) v.openStep = null;
      fresh.number = Math.max(sop.lastVersion || 0,...sop.versions.map((x) => x.number)) + 1;
      fresh.parent = copying ? ver.number : null;
      sop.versions.push(fresh);
      sop.active = fresh.number;
      save();
      dialog.close();
      render();
      return;
    }
    if (cmd === 'sopSwitch') {
      sop.active = k;
      v.openStep = null;
      save();
      dialog.close();
      render();
      return;
    }
    if (cmd === 'sopCompare') {
      compareSop(sop, ver.parent ?? sop.versions.find((x) => x !== ver).number, ver.number);
      return;
    }
    if (cmd === 'sopGoal') {
      sopForm('编辑 V' + ver.number + ' 的目标', sopFormField('goal', '流程目标', ver.goal), (d) => {
        ver.goal = d.goal;
        return true;
      });
      return;
    }
    if (cmd === 'sopEdit' || cmd === 'sopAdd') {
      const item = cmd === 'sopAdd' ? sopStep('') : ver.steps[k];
      const index = cmd === 'sopAdd' ? ver.steps.length : k;
      const input = root.PersonalKnowledgeData.sopStepInput(ver.steps, index, item);
      const inputField = input.previous
        ? '<div class="field"><span>输入 · ' + esc(sopInputSource(input.previous)) + '</span><p class="sop-inherited-input">' +
          esc(input.value || missingSopProduct) + '</p></div>' +
          (input.supplement ? sopFormField('input', '补充输入', input.supplement) : '')
        : sopFormField('input', '输入', item.input);
      sopForm(
        (cmd === 'sopAdd' ? '添加' : '编辑') + '环节 · V' + ver.number,
        sopFormField('title', '环节名称', item.title, true) + inputField +
          sopFields.slice(2).map(([key, label]) => sopFormField(key, label, item[key])).join('') +
          (cmd === 'sopEdit'
            ? '<details><summary>调整环节</summary>' +
              (k ? icon('up','上移','sopMoveUp:' + k) : '') +
              (k + 1 < ver.steps.length ? icon('down','下移','sopMoveDown:' + k) : '') +
              icon('trash','移除环节','sopRemove:' + k) +
              '</details>'
            : ''),
        (d) => {
          if (!d.title) return false;
          Object.assign(item, d);
          if (cmd === 'sopAdd') ver.steps.push(item);
          v.openStep = item.id;
          return true;
        },
      );
      return;
    }
    const r = sop.history[k];
    if (['sopHistory', 'sopFeedbackEdit', 'sopDelete', 'sopDeleteConfirm'].includes(cmd) && r?.version !== ver.number) return;
    if (cmd === 'sopDelete') {
      sopPanel('删除这条反馈？', '<p class="feedback-excerpt">' + esc(r.note || r.output || '实践反馈') + '</p>' +
        b('取消', 'sopHistory:' + k) + b('删除反馈', 'sopDeleteConfirm:' + k));
      return;
    }
    if (cmd === 'sopDeleteConfirm') {
      sop.history.splice(k, 1);
      if (!sop.history.some((entry) => entry.sessionId === r.sessionId))
        sop.sessions = sop.sessions.filter((session) => session.id !== r.sessionId);
      dialog.close();
      save();
      render();
      if (q('.sop-history')) q('.sop-history').open = true;
      return;
    }
    if (cmd === 'sopHistory') {
      const snapshot = sop.sessions.find((x) => x.id === r.sessionId).snapshot,
        selected = snapshot.steps.find((x) => x.id === r.stepId);
      sopPanel(
        '实践反馈 · V' + r.version,
        (r.when ? '<small>' + esc(new Date(r.when).toLocaleString('zh-CN')) + '</small>' : '') +
          '<h2>' +
          esc(selected?.title || '整个流程') +
          '</h2>' +
          (r.output ? '<p class="feedback-body">产物　' + esc(r.output) + '</p>' : '') +
          '<p class="feedback-body">' +
          esc(r.note) +
          '</p>' +
          (r.minutes != null ? '<p>耗时 ' + r.minutes + ' 分钟</p>' : '') +
          (r.sent != null
            ? '<p>投递 ' +
              r.sent +
              ' 份 · ' +
              (r.replies != null ? '收到 ' + r.replies + ' 次回复' : '回复待补') +
              '</p>'
            : '') +
          '<details><summary>查看当时的流程</summary><p>' +
          esc(snapshot.goal) +
          '</p>' +
          snapshot.steps
            .map(
              (s, index) =>
                '<div class="sop-spec"><strong>' +
                esc(s.title) +
                '</strong>' +
                sopStepDetails(snapshot.steps, index, snapshot.linkedInputs === true) +
                '</div>',
            )
            .join('') +
          '</details>' +
          '<div class="actions">' + icon('edit','编辑反馈','sopFeedbackEdit:' + k) + icon('trash','删除','sopDelete:' + k) + '</div>',
      );
      return;
    }
    const number = (key, label, val = '') =>
      '<label class="field"><span>' +
      label +
      '</span><input type="number" min="0" step="1" max="9007199254740991" name="' +
      key +
      '" value="' +
      val +
      '"></label>';
    if (cmd === 'sopLog' || cmd === 'sopFeedbackEdit') {
      const editing = cmd === 'sopFeedbackEdit';
      if (!editing && !ver.steps.some(s => s.id === v.openStep)) return;
      const selectedId = editing ? r.stepId : v.openStep;
      const snap = editing ? sop.sessions.find((x) => x.id === r.sessionId).snapshot : ver;
      sopForm(
        (editing ? '编辑反馈' : '记录反馈') + ' · V' + ver.number,
        sopFormField('note', '实践反馈', r?.note) +
          '<label class="field"><span>反馈对应</span><select name="stepId"><option value="">整个流程</option>' +
          snap.steps
            .map(
              (s) =>
                '<option value="' +
                s.id +
                '" ' +
                (s.id === selectedId ? 'selected' : '') +
                '>' +
                esc(s.title) +
                '</option>',
            )
            .join('') +
          '</select></label>' +
          sopFormField('output', '本次工作产物', r?.output) +
          number('minutes', '本次耗时（分钟，选填）', r?.minutes ?? '') +
          (sop.job
            ? number('sent', '本批投递数（选填）', r?.sent ?? '') + number('replies', '其中已回复数（待观察可留空）', r?.replies ?? '')
            : ''),
        (d) => {
          if (!d.note && !d.output) {
            env.toast('填写实践反馈或本次工作产物即可保存');
            return false;
          }
          const optional = (x) => (x == null || x === '' ? null : Number(x)),
            sent = optional(d.sent),
            replies = optional(d.replies);
          if (replies != null && (sent == null || replies > sent)) {
            const input = q('[name=replies]');
            input.setCustomValidity('请填写本批投递数，回复数不能超过投递数。');
            input.reportValidity();
            q('dialog form').oninput = () => input.setCustomValidity('');
            return false;
          }
          const values = {
            stepId: d.stepId || null,
            output: d.output,
            note: d.note,
            minutes: optional(d.minutes),
            sent,
            replies,
          };
          if (editing) {
            Object.assign(r, values);
          } else {
            const when = Date.now();
            const sessionId = uid();
            sop.sessions ??= [];
            sop.sessions.push({ id: sessionId, started: when, ended: when, snapshot: { ...sopCopy(ver), linkedInputs: true } });
            sop.history.push({ ...values, sessionId, when, version: ver.number });
          }
          return true;
        },
      );
      return;
    }
  }

  function stepCards(step) {
    return (step.cardIds || [])
      .map((id) => {
        const i = model.cards.findIndex((c) => !c.deleted && c.id === id);
        return i < 0 ? '' : b(esc(model.cards[i].name), 'card:' + i, 'leaf');
      })
      .join('');
  }
  const titles = {
    knowledge: '知识',
    mind: '主题导图',
    card: '知识卡片',
    graph: '关联图谱',
    flow: 'SOP',
    cards: '知识卡片',
  };
  const go = (page, params = {}) => {
    if (page === 'mind') {
      model.recent = params.theme ?? 0;
      save();
    }
    stack.at(-1).scroll = scrollY;
    stack.push({ page, ...params });
    render();
    scrollTo(0, 0);
  };
  const back = () => {
    if (dialog?.open) {
      dialog.close();
      return true;
    }
    if (qIfReady()?.finishDraft) { qIfReady().finishDraft(); return true; }
    if (stack.length > 1) {
      stack.pop();
      render();
      scrollTo(0, stack.at(-1).scroll || 0);
      return true;
    }
    return false;
  };
  function overlay(title, content) {
    const view = stack.at(-1);
    dialog.classList.toggle('sop-sheet', view.page === 'flow' || (view.page === 'knowledge' && view.shelf === 'flows'));
    dialog.setAttribute('aria-labelledby', 'knowledge-dialog-title');
    dialog.innerHTML =
      '<div class="row"><strong id="knowledge-dialog-title">' + title + '</strong>' + icon('close', '关闭', 'close') + '</div>' + content;
    dialog.showModal();
  }
  function icon(glyph, label, action, caption = '') {
    return (
      '<button type="button" class="icon" data-glyph="' + glyph + '" aria-label="' +
      esc(label) +
      '" title="' +
      esc(label) +
      '" data-action="' +
      esc(action) +
      '">' + esc(caption) + '</button>'
    );
  }
  const mapHistories = new WeakMap();
  const mapFields = ['title', 'branches', 'links', 'parents', 'branchOrder', 'rootSides',
    'branchOffsets', 'branchWidths', 'rootWidth'];
  function mapHistory(theme) {
    if (!mapHistories.has(theme)) mapHistories.set(theme, {undo:[], redo:[]});
    return mapHistories.get(theme);
  }
  function mapSnapshot(theme, view) {
    const data = {};
    for (const key of mapFields) if (theme[key] !== undefined) data[key] = theme[key];
    return {data:JSON.parse(JSON.stringify(data)), leaf:view.leaf ?? null, folded:[...(view.folded || [])]};
  }
  function changeMap(theme, view, change) {
    const previous = mapSnapshot(theme, view);
    change();
    if (JSON.stringify(previous.data) === JSON.stringify(mapSnapshot(theme, view).data)) return;
    const history = mapHistory(theme);
    history.undo.push(previous);
    if (history.undo.length > 40) history.undo.shift();
    history.redo.length = 0;
    updateMapHistory(theme);
    save();
  }
  function updateMapHistory(theme, draftChanged = false) {
    const history = mapHistory(theme);
    const undo = q('[data-action=mapUndo]'), redo = q('[data-action=mapRedo]');
    if (undo) undo.disabled = !draftChanged && !history.undo.length;
    if (redo) redo.disabled = draftChanged || !history.redo.length;
  }
  function applyMapHistory(theme, view, direction) {
    const board = q('.mind-board');
    if (board.finishDraft?.(false, false) === false) return;
    const history = mapHistory(theme), entry = history[direction].pop();
    if (entry) {
      history[direction === 'undo' ? 'redo' : 'undo'].push(mapSnapshot(theme,view));
      for (const key of mapFields) delete theme[key];
      Object.assign(theme, entry.data);
      theme.links = theme.links.map(ids => ids.filter(id => model.cards[id] && !model.cards[id].deleted));
      view.leaf = entry.leaf;
      view.folded = entry.folded;
      delete view.foldAnchor;
      if (Number.isInteger(view.leaf)) view.focus = true;
      save();
    }
    render();
    q('[data-action=map' + (direction === 'undo' ? 'Undo' : 'Redo') + ']')?.focus({preventScroll:true});
  }
  function syncMindViewport() {
    const active = !!(host?.isConnected && env.state.page === 'knowledge' && q('.mind-inline input'));
    const native = root.__lifeViewport;
    const viewport = root.visualViewport;
    const keyboard = active && (native?.resizesContent
      ? native.keyboard
      : viewport && viewport.height < root.innerHeight - 100);
    document.body.classList.toggle('mind-keyboard', !!keyboard);
    host?.toggleAttribute('data-mind-keyboard', !!keyboard);
    if (keyboard) {
      const height = native?.resizesContent && native.width
        ? native.height * root.innerWidth / native.width
        : viewport.height;
      host.style.setProperty('--mind-viewport-height', Math.floor(height) + 'px');
      host.style.setProperty('--knowledge-chrome', '0px');
    } else {
      host?.style.removeProperty('--mind-viewport-height');
      const nav = document.querySelector('.bottom-nav');
      if (nav && host?.isConnected) host.style.setProperty('--knowledge-chrome',
        Math.ceil(nav.getBoundingClientRect().height) + 'px');
    }
  }
  function mountMind(theme, v) {
    const board = q('.mind-board'),
      world = q('.mind-world'),
      canvas = q('.mind-board canvas'),
      tools = q('.mind-tools');
    const data = root.PersonalKnowledgeData;
    const parent = theme.parents || [], draft = v.branchDraft;
    const oldEditor = draft ? world.querySelector('.mind-inline') : null;
    for (const element of [...world.children]) if (element !== oldEditor) element.remove();
    delete board.finishDraft;
    const events = new AbortController();
    const listen = (element, name, handler, options) =>
      element.addEventListener(name, handler, {...options, signal:events.signal});
    const renaming = draft?.renameId != null;
    const draftId = draft && !renaming ? theme.branches.length : null;
    const editingId = renaming ? draft.renameId : draftId;
    function groupChildren(order, parents) {
      const groups = new Map();
      for (const id of order) {
        const p = id === draftId ? draft.parent : (parents[id] ?? -1);
        if (!groups.has(p)) groups.set(p, []);
        groups.get(p).push(id);
      }
      return groups;
    }
    const order = data.branchOrder(theme).slice();
    if (draftId != null) {
      const after = draft.after == null ? -1 : order.indexOf(draft.after);
      order.splice(after < 0 ? order.length : after+1, 0, draftId);
    }
    const children = groupChildren(order,parent), rootSides = [];
    let balance = 0;
    for (const id of children.get(-1) || []) {
      const legacyX = theme.branchOffsets?.[id]?.x;
      const side = theme.rootSides?.[id] || (id === draftId && rootSides[draft.after]) ||
        Math.sign(legacyX || 0) || (balance > 0 ? -1 : 1);
      rootSides[id] = side;
      balance += side;
    }
    if (v.leaf === undefined) v.leaf = -1;
    v.folded ??= [];
    const selected = v.leaf,
      folded = new Set(v.folded),
      nodes = new Map();
    const branchColors = ['#3a8c8b', '#d0a258', '#7885c4', '#d86a6a', '#497954'];
    const relatedCards = new Set(model.edges.flatMap(edge => [edge.from, edge.to]));
    function node(id, depth, color, measureOnly = false) {
      const editing = id === editingId;
      const el = editing && !measureOnly && oldEditor
        ? oldEditor : document.createElement(editing ? 'form' : 'button');
      if (id !== -1 && (editing ? draft.width : null) == null && theme.branchWidths?.[id] == null)
        el.style.removeProperty('--node-width');
      if (id === -1 && (editing ? draft.width : null) == null && theme.rootWidth == null)
        el.style.removeProperty('--node-width');
      el.className = 'mind-node ' + (id === -1 ? 'root' : depth > 1 ? 'deep' : '');
      el.dataset.action = 'mapNode:' + id;
      el.setAttribute('aria-pressed', String(id === selected));
      const title = id === -1 ? theme.title : theme.branches[id];
      if (editing) {
        delete el.dataset.action;
        el.classList.add('mind-inline');
        if (!el.elements.title) el.innerHTML = '<input name="title" aria-label="主题名称" placeholder="主题名称" autocomplete="off" enterkeyhint="done"><button type="submit" data-glyph="check" title="完成" aria-label="完成"></button>';
        const input = el.elements.title;
        if (el.editorDraft !== draft) {
          el.editorDraft = draft;
          el.composing = false;
          input.value = draft.text;
          input.setSelectionRange(input.value.length,input.value.length);
        }
        listen(input, 'compositionstart', () => { el.composing = true; });
        listen(input, 'compositionend', () => { el.composing = false; });
        input.oninput = () => {
          draft.text = input.value;
          updateMapHistory(theme, draft.text.trim() !== (renaming ? title : '') || draft.width != null);
        };
        input.onkeydown = event => {
          if (event.isComposing || event.keyCode === 229) return;
          if (event.key === 'Escape') { event.preventDefault(); board.finishDraft(true); }
        };
        el.onsubmit = event => { event.preventDefault(); board.finishDraft(); };
      } else {
        const label = document.createElement('span');
        label.textContent = title;
        el.append(label);
      }
      if (theme.links[id]?.some(card => relatedCards.has(card))) {
        el.classList.add('has-relations');
        el.setAttribute('aria-label', title + '，含关联图谱');
      }
      el.title = title || '';
      const type = theme.links[id]?.map(index => model.cards[index].category).find(category => cardTypes.has(category));
      if (type) color = cardTypes.get(type);
      el.style.setProperty('--branch-color', color);
      const linked = theme.links[id]?.length || 0;
      el.classList.toggle('with-card', !!linked && !editing);
      const width = (editing ? draft.width : null) ?? (id === -1 ? theme.rootWidth : theme.branchWidths?.[id]);
      if (width != null) el.style.setProperty('--node-width',width + 'px');
      el.classList.toggle('sized',width != null);
      if (measureOnly) {
        world.append(el);
        const size = {w:el.offsetWidth, h:el.offsetHeight};
        el.remove();
        return size;
      }
      const count = children.get(id)?.length || 0;
      let toggle = null;
      if (count) {
        el.setAttribute('aria-expanded', String(!folded.has(id)));
        toggle = document.createElement('button');
        toggle.type = 'button';
        toggle.className = 'mind-fold';
        toggle.dataset.action = 'mapBranchFold:' + id;
        toggle.textContent = folded.has(id) ? '+' : '−';
        toggle.style.setProperty('--branch-color', color);
        toggle.setAttribute('aria-expanded', String(!folded.has(id)));
        toggle.setAttribute('aria-label', (folded.has(id) ? '展开' : '收起') + '「' + title + '」的 ' + count + ' 个子主题');
        world.append(toggle);
      }
      if (el.parentNode !== world) world.append(el);
      let card, grip;
      if (linked && !draft) {
        card = document.createElement('button');
        card.type = 'button';
        card.className = 'mind-card-mark';
        card.dataset.glyph = 'document';
        card.dataset.action = 'mapCards';
        card.dataset.node = id;
        card.setAttribute('aria-label','查看「' + title + '」关联的' + linked + '张知识卡');
        card.title = card.getAttribute('aria-label');
        if (id === selected) card.classList.add('selected');
        world.append(card);
      }
      if (!draft || editing) {
        grip = document.createElement('div');
        grip.className = 'mind-width-grip';
        grip.dataset.node = id;
        grip.setAttribute('role','slider');
        grip.setAttribute('aria-label','调整「' + title + '」宽度');
        grip.setAttribute('aria-valuemin',linked ? 96 : data.minNodeWidth);
        grip.setAttribute('aria-valuemax',data.maxNodeWidth);
        grip.tabIndex = id === selected ? 0 : -1;
        grip.classList.toggle('selected',id === selected || editing);
        world.append(grip);
      }
      const result = { id, el, card, grip, color, toggle, dir: 1, depth, w: el.offsetWidth, h: el.offsetHeight, x: 0, y: 0, span: 0, kids: [] };
      nodes.set(id, result);
      return result;
    }
    // Both the insertion preview and the saved map use this layout in canvas coordinates.
    const levelGap = 52;
    function layout(groups, directions, collapsed, makeNode) {
      const links = [];
      function subtree(id, depth, color) {
        const n = makeNode(id, depth, color);
        n.kids = collapsed.has(id) ? [] : (groups.get(id) || []).map(k => subtree(k, depth+1, color));
        n.span = Math.max(n.h + (depth === 1 ? 68 : 20), n.kids.reduce((sum,k) => sum+k.span, 0));
        return n;
      }
      function place(n, kids, dir) {
        let y = n.y - kids.reduce((sum,k) => sum+k.span, 0)/2;
        for (const k of kids) {
          k.dir = dir;
          k.x = n.x + dir * (n.w/2 + levelGap + k.w/2);
          k.y = y + k.span/2;
          y += k.span;
          links.push([n,k]);
          place(k,k.kids,dir);
        }
      }
      const root = makeNode(-1,0,branchColors[0]), sides = [[],[]];
      root.x = root.y = 0;
      if (!collapsed.has(-1)) (groups.get(-1) || []).forEach((id,i) =>
        sides[directions[id] === -1 ? 1 : 0].push(subtree(id,1,branchColors[i % branchColors.length])));
      place(root,sides[0],1);
      place(root,sides[1],-1);
      return links;
    }
    let links = layout(children,rootSides,folded,node);
    let left, right, top, bottom;
    function positionNodes() {
      left = top = Infinity;
      right = bottom = -Infinity;
      for (const n of nodes.values()) {
        n.el.style.left = n.x + 'px';
        n.el.style.top = n.y + 'px';
        const edge = n.x+n.w/2;
        if (n.card) {
          n.card.style.left = (edge-22) + 'px';
          n.card.style.top = n.y + 'px';
        }
        if (n.grip) {
          n.grip.style.left = edge + 'px';
          n.grip.style.top = n.y + 'px';
          n.grip.setAttribute('aria-valuenow',n.w);
        }
        left = Math.min(left, n.x - n.w / 2);
        right = Math.max(right, n.x + n.w / 2);
        if (n.toggle) {
          const handleX = n.x + n.dir * (n.w / 2 + 26);
          n.toggle.style.left = handleX + 'px';
          n.toggle.style.top = n.y + 'px';
          left = Math.min(left, handleX - 24);
          right = Math.max(right, handleX + 24);
        }
        top = Math.min(top, n.y - n.h / 2);
        bottom = Math.max(bottom, n.y + n.h / 2);
      }
      for (const [a,b] of links) b.edge = connection(a,b);
    }
    positionNodes();
    if (oldEditor && !nodes.has(editingId)) oldEditor.remove();
    function fit() {
      const z = Math.max(
        0.12,
        Math.min(1, (board.clientWidth - 26) / (right - left), (board.clientHeight - 100) / (bottom - top)),
      );
      v.camera = {
        z,
        x: board.clientWidth / 2 - ((left + right) * z) / 2,
        y: board.clientHeight / 2 - ((bottom + top) * z) / 2,
      };
    }
    function focusNode() {
      const n = nodes.get(editingId ?? selected);
      if (!n) return;
      const c = v.camera;
      c.z = draft ? Math.min(1.3, Math.max(0.45,(board.clientWidth-20)/n.w))
        : Math.max(c.z, 0.88);
      c.x = board.clientWidth / 2 - c.z * n.x;
      c.y = board.clientHeight / 2 - c.z * n.y;
    }
    function connection(a, b) {
      const dir = b.x < a.x ? -1 : 1;
      const start = a.x + dir * a.w / 2, end = b.x - dir * b.w / 2;
      const mid = (start + end) / 2;
      const path = new Path2D();
      path.moveTo(start, a.y);
      path.bezierCurveTo(mid, a.y, mid, b.y, end, b.y);
      return path;
    }
    let drag = null;
    function paint() {
      const { x, y, z } = v.camera,
        w = board.clientWidth,
        h = board.clientHeight,
        dpr = Math.min(2, devicePixelRatio || 1);
      if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
        canvas.width = Math.round(w * dpr);
        canvas.height = Math.round(h * dpr);
        canvas.style.width = w + 'px';
        canvas.style.height = h + 'px';
      }
      const ctx = canvas.getContext('2d');
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, w, h);
      ctx.translate(x, y);
      ctx.scale(z, z);
      for (const [a, b] of links) {
        ctx.lineWidth = a.id === -1 ? 1.8 : 1.5;
        ctx.lineCap = 'round';
        ctx.strokeStyle = b.color;
        ctx.stroke(b.edge);
      }
      if (drag) {
        ctx.save();
        ctx.strokeStyle = drag.node.color;
        ctx.lineWidth = 1.5 / z;
        ctx.setLineDash([5 / z, 4 / z]);
        ctx.stroke(connection(drag.parent, { w:drag.previewWidth, x:drag.x, y:drag.y }));
        ctx.restore();
      }
      board.classList.toggle('overview', z < 0.65);
      world.style.transform = 'translate(' + x + 'px,' + y + 'px) scale(' + z + ')';
    }
    const hasCards = model.cards.some(card => !card.deleted);
    const toolNode = draft ? editingId : selected;
    tools.hidden = toolNode === null;
    tools.classList.toggle('is-editing', !!draft);
    const addButtons =
      icon('child-topic', '添加子主题', 'mapChild', draft ? '下一级' : '') +
      (toolNode === -1 ? '' : icon('sibling-topic', '添加同级主题', 'mapSibling', draft ? '同级' : ''));
    const deleteButton = toolNode >= 0
      ? icon('trash', draft && !renaming ? '删除未保存分支' : '删除分支', 'mapDelete') : '';
    tools.innerHTML = toolNode === null ? '' : draft ? addButtons + deleteButton :
      addButtons + icon('edit', '修改主题名称', 'mapRename') +
      (children.get(selected)?.length ? icon(folded.has(selected) ? 'unfold' : 'fold', folded.has(selected) ? '展开分支' : '折叠分支', 'mapFold') : '') +
      (selected >= 0 && (!children.get(selected)?.length || theme.links[selected]?.length)
        ? icon(
            hasCards ? 'link' : 'new-card', hasCards ? '关联知识卡' : '写知识卡',
            hasCards ? 'link:' + selected : 'new',
          )
        : '') + deleteButton;
    if (draft) {
      board.finishDraft = (cancel = false, redraw = true, requireTitle = false) => {
        if (v.branchDraft !== draft) return false;
        const editor = nodes.get(editingId)?.el;
        if (!cancel && editor?.composing) {
          env.toast('请先完成输入法选字');
          return false;
        }
        const title = editor?.elements.title.value.trim() || '';
        if (requireTitle && !title) {
          env.toast('请先输入当前分支的名称');
          return false;
        }
        delete v.branchDraft;
        if (renaming) rememberAnchor(editingId);
        if (!cancel && title) changeMap(theme, v, () => {
          if (draft.width != null) storeWidth(editingId,draft.width);
          if (renaming) {
            if (editingId === -1) theme.title = title;
            else theme.branches[editingId] = title;
          } else {
            theme.parents ??= [];
            theme.parents[draftId] = draft.parent;
            theme.branches.push(title);
            theme.links.push([]);
            theme.branchOrder = order;
            theme.rootSides = rootSides;
            v.leaf = draftId;
            v.focus = true;
          }
        });
        if (redraw) render();
        return true;
      };
    }
    updateMapHistory(theme, !!draft && (draft.text.trim() !==
      (renaming ? (editingId === -1 ? theme.title : theme.branches[editingId]) : '') || draft.width != null));
    syncMindViewport();
    if (!v.camera) {
      fit();
      if (v.camera.z < 0.88) {
        v.camera = { z: 0.88, x: board.clientWidth / 2, y: board.clientHeight / 2 };
      }
    }
    if (v.foldAnchor) {
      const n = nodes.get(v.foldAnchor.id);
      if (n) {
        v.camera.x = v.foldAnchor.x - n.x * v.camera.z;
        v.camera.y = v.foldAnchor.y - n.y * v.camera.z;
      }
      delete v.foldAnchor;
    }
    function rememberAnchor(id) {
      const n = nodes.get(id);
      v.foldAnchor = {id, x:v.camera.x+n.x*v.camera.z, y:v.camera.y+n.y*v.camera.z};
    }
    const rename = tools.querySelector('[data-action=mapRename]');
    if (rename) rename.onclick = event => {
      event.stopPropagation();
      rememberAnchor(selected);
      v.camera.z = Math.max(1,v.camera.z);
      v.branchDraft = {renameId:selected, text:selected === -1 ? theme.title : theme.branches[selected]};
      render();
    };
    function toggleBranch(id, keyboard) {
      const n = nodes.get(id);
      if (!n?.toggle) return;
      v.foldAnchor = { id, x: v.camera.x + n.x * v.camera.z, y: v.camera.y + n.y * v.camera.z };
      v.leaf = id;
      v.folded = folded.has(id) ? v.folded.filter(item => item !== id) : [...v.folded, id];
      delete v.lastMapTap;
      render();
      if (keyboard) q('[data-action="mapBranchFold:' + id + '"]')?.focus({ preventScroll:true });
    }
    // Keyboard activation and accessibility clicks share the touch path.
    listen(world, 'click', event => {
      const handle = event.target.closest('.mind-fold');
      if (handle) {
        event.stopPropagation();
        toggleBranch(Number(handle.dataset.action.split(':')[1]), event.detail === 0);
      }
    });
    const foldTool = tools.querySelector('[data-action=mapFold]');
    if (foldTool) foldTool.onclick = event => {
      event.stopPropagation();
      toggleBranch(selected, event.detail === 0);
    };
    if (v.focus || (selected !== -1 && v.fromReference)) {
      focusNode();
      v.focus = false;
      v.fromReference = false;
    }
    board.querySelector('.map-fit').onclick = () => {
      fit();
      paint();
    };
    paint();
    if (draft) {
      const n = nodes.get(editingId), input = n.el.elements.title;
      if (renaming) {
        if (n.w * v.camera.z > board.clientWidth-12) focusNode();
        const half = Math.min(n.w*v.camera.z/2 + 6,board.clientWidth/2);
        const cx = n.x*v.camera.z + v.camera.x;
        v.camera.x += Math.max(half,Math.min(board.clientWidth-half,cx))-cx;
        paint();
      }
      if (shadow.activeElement !== input) input.focus({preventScroll:true});
    }
    let lastWidth = board.clientWidth, lastHeight = board.clientHeight;
    const ro = new ResizeObserver(() => {
      if (!board.isConnected) {
        ro.disconnect();
        return;
      }
      const w = board.clientWidth, h = board.clientHeight;
      v.camera.x += (w - lastWidth) / 2;
      v.camera.y += (h - lastHeight) / 2;
      lastWidth = w; lastHeight = h;
      paint();
    });
    ro.observe(board);
    let paintFrame = 0;
    function schedulePaint() {
      if (!paintFrame) paintFrame = requestAnimationFrame(() => { paintFrame = 0; paint(); });
    }
    let holdTimer, panFrame;
    function clearHold() { clearTimeout(holdTimer); }
    function clearDrag() {
      clearHold();
      cancelAnimationFrame(panFrame);
      if (drag) drag.ghost.remove();
      drag = null;
    }
    let resizing = null, widthFrame = 0;
    board.dispose = () => {
      events.abort(); clearHold(); clearDrag(); ro.disconnect();
      cancelAnimationFrame(paintFrame); cancelAnimationFrame(widthFrame);
    };
    function applyWidth(n, width, anchor) {
      const fixed = width != null;
      n.el.classList.toggle('sized',fixed);
      if (fixed) n.el.style.setProperty('--node-width',width+'px');
      else n.el.style.removeProperty('--node-width');
      n.w = n.el.offsetWidth;
      n.h = n.el.offsetHeight;
      links = layout(children,rootSides,folded,id => nodes.get(id));
      positionNodes();
      v.camera.x = anchor.left - (n.x-n.w/2)*v.camera.z;
      v.camera.y = anchor.cy - n.y*v.camera.z;
      paint();
    }
    function widthAnchor(n) {
      return {left:v.camera.x+(n.x-n.w/2)*v.camera.z, cy:v.camera.y+n.y*v.camera.z};
    }
    function storeWidth(id,width) {
      if (id === -1) theme.rootWidth = width;
      else { theme.branchWidths ??= []; theme.branchWidths[id] = width; }
    }
    function saveWidth(n) {
      if (draft) { draft.width = n.w; updateMapHistory(theme,true); return; }
      changeMap(theme, v, () => storeWidth(n.id,n.w));
    }
    function clampedWidth(n, width) {
      return Math.min(data.maxNodeWidth,Math.max(draft ? 120 : n.card ? 96 : data.minNodeWidth,Math.round(width)));
    }
    function updateWidth(clientX) {
      if (!resizing) return;
      const {n,x,width,anchor} = resizing;
      const dx = clientX-x;
      if (!resizing.changed && Math.abs(dx)<3) return;
      const next = clampedWidth(n,width+dx/v.camera.z);
      if (next === n.w) return;
      resizing.changed = true;
      applyWidth(n,next,anchor);
    }
    for (const n of nodes.values()) {
      const grip = n.grip;
      if (!grip) continue;
      grip.onpointerdown = e => {
        if (!e.isPrimary || e.button !== 0 || fingers.size || resizing) return;
        e.preventDefault();
        e.stopPropagation();
        delete v.lastMapTap;
        resizing = {n,id:e.pointerId,x:e.clientX,width:n.w,anchor:widthAnchor(n),
          previous:draft?.width ?? (n.id === -1 ? theme.rootWidth : theme.branchWidths?.[n.id])};
        grip.setPointerCapture(e.pointerId);
      };
      grip.onpointermove = e => {
        if (resizing?.id !== e.pointerId) return;
        resizing.latest = e.clientX;
        if (!widthFrame) widthFrame = requestAnimationFrame(() => {
          widthFrame = 0;
          if (resizing) updateWidth(resizing.latest);
        });
      };
      grip.onpointerup = grip.onpointercancel = grip.onlostpointercapture = e => {
        if (resizing?.id !== e.pointerId) return;
        e.stopPropagation();
        cancelAnimationFrame(widthFrame); widthFrame = 0;
        if (e.type === 'pointerup') updateWidth(e.clientX);
        const done = resizing; resizing = null;
        if (e.type !== 'pointerup') {
          if (done.changed) applyWidth(n,done.previous,done.anchor);
          return;
        }
        v.handledMapPointer = true;
        if (done.changed) saveWidth(n);
        if (!draft && v.leaf !== n.id) { v.leaf = n.id; render(); }
      };
      grip.onkeydown = e => {
        if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
        e.preventDefault();
        const next = clampedWidth(n,n.w+(e.key === 'ArrowRight' ? 8 : -8));
        if (next !== n.w) { applyWidth(n,next,widthAnchor(n)); saveWidth(n); }
      };
    }
    function edgeAt(point) {
      const {x, y, z} = v.camera;
      const ctx = canvas.getContext('2d');
      ctx.save();
      ctx.resetTransform();
      const px = (point.x-x)/z, py = (point.y-y)/z;
      let nearest, best = 22/z;
      for (const [, child] of links) {
        ctx.lineWidth = best;
        if (!ctx.isPointInStroke(child.edge,px,py)) continue;
        let low = 0, high = best;
        for (let i=0; i<8; i++) {
          ctx.lineWidth = (low+high)/2;
          if (ctx.isPointInStroke(child.edge,px,py)) high = ctx.lineWidth;
          else low = ctx.lineWidth;
        }
        nearest = child;
        best = high;
      }
      ctx.restore();
      return nearest;
    }
    function insertionSlots(moving, family) {
      const slots = [];
      for (const n of nodes.values()) {
        if (family.has(n.id)) continue;
        for (const dir of n.id === -1 ? [1,-1] : [n.dir]) {
          const kids = (children.get(n.id) || []).filter(id => !family.has(id) && nodes.get(id)?.dir === dir);
          const x = n.x + dir * (n.w/2 + levelGap + moving.w/2);
          const slot = (before,y) => slots.push({parent:n.id,before,dir,x,y});
          if (!kids.length) { slot(null,n.y); continue; }
          const first = nodes.get(kids[0]), last = nodes.get(kids.at(-1));
          slot(first.id, first.y-first.span/2);
          for (let i=1; i<kids.length; i++) {
            const next = nodes.get(kids[i]);
            slot(next.id,next.y-next.span/2);
          }
          slot(null,last.y+last.span/2);
        }
      }
      return slots;
    }
    function positionPreview(point) {
      const d = drag, c = v.camera;
      d.pointer = point;
      // After revealing an offscreen slot the stationary finger still owns that slot.
      if (d.revealedAt && Math.hypot(point.x-d.revealedAt.x,point.y-d.revealedAt.y) < 8) return;
      d.revealedAt = null;
      const x = (point.x-c.x)/c.z, y = (point.y-c.y)/c.z;
      if (!d.activated && Math.hypot(x-d.start.x,y-d.start.y)*c.z < 6) return;
      d.activated = true;
      let slot = null;
      let over;
      for (const n of nodes.values()) {
        if (Math.abs(y-n.y) > n.h/2) continue;
        const outward = (x-n.x) * n.dir;
        if (Math.abs(x-n.x) <= n.w/2) { over = n; break; }
        if (outward > n.w/2 && outward <= n.w/2 + levelGap/2 && !d.family.has(n.id)) over = n;
      }
      if (over && !d.family.has(over.id)) {
        slot = {parent:over.id, dir:over.id === -1 ? (x < over.x ? -1 : 1) : over.dir, before:null};
      } else if (!over) {
        let best = Infinity;
        for (const candidate of d.slots) {
          const distance = Math.hypot(x-candidate.x,y-candidate.y);
          if (distance < best) { best = distance; slot = candidate; }
        }
      }
      if (slot?.parent === d.slot?.parent && slot?.before === d.slot?.before && slot?.dir === d.slot?.dir) return;
      d.slot = slot;
      d.plan = slot && data.moveBranch(theme,d.node.id,slot,rootSides);
      let target = d.node;
      d.parent = nodes.get(parent[d.node.id] ?? -1);
      if (d.plan) {
        const opened = new Set(folded);
        opened.delete(slot.parent);
        const edges = layout(groupChildren(d.plan.branchOrder,d.plan.parents),d.plan.rootSides,opened,(id,depth,color) => {
          const key = id + ':' + Math.min(2,depth);
          if (!d.sizes.has(key)) {
            const n = nodes.get(id);
            const size = n && Math.min(2,n.depth) === Math.min(2,depth) ? n : node(id,depth,color,true);
            d.sizes.set(key,{w:size.w,h:size.h});
          }
          return {id,...d.sizes.get(key)};
        });
        target = edges.find(([,b]) => b.id === d.node.id)[1];
        d.parent = nodes.get(slot.parent);
      }
      d.x = target.x; d.y = target.y;
      d.ghost.style.left = target.x + 'px';
      d.ghost.style.top = target.y + 'px';
      d.ghost.style.width = target.w + 'px';
      d.ghost.style.height = target.h + 'px';
      d.previewWidth = target.w;
      if (d.plan) {
        const visibleShift = (center, half, limit) => {
          const inset = Math.min(limit/2, half+8);
          return Math.max(inset, Math.min(limit-inset, center))-center;
        };
        const dx = visibleShift(c.x+c.z*target.x, c.z*target.w/2, board.clientWidth);
        const dy = visibleShift(c.y+c.z*target.y, c.z*target.h/2, board.clientHeight-tools.offsetHeight-16);
        if (dx || dy) {
          c.x += dx; c.y += dy;
          d.revealedAt = point;
        }
      }
    }
    function panNearEdge() {
      if (!drag) return;
      const speed = (p, size) => p < 28 ? Math.min(8, (28-p)/4) : p > size-28 ? -Math.min(8, (p-size+28)/4) : 0;
      const dx = speed(drag.pointer.x, board.clientWidth), dy = speed(drag.pointer.y, board.clientHeight);
      if (!drag.revealedAt && (dx || dy)) {
        v.camera.x += dx; v.camera.y += dy;
        positionPreview(drag.pointer);
        paint();
      }
      panFrame = requestAnimationFrame(panNearEdge);
    }
    function beginDrag(n, point) {
      if (!board.isConnected || fingers.size !== 1 || moved) return;
      const ghost = document.createElement('div');
      ghost.className = 'mind-ghost';
      ghost.style.width = n.w + 'px';
      ghost.style.height = n.h + 'px';
      ghost.style.setProperty('--branch-color', n.color);
      ghost.setAttribute('aria-hidden', 'true');
      world.append(ghost);
      const c = v.camera;
      const family = data.branchFamily(theme,n.id);
      ghost.style.left = n.x + 'px'; ghost.style.top = n.y + 'px';
      drag = {node:n, parent:nodes.get(parent[n.id] ?? -1), ghost, x:n.x, y:n.y, previewWidth:n.w,
        family, slots:insertionSlots(n,family), sizes:new Map(), start:{x:(point.x-c.x)/c.z,y:(point.y-c.y)/c.z}};
      positionPreview(point);
      delete v.lastMapTap;
      moved = true;
      paint();
      panFrame = requestAnimationFrame(panNearEdge);
    }
    const fingers = new Map();
    let base = null,
      moved = false,
      two = false,
      pressNode = null,
      pressEdge = null;
    const local = (e) => {
      const r = board.getBoundingClientRect();
      return { x: e.clientX - r.left, y: e.clientY - r.top };
    };
    function measure() {
      const [a, b] = fingers.values();
      return b
        ? { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2, dist: Math.hypot(a.x - b.x, a.y - b.y) }
        : { ...a, dist: 0 };
    }
    function reset() {
      base = { ...measure(), camera: { ...v.camera } };
    }
    function zoom(z) {
      return Math.min(2.5, Math.max(0.12, z));
    }
    listen(board, 'contextmenu', e => { if (!draft) e.preventDefault(); });
    listen(board, 'pointerdown', (e) => {
      if (resizing || e.button !== 0 || e.target.closest('.map-fit,.mind-card-mark,.mind-width-grip,.mind-inline') || fingers.size >= 2) return;
      if (!fingers.size) {
        moved = false;
        two = false;
        pressNode = e.target.closest('.mind-node,.mind-fold')?.dataset.action;
        pressEdge = pressNode?.startsWith('mapNode:') ? null : edgeAt(local(e));
        if (pressNode || draft) e.preventDefault();
      }
      fingers.set(e.pointerId, local(e));
      if (fingers.size === 2) {
        clearDrag(); schedulePaint(); two = true; delete v.lastMapTap;
      } else {
        const point = local(e);
        const n = pressNode?.startsWith('mapNode:') ? nodes.get(Number(pressNode.split(':')[1])) : pressEdge;
        if (!draft && n && n.id >= 0) holdTimer = setTimeout(() => beginDrag(n, point), 440);
      }
      board.setPointerCapture(e.pointerId);
      reset();
    });
    listen(board, 'pointermove', (e) => {
      if (!fingers.has(e.pointerId)) return;
      fingers.set(e.pointerId, local(e));
      if (drag) { positionPreview(local(e)); schedulePaint(); return; }
      const cur = measure(),
        c = base.camera;
      if (!two && !moved && Math.hypot(cur.x - base.x, cur.y - base.y) < 5) return;
      clearHold();
      moved = true;
      delete v.lastMapTap;
      const z = base.dist > 0 ? zoom((c.z * cur.dist) / base.dist) : c.z;
      v.camera = { z, x: cur.x - ((base.x - c.x) * z) / c.z, y: cur.y - ((base.y - c.y) * z) / c.z };
      schedulePaint();
    });
    function end(e) {
      if (!fingers.delete(e.pointerId)) return;
      clearHold();
      if (drag) {
        if (e.type === 'pointerup') {
          positionPreview(local(e));
          const {node, plan, slot} = drag;
          v.handledMapPointer = true;
          if (!plan) { clearDrag(); schedulePaint(); return; }
          changeMap(theme, v, () => {
            Object.assign(theme,plan);
            delete theme.branchOffsets;
            v.folded = v.folded.filter(id => id !== slot.parent);
            v.leaf = node.id;
          });
          clearDrag();
          render();
        } else { clearDrag(); schedulePaint(); }
        return;
      }
      if (fingers.size) {
        reset();
        return;
      }
      // Touch WebViews can dispatch a compatibility click to the replacement
      // button after pointerup has already folded or renamed the node.
      if (e.type === 'pointerup') v.handledMapPointer = true;
      if (e.type !== 'pointerup' || two || moved) return;
      if (!pressNode && !pressEdge) {
        if (v.leaf !== null || draft) {
          if (board.finishDraft?.(false, false) === false) return;
          v.leaf = null;
          v.focus = false;
          delete v.lastMapTap;
          render();
        }
        return;
      }
      if (draft) { board.finishDraft(); return; }
      if (pressNode) {
        const [action, index] = pressNode.split(':');
        const id = Number(index);
        if (action === 'mapBranchFold') { toggleBranch(id, false); return; }
        const previous = v.lastMapTap, now = performance.now();
        if (previous?.id === id && now - previous.time <= 350 &&
            Math.hypot(e.clientX - previous.x, e.clientY - previous.y) <= 22) {
          delete v.lastMapTap;
          tools.querySelector('[data-action=mapRename]').click();
        } else {
          v.lastMapTap = {id, time:now, x:e.clientX, y:e.clientY};
          if (v.leaf !== id) { v.leaf = id; render(); }
        }
      }
    }
    for (const event of ['pointerup', 'pointercancel', 'lostpointercapture'])
      listen(board, event, end);
    listen(board,
      'wheel',
      (e) => {
        e.preventDefault();
        const p = local(e),
          c = v.camera,
          z = zoom(c.z * Math.exp(-e.deltaY * 0.0015));
        v.camera = { z, x: p.x - ((p.x - c.x) * z) / c.z, y: p.y - ((p.y - c.y) * z) / c.z };
        schedulePaint();
      },
      { passive: false },
    );
  }
  const cardTypes = new Map([
    ['核心概念', '#1e5e3a'], ['认知与判断', '#d0a258'], ['逻辑与规律', '#7885c4'],
    ['警示与慎独', '#d86a6a'], ['拓展与策略', '#3a8c8b'],
  ]);
  const typeBadge = card => cardTypes.has(card.category)
    ? '<small class="card-type" style="--type-color:' + cardTypes.get(card.category) + '">' + esc(card.category) + '</small>' : '';
  function themeUses(id) {
    return model.themes.flatMap((theme, index) => theme.deleted ? [] :
      theme.links.flatMap((group, k) => group.includes(id) ? [{theme, index, k}] : []));
  }
  const relationKinds = ['对立', '互补', '递进', '因果', '属于', '包含', '自定义'];
  function cardEdges(id) {
    return model.edges.flatMap((edge, index) => {
      if (edge.from !== id && edge.to !== id) return [];
      const outgoing = edge.from === id;
      return [{ edge, index, peer: outgoing ? edge.to : edge.from, arrow: edge.mutual ? '↔' : outgoing ? '→' : '←' }];
    });
  }
  function edgeEditor(source, index) {
    const old = index == null ? null : model.edges[index];
    const choices = model.cards.flatMap((card, i) => i !== source && !card.deleted ? [{card, i}] : []);
    if (!choices.length) return;
    const preset = old && old.kind && relationKinds.includes(old.kind) ? old.kind : old ? '自定义' : '对立';
    const chip = kind => '<label class="relation-chip"><input type="radio" name="kind" value="' + kind +
      '"' + (kind === preset ? ' checked' : '') + '><span>' + kind + '</span></label>';
    sopPanel((old ? '编辑「' : '从「') + esc(model.cards[source].name) + (old ? '」的关系' : '」建立关系'),
      '<form class="edge-sheet"><fieldset><legend>关系类型</legend><div class="relation-chips">' +
      relationKinds.map(chip).join('') + '</div></fieldset>' +
      '<label class="field" id="custom-relation"><span>关系名称</span><input name="label" value="' +
      esc(old?.label || '') + '"></label>' +
      (choices.length > 7 ? '<label class="field"><span>搜索卡片</span><input name="search" type="search"></label>' : '') +
      '<label class="field"><span>目标卡片</span><select name="target" required>' +
      choices.map(({card,i}) => '<option value="' + i + '"' + (i === old?.to ? ' selected' : '') + '>' + esc(card.name) + '</option>').join('') +
      '</select></label>' + sopFormField('note','关系说明（选填）',old?.note) +
      '<div class="edge-actions">' + (old ? icon('unlink','移除关系','dropEdge:' + index) : '') + '<button class="primary" title="保存关系" data-glyph="check"><span class="action-caption">保存关系</span></button></div></form>');
    const form = q('.edge-sheet'), custom = q('#custom-relation');
    function update() {
      custom.hidden = form.elements.kind.value !== '自定义';
      form.elements.label.required = !custom.hidden;
    }
    if (form.elements.search) form.elements.search.oninput = () => {
      const select = form.elements.target, previous = select.value;
      const query = form.elements.search.value.trim().toLowerCase();
      select.replaceChildren(...choices.filter(({card}) => card.name.toLowerCase().includes(query))
        .map(({card,i}) => new Option(card.name, String(i), false, String(i) === previous)));
      if (!select.options.length) select.add(new Option('没有匹配的卡片', ''));
    };
    form.onchange = update;
    update();
    form.onsubmit = event => {
      event.preventDefault();
      const kind = form.elements.kind.value;
      const label = kind === '自定义' ? form.elements.label.value.trim() : kind;
      const to = Number(form.elements.target.value);
      if (!label || !choices.some(choice => choice.i === to)) return;
      const mutual = kind === '对立' || kind === '互补';
      if (model.edges.some((e,i) => i !== index && e.label === label &&
          ((e.from === source && e.to === to) || (mutual && e.mutual && e.from === to && e.to === source)))) {
        env.toast('这两张卡片之间已有这条关系');
        return;
      }
      const edge = { from: source, to, kind, label, mutual, note: form.elements.note.value.trim() };
      if (old) model.edges[index] = edge;
      else model.edges.push(edge);
      save();
      dialog.close();
      if (stack.at(-1).page === 'graph') render();
      else go('graph', { id: source });
    };
  }
  function render() {
    q('.mind-board')?.dispose?.();
    const v = stack.at(-1),
      page = v.page,
      i = v.id ?? 0,
      c = model.cards[i];
    host.dataset.workspace = page;
    const shelf = v.shelf || 'topics';
    const entries = {topics: model.themes, cards: model.cards, flows: model.sops}[shelf];
    const hasEntries = page === 'knowledge' && entries.some(item => !item.deleted);
    const createLabel = {topics: '新建主题', cards: '写知识卡', flows: '新建 SOP'}[shelf];
    const createAction = {topics: 'createTheme', cards: 'new', flows: 'sopCreate'}[shelf];
    const headAction =
      page === 'knowledge'
        ? (hasEntries ? icon('add', createLabel, createAction) : '')
        : page === 'mind'
          ? '<div class="mind-header-actions" role="group" aria-label="导图操作">' +
            icon('undo', '撤销', 'mapUndo') + icon('redo', '重做', 'mapRedo') +
            icon('more', '主题操作', 'themeMenu') + '</div>'
          : page === 'flow'
            ? '<button type="button" class="sop-version" data-action="sopVersions" aria-label="选择版本，当前 V' + model.sops[i].active +
              '">V' + model.sops[i].active + '</button>'
          : page === 'card'
            ? icon('more', '卡片操作', 'cardMenu')
            : '<i></i>';
    if (page !== 'knowledge')
      q('header').innerHTML =
        (stack.length > 1 ? icon('back', '返回', 'back') : '<i></i>') +
        '<strong>' +
        (page === 'mind' ? esc(model.themes[v.theme ?? 0].title) : titles[page]) +
        '</strong>' +
        headAction;
    const theme = model.themes[v.theme ?? 0];
    a.className = 'knowledge';
    let html = '';
    if (page === 'knowledge') {
      const shelves = [
        ['topics', '主题', 'graph'],
        ['cards', '卡片', 'document'],
        ['flows', 'SOP', 'list'],
      ];
      q('header').innerHTML =
        '<div class="shelves" role="group" aria-label="知识视图">' +
        shelves
          .map(([id, label, glyph]) =>
            `<button type="button" data-glyph="${glyph}" aria-label="${label}" title="${label}" aria-pressed="${id === shelf}" data-action="shelf:${id}"></button>`,
          )
          .join('') +
        '</div>' +
        headAction;
      if (shelf === 'topics') {
        const ordered = model.themes
          .map((t, k) => ({ t, k }))
          .sort((a, b) => Number(b.k === model.recent) - Number(a.k === model.recent));
        html += ordered
          .filter(({ t }) => !t.deleted)
          .map(({ t, k }) => row(esc(t.title), 'theme:' + k))
          .join('');
      } else if (shelf === 'cards') {
        html += model.cards.map((card, k) => (card.deleted ? '' : row(esc(card.name), 'card:' + k))).join('');
      } else {
        html += '<div class="sop-list">' + model.sops.map((s, i) =>
          '<div class="sop-swipe" data-goal-row>' +
          '<button type="button" class="goal-row-delete" data-action="sopDropFlow:' + i + '" data-glyph="trash" aria-label="删除工作流「' + esc(s.title) + '」" tabindex="-1" aria-hidden="true"></button>' +
          '<div class="goal-item">' + b('<span>' + esc(s.title) + '<small class="entry-meta">' + s.versions.length + ' 个版本</small></span>', 'flow:' + i, 'entry goal-item-body') +
          '</div></div>').join('') + '</div>';
      }
    }
    if (page === 'knowledge' && !hasEntries)
      html =
        '<div class="k-empty"><span class="shelf-symbol" data-shelf="' + shelf + '" aria-hidden="true"></span>' +
        '<p>' + {topics: '把一个主题拆成几个问题', cards: '用自己的话记下一个知识点', flows: '把一件事整理成可重复执行的步骤'}[shelf] + '</p>' +
        icon('add-circle',createLabel,createAction) + '</div>';
    if (
      page === 'knowledge' &&
      (shelf === 'topics' ? model.themes : shelf === 'cards' ? model.cards : model.sops).filter(
        (x) => !x.deleted,
      ).length > 5
    )
      html =
        '<input type="search" id="knowledge-search" placeholder="搜索当前列表" aria-label="搜索当前列表">' +
        html;
    if (page === 'mind') {
      a.className = 'knowledge mind-page';
      html =
        '<div class="mind-board" aria-label="主题导图画布"><canvas aria-hidden="true"></canvas><div class="mind-world"></div><button class="map-fit" data-glyph="fit" aria-label="显示完整导图" title="显示完整导图"></button></div><div class="mind-tools" role="group" aria-label="节点操作"></div><div class="mind-additional">';
      if (theme.sources.length)
        html +=
          '<details' +
          (v.showSources ? ' open' : '') +
          '><summary>出处</summary>' +
          theme.sources
            .map((ref, j) =>
              ref.kind === 'record'
                ? row(esc(ref.title), 'openSource:' + j)
                : ref.kind === 'video' && ref.url
                  ? row(esc([ref.title, ref.location].filter(Boolean).join(' · ')), 'openVideo:' + j)
                  : '<p>' + esc([ref.book || ref.title, ref.location].filter(Boolean).join(' · ')) + '</p>',
            )
            .join('');
      if (theme.sources.length) html += '</details>';
      html += '</div>';
    }
    if (page === 'cards')
      html =
        '<h1>知识卡片</h1>' +
        icon('new-card','新建卡片','new') +
        model.cards.map((x, k) => row(esc(x.name), 'card:' + k)).join('');
    if (page === 'card') {
      const uses = themeUses(i).map(({theme,index,k}) =>
        row(esc(theme.title) + ' · ' + esc(theme.branches[k]), 'branch:' + index + ':' + k));
      for (const [index, sop] of model.sops.entries())
        for (const ver of sop.versions)
          for (const step of ver.steps)
            if (step.cardIds?.includes(c.id))
              uses.push(
                row(
                  esc(sop.title) + ' · V' + ver.number + ' · ' + esc(step.title),
                  'sopRef:' + index + ':' + ver.number + ':' + step.id,
                ),
              );
      const edges = cardEdges(i);
      const canLink = model.cards.some((card, id) => id !== i && !card.deleted);
      a.className = 'knowledge card-page';
      html = '<section class="paper-block definition"><div class="definition-head"><h1>' + esc(c.name) + '</h1>' +
        typeBadge(c) + '</div><h2>释义</h2><p>' +
        esc(c.body) + '</p></section>' +
        (uses.length ? '<details class="paper-block uses" open><summary>使用位置</summary>' + uses.join('') + '</details>' : '') +
        '<section class="paper-block card-relations"><div class="relation-heading"><h2>关联图谱' +
        (edges.length ? ' <small>' + edges.length + '</small>' : '') + '</h2>' +
        (edges.length ? icon('graph', '查看关联图谱', 'graph:' + i) : '') + '</div>' +
        edges.map(({edge,peer,arrow}) => row('<span>' + esc(edge.label) + ' ' + arrow + '　' +
          esc(model.cards[peer].name) + '</span>', 'card:' + peer)).join('') +
        (canLink ? icon('new-edge','建立新关系','edge:' + i) : '<p class="muted">再写一张知识卡，即可建立关系。</p>') + '</section>';
    }
    if (page === 'graph') {
      a.className = 'knowledge graph-page';
      const edges = cardEdges(i);
      const belongs = themeUses(i).map(({theme,index,k}) =>
        b('属于 · ' + esc(theme.title) + ' / ' + esc(theme.branches[k]), 'branch:' + index + ':' + k, 'graph-location')).join('');
      html = '<div class="graph-canvas">' + b(esc(c.name),'card:' + i,'graph-hub') +
        '<div class="graph-branches">' + edges.map(({edge,index,peer,arrow}) =>
          '<div class="relation-path"><div class="relation-wire">' + b(esc(edge.label) +
          ' ' + (arrow === '↔' ? '↕' : arrow === '→' ? '↓' : '↑'), 'edgeOptions:' + index, 'relation-label') +
          '</div>' + b(esc(model.cards[peer].name),'card:' + peer,'graph-peer') +
          (edge.note ? '<p>' + esc(edge.note) + '</p>' : '') + '</div>'
        ).join('') + '</div>' + belongs +
        (model.cards.some((card, id) => id !== i && !card.deleted)
          ? icon('new-edge','建立关系','edge:' + i) : '') + '</div>';
    }
    if (page === 'flow') { a.className = 'knowledge sop-page'; html = sopPage(model.sops[v.id ?? 0], v); }
    const board = page === 'mind' && a.dataset.mindTheme === theme.id ? q('.mind-board') : null;
    if (board) {
      const next = document.createElement('template');
      next.innerHTML = html;
      next.content.firstElementChild.remove();
      for (const element of [...a.children]) if (element !== board) element.remove();
      a.append(next.content);
    } else {
      a.innerHTML = html;
    }
    if (page === 'mind') a.dataset.mindTheme = theme.id;
    else delete a.dataset.mindTheme;
    const sopList = q('.sop-list');
    if (sopList) root.GoalTaskSwipe.bind(sopList, {rightward:true});
    const search = q('#knowledge-search');
    if (search) {
      search.value = v.query || '';
      search.oninput = () => {
        v.query = search.value;
        for (const el of a.querySelectorAll('.entry'))
          (el.closest('.sop-swipe') || el).hidden = !el.textContent.toLowerCase().includes(v.query.trim().toLowerCase());
      };
      search.oninput();
    }
    if (page === 'mind') mountMind(theme, v);
    else syncMindViewport();
  }
  function handleClick(e) {
    const el = e.target.closest('button[data-action]');
    if (!el) return;
    const [cmd, n, branch] = el.dataset.action.split(':'),
      k = Number(n),
      v = stack.at(-1),
      theme = model.themes[v.theme ?? 0];
    if (cmd === 'close') {
      dialog.close();
      return;
    }
    if (cmd === 'back') {
      back();
      return;
    }
    if (cmd === 'shelf') {
      v.shelf = n;
      v.query = '';
      render();
      scrollTo(0, 0);
      q('[data-action="shelf:' + n + '"]').focus({ preventScroll: true });
      return;
    }
    if (cmd === 'mapNode') {
      v.leaf = k;
      render();
      return;
    }
    if (cmd === 'mapCards') {
      v.leaf = Number(el.dataset.node);
      const ids = theme.links[v.leaf] || [];
      if (ids.length === 1) { go('card', { id: ids[0] }); return; }
      render();
      overlay(
        '知识卡片',
        ids.map((id) => row(esc(model.cards[id].name), 'openMapCard:' + id)).join('') +
          icon('link','关联卡片','link:' + v.leaf) +
          (ids.length ? icon('unlink','解除关联','unlinkList') : ''),
      );
      return;
    }
    if (cmd === 'unlinkList') {
      sopPanel(
        '解除关联',
        theme.links[v.leaf].map((id) => row(esc(model.cards[id].name), 'unlink:' + id)).join(''),
      );
      return;
    }
    if (cmd === 'unlink') {
      changeMap(theme, v, () => {
        theme.links[v.leaf] = theme.links[v.leaf].filter((id) => id !== k);
      });
      dialog.close();
      render();
      return;
    }
    if (cmd === 'edgeOptions') {
      const edge = model.edges[k];
      edgeEditor(edge.from, k);
      return;
    }
    if (cmd === 'dropEdge') {
      model.edges.splice(k, 1);
      save();
      dialog.close();
      render();
      return;
    }
    if (['dropTheme', 'dropCard'].includes(cmd)) {
      dialog.close();
      env.safe(async () => {
        const what = { dropTheme: '这个主题', dropCard: '这张知识卡片' }[
          cmd
        ];
        if (
          !(await env.confirm(
            '删除' + what + '？',
            cmd === 'dropCard' ? '其导图关联和关系边也会移除。' : '已关联的知识卡片仍可独立查看。',
            '删除',
          ))
        )
          return;
        if (cmd === 'dropTheme') theme.deleted = true;
        else {
          model.cards[v.id].deleted = true;
          model.edges = model.edges.filter((e) => e.from !== v.id && e.to !== v.id);
          for (const t of model.themes) t.links = t.links.map((group) => group.filter((id) => id !== v.id));
        }
        stack = [{ page: 'knowledge', shelf: cmd === 'dropCard' ? 'cards' : 'topics' }];
        save();
        render();
      });
      return;
    }
    if (cmd === 'openMapCard') {
      dialog.close();
      go('card', { id: k });
      return;
    }
    if (cmd === 'mapUndo' || cmd === 'mapRedo') {
      applyMapHistory(theme, v, cmd === 'mapUndo' ? 'undo' : 'redo');
      return;
    }
    if (cmd === 'mapDelete') {
      const draft = v.branchDraft;
      if (draft && draft.renameId == null) {
        q('.mind-board').finishDraft(true);
        return;
      }
      const selected = draft?.renameId ?? v.leaf;
      if (selected == null || selected < 0) return;
      q('.mind-board').finishDraft?.(true, false);
      changeMap(theme, v, () => {
        const parent = theme.parents?.[selected] ?? -1;
        const remaining = root.PersonalKnowledgeData.removeBranch(theme, selected);
        v.leaf = remaining.get(parent) ?? -1;
        v.folded = v.folded.filter(id => id === -1 || remaining.has(id)).map(id => remaining.get(id) ?? -1);
      });
      v.focus = true;
      delete v.foldAnchor;
      env.toast('已删除分支，可在右上角撤销');
      render();
      return;
    }
    if (cmd === 'mapChild' || cmd === 'mapSibling') {
      if (q('.mind-board').finishDraft?.(false, false, true) === false) return;
      if (v.leaf === null || (v.leaf === -1 && cmd === 'mapSibling')) return;
      const parent = cmd === 'mapChild' ? v.leaf : (theme.parents?.[v.leaf] ?? -1);
      v.branchDraft = { parent, after:cmd === 'mapSibling' ? v.leaf : null, text:'' };
      v.folded = v.folded.filter(id => id !== parent);
      v.focus = true;
      render();
      return;
    }
    if (cmd === 'themeMenu') {
      if (qIfReady()?.finishDraft?.() === false) return;
      overlay(
        '主题操作',
        row('添加出处', 'sources') +
          (theme.links[v.leaf]?.length ? row('解除卡片关联', 'unlinkList') : '') +
          row('删除主题', 'dropTheme'),
      );
      return;
    }
    if (cmd === 'cardMenu') {
      overlay('卡片操作', row('编辑卡片', 'edit:' + v.id) + row('删除卡片', 'dropCard'));
      return;
    }
    if (cmd === 'theme') {
      go('mind', { theme: k });
      return;
    }
    if (cmd === 'createTheme') {
      overlay(
        '新建主题',
        '<form><label class="field"><span>主题名称</span><input name="title" required autofocus></label><button class="primary" title="开始整理" data-glyph="magic"><span class="action-caption">开始整理</span></button></form>',
      );
      q('form').onsubmit = (e) => {
        e.preventDefault();
        const title = e.target.elements.title.value.trim();
        if (!title) return;
        const index = model.themes.push({ id: uid(), title, branches: [], links: [], sources: [] }) - 1;
        dialog.close();
        go('mind', { theme: index });
      };
      return;
    }
    if (cmd === 'sources') {
      if (dialog.open) dialog.close();
      overlay(
        '添加出处',
        row('书籍', 'book') + row('视频与时间点', 'videoRef') + row('已有记录', 'pickRecord'),
      );
      return;
    }
    if (cmd === 'pickRecord') {
      pickRecord(theme, v);
      return;
    }
    if (cmd === 'openSource') {
      openSource(theme.sources[k]);
      return;
    }
    if (cmd === 'videoRef') {
      sopForm(
        '视频出处',
        sopFormField('title', '视频名称', '', true) +
          sopFormField('where', '时间点（如 12:35）') +
          sopFormField('url', '链接（选填）'),
        (d) => {
          if (!d.title || (d.url && !/^https?:\/\//i.test(d.url))) {
            env.toast('请填写名称及有效的网页链接');
            return false;
          }
          theme.sources.push({ kind: 'video', title: d.title, location: d.where, url: d.url });
          v.showSources = true;
          return true;
        },
      );
      return;
    }
    if (cmd === 'openVideo') {
      env.safe(() => env.api('openUrl', { url: theme.sources[k].url }));
      return;
    }
    if (cmd === 'book') {
      dialog.close();
      overlay(
        '书籍出处',
        '<form><label class="field"><span>书名</span><input name="book" required></label><label class="field"><span>章节或页码（选填）</span><input name="location" placeholder="例如 第三章，第 47 页"></label><button class="primary" title="保存出处" data-glyph="check"><span class="action-caption">保存出处</span></button></form>',
      );
      q('form').onsubmit = (e) => {
        e.preventDefault();
        const f = e.target.elements,
          book = f.book.value.trim();
        if (!book) return;
        v.showSources = true;
        theme.sources.push({ kind: 'book', book, location: f.location.value.trim() });
        save();
        dialog.close();
        render();
      };
      return;
    }
    if (cmd === 'branch') {
      go('mind', { theme: k, leaf: Number(branch), fromReference: true });
      return;
    }
    if (cmd === 'link') {
      if (dialog.open) dialog.close();
      overlay(
        '关联知识点',
        model.cards
          .map((x, i) => (x.deleted || theme.links[k].includes(i) ? '' : row(esc(x.name), 'attach:' + i)))
          .join('') + icon('new-card','新建知识卡片','new'),
      );
      return;
    }
    if (cmd === 'edge') {
      edgeEditor(k);
      return;
    }
    if (cmd === 'attach') {
      changeMap(theme, v, () => theme.links[v.leaf].push(k));
      dialog.close();
      render();
      return;
    }
    if (cmd === 'new' || cmd === 'edit') {
      if (dialog.open) dialog.close();
      const c = model.cards[k];
      overlay(
        cmd === 'new' ? '新建知识卡片' : '编辑知识卡片',
        '<form><label class="field"><span>卡片标题</span><input id="name" required value="' +
          esc(c?.name || '') +
          '"></label><label class="field"><span>我的理解</span><textarea id="body" required>' +
          esc(c?.body || '') +
          '</textarea></label><div class="actions"><button class="primary" title="保存" data-glyph="check"><span class="action-caption">保存</span></button></div></form>',
      );
      q('form').onsubmit = (e) => {
        e.preventDefault();
        const name = q('#name').value.trim(),
          body = q('#body').value.trim();
        if (!name || !body) return;
        if (cmd === 'new') {
          const id = model.cards.push({ id: uid(), name, body }) - 1;
          if (v.page === 'mind') changeMap(theme, v, () => theme.links[v.leaf].push(id));
          else save();
        } else {
          Object.assign(model.cards[k], { name, body });
          save();
        }
        dialog.close();
        render();
      };
      return;
    }
    if (cmd === 'sopRef') {
      const sop = model.sops[k];
      sop.active = Number(branch);
      save();
      go('flow', { id: k, openStep: el.dataset.action.split(':')[3], editTemplate: true });
      return;
    }
    if (cmd.startsWith('sop')) {
      sopActions(cmd, k, v);
      return;
    }
    if (titles[cmd]) go(cmd, { id: k || 0 });
  }
  let revision = 0,
    dirty = false,
    pending = null,
    loading = null,
    lastFailure = null;
  async function ensureLoaded() {
    if (model) return;
    if (!loading)
      loading = env
        .api('personalKnowledgeRead')
        .then((row) => {
          revision = row.revision;
          model = row.data ? PersonalKnowledgeData.validate(row.data) : PersonalKnowledgeData.empty();
          if (PersonalKnowledgeData.groupWorkflows(model)) save();
        })
        .finally(() => {
          loading = null;
        });
    await loading;
  }
  function flush() {
    if (pending) return pending;
    if (!dirty) return Promise.resolve();
    pending = (async () => {
      while (dirty) {
        const snapshot = JSON.parse(JSON.stringify(model));
        dirty = false;
        try {
          const res = await env.api('personalKnowledgeSave', { revision, data: snapshot });
          revision = res.revision;
          lastFailure = null;
        } catch (error) {
          dirty = true;
          lastFailure = error;
          throw error;
        }
      }
    })().finally(() => {
      pending = null;
    });
    return pending;
  }
  function save() {
    dirty = true;
    flush().catch((error) => {
      env.toast('个人知识保存失败：' + error.message);
      if (host?.isConnected) showSaveError();
    });
  }
  function showSaveError() {
    const node = q('[role="alert"]');
    node.hidden = false;
    node.innerHTML = '修改尚未保存。' + icon('reload','重试','retryKnowledge');
    node.querySelector('button').onclick = () =>
      env.safe(async () => {
        await flush();
        node.hidden = true;
      });
  }
  function attachSource(theme, ref) {
    if (
      !theme.sources.some((s) => s.kind === 'record' && s.recordId === ref.recordId && s.start === ref.start)
    )
      theme.sources.push(ref);
  }
  async function openSource(ref) {
    await env.safe(async () => {
      const record = await env.api('getRecord', { id: ref.recordId });
      if (!record) throw Error('该记录已移除');
      await root.RecordEditor.open(
        record,
        null,
        record.type,
        true,
        record.recordCollection || 'notes',
        ref.end > ref.start ? ref : null,
      );
    });
  }
  function pickRecord(theme, v) {
    sopPanel(
      '选择记录',
      '<input type="search" aria-label="搜索记录" placeholder="搜索记录"><div id="source-results"></div>',
    );
    const input = q('dialog input'),
      box = q('#source-results');
    let seq = 0;
    async function search(offset = 0) {
      const request = ++seq,
        query = input.value;
      try {
        const result = await env.api('getRecordPage', { query, offset, limit: 30 });
        if (request !== seq || !box.isConnected || input.value !== query) return;
        if (!offset) box.replaceChildren();
        box.querySelector('[data-more]')?.remove();
        for (const r of result.items) {
          const button = document.createElement('button');
          button.className = 'entry';
          button.textContent = r.title || r.date;
          button.onclick = () => {
            attachSource(theme, { kind: 'record', recordId: r.id, title: r.title || r.date });
            v.showSources = true;
            save();
            dialog.close();
            render();
          };
          box.append(button);
        }
        if (result.hasMore) {
          const more = document.createElement('button');
          more.dataset.more = '';
          more.textContent = '更多记录';
          more.onclick = () => {
            more.disabled = true;
            search(result.nextOffset);
          };
          box.append(more);
        }
        if (!box.children.length) box.textContent = '没有找到记录';
      } catch (error) {
        if (request === seq) box.textContent = error.message;
      }
    }
    let timer;
    input.oninput = () => {
      ++seq;
      clearTimeout(timer);
      timer = setTimeout(search, 160);
    };
    search();
  }
  function consumeIntent() {
    if (!sourceIntent) return;
    const ref = sourceIntent;
    sourceIntent = null;
    const existing = model.themes.findIndex(
      (t) => !t.deleted && t.sources.some((s) => s.kind === 'record' && s.recordId === ref.recordId),
    );
    if (existing >= 0) {
      attachSource(model.themes[existing], ref);
      go('mind', { theme: existing });
      return;
    }
    const options = model.themes
      .map((t, i) => (t.deleted ? '' : '<option value="' + i + '">' + esc(t.title) + '</option>'))
      .join('');
    overlay(
      '整理到主题',
      '<form><label class="field"><span>主题</span><select name="theme"><option value="">新建主题</option>' +
        options +
        '</select></label><label class="field"><span>主题名称</span><input name="title" required value="' +
        esc(ref.title) +
        '"></label><button class="primary" title="开始整理" data-glyph="magic"><span class="action-caption">开始整理</span></button></form>',
    );
    const form = q('form'),
      select = form.elements.theme,
      input = form.elements.title;
    select.onchange = () => {
      input.closest('label').hidden = select.value !== '';
      input.required = !select.value;
    };
    form.onsubmit = (e) => {
      e.preventDefault();
      let i;
      if (select.value === '') {
        if (!input.value.trim()) return;
        i =
          model.themes.push({ id: uid(), title: input.value.trim(), branches: [], links: [], sources: [] }) -
          1;
      } else i = Number(select.value);
      attachSource(model.themes[i], ref);
      dialog.close();
      go('mind', { theme: i });
    };
  }
  function createView() {
    host = document.createElement('div');
    shadow = host.attachShadow({ mode: 'open' });
    const sheet = document.createElement('link');
    sheet.rel = 'stylesheet';
    sheet.href = 'personal-knowledge.css';
    shadow.append(sheet);
    const frame = document.createElement('main');
    frame.innerHTML = '<header></header><div role="alert" hidden></div><article></article>';
    shadow.append(frame);
    dialog = document.createElement('dialog');
    shadow.append(dialog);
    a = q('article');
    shadow.addEventListener('pointerdown', event => {
      const view = stack.at(-1);
      delete view.handledMapPointer;
      if (!event.target.closest('.mind-node')) delete view.lastMapTap;
      if (view.branchDraft && shadow.activeElement?.matches('.mind-inline input')
          && event.target.closest('.mind-tools button, .mind-header-actions button'))
        event.preventDefault();
    }, true);
    // A touch double-tap may synthesize a mouse press over the newly mounted input.
    shadow.addEventListener('mousedown', event => {
      if (stack.at(-1).handledMapPointer && event.target.closest('.mind-inline')) event.preventDefault();
    }, true);
    shadow.addEventListener('click', event => {
      const view = stack.at(-1);
      if (event.detail && view.handledMapPointer) {
        delete view.handledMapPointer;
        event.preventDefault();
        event.stopPropagation();
      }
    }, true);
    shadow.addEventListener('click', handleClick);
    root.addEventListener('lifeviewportchange', syncMindViewport);
    root.visualViewport?.addEventListener('resize', syncMindViewport);
    sheet.onload = () => {
      if (q('.mind-board') && !dialog.open && !stack.at(-1).branchDraft) {
        stack.at(-1).camera = null;
        render();
      }
    };
  }
  async function mount() {
    const slot = document.getElementById('personal-knowledge');
    if (!slot) return;
    try {
      await ensureLoaded();
      if (!slot.isConnected || env.state.page !== 'knowledge') return;
      if (!host) createView();
      slot.replaceChildren(host);
      const nav = document.querySelector('.bottom-nav');
      const sizeWorkspace = () => host.style.setProperty('--knowledge-chrome', Math.ceil(nav.getBoundingClientRect().height) + 'px');
      sizeWorkspace();
      navObserver?.disconnect();
      navObserver = new ResizeObserver(sizeWorkspace);
      navObserver.observe(nav);
      render();
      if (lastFailure) showSaveError();
      consumeIntent();
    } catch (error) {
      slot.textContent = '知识库读取失败：' + error.message;
      const retry = document.createElement('button');
      retry.textContent = '重试';
      retry.onclick = mount;
      slot.append(retry);
    }
  }
  function fromReader(ref) {
    sourceIntent = ref;
    env.go('knowledge');
    if (host?.isConnected && env.state.page === 'knowledge') consumeIntent();
  }
  async function prepareRestore(incoming) {
    if (!incoming) return null;
    await ensureLoaded();
    await flush();
    return { revision, data: PersonalKnowledgeData.merge(model, incoming) };
  }
  function restored(row) {
    if (!row) return;
    revision = row.revision;
    model = row.data;
    stack = [{ page: 'knowledge' }];
    if (host?.isConnected) render();
  }
  root.PersonalKnowledge = {
    init: (e) => {
      env = e;
    },
    page: () =>
      '<section id="personal-knowledge" aria-label="知识"><div class="empty">正在打开知识…</div></section>',
    mount,
    back,
    fromReader,
    flush,
    prepareRestore,
    restored,
    leave() {
      navObserver?.disconnect();
      const board = qIfReady();
      board?.finishDraft?.(false, false);
      if (stack.at(-1).branchDraft) board?.finishDraft?.(true, false);
      board?.dispose?.();
      document.body.classList.remove('mind-keyboard');
      host?.removeAttribute('data-mind-keyboard');
      host?.style.removeProperty('--mind-viewport-height');
      if (dialog?.open) dialog.close();
    },
  };
  function qIfReady() {
    return shadow && q('.mind-board');
  }
})(window);
