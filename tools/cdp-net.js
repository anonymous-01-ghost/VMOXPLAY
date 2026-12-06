// Captura toda la red de una pestaña de Chrome del teléfono (incluye fallos).
const wsUrl = process.argv[2];
const ws = new WebSocket(wsUrl);
let id = 0;
const pending = new Map();
const reqs = new Map();
const events = [];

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
    reqs.set(msg.params.requestId, { url: msg.params.request.url, method: msg.params.request.method });
  }
  if (msg.method === 'Network.responseReceived') {
    const r = reqs.get(msg.params.requestId);
    if (r) events.push({ k: 'res', s: msg.params.response.status, u: r.url.slice(0, 300) });
  }
  if (msg.method === 'Network.loadingFailed') {
    const r = reqs.get(msg.params.requestId);
    events.push({ k: 'fail', e: msg.params.errorText, u: r ? r.url.slice(0, 300) : '?' });
  }
};

ws.onerror = (e) => console.log('WSERR', e.message || 'err');

ws.onopen = async () => {
  try {
    await send('Network.enable');
    await send('Page.enable');
    await send('Page.reload', { ignoreCache: true });
    await new Promise((r) => setTimeout(r, 16000));
    const shown = new Set();
    for (const e of events) {
      const key = JSON.stringify(e);
      if (shown.has(key)) continue;
      shown.add(key);
      console.log(key);
    }
    process.exit(0);
  } catch (e) {
    console.log('ERROR', e.message);
    process.exit(1);
  }
};
