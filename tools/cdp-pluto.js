// Captura la red de una página de Pluto TV en Chrome del teléfono y pulsa play.
const wsUrl = process.argv[2];
const ws = new WebSocket(wsUrl);
let id = 0;
const pending = new Map();
const reqs = [];
const resps = [];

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
    const r = msg.params.request;
    reqs.push({
      url: r.url,
      method: r.method,
      post: (r.postData || '').slice(0, 1200),
      headers: r.headers,
    });
  }
  if (msg.method === 'Network.responseReceived') {
    resps.push({ url: msg.params.response.url, status: msg.params.response.status });
  }
};

ws.onerror = (e) => console.log('WSERR', e.message || 'err');

ws.onopen = async () => {
  try {
    await send('Network.enable');
    await send('Runtime.enable');
    await send('Page.enable');

    const click = await send('Runtime.evaluate', {
      expression: `(() => {
        const v = document.querySelector('video');
        if (v) { v.muted = false; v.play().catch(() => {}); return 'video'; }
        const sels = ['button[aria-label*="eproducir" i]', 'button[aria-label*="Play" i]', '[data-testid*="play" i]', '[class*="play" i]'];
        for (const s of sels) { const el = document.querySelector(s); if (el) { el.click(); return s; } }
        return 'none';
      })()`,
      returnByValue: true,
    });
    console.log('CLICK:', JSON.stringify(click.result));

    await new Promise((r) => setTimeout(r, 25000));

    const interesting = (u) => /graphql|stitch|playout|m3u8|playback|watch|session/i.test(u);
    console.log('--- REQS ---');
    for (const r of reqs.filter((x) => interesting(x.url)).slice(0, 25)) {
      console.log(r.method, r.url.slice(0, 220));
      if (r.post) console.log('   POST:', r.post.slice(0, 900));
    }
    console.log('--- RESPS ---');
    for (const r of resps.filter((x) => interesting(x.url)).slice(0, 25)) {
      console.log(r.status, r.url.slice(0, 200));
    }
    console.log('VIDEO:', JSON.stringify(await send('Runtime.evaluate', {
      expression: `(() => { const v = document.querySelector('video'); return v ? {src: v.currentSrc || v.src, ready: v.readyState, paused: v.paused, err: v.error ? v.error.code : 0} : null; })()`,
      returnByValue: true,
    })).slice(0, 500));
    process.exit(0);
  } catch (e) {
    console.log('ERROR', e.message);
    process.exit(1);
  }
};
