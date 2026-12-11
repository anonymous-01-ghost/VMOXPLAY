// Detecta como obtiene m2box el token JWT de invitado.
const wsUrl = process.argv[2];
const target = process.argv[3];
const ws = new WebSocket(wsUrl);
let id = 0;
const pending = new Map();
const requests = [];
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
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
    requests.push({ id: msg.params.requestId, method: r.method, url: r.url, headers: r.headers || {}, postData: r.postData });
  }
};
ws.onerror = (e) => console.log('WSERR', e.message || 'err');
ws.onopen = async () => {
  try {
    await send('Network.enable');
    await send('Page.enable');
    await send('Page.navigate', { url: target });
    await sleep(14000);
    const apiReqs = requests.filter((r) => /wefeed-h5api-bff/.test(r.url));
    for (const r of apiReqs) {
      console.log('REQ', r.method, r.url.slice(0, 170));
      if (r.postData) console.log('  POST', String(r.postData).slice(0, 400));
      try {
        const body = await send('Network.getResponseBody', { requestId: r.id });
        const text = body.body || '';
        if (/eyJ[A-Za-z0-9_-]+\.|token|guest|uid/i.test(text)) {
          console.log('  BODY', text.slice(0, 1200));
        }
      } catch (e) { /* cuerpo no disponible */ }
    }
    process.exit(0);
  } catch (e) {
    console.log('ERROR', e.message);
    process.exit(1);
  }
};
