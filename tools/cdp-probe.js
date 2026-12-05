// Pequeño cliente CDP para inspeccionar una web desde el WebView del teléfono.
const wsUrl = process.argv[2];
const target = process.argv[3];
const waitMs = Number(process.argv[4] || 18000);

const ws = new WebSocket(wsUrl);
let id = 0;
const pending = new Map();
const requests = [];
const responses = [];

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
    requests.push({ url: r.url, method: r.method, type: msg.params.type, headers: r.headers });
  }
  if (msg.method === 'Network.responseReceived') {
    responses.push({ url: msg.params.response.url, status: msg.params.response.status });
  }
};

ws.onerror = (e) => { console.error('WS ERROR', e.message || e); process.exit(1); };

ws.onopen = async () => {
  try {
    await send('Network.enable');
    await send('Page.enable');
    await send('Runtime.enable');
    await send('Page.navigate', { url: target });
    await new Promise((r) => setTimeout(r, waitMs));

    const expr = `(() => {
      const links = Array.from(document.querySelectorAll('a[href*="/detail/"]'))
        .map(a => ({ href: a.href, text: (a.innerText || '').trim().slice(0, 80) }));
      return JSON.stringify({
        url: location.href,
        title: document.title,
        bodyLen: document.body ? document.body.innerText.length : 0,
        bodyHead: document.body ? document.body.innerText.slice(0, 300) : '',
        linkCount: links.length,
        links: links.slice(0, 12)
      });
    })()`;
    const res = await send('Runtime.evaluate', { expression: expr, returnByValue: true });
    console.log('DOM:', res.result.value);

    const interesting = (u) => /\/api|search|detail|list|home|video|recommend|play/i.test(u);
    console.log('XHR/FETCH:', JSON.stringify(requests.filter((r) => (r.type === 'XHR' || r.type === 'Fetch') && interesting(r.url)).slice(0, 20), null, 1));
    console.log('RESPONSES:', JSON.stringify(responses.filter((r) => interesting(r.url)).slice(0, 20), null, 1));
    ws.close();
    process.exit(0);
  } catch (e) {
    console.error('ERROR', e.message);
    process.exit(1);
  }
};
