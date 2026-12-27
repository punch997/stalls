// Runs in every page and frame before any of Facebook's own scripts.
(() => {
  if (window.__stalls) return;
  Object.defineProperty(window, '__stalls', { value: 1 });

  // --- Privacy: no local-network/localhost sockets, no WebRTC (leaks the real IP past a VPN), no sensors
  const WS = window.WebSocket;
  const okHost = h => h === 'facebook.com' || h.endsWith('.facebook.com');
  window.WebSocket = new Proxy(WS, { construct(t, a, n) {
    const u = new URL(a[0], location.href);
    if (!okHost(u.hostname)) throw new DOMException('Blocked', 'SecurityError');
    return Reflect.construct(t, a, n);
  } });
  for (const k of ['RTCPeerConnection', 'webkitRTCPeerConnection', 'RTCDataChannel']) { try { delete window[k]; } catch (e) {} }
  for (const e of ['devicemotion', 'deviceorientation', 'deviceorientationabsolute'])
    window.addEventListener(e, x => x.stopImmediatePropagation(), true);

  if (window.top !== window || !okHost(location.hostname)) return;

  // --- No service workers: what they load skips the app's checks
  if (navigator.serviceWorker) {
    const sw = navigator.serviceWorker, had = !!sw.controller;
    ServiceWorkerContainer.prototype.register = () => Promise.reject(new DOMException('Blocked', 'SecurityError'));
    sw.getRegistrations().then(l => Promise.all(l.map(x => x.unregister()))).then(() => {
      if (had && !sessionStorage.getItem('__sw')) { sessionStorage.setItem('__sw', 1); location.reload(); }
    });
  }

  // --- Marketplace only (Main.page() has the same list for full page loads)
  const HOME = '/marketplace/';
  const allowed = p => /^\/(marketplace|login|unified|checkpoint|two_step_verification|two_factor|recover|privacy\/consent|cookie|auth_platform|messages\/(e2ee\/)?t)(\/|\.php|$)/.test(p) || p.startsWith('/login') || (p === '/' && !signedIn());
  const signedIn = () => /(^|; )c_user=/.test(document.cookie);
  const feed = () => location.pathname === '/home.php' || (location.pathname === '/' && signedIn());   // signed out, "/" is the login form
  if (feed()) { location.replace(HOME); return; }
  for (const k of ['pushState', 'replaceState']) {
    const orig = history[k];
    history[k] = function (s, t, url) {
      if (url != null) {
        const p = new URL(url, location.href).pathname;
        if (p !== location.pathname && !allowed(p)) { location.assign(HOME); return; }
      }
      return orig.apply(this, arguments);
    };
  }

  // --- Listings with a blocked picture. The app swaps those pictures for a blank 3x7 one before they get here.
  const sheet = new CSSStyleSheet();
  sheet.replaceSync(`
    img:not([data-m-ok]), svg image, video { opacity: 0 !important; }
    [style*="scontent"] { background-image: none !important; }
    img[data-m-flagged] { outline: 4px solid #ff2d2d !important; outline-offset: -4px; }
    [data-m-flag]::before { content: "" !important; position: absolute; inset: 3px 5px 5px 5px; z-index: 5; box-sizing: border-box; border: 4px solid #ff2d2d !important; border-radius: 18px; pointer-events: none; }
    [data-m-flag]::after { content: "Blocked: " attr(data-m-flag) !important; position: absolute; top: 14px; left: 16px; z-index: 6; padding: 5px 10px; border-radius: 12px; background: #b3161b; color: #fff; font: 700 12px sans-serif; pointer-events: none; }
    #m-note { position: fixed; z-index: 55; left: 14px; right: 14px; top: 54px; padding: 10px 14px; border-radius: 14px; background: #b3161b; color: #fff; font: 600 14px sans-serif; text-align: center; pointer-events: none; }
    [data-m-hide], [data-m-hide] * { visibility: hidden !important; pointer-events: none !important; }   /* not display:none: Facebook's layout overlaps if a card goes */

    /* Looks. Colours are written for light mode: Android darkens this site itself, so light greys become dark ones.
       Facebook positions everything with fixed heights and negative margins, so shapes are changed with clip-path, not size. */
    [data-m-tabs] { height: 48px !important; }
    [data-m-tabs] > [aria-label$=" of 6"], [data-m-app] { display: none !important; }
    html[data-m="home"] [data-m-tabs] [aria-label="Back"] { visibility: hidden; }
    html[data-m="home"] [data-m-tabs] div:has(> h1), html[data-m="home"] [data-m-tabs] h1 { overflow: visible !important; }
    html[data-m="home"] [data-m-tabs] h1 { position: relative; left: -26px; }
    html[data-m="home"] [data-m-tabs] h1 * { font-size: 0 !important; }
    html[data-m="home"] [data-m-tabs] h1::before { content: "Stalls"; font: 800 26px/36px sans-serif; letter-spacing: -.6px; color: #111; }
    [data-m-card] { background: #e9ebee !important; clip-path: inset(3px 5px 5px 5px round 18px); }
    [data-m-card] .nb::before, [data-m-card] .nb::after { border-color: transparent !important; }
    #m-bar { position: fixed; z-index: 50; left: 20px; right: 20px; bottom: 12px; height: 56px; display: none; border-radius: 28px;
      background: #f4f5f7f7; border: 1px solid #0000001f; box-sizing: border-box; backdrop-filter: blur(18px); box-shadow: 0 6px 24px #0005; overflow: hidden; }
    html[data-m-bar] #m-bar { display: flex; }
    #m-bar button { all: unset; flex: 1; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 2px; font: 600 10px sans-serif; color: #555; }
    #m-bar button[data-on] { color: #1d7a52; }
    #m-bar svg { width: 23px; height: 23px; fill: none; stroke: currentColor; stroke-width: 2; stroke-linecap: round; stroke-linejoin: round; }
    #m-search { position: fixed; inset: 0; z-index: 60; background: #fff; display: flex; align-items: flex-start; gap: 12px; padding: 12px 14px; }
    #m-search input { flex: 1; min-width: 0; height: 46px; box-sizing: border-box; padding: 0 18px; border: 0; outline: 0; border-radius: 23px; font: 17px sans-serif; }
    #m-search button { all: unset; height: 46px; font: 600 15px/46px sans-serif; color: #1d7a52; }
    #m-search input, #screen-root input:not([type="file"]), #screen-root textarea { background: #e9ebee !important; color: #111 !important; }
    [data-m-field], [data-m-field]::before, [data-m-field]::after { border-image: none !important; background: #e9ebee !important; border-color: #d5d8dc !important; border-radius: 12px !important; }
    [data-m-in] { background: transparent !important; color: #111 !important; }
    [data-m-grey]::before { background: #f4f5f7 !important; }
    #m-cover { position: fixed; inset: 0; z-index: 2147483647; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 20px;
      background: #14181d; color: #eee; font: 17px sans-serif; text-align: center; padding: 30px; box-sizing: border-box; }
    #m-cover button { font: 600 16px sans-serif; padding: 12px 26px; border: 0; border-radius: 22px; background: #1d7a52; color: #fff; }
  `);
  // Every photo is hidden until the app has said that this exact one is fine (data-m-ok), however it got here.
  // It also normally arrives as a blank 3x9 picture first; once the app has checked it, swap() asks for the real one.
  const HIGHLIGHT = /*HIGHLIGHT*/false;                     // set by the app: outline flagged photos instead of hiding them
  const why = new Map(), verdict = new Map(); let again = 0;                 // address -> true fine, false blocked, null couldn't be checked
  const plain = i => i.src.replace(/[?&]mk=\d+$/, '');
  const photo = i => /^https:\/\/[^\/]*(fbcdn\.net|fbsbx\.com)\/(?!rsrc\.php)/.test(i.src);
  const asked = new Set(), hurried = new Set();
  const judge = i => {
    const u = plain(i), flagged = photo(i) && verdict.get(u) === false, ok = !photo(i) || verdict.get(u) === true || (HIGHLIGHT && flagged);
    if (HIGHLIGHT && i.hasAttribute('data-m-flagged') !== flagged) i.toggleAttribute('data-m-flagged', flagged);
    if (i.hasAttribute('data-m-ok') !== ok) i.toggleAttribute('data-m-ok', ok);
    if (!photo(i)) return;
    if (!verdict.has(u)) { if (!asked.has(u)) { asked.add(u); stallsGuard.check(u, false); } }
    else if (ok && i.complete && i.naturalWidth === 3 && i.naturalHeight === 9) i.src = u + (u.includes('?') ? '&' : '?') + 'mk=' + ++again;
  };
  Object.defineProperty(window, '__stallsReady', { value: (u, ok, reason) => { verdict.set(u, ok); why.set(u, reason); for (const i of document.images) if (plain(i) === u) judge(i); if (ok === false) soon(); } });
  new MutationObserver(l => {                               // runs before anything is painted
    for (const m of l) {
      if (m.type === 'attributes') { if (m.target instanceof HTMLImageElement) judge(m.target); }
      else for (const n of m.addedNodes) if (n.nodeType === 1) { if (n instanceof HTMLImageElement) judge(n); else for (const i of n.getElementsByTagName('img')) judge(i); }
    }
  }).observe(document, { childList: true, subtree: true, attributes: true, attributeFilter: ['src'] });
  document.adoptedStyleSheets = [...document.adoptedStyleSheets, sheet];
  const blocked = i => photo(i) && verdict.get(plain(i)) === false;
  // The listing card around a picture: the nearest box narrower than the screen that also has text (price, title) below it
  const cardOf = i => {
    for (let n = i.parentElement; n && n !== document.body; n = n.parentElement) {
      if (n.dataset.mHide !== undefined || n.dataset.mCard !== undefined) return n;
      if (n.offsetWidth > innerWidth * 0.62) return null;
      if (n.offsetWidth > 110 && n.offsetHeight > i.offsetHeight + 30 && n.textContent.trim()) {
        const p = n.parentElement;   // Facebook wraps each card in a box of the same size
        return p && p.offsetWidth === n.offsetWidth && p.offsetHeight === n.offsetHeight ? p : n;
      }
    }
    return null;
  };
  const cover = on => {
    let c = document.getElementById('m-cover');
    if (!on) return c && c.remove();
    if (c) return;
    c = document.createElement('div'); c.id = 'm-cover';
    const t = document.createElement('div'), b = document.createElement('button');
    t.textContent = 'This listing is hidden because a photo in it looks like nudity.';
    b.textContent = 'Go back'; b.onclick = () => history.length > 1 ? history.back() : location.assign(HOME);
    c.append(t, b); document.body.append(c);
  };
  // --- Bottom bar in place of Facebook's tab strip and "Open app"
  const TABS = [
    ['Home', '/marketplace/', 'M3 11l9-8 9 8v9a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1z'],
    ['Search', null, 'M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0-14zM16.2 16.2L21 21'],
    ['Sell', '/marketplace/selling/item/', 'M12 5v14M5 12h14'],
    ['Inbox', '/marketplace/inbox/', 'M4 5h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1h-9l-5 4v-4H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z'],
    ['You', '/marketplace/selling/', 'M12 3a4.5 4.5 0 1 0 0 9a4.5 4.5 0 1 0 0-9zM4 21c0-4 3.5-6 8-6s8 2 8 6'],
  ];
  const openSearch = () => {
    if (document.getElementById('m-search')) return;
    const f = document.createElement('form'), i = document.createElement('input'), x = document.createElement('button');
    f.id = 'm-search'; i.type = 'search'; i.placeholder = 'Search listings'; i.enterKeyHint = 'search'; i.autocomplete = 'off';
    if (location.pathname.includes('/search')) i.value = new URLSearchParams(location.search).get('query') || '';
    x.type = 'button'; x.textContent = 'Cancel'; x.onclick = () => f.remove();
    f.onsubmit = e => { e.preventDefault(); const q = i.value.trim(); if (q) { f.remove(); location.assign('/marketplace/category/search/?query=' + encodeURIComponent(q)); } };
    for (const k of ['keydown', 'keyup', 'keypress', 'input', 'touchstart', 'touchend', 'click']) f.addEventListener(k, e => e.stopPropagation());
    f.append(i, x); document.body.append(f); i.focus();
  };
  window.__stallsBack = () => { const s = document.getElementById('m-search'); if (s) s.remove(); return !!s; };   // asked by the app's Back button
  // Facebook's own search icon and chip on the home page open the same box
  for (const k of ['touchstart', 'touchend', 'pointerdown', 'pointerup', 'mousedown', 'mouseup', 'click']) addEventListener(k, e => {
    const b = location.pathname === HOME && e.target.closest && e.target.closest('#screen-root [data-action-id]');
    if (!b || !(b.getAttribute('aria-label') === 'Search' || b.textContent.trim() === 'Search')) return;
    e.stopImmediatePropagation(); if (k === 'click') openSearch();
  }, true);
  const bar = () => {
    const p = location.pathname, h = document.documentElement;
    const where = p === HOME ? 'home' : /^\/marketplace\/item\//.test(p) ? 'item' : 'other';
    if (h.dataset.m !== where) h.dataset.m = where;
    // Not while typing, selling, chatting or signing in
    const show = signedIn() && p.startsWith('/marketplace/') && !p.startsWith('/marketplace/selling/item') && innerHeight > 560;
    if (show !== h.hasAttribute('data-m-bar')) h.toggleAttribute('data-m-bar', show);
    let b = document.getElementById('m-bar');
    if (!b) {
      b = document.createElement('div'); b.id = 'm-bar';
      for (const [name, to, d] of TABS) {
        const x = document.createElement('button'), s = document.createElementNS('http://www.w3.org/2000/svg', 'svg'), q = document.createElementNS('http://www.w3.org/2000/svg', 'path');
        s.setAttribute('viewBox', '0 0 24 24'); q.setAttribute('d', d); s.append(q); x.append(s, name); x.dataset.name = name;
        x.onclick = () => {
          if (to === HOME && location.pathname === HOME && scrollY > 50) return scrollTo({ top: 0, behavior: 'smooth' });
          if (to) return location.assign(to);
          openSearch();
        };
        b.append(x);
      }
      document.body.append(b);
    }
    const on = p === HOME ? 'Home' : p.includes('/search') ? 'Search' : p.startsWith('/marketplace/inbox') ? 'Inbox' : p === '/marketplace/selling/' ? 'You' : '';
    for (const x of b.children) if (x.hasAttribute('data-on') !== (x.dataset.name === on)) x.toggleAttribute('data-on', x.dataset.name === on);
  };
  const toned = new WeakMap();
  const looks = () => {
    bar();
    const tab = document.querySelector('[data-action-id][aria-label$=" of 6"]');
    if (tab && !tab.parentElement.hasAttribute('data-m-tabs')) tab.parentElement.setAttribute('data-m-tabs', '');
    for (const f of document.querySelectorAll('.fixed-container.bottom')) {
      const app = f.textContent.trim() === 'Open app';
      if (app !== f.hasAttribute('data-m-app')) f.toggleAttribute('data-m-app', app);
    }
    // The profile, Inbox and Sell chips are in the bottom bar now: slide the row along so it starts at Categories
    if (location.pathname === HOME) {
      const cat = [...document.querySelectorAll('.hscroller [data-action-id]')].find(x => x.textContent.trim() === 'Categories');
      const row = cat && cat.closest('.hscroller').firstElementChild;
      if (row && !row.dataset.mChips) {
        const by = cat.getBoundingClientRect().left - row.getBoundingClientRect().left - 12;
        if (by > 40) {
          row.dataset.mChips = 1; row.style.setProperty('margin-left', -by + 'px', 'important');
          for (const x of row.querySelectorAll('[data-action-id]')) if (x.getBoundingClientRect().right < cat.getBoundingClientRect().left) x.style.visibility = 'hidden';
        }
      }
    }
    // Facebook paints boxes with ::before. Mid greys are too dark for Android to darken and too light for a dark page: lighten them first
    for (const n of document.querySelectorAll('#screen-root [class*="bg-s"]')) {
      if (toned.get(n) === n.className) continue;
      const m = (getComputedStyle(n, '::before').backgroundColor.match(/[\d.]+/g) || []).map(Number), l = (m[0] + m[1] + m[2]) / 3;
      toned.set(n, n.className);
      const grey = (m[3] === undefined || m[3] > 0.5) && l > 150 && l < 218 && Math.max(m[0], m[1], m[2]) - Math.min(m[0], m[1], m[2]) < 14;
      if (grey !== n.hasAttribute('data-m-grey')) n.toggleAttribute('data-m-grey', grey);
    }
    if (location.pathname.startsWith('/marketplace/selling/item'))        // form boxes stay white in dark mode otherwise
      for (const i of document.querySelectorAll('input:not([type="file"]), textarea')) {
        const r = i.getBoundingClientRect();
        if (r.width < 50 || i.dataset.mIn) continue;
        let row = i; while (row.parentElement && row.parentElement.offsetHeight <= r.height + 14 && row.parentElement.offsetWidth <= r.width + 8) row = row.parentElement;
        // The visible box is a separate element lying behind the field
        const box = [...document.querySelectorAll('#screen-root [class*="bg-s"]')].find(n => { const q = n.getBoundingClientRect();
          return !n.contains(i) && q.left <= r.left - 5 && q.right >= r.right && q.height <= r.height + 14 && Math.abs(q.top + q.height / 2 - r.top - r.height / 2) < 8; });
        if (box) { box.setAttribute('data-m-field', ''); row.dataset.mIn = i.dataset.mIn = 1; }
      }
    for (const i of document.images) {
      if (i.offsetWidth < 150) continue;
      const c = cardOf(i); if (c && !c.hasAttribute('data-m-card')) c.setAttribute('data-m-card', '');
    }
  };
  const tidy = () => {
    if (!document.body) return;
    if (feed()) { location.replace(HOME); return; }
    if (!document.adoptedStyleSheets.includes(sheet)) document.adoptedStyleSheets = [...document.adoptedStyleSheets, sheet];
    for (const h of document.querySelectorAll('[data-m-hide]'))           // the page reused this box for another listing
      if (![...h.querySelectorAll('img')].some(blocked)) h.removeAttribute('data-m-hide');
    looks();
    for (const i of document.images) {
      judge(i);
      if (photo(i) && !verdict.has(plain(i)) && !hurried.has(plain(i))) {        // on screen, or nearly: check these before the rest
        const r = i.getBoundingClientRect();
        if (r.width && r.bottom > -200 && r.top < innerHeight * 1.4) { hurried.add(plain(i)); stallsGuard.check(plain(i), true); }
      }
    }
    let bad = false;
    if (HIGHLIGHT) {
      for (const c of document.querySelectorAll('[data-m-flag]')) if (![...c.querySelectorAll('img')].some(blocked)) c.removeAttribute('data-m-flag');
      let reason = '';
      for (const i of document.images) {
        if (!blocked(i)) continue;
        const c = cardOf(i), r = why.get(plain(i)) || 'flagged';
        if (c) { if (c.dataset.mFlag !== r) c.setAttribute('data-m-flag', r); } else if (i.offsetWidth >= 90) reason = r;
      }
      let n = document.getElementById('m-note');
      if (!(reason && location.pathname.startsWith('/marketplace/item/'))) { if (n) n.remove(); return; }
      if (!n) { n = document.createElement('div'); n.id = 'm-note'; document.body.append(n); }
      const t = 'This listing would be hidden: ' + reason; if (n.textContent !== t) n.textContent = t;
      return;
    }
    for (const i of document.images) {
      if (!blocked(i)) continue;
      const card = cardOf(i);
      if (card) card.setAttribute('data-m-hide', '');
      else if (i.offsetWidth >= 90) bad = true;    // a photo on the listing's own page
    }
    cover(bad && location.pathname.startsWith('/marketplace/item/'));
  };
  let due = 0;
  const soon = () => { if (!due) due = setTimeout(() => { due = 0; tidy(); }, 60); };
  addEventListener('load', e => { if (e.target instanceof HTMLImageElement) { judge(e.target); soon(); } }, true);
  new MutationObserver(soon).observe(document, { childList: true, subtree: true });
  setInterval(tidy, 1000); addEventListener('scroll', soon, { passive: true, capture: true });
})();
