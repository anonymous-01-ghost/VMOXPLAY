// Pulsa "play" en una ficha de Pluto y captura la red para sacar la URL real.
const wsUrl = process.argv[2];
const ws = new WebSocket(wsUrl);
let id = 0;
const pending = new Map();
const reqs = [];
const navs = [];

function send(method, params = {}) {
  return new Promise((resolve, reject) => {
    const reqId = ++id;
    pending.set(reqId, { resolve, reject });
    ws.send(JSON.stringify({ id: reqId, method, params }));
  });
}

ws.onmessage = (ev) => {
  const msg = JSON.parse(ev.data);
  if (msg.id && pending.has(msg.id)) {
    const p = pending.get(msg.id);
    pending.delete(msg.id);
    if (msg.error) p.reject(new Error(JSON.stringify(msg.error)));
    else p.resolve(msg.result);
    return;
  }
  if (msg.method === 'Network.requestWillBeSent') {
    reqs.push({ url: msg.params.request.url, method: msg.params.request.method, type: msg.params.type });
  }
  if (msg.method === 'Page.frameNavigated' && msg.params.frame.parentId === undefined) {
    navs.push(msg.params.frame.url);
  }
};

ws.onerror = (e) => console.log('WSERR', e.message || 'err');

ws.onopen = async () => {
  try {
    await send('Network.enable');
    await send('Runtime.enable');
    await send('Page.enable');
    await send('Target.setAutoAttach', { autoAttach: true, waitForDebuggerOnStart: false, flatten: true });

    const click = await send('Runtime.evaluate', {
      expression: `(async () => {
        const txt = (el) => ((el.textContent || '') + '').replace(/\\s+/g, ' ').trim().toLowerCase();
        for (const el of document.querySelectorAll('button,a,[role="button"]')) {
          const t = txt(el);
          if (t.includes('reproducir') || t.includes('play') || t.includes('ver ahora') || t.includes('watch now')) {
            el.click();
            return 'clicked:' + t.slice(0, 40);
          }
        }
        const v = document.querySelector('video');
        if (v) { v.muted = true; v.play().catch(() => {}); return 'video'; }
        return 'none';
      })()`,
      awaitPromise: true,
      returnByValue: true,
    });
    console.log('CLICK:', JSON.stringify(click.result));

    await new Promise((r) => setTimeout(r, 18000));

    const interesting = (u) => /watch|graphql|playlist|m3u8|stitch|playout/i.test(u);
    console.log('--- NAVS ---');
    for (const n of [...new Set(navs)].slice(-6)) console.log(n.slice(0, 200));
    console.log('--- REQS ---');
    const seen = new Set();
    for (const r of reqs.filter((x) => interesting(x.url))) {
      if (seen.has(r.url)) continue;
      seen.add(r.url);
      if (r.url.indexOf('StreamingUrl') >= 0) { console.log('FULL:', r.url); } else { console.log(r.method, r.type, r.url.slice(0, 260)); }
    }
    const info = await send('Runtime.evaluate', {
      expression: `(() => { const v = document.querySelector('video'); return JSON.stringify({url: location.href, video: v ? (v.currentSrc || v.src || '').slice(0, 260) : null, playing: v ? (!v.paused && v.readyState > 2) : false}); })()`,
      returnByValue: true,
    });
    console.log('STATE:', info.result.value);
    process.exit(0);
  } catch (e) {
    console.log('ERROR', e.message);
    process.exit(1);
  }
};
