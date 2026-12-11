// Wantedly People（Web 版）がどんな形でデータを受け取っているかを調べる。
// 値（名前・メール・電話など）は残さず、項目の名前・種類・URL のドメインだけを記録する。
(() => {
  if (window.__wp) return;
  const seen = {};
  const shape = (v, d = 0) => {
    if (d > 7) return '…';
    if (Array.isArray(v)) return v.length ? [shape(v[0], d + 1), 'len' + v.length] : [];
    if (v && typeof v === 'object') { const o = {}; for (const k of Object.keys(v).slice(0, 80)) o[k] = shape(v[k], d + 1); return o; }
    if (typeof v === 'string') {
      if (/^https?:\/\//.test(v)) return 'URL:' + v.replace(/^(https?:\/\/[^/?#]+)([^?#]*).*$/, (m, h, p) => h + p.replace(/[0-9a-f]{16,}/gi, 'H').replace(/\d+/g, 'N').replace(/[^/]{24,}/g, 'X'));
      if (/^\d{4}-\d\d-\d\d/.test(v)) return 'date';
      return 'str' + v.length;
    }
    return typeof v;
  };
  const mask = u => { try { const x = new URL(u, location.href); return x.origin + x.pathname.replace(/[0-9a-f]{16,}/gi, 'H').replace(/\d+/g, 'N') + (x.search ? '?' + [...x.searchParams.keys()].join('&') : ''); } catch (e) { return '?'; } };
  const bodyInfo = b => {
    if (typeof b !== 'string' || !b) return '';
    try {
      const j = JSON.parse(b);
      if (j && j.query) return 'GQL ' + (j.operationName || '') + ' vars=' + Object.keys(j.variables || {}).join(',') + ' :: ' + String(j.query).replace(/\s+/g, ' ').slice(0, 3000);
      return 'JSONkeys=' + Object.keys(j).join(',');
    } catch (e) { return 'body' + b.length; }
  };
  const record = (url, method, body, text) => {
    try {
      const j = JSON.parse(text);
      const k = method + ' ' + mask(url) + ' ' + bodyInfo(body);
      if (!seen[k]) seen[k] = shape(j);
    } catch (e) {}
  };
  const of = window.fetch;
  window.fetch = async (...a) => {
    const r = await of(...a);
    try {
      const req = a[0], o = a[1] || {};
      const url = typeof req === 'string' ? req : (req && req.url) || String(req);
      r.clone().text().then(t => record(url, o.method || (req && req.method) || 'GET', typeof o.body === 'string' ? o.body : '', t));
    } catch (e) {}
    return r;
  };
  const oo = XMLHttpRequest.prototype.open, os = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.open = function (m, u, ...r) { this.__m = m; this.__u = u; return oo.call(this, m, u, ...r); };
  XMLHttpRequest.prototype.send = function (b) {
    this.addEventListener('load', () => { try { if (typeof this.responseText === 'string') record(this.__u, this.__m, typeof b === 'string' ? b : '', this.responseText); } catch (e) {} });
    return os.call(this, b);
  };
  window.__wp = {
    count: () => Object.keys(seen).length,
    report: () => {
      const globals = {};
      for (const g of ['__NEXT_DATA__', '__APOLLO_STATE__', '__INITIAL_STATE__', '__NUXT__', '__PRELOADED_STATE__']) if (window[g]) globals[g] = shape(window[g]);
      const embedded = [...document.querySelectorAll('script[type="application/json"]')].slice(0, 5).map(s => { try { return { id: s.id, shape: shape(JSON.parse(s.textContent)) }; } catch (e) { return null; } }).filter(Boolean);
      const imgs = {};
      for (const i of document.images) { const k = mask(i.currentSrc || i.src); if (!imgs[k]) imgs[k] = i.naturalWidth + 'x' + i.naturalHeight; }
      return JSON.stringify({ page: mask(location.href), ua: navigator.userAgent.slice(0, 40), apis: seen, globals, embedded, imgs: Object.entries(imgs).slice(0, 40) }, null, 1);
    },
  };
})();
