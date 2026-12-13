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
          (!t.parents ||
            (list(t.parents) && t.parents.every((p, i) => p == null || p === -1 || index(p, i)))) &&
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
    const sops = new Set(out.sops.map((s) => s.id));
    for (const s of incoming.sops) if (!sops.has(s.id)) out.sops.push(s);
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
  const api = { empty, validate, merge };
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.PersonalKnowledgeData = api;
})(globalThis);
