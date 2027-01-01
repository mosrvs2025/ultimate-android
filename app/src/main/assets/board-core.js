/* Ultimate Board: the rules of the board, with no screen in them, so they can be checked on their own. */
(function (root) {
  'use strict';
  const COLORS = ['#ffd966', '#ff9f80', '#ff8fc7', '#b9a2ff', '#7cc8ff', '#7de8c3', '#c7e36b', '#e9ecf5'];
  const uid = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 8);
  const TYPES = ['note', 'text', 'rect', 'ellipse', 'diamond', 'frame', 'pen', 'image', 'link'];
  const num = (v, d) => (Number.isFinite(v) ? Math.max(-1e6, Math.min(1e6, v)) : d);

  /** Anything that arrives (a file, another browser) is made safe before it is kept. Null if it is not an item. */
  function clean(i) {
    if (!i || typeof i.id !== 'string' || !/^[\w-]{1,40}$/.test(i.id) || !TYPES.includes(i.type)) return null;
    const o = { id: i.id, type: i.type, z: num(i.z, 0), color: /^#[0-9a-f]{6}$/i.test(i.color) ? i.color : COLORS[0] };
    if (i.type === 'link') { if (typeof i.from !== 'string' || typeof i.to !== 'string' || i.from === i.to) return null; o.from = i.from; o.to = i.to; return o; }
    o.x = num(i.x, 0); o.y = num(i.y, 0); o.w = Math.max(1, num(i.w, 120)); o.h = Math.max(1, num(i.h, 80));
    if (typeof i.text === 'string') o.text = i.text.slice(0, 4000);
    if (i.type === 'pen') { if (!Array.isArray(i.pts)) return null; o.pts = i.pts.slice(0, 3000).map(p => [num(p && p[0], 0), num(p && p[1], 0)]); }
    if (i.type === 'image') { if (typeof i.src !== 'string' || !/^data:image\/(png|jpeg|webp|gif);base64,[A-Za-z0-9+/=]+$/.test(i.src) || i.src.length > 1400000) return null; o.src = i.src; }
    return o;
  }

  class Board {
    constructor(data) { this.load(data); }
    load(data) {
      data = data || {}; this.id = typeof data.id === 'string' ? data.id : uid(); this.name = String(data.name || 'Board').slice(0, 60);
      this.items = new Map(); for (const i of data.items || []) { const c = clean(i); if (c) this.items.set(c.id, c); }
      this.past = []; this.future = [];
    }
    toJSON() { return { id: this.id, name: this.name, items: [...this.items.values()] }; }
    get(id) { return this.items.get(id); }
    sorted() { const order = i => (i.type === 'frame' ? 0 : i.type === 'link' ? 1 : 2); return [...this.items.values()].sort((a, b) => order(a) - order(b) || a.z - b.z); }
    top() { let z = 0; for (const i of this.items.values()) z = Math.max(z, i.z); return z + 1; }
    /** Applies [{put:item}|{del:id}] and returns what would take it back. */
    apply(ops) {
      const back = [];
      for (const op of ops || []) {
        if (op && op.put) { const c = clean(op.put); if (!c) continue; const was = this.items.get(c.id); back.unshift(was ? { put: was } : { del: c.id }); this.items.set(c.id, c); }
        else if (op && typeof op.del === 'string') { const was = this.items.get(op.del); if (!was) continue; back.unshift({ put: was }); this.items.delete(op.del); }
      }
      return back;
    }
    /** Your own change: it can be undone. Changes with the same [merge] word become one step (a drag, some typing). */
    change(ops, merge) {
      const back = this.apply(ops); if (!back.length) return;
      const last = this.past[this.past.length - 1];
      if (merge && last && last.merge === merge) { last.redo = last.redo.concat(ops); last.undo = back.concat(last.undo); }
      else this.past.push({ redo: ops.slice(), undo: back, merge });
      if (this.past.length > 100) this.past.shift(); this.future = [];
    }
    undo() { const s = this.past.pop(); if (!s) return []; this.apply(s.undo); this.future.push(s); return s.undo; }
    redo() { const s = this.future.pop(); if (!s) return []; this.apply(s.redo); this.past.push(s); return s.redo; }
    /** Taking things away takes the arrows that held on to them. */
    removal(ids) { const gone = new Set(ids); for (const i of this.items.values()) if (i.type === 'link' && (gone.has(i.from) || gone.has(i.to))) gone.add(i.id); return [...gone].map(id => ({ del: id })); }
    frames() { return [...this.items.values()].filter(i => i.type === 'frame').sort((a, b) => (Math.abs(a.y - b.y) > Math.min(a.h, b.h) / 2 ? a.y - b.y : a.x - b.x)); }
    bounds(list) {
      list = (list || [...this.items.values()]).filter(i => i.type !== 'link'); if (!list.length) return null;
      const x = Math.min(...list.map(i => i.x)), y = Math.min(...list.map(i => i.y));
      return { x, y, w: Math.max(...list.map(i => i.x + i.w)) - x, h: Math.max(...list.map(i => i.y + i.h)) - y };
    }
    /** The two ends of an arrow: from the edge of one thing to the edge of the other. */
    ends(link) {
      const a = this.get(link.from), b = this.get(link.to); if (!a || !b) return null;
      const edge = (r, tx, ty) => { const cx = r.x + r.w / 2, cy = r.y + r.h / 2, dx = tx - cx, dy = ty - cy; if (!dx && !dy) return [cx, cy]; const ax = Math.abs(dx) / (r.w / 2), ay = Math.abs(dy) / (r.h / 2), reach = r.type === 'ellipse' ? Math.hypot(ax, ay) : r.type === 'diamond' ? ax + ay : Math.max(ax, ay), k = Math.min(1, 1 / reach); return [cx + dx * k, cy + dy * k]; };
      return [...edge(a, b.x + b.w / 2, b.y + b.h / 2), ...edge(b, a.x + a.w / 2, a.y + a.h / 2)];
    }
    /** What is under a point, the topmost first. [r] is how near a line has to be. */
    hit(px, py, r) {
      const near = (x1, y1, x2, y2) => { const dx = x2 - x1, dy = y2 - y1, t = Math.max(0, Math.min(1, ((px - x1) * dx + (py - y1) * dy) / (dx * dx + dy * dy || 1))); return Math.hypot(px - x1 - t * dx, py - y1 - t * dy) <= r; };
      const list = this.sorted();
      for (let n = list.length - 1; n >= 0; n--) {
        const i = list[n];
        if (i.type === 'link') { const e = this.ends(i); if (e && near(...e)) return i; continue; }
        if (px < i.x - r || py < i.y - r || px > i.x + i.w + r || py > i.y + i.h + r) continue;
        if (i.type === 'pen') { for (let k = 1; k < i.pts.length; k++) if (near(i.x + i.pts[k - 1][0], i.y + i.pts[k - 1][1], i.x + i.pts[k][0], i.y + i.pts[k][1])) return i; if (i.pts.length === 1) return i; continue; }
        // A frame is taken by its edge or its name, so that what lies inside it stays easy to reach.
        if (i.type === 'frame') { if (px < i.x + r || px > i.x + i.w - r || py < i.y + 34 || py > i.y + i.h - r) return i; continue; }
        return i;
      }
      return null;
    }
  }

  /** Pasted words become notes: one a line. A spreadsheet's export (CSV or tabs) gives one a filled cell. */
  function lines(text, csv) {
    const out = [];
    if (csv) {
      let cell = '', q = false; const end = () => { if (cell.trim()) out.push(cell.trim()); cell = ''; };
      for (let i = 0; i < text.length; i++) { const c = text[i];
        if (q) { if (c === '"') { if (text[i + 1] === '"') { cell += '"'; i++; } else q = false; } else cell += c; }
        else if (c === '"') q = true; else if (c === ',' || c === '\n' || c === '\t') end(); else if (c !== '\r') cell += c; }
      end();
    } else for (const l of text.split('\n')) { const t = l.replace(/^\s*([-*•]|\d+[.)])\s+/, '').trim(); if (t) out.push(t); }
    return out.slice(0, 200);
  }

  function grid(texts, x, y, z) {
    const across = Math.max(1, Math.ceil(Math.sqrt(texts.length)));
    return texts.map((t, n) => ({ put: { id: uid(), type: 'note', x: x + (n % across) * 180, y: y + Math.floor(n / across) * 180, w: 160, h: 160, z: z + n, color: COLORS[0], text: t } }));
  }

  function template(kind) {
    const items = []; let z = 1;
    const add = o => { const i = Object.assign({ id: uid(), z: z++, color: COLORS[7] }, o); items.push(i); return i; };
    if (kind === 'mind') {
      const c = add({ type: 'ellipse', x: -110, y: -55, w: 220, h: 110, text: 'Main idea', color: COLORS[3] });
      [[-380, -190], [220, -190], [-380, 110], [220, 110]].forEach((p, n) => { const b = add({ type: 'note', x: p[0], y: p[1], w: 160, h: 90, text: 'Branch ' + (n + 1), color: COLORS[n] }); add({ type: 'link', from: c.id, to: b.id }); });
    } else if (kind === 'kanban') ['To do', 'Doing', 'Done'].forEach((t, n) => add({ type: 'frame', x: n * 420, y: 0, w: 390, h: 620, text: t }));
    else if (kind === 'retro') ['Went well', 'To change', 'Ideas'].forEach((t, n) => add({ type: 'frame', x: n * 420, y: 0, w: 390, h: 520, text: t }));
    return items;
  }

  const api = { Board, clean, lines, grid, template, uid, COLORS };
  if (typeof module !== 'undefined') module.exports = api; else root.BoardCore = api;
})(this);
