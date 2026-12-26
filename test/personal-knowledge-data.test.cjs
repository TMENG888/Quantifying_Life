const test = require('node:test'),
  assert = require('node:assert/strict');
const K = require('../app/src/main/assets/personal-knowledge-data.js');
const card = (id) => ({ id, name: id, body: '我的理解' });
const step = {
  id: 'write',
  title: '问候语',
  standard: '手写',
  input: 'JD',
  product: '问候语',
  evaluation: '回复数',
};
const v1 = { number: 1, parent: null, goal: '获得面试', steps: [step] };
const sop = {
  id: 'apply',
  title: '投递',
  active: 2,
  versions: [v1, { ...v1, parent: 1, number: 2, steps: [{ ...step, standard: 'AI 起草' }] }],
  sessions: [{ id: 'run', snapshot: v1, started: 12, ended: 18 }],
  history: [{ sessionId: 'run', note: '已发送', version: 1, replies: 0, sent: 1 }],
};
const source = () => ({
  ...K.empty(),
  cards: [card('b'), card('a')],
  edges: [{ from: 0, to: 1, label: '依赖' }],
  themes: [
    {
      id: 'read',
      title: '一本书',
      branches: ['问题', '例子'],
      parents: [-1, 0],
      links: [[], [0, 1]],
      sources: [{ kind: 'book', book: '示例', location: '第 7 页' }],
    },
  ],
  sops: [sop],
});
test('SOP input follows the preceding step in the current version and leaves legacy material intact', () => {
  const select = { ...step, id: 'select', title: '选文', input: '候选素材', product: '选定的文章' };
  const draft = { ...step, id: 'draft', title: '二创', input: '选定的文章', product: '二创初稿' };
  const review = { ...step, id: 'review', title: '审阅', input: '审阅清单', product: '修订稿' };
  const steps = [select, draft, review];
  assert.deepEqual(K.sopStepInput(steps, 0), { value: '候选素材', previous: null, supplement: '' });
  assert.deepEqual(K.sopStepInput(steps, 1), { value: '选定的文章', previous: select, supplement: '' });
  assert.deepEqual(K.sopStepInput(steps, 2), { value: '二创初稿', previous: draft, supplement: '审阅清单' });
  const snapshot = structuredClone(steps);
  draft.product = '新版初稿';
  assert.equal(K.sopStepInput(steps, 2).value, '新版初稿');
  assert.equal(K.sopStepInput(snapshot, 2).value, '二创初稿');
  assert.equal(K.sopStepInput([select, review, draft], 1).value, '选定的文章');
  assert.equal(K.sopStepInput([review, select], 0).value, '审阅清单');
  draft.product = '';
  assert.equal(K.sopStepInput(steps, 2).value, '');
  assert.equal(review.input, '审阅清单');
});
test('a clean 2.x install restores 1.x SOP feedback, snapshots and linked knowledge cards once', () => {
  const backup = JSON.parse(JSON.stringify(source()));
  backup.sops[0].versions[1].steps[0].cardIds = ['a'];
  const restored = K.merge(K.empty(), backup);
  assert.deepEqual(restored, backup);
  assert.deepEqual(K.merge(restored, backup), backup);
});
test('restore remaps references by identity and is idempotent', () => {
  const previous = { ...K.empty(), cards: [{ ...card('a'), body: '保留我的修订' }] },
    a = source(),
    out = K.merge(previous, a);
  assert.deepEqual(
    out.cards.map((c) => c.id),
    ['a', 'b'],
  );
  assert.equal(out.cards[0].body, '保留我的修订');
  assert.deepEqual(out.themes[0].links, [[], [1, 0]]);
  assert.deepEqual(out.edges, [{ from: 1, to: 0, label: '依赖' }]);
  assert.deepEqual(K.merge(out, a), out);
  assert.equal(previous.themes.length, 0);
  assert.equal(out.sops[0].sessions[0].snapshot.steps[0].standard, '手写');
});
test('corrupt relations, cyclic maps and missing execution snapshots cannot be imported', () => {
  for (const mutate of [
    (m) => (m.themes[0].parents = [1, 0]),
    (m) => (m.themes[0].links = [[12], []]),
    (m) => (m.edges[0].to = 9),
    (m) => (m.sops[0].sessions = []),
    (m) => (m.sops[0].history[0].replies = 2),
  ]) {
    const m = structuredClone(source());
    mutate(m);
    assert.throws(() => K.merge(K.empty(), m));
  }
});
test('topics with no source, independent cards and running SOPs are valid', () => {
  const m = source();
  m.themes[0].sources = [];
  m.cards.push(card('standalone'));
  delete m.sops[0].sessions[0].ended;
  assert.equal(K.validate(m), m);
});

