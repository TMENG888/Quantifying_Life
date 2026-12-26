(function (root) {
  'use strict';
  const empty = () => ({ schemaVersion: 1, themes: [], cards: [], edges: [], sops: [], recent: 0 });
  const list = Array.isArray,
    obj = (x) => x && typeof x === 'object' && !list(x),
    str = (x) => typeof x === 'string';
  const id = (x) => str(x) && /^[a-zA-Z0-9_-]{1,128}$/.test(x);
  const index = (x, n) => Number.isSafeInteger(x) && x >= 0 && x < n;
  const ids = (items) => {
    const seen = new Set();
    return list(items) && items.every((x) => obj(x) && id(x.id) && !seen.has(x.id) && seen.add(x.id));
  };
  const version = (v) =>
    obj(v) &&
    Number.isSafeInteger(v.number) &&
    v.number > 0 &&
    str(v.goal) &&
    ids(v.steps) &&
    v.steps.every(
      (s) =>
        ['title', 'input', 'standard', 'product', 'evaluation'].every((k) => str(s[k])) &&
        (!s.cardIds || (list(s.cardIds) && s.cardIds.every(id))),
    );
  function validSop(s) {
    if (
      !str(s.title) ||
      (s.lastVersion != null && (!Number.isSafeInteger(s.lastVersion) || s.lastVersion < 1)) ||
      (s.mergedIds != null && (!list(s.mergedIds) || !s.mergedIds.every(id))) ||
      !list(s.versions) ||
      !s.versions.length ||
      !s.versions.every(version) ||
      !s.versions.some((v) => v.number === s.active) ||
      !list(s.history)
    )
      return false;
    const numbers = new Set(s.versions.map((v) => v.number));
    return (
      numbers.size === s.versions.length &&
      s.versions.every((v) => v.parent == null || (numbers.has(v.parent) && v.parent < v.number)) &&
      s.history.every(
        (r) =>
          obj(r) &&
          numbers.has(r.version) &&
          str(r.note) &&
          s.sessions?.some((x) => x.id === r.sessionId && x.snapshot?.number === r.version) &&
          ['when', 'minutes', 'sent', 'replies'].every(
            (k) => r[k] == null || (Number.isSafeInteger(r[k]) && r[k] >= 0),
          ) &&
          (r.replies == null || (r.sent != null && r.replies <= r.sent)),
      ) &&
      (!s.sessions ||
        (ids(s.sessions) && s.sessions.every((r) => version(r.snapshot) && numbers.has(r.snapshot.number))))
    );
  }
  const minNodeWidth = 36, maxNodeWidth = 640;
  const validWidth = w => Number.isInteger(w) && w >= minNodeWidth && w <= maxNodeWidth;
  function branchOrder(theme) {
    return theme.branchOrder ?? theme.branches.map((_, i) => i);
  }
  function validTree(theme) {
    const count = theme.branches.length, order = branchOrder(theme);
    if (!list(order) || order.length !== count || (theme.parents != null &&
        (!list(theme.parents) || theme.parents.length > count))) return false;
    const seen = new Set([-1]);
    for (const id of order) {
      if (!index(id,count) || seen.has(id) || !seen.has(theme.parents?.[id] ?? -1)) return false;
      seen.add(id);
    }
    return theme.rootSides == null || (list(theme.rootSides) && theme.rootSides.length <= count &&
      theme.rootSides.every(side => side == null || side === 1 || side === -1));
  }
  function branchFamily(theme, id) {
    const family = new Set([id]);
    for (const n of branchOrder(theme)) if (family.has(theme.parents?.[n])) family.add(n);
    return family;
  }
  function moveBranch(theme, id, slot, sides) {
    const order = branchOrder(theme), family = branchFamily(theme,id);
    if (!index(id,order.length) || family.has(slot.parent) || (slot.parent !== -1 && !index(slot.parent,order.length))) return;
    const rest = order.filter(n => !family.has(n));
    let at = rest.length;
    if (slot.before != null) {
      at = rest.indexOf(slot.before);
      if (at < 0 || (theme.parents?.[slot.before] ?? -1) !== slot.parent) return;
    }
    const parents = [...(theme.parents || [])], rootSides = sides.slice();
    parents[id] = slot.parent;
    rootSides[id] = slot.parent === -1 ? slot.dir : null;
    const moved = order.filter(n => family.has(n));
    return {parents, rootSides, branchOrder:[...rest.slice(0,at), ...moved, ...rest.slice(at)]};
  }
  function removeBranch(theme, id) {
    const removed = branchFamily(theme,id);
    const keep = theme.branches.map((_, i) => i).filter(i => !removed.has(i));
    const ids = new Map(keep.map((old, i) => [old,i]));
    const order = branchOrder(theme).filter(i => ids.has(i)).map(i => ids.get(i));
    const parents = keep.map(i => ids.get(theme.parents?.[i]) ?? -1);
    if (theme.branchWidths) theme.branchWidths = keep.map(i => theme.branchWidths[i] ?? null);
    if (theme.rootSides) theme.rootSides = keep.map(i => theme.rootSides[i] ?? null);
    delete theme.branchOffsets;
    Object.assign(theme,{branches:keep.map(i => theme.branches[i]), links:keep.map(i => theme.links[i]), parents, branchOrder:order});
    return ids;
  }
  function validate(m) {
    if (!obj(m) || m.schemaVersion !== 1 || !ids(m.cards) || !ids(m.themes) || !ids(m.sops) || !list(m.edges))
      throw Error('个人知识备份格式无效');
    const cards = m.cards.length;
    const validSource = (s) =>
      obj(s) &&
      ((s.kind === 'video' && str(s.title) && str(s.location) && (!s.url || /^https?:\/\//i.test(s.url))) ||
        (s.kind === 'book' && str(s.book) && str(s.location)) ||
        (s.kind === 'record' && str(s.recordId) && str(s.title)));
    if (
      !m.cards.every((c) => str(c.name) && str(c.body) && (c.category == null || str(c.category))) ||
      !m.themes.every(
        (t) =>
          str(t.title) &&
          list(t.branches) &&
          list(t.links) &&
          t.links.length === t.branches.length &&
          t.branches.every(str) &&
          t.links.every((group) => list(group) && group.every((i) => index(i, cards))) &&
          validTree(t) &&
          (t.rootWidth == null || validWidth(t.rootWidth)) &&
          (t.branchWidths == null || (list(t.branchWidths) && t.branchWidths.length <= t.branches.length &&
            t.branchWidths.every(w => w == null || validWidth(w)))) &&
          (t.branchOffsets == null || (list(t.branchOffsets) && t.branchOffsets.length <= t.branches.length &&
            t.branchOffsets.every(p => p == null || (obj(p) && Number.isFinite(p.x) && Number.isFinite(p.y))))) &&
          list(t.sources) &&
          t.sources.every(validSource),
      ) ||
      !m.edges.every((e) => obj(e) && index(e.from, cards) && index(e.to, cards) && str(e.label) &&
        (e.note == null || str(e.note)) && (e.kind == null || str(e.kind)) &&
        (e.mutual == null || typeof e.mutual === 'boolean')) ||
      !m.sops.every(validSop)
    )
      throw Error('个人知识备份含有无效的节点、引用或流程版本');
    return m;
  }
  // Earlier installations could create multiple workflow records with the same name.
  // Keep both editions when a version number was reused for different content.
  function groupWorkflows(data) {
    const groups = new Map(), keep = [];
    for (const source of data.sops) {
      const name = source.title.trim();
      const target = groups.get(name);
      if (!target) { groups.set(name, source); keep.push(source); continue; }
      const numbers = new Map(), sessions = new Map();
      const versionNumbers = source.versions.slice().sort((a,b) => a.number - b.number);
      let highest = Math.max(...target.versions.map(v => v.number), ...versionNumbers.map(v => v.number));
      for (const v of versionNumbers) {
        const copy = {...v, parent:numbers.get(v.parent) ?? null};
        const existing = target.versions.find(other => other.number === v.number);
        if ((copy.parent != null && copy.parent >= copy.number) || existing && JSON.stringify({...existing,parent:existing.parent ?? null}) !== JSON.stringify(copy))
          copy.number = ++highest;
        numbers.set(v.number, copy.number);
        if (!existing || copy.number !== v.number) target.versions.push(copy);
      }
      for (const session of source.sessions || []) {
        target.sessions ??= [];
        let sessionId = session.id;
        for (let i = 1; target.sessions.some(s => s.id === sessionId); i++)
          sessionId = 'merged_' + i + '_' + session.id.slice(0,96);
        sessions.set(session.id, sessionId);
        const snap = session.snapshot;
        target.sessions.push({...session,id:sessionId,snapshot:{...snap,number:numbers.get(snap.number),parent:numbers.get(snap.parent) ?? null}});
      }
      target.history.push(...source.history.map(h => ({...h,version:numbers.get(h.version),sessionId:sessions.get(h.sessionId)})));
      target.active = numbers.get(source.active);
      target.versions.sort((a,b) => a.number-b.number);
      if (source.job) target.job = true;
      target.lastVersion = Math.max(highest, target.lastVersion || 0, source.lastVersion || 0);
      target.mergedIds = [...new Set([...(target.mergedIds || []),source.id,...(source.mergedIds || [])])];
    }
    if (keep.length === data.sops.length) return false;
    data.sops = keep;
    return true;
  }
  function removeVersion(sop, number) {
    const removed = sop.versions.find(v => v.number === number);
    if (!removed || sop.versions.length === 1) return false;
    sop.lastVersion = Math.max(sop.lastVersion || 0,...sop.versions.map(v => v.number));
    sop.versions = sop.versions.filter(v => v !== removed);
    for (const v of sop.versions) if (v.parent === number) v.parent = removed.parent ?? null;
    sop.history = sop.history.filter(h => h.version !== number);
    if (sop.sessions) sop.sessions = sop.sessions.filter(s => s.snapshot.number !== number);
    if (sop.active === number) sop.active = removed.parent ?? Math.max(...sop.versions.map(v => v.number));
    return true;
  }
  function sopStepInput(steps, index, step = steps[index]) {
    const manual = step.input.trim();
    const previous = steps[index - 1];
    if (!previous) return { value: manual, previous: null, supplement: '' };
    const value = previous.product.trim();
    return { value, previous, supplement: manual === value ? '' : manual };
  }
  function merge(existing, incoming) {
    validate(incoming);
    const out = JSON.parse(JSON.stringify(validate(existing)));
    const known = new Map(out.cards.map((c, i) => [c.id, i])),
      map = [];
    for (const c of incoming.cards) {
      if (!known.has(c.id)) {
        known.set(c.id, out.cards.length);
        out.cards.push(c);
      }
      map.push(known.get(c.id));
    }
    const themes = new Set(out.themes.map((t) => t.id));
    for (const t of incoming.themes)
      if (!themes.has(t.id))
        out.themes.push({ ...t, links: t.links.map((group) => group.map((i) => map[i])) });
    const sops = new Set(out.sops.flatMap(s => [s.id, ...(s.mergedIds || [])]));
    for (const s of incoming.sops) if (!sops.has(s.id)) out.sops.push(JSON.parse(JSON.stringify(s)));
    groupWorkflows(out);
    const key = (e) => JSON.stringify(e.mutual
      ? [Math.min(e.from,e.to), Math.max(e.from,e.to), e.label, true]
      : [e.from,e.to,e.label]),
      edges = new Set(out.edges.map(key));
    for (const edge of incoming.edges) {
      const e = { ...edge, from: map[edge.from], to: map[edge.to] };
      if (!edges.has(key(e))) {
        out.edges.push(e);
        edges.add(key(e));
      }
    }
    return out;
  }
  const api = { empty, validate, merge, groupWorkflows, removeVersion, sopStepInput, branchOrder, branchFamily, moveBranch, removeBranch, minNodeWidth, maxNodeWidth };
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.PersonalKnowledgeData = api;
})(globalThis);
