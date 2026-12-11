// Wantedly People（Web 版）がどんな形でデータを受け取っているかを調べる。
// 値（名前・メール・電話など）は残さず、項目の名前・種類・URL のドメインだけを記録する。
(() => {
  if (window.__wp) return;
  const seen = {};
  const writes = {};  // GET 以外の問い合わせ（削除など）。中身の値は残さない
  const auxIds = new Set();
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
  // 取り出しに使う生の情報（この端末の中だけで使い、外へは出さない）
  const raw = { listUrl: null, headers: null, credentials: undefined, detailUrl: null, diff: null, ids: new Set(), accountId: null, token: null, imgTpl: null };
  const keep = (url, method, body, headers, credentials, j) => {
    let u; try { u = new URL(url, location.href); } catch (e) { return; }
    if (u.hostname === 'accounts.wantedly.com' && j && j.access_token) raw.token = j.access_token;
    if (u.hostname !== 'm-api.wantedly.com') return;
    if (headers && Object.keys(headers).length) { raw.headers = headers; raw.credentials = credentials; }
    const auth = headers && (headers.Authorization || headers.authorization);
    if (auth) raw.token = String(auth).replace(/^Bearer\s+/i, '');
    if (/^\/api\/users\/\d+$/.test(u.pathname)) raw.detailUrl = u.href;
    if (u.pathname === '/api/account' && j && j.id) raw.accountId = j.id;
    if (/^\/api\/users\/\d+$/.test(u.pathname) && j && j.editable_aux_profile && j.editable_aux_profile.id) auxIds.add(j.editable_aux_profile.id);
    if (u.pathname === '/api/yashima/users/diff' && method.toUpperCase() === 'POST') {
      raw.diff = { url: u.href, body, headers, credentials };
      (j && j.updated_user_ids || []).forEach(id => raw.ids.add(id));
    }
    if (u.pathname === '/api/yashima/users' && Array.isArray(j)) { raw.listUrl = u.href; j.forEach(x => x && x.id && raw.ids.add(x.id)); }
  };
  const normHeaders = h => {
    if (!h) return {};
    if (typeof Headers !== 'undefined' && h instanceof Headers) { const o = {}; h.forEach((v, k) => { o[k] = v; }); return o; }
    if (Array.isArray(h)) { const o = {}; h.forEach(([k, v]) => { o[k] = v; }); return o; }
    return Object.assign({}, h);
  };
  const record = (url, method, body, text, headers, credentials) => {
    try { keep(url, method, body, headers, credentials, JSON.parse(text)); } catch (e) {}
    try {
      const j = JSON.parse(text);
      const k = method + ' ' + mask(url) + ' ' + bodyInfo(body);
      if (!seen[k]) seen[k] = shape(j);
    } catch (e) {}
  };
  const noteWrite = (url, method, body, status) => {
    try {
      if (!method || method.toUpperCase() === 'GET') return;
      const u = new URL(url, location.href);
      if (u.hostname === 'accounts.wantedly.com') return;  // ログインは記録しない
      const nums = (u.pathname.match(/\d+/g) || []).map(Number);
      const kind = nums.map(n => raw.ids.has(n) ? 'ユーザーID' : auxIds.has(n) ? '名刺ID' : n === raw.accountId ? '自分のID' : '不明').join(',');
      const k = method.toUpperCase() + ' ' + mask(url) + ' ' + bodyInfo(body);
      writes[k] = 'HTTP ' + status + (kind ? '（パスの数字: ' + kind + '）' : '');
    } catch (e) {}
  };
  const of = window.fetch;
  window.fetch = async (...a) => {
    const r = await of(...a);
    try {
      const req = a[0], o = a[1] || {};
      const url = typeof req === 'string' ? req : (req && req.url) || String(req);
      const hs = Object.assign(normHeaders(req && req.headers), normHeaders(o.headers));
      const m = o.method || (req && req.method) || 'GET';
      noteWrite(url, m, typeof o.body === 'string' ? o.body : '', r.status);
      r.clone().text().then(t => record(url, m, typeof o.body === 'string' ? o.body : '', t, hs, o.credentials));
    } catch (e) {}
    return r;
  };
  const oo = XMLHttpRequest.prototype.open, os = XMLHttpRequest.prototype.send;
  const osh = XMLHttpRequest.prototype.setRequestHeader;
  XMLHttpRequest.prototype.setRequestHeader = function (k, v) { (this.__h = this.__h || {})[k] = v; return osh.call(this, k, v); };
  XMLHttpRequest.prototype.open = function (m, u, ...r) { this.__m = m; this.__u = u; return oo.call(this, m, u, ...r); };
  XMLHttpRequest.prototype.send = function (b) {
    this.addEventListener('load', () => { try { noteWrite(this.__u, this.__m, typeof b === 'string' ? b : '', this.status); } catch (e) {} });
    this.addEventListener('load', () => { try { if (typeof this.responseText === 'string') record(this.__u, this.__m, typeof b === 'string' ? b : '', this.responseText, this.__h || {}, this.withCredentials ? 'include' : undefined); } catch (e) {} });
    return os.call(this, b);
  };
  const sleep = ms => new Promise(r => setTimeout(r, ms));
  const imgInfo = () => {
    for (const i of document.images) {
      const src = i.currentSrc || i.src || '';
      if (/sync\.wantedly\.com\/aux_profiles\/\d+\/card_image/.test(src)) {
        raw.imgTpl = src;
        const t = new URL(src).searchParams.get('access_token');
        if (t && !raw.token) raw.token = t;
      }
    }
  };
  window.__wp = {
    count: () => Object.keys(seen).length,
    /**
     * Web 版のプログラム（公開されている JS）から、問い合わせ先の書き方を探す（削除の方法を調べるため）。
     * プログラムの文字列だけを見るので、名刺の値は入らない
     */
    scanCode: async () => {
      const urls = [...new Set(performance.getEntriesByType('resource').map(e => e.name)
        .concat([...document.scripts].map(x => x.src)).filter(u => /\.js(\?|$)/.test(u)))];
      const hits = new Set(), failed = [];
      for (const u of urls) {
        try {
          const t = await (await of(u)).text();
          const re = /["'`]([^"'`\s]{0,80}(?:aux_profile|yashima|\/api\/users|contacts?)[^"'`\s]{0,80})["'`]/g;
          let m;
          while ((m = re.exec(t)) && hits.size < 400) {
            const around = t.slice(Math.max(0, m.index - 120), m.index + m[0].length + 120).replace(/\s+/g, ' ');
            if (/delete|destroy|remove|hide|archive|DELETE/i.test(around)) hits.add(around);
          }
          const re2 = /.{0,120}(?:method:\s*["']DELETE["']|\.delete\(|destroy\w*\().{0,160}/g;
          while ((m = re2.exec(t)) && hits.size < 400) if (/aux|yashima|user|contact|card/i.test(m[0])) hits.add(m[0].replace(/\s+/g, ' '));
        } catch (e) { failed.push(mask(u)); }
      }
      return JSON.stringify({ scripts: urls.map(u => u.replace(/\?.*$/, '')), failed, hits: [...hits] }, null, 1);
    },
    /** 取り出しの準備ができたか（人数・詳細の取り方・鍵） */
    status: () => { imgInfo(); return JSON.stringify({ ids: raw.ids.size - (raw.ids.has(raw.accountId) ? 1 : 0), detail: !!raw.detailUrl, token: !!raw.token, headers: !!raw.headers }); },
    /** 全員の詳細を1人ずつ取り、アプリ（MeishiBridge）へ渡す */
    /** いま Wantedly に残っている人の ID を数え直す（前の記録は使わない） */
    currentIds: async () => {
      const got = new Set();
      if (raw.diff) {
        const base = (() => { try { return JSON.parse(raw.diff.body || '{}'); } catch (e) { return {}; } })();
        const b = Object.assign({}, base, { fetched_user_ids: [], last_fetched_at: null, revision: null });
        const r = await of(raw.diff.url, { method: 'POST', headers: raw.diff.headers, credentials: raw.diff.credentials, body: JSON.stringify(b) });
        if (!r.ok) throw new Error('人数を数えられませんでした（HTTP ' + r.status + '）');
        ((await r.json()).updated_user_ids || []).forEach(id => got.add(id));
      }
      if (raw.listUrl) {
        let prevFirst = null;
        for (let page = 1; page <= 100; page++) {
          const u = new URL(raw.listUrl);
          u.searchParams.delete('ids'); u.searchParams.set('page', page); u.searchParams.set('perPage', 100);
          const r = await of(u.href, { headers: raw.headers || {}, credentials: raw.credentials });
          const j = r.ok ? await r.json().catch(() => null) : null;
          if (!Array.isArray(j) || !j.length || (j[0] && j[0].id === prevFirst)) break;
          prevFirst = j[0] && j[0].id;
          j.forEach(x => x && x.id && got.add(x.id));
          if (j.length < 100) break;
          await sleep(300);
        }
      }
      if (!raw.diff && !raw.listUrl) throw new Error('名刺の一覧を開いてから押してください');
      if (raw.accountId) got.delete(raw.accountId);
      return [...got];
    },
    /** 残っている人の ID をアプリへ渡す */
    listIds: async () => {
      const B = window.MeishiBridge;
      try { B.ids(JSON.stringify(await window.__wp.currentIds())); } catch (e) { B.error(String(e && e.message || e)); }
    },
    /**
     * 渡された ID の人を Wantedly のつながりから消す（Web 版の「削除」と同じ問い合わせ：DELETE /api/friend_relations）。
     * 終わったら数え直し、まだ残っている人数をアプリへ返す
     */
    deleteIds: async (ids) => {
      const B = window.MeishiBridge;
      try {
        const h = raw.headers || {};
        if (!h.Authorization && !h.authorization) throw new Error('ログインの鍵が見つかりません。名刺の一覧を開き直してください');
        const origin = new URL((raw.diff && raw.diff.url) || raw.listUrl || 'https://m-api.wantedly.com').origin;
        let ok = 0, ng = 0;
        for (let i = 0; i < ids.length; i++) {
          try {
            const r = await of(origin + '/api/friend_relations', { method: 'DELETE', mode: 'cors', credentials: 'same-origin', headers: h, body: JSON.stringify({ friend_id: ids[i] }) });
            if (r.ok) ok++; else { ng++; B.log('削除 ' + (i + 1) + ': HTTP ' + r.status); }
          } catch (e) { ng++; B.log('削除 ' + (i + 1) + ': ' + e); }
          B.deleteProgress(i + 1, ids.length, ok, ng);
          await sleep(400);
        }
        await sleep(1500);
        const left = await window.__wp.currentIds();
        const still = ids.filter(x => left.includes(x)).length;
        B.deleteEnd(ok, ng, left.length, still);
      } catch (e) { B.error(String(e && e.message || e)); }
    },
    exportAll: async () => {
      const B = window.MeishiBridge;
      try {
        imgInfo();
        // つながっている人の ID を集め直す。サーバーは1回に300人までしか返さないので、いくつかの問い合わせ方で続きを取る
        if (raw.diff) {
          const base = (() => { try { return JSON.parse(raw.diff.body || '{}'); } catch (e) { return {}; } })();
          B.log('diff の送り方: ' + Object.keys(base).map(k => k + '=' + (Array.isArray(base[k]) ? '[' + base[k].length + ']' : typeof base[k])).join(', '));
          const post = async b => {
            const r = await of(raw.diff.url, { method: 'POST', headers: raw.diff.headers, credentials: raw.diff.credentials, body: JSON.stringify(b) });
            const j = await r.json().catch(() => ({}));
            const got = j.updated_user_ids || [];
            const before = raw.ids.size;
            got.forEach(id => raw.ids.add(id));
            return { status: r.status, got: got.length, added: raw.ids.size - before, rev: j.current_revision || null };
          };
          // 方法1：何も持っていない形で最初から
          // 方法2：持っている ID を知らせて、残りを返してもらう
          // 方法3：受け取った revision を渡して、その続きを返してもらう
          const plans = [
            ['最初から', () => Object.assign({}, base, { fetched_user_ids: [], last_fetched_at: null, revision: null })],
            ['持っている ID を知らせる', () => Object.assign({}, base, { fetched_user_ids: [...raw.ids], last_fetched_at: null, revision: null })],
          ];
          for (const [label, make] of plans) {
            for (let round = 0; round < 40; round++) {
              try {
                const x = await post(make());
                B.log(label + ' ' + round + ': HTTP ' + x.status + '、' + x.got + ' 件（新しく ' + x.added + '）、合計 ' + raw.ids.size);
                if (!x.added || label === '最初から') break;
              } catch (e) { B.log(label + ': ' + e); break; }
              await sleep(300);
            }
          }
          try {
            let rev = null;
            for (let round = 0; round < 40; round++) {
              const r0 = await post(Object.assign({}, base, { fetched_user_ids: [], last_fetched_at: null, revision: rev }));
              B.log('revision で続き ' + round + ': HTTP ' + r0.status + '、' + r0.got + ' 件（新しく ' + r0.added + '）、合計 ' + raw.ids.size);
              if (!r0.rev || r0.rev === rev || (round > 0 && !r0.added)) break;
              rev = r0.rev;
              await sleep(300);
            }
          } catch (e) { B.log('revision: ' + e); }
        } else B.log('diff の問い合わせを見つけていません（一覧を開き直してください）');
        // 一覧のページを順にめくって ID を足す（上の方法で取りこぼしたとき用）
        if (raw.listUrl) {
          const q = new URL(raw.listUrl).searchParams;
          B.log('一覧の問い合わせ: ' + [...q.keys()].map(k => k + (k === 'ids' ? '[' + (q.get(k) || '').split(',').length + ']' : k === 'fields' ? '' : '=' + q.get(k))).join('&'));
          try {
            const per = 100;
            let prevFirst = null;
            for (let page = 1; page <= 100; page++) {
              const u = new URL(raw.listUrl);
              u.searchParams.delete('ids'); u.searchParams.set('page', page); u.searchParams.set('perPage', per);
              const r = await of(u.href, { headers: raw.headers || {}, credentials: raw.credentials });
              const j = r.ok ? await r.json().catch(() => null) : null;
              const n = Array.isArray(j) ? j.length : -1;
              const before = raw.ids.size;
              if (n > 0) j.forEach(x => x && x.id && raw.ids.add(x.id));
              B.log('一覧 ' + page + ': HTTP ' + r.status + '、' + n + ' 件（新しく ' + (raw.ids.size - before) + '）、合計 ' + raw.ids.size);
              if (n <= 0) break;
              if (j[0] && j[0].id === prevFirst) break;
              prevFirst = j[0] && j[0].id;
              if (n < per) break;
              await sleep(300);
            }
          } catch (e) { B.log('一覧の取得に失敗: ' + e); }
        } else B.log('一覧の問い合わせを見つけていません');
        if (raw.accountId) raw.ids.delete(raw.accountId);
        const ids = [...raw.ids];
        if (!raw.detailUrl) throw new Error('だれか1人の名刺を開いてから押してください');
        if (!ids.length) throw new Error('名刺の一覧を開いてから押してください');
        B.begin(ids.length, raw.token || '', raw.imgTpl || '');
        let fail = 0;
        for (let i = 0; i < ids.length; i++) {
          const url = raw.detailUrl.replace(/\/api\/users\/\d+/, '/api/users/' + ids[i]);
          let ok = false;
          for (let k = 0; k < 3 && !ok; k++) {
            try {
              const r = await of(url, { headers: raw.headers || {}, credentials: raw.credentials });
              if (r.status === 429) { await sleep(3000 * (k + 1)); continue; }
              if (!r.ok) throw new Error('HTTP ' + r.status);
              B.person(await r.text());
              ok = true;
            } catch (e) { if (k === 2) B.log(ids[i] + ': ' + e); await sleep(1000); }
          }
          if (!ok) fail++;
          B.fetched(i + 1, ids.length);
          await sleep(250);
        }
        B.end(fail);
      } catch (e) { B.error(String(e && e.message || e)); }
    },
    report: () => {
      const globals = {};
      for (const g of ['__NEXT_DATA__', '__APOLLO_STATE__', '__INITIAL_STATE__', '__NUXT__', '__PRELOADED_STATE__']) if (window[g]) globals[g] = shape(window[g]);
      const embedded = [...document.querySelectorAll('script[type="application/json"]')].slice(0, 5).map(s => { try { return { id: s.id, shape: shape(JSON.parse(s.textContent)) }; } catch (e) { return null; } }).filter(Boolean);
      const imgs = {};
      for (const i of document.images) { const k = mask(i.currentSrc || i.src); if (!imgs[k]) imgs[k] = i.naturalWidth + 'x' + i.naturalHeight; }
      return JSON.stringify({ page: mask(location.href), ua: navigator.userAgent.slice(0, 40), writes, apis: seen, globals, embedded, imgs: Object.entries(imgs).slice(0, 40) }, null, 1);
    },
  };
})();