test('restoring a reciprocal relationship preserves its note, type and card category', () => {
  const data = source();
  data.cards[0].category = '核心概念';
  const mutual = {from: 0, to: 1, label: '对立', kind: '对立', note: '开合相成', mutual: true};
  data.edges.push(mutual);
  const restored = K.merge(K.empty(), data);
  assert.deepEqual(restored.edges[1], mutual);
  assert.equal(restored.cards[0].category, '核心概念');
  data.edges[1] = {...mutual, from: 1, to: 0};
  assert.deepEqual(K.merge(restored, data).edges, restored.edges);
});

test('manual branch placement survives restore and invalid offsets are rejected', () => {
  const data = source(), theme = data.themes[0];
  theme.branchOffsets = [null, {x:-145.75, y:32}];
  assert.deepEqual(K.merge(K.empty(), data).themes[0].branchOffsets, theme.branchOffsets);
  for (const invalid of [[{x:Infinity, y:0}], [{x:0}], [null,null,null]]) {
    theme.branchOffsets = invalid;
    assert.throws(() => K.validate(data));
  }
});

test('legacy workflows consolidate without losing colliding versions or feedback snapshots', () => {
  const data = JSON.parse(JSON.stringify(source()));
  const later = JSON.parse(JSON.stringify(data.sops[0]));
  later.id = 'second';
  later.versions[0].goal = '另一个目标';
  later.versions[1].steps[0].standard = '修改后的环节';
  data.sops.push(later);
  assert.equal(K.groupWorkflows(data),true);
  const merged = K.validate(data).sops[0];
  assert.equal(data.sops.length,1);
  assert.deepEqual(merged.versions.map(v => v.number),[1,2,3,4]);
  assert.equal(merged.versions[3].parent,3);
  assert.equal(merged.active,4);
  assert.deepEqual(merged.history.map(h => h.version),[1,3]);
  assert.equal(new Set(merged.sessions.map(s => s.id)).size,2);
  assert.deepEqual(K.merge(data,{...K.empty(),sops:[later]}),data);
  assert.equal(K.removeVersion(merged,3),true);
  assert.equal(merged.versions.at(-1).parent,null);
  assert.equal(K.removeVersion(merged,4),true);
  assert.equal(merged.active,2);
  assert.equal(merged.lastVersion,4);
  assert.equal(merged.history.length,1);
  K.validate(data);
});

test('snapping a subtree to a later parent preserves card references, order and backup validity', () => {
  const data = source(), theme = data.themes[0];
  theme.branches.push('新父节点','已有子主题'); theme.links.push([],[]); theme.parents.push(-1,2);
  assert.equal(K.moveBranch(theme,0,{parent:1,before:null,dir:1},[]),undefined);
  Object.assign(theme,K.moveBranch(theme,0,{parent:2,before:3,dir:-1},[1,null,-1]));
  assert.deepEqual(theme.branchOrder,[2,0,1,3]);
  assert.deepEqual(theme.parents,[2,0,-1,2]);
  assert.deepEqual(K.merge(K.empty(),data).themes[0],JSON.parse(JSON.stringify(theme)));
  K.removeBranch(theme,0);
  assert.deepEqual(theme.branches,['新父节点','已有子主题']);
  assert.deepEqual(theme.parents,[-1,0]);
  K.validate(data);
  theme.parents[0]=1;
  assert.throws(()=>K.validate(data));
});

test('saved topic widths survive restore and follow the correct node after deletion', () => {
  const data = source(), theme = data.themes[0];
  theme.branches.push('另一个分支'); theme.links.push([]); theme.parents.push(-1);
  theme.rootWidth = 160; theme.branchWidths = [220,null,105];
  const restored = K.merge(K.empty(),data).themes[0];
  K.removeBranch(restored,0);
  assert.deepEqual(restored.branchWidths,[105]);
  assert.equal(restored.rootWidth,160);
  theme.branchWidths[1] = -1;
  assert.throws(() => K.validate(data));
});
