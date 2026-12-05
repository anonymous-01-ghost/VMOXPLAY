// Recarga una pestaña de Chrome y registra red, consola y errores de la página.
const wsUrl = process.argv[2];
const ws = new WebSocket(wsUrl);
let id = 0;
const pending = new Map();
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
  if (msg.method === 'Network.responseReceived') {
    const r = msg.params.response;
    if (r.status >= 400 || /api|graphql|search|home|list|play/i.test(r.url)) {
      events.push({ kind: 'res', url: r.url, status: r.status, mime: r.mimeType });
    }
  }
  if (msg.method === 'Network.loadingFailed') {
    events.push({ kind: 'fail', err: msg.params.errorText, id: msg.params.requestId });
  }
  if (msg.method === 'Runtime.consoleAPICalled') {
    events.push({ kind: 'console', type: msg.params.type, text: (msg.params.args || []).map(a => a.value || a.description || '').join(' ').slice(0, 200) });
  }
  if (msg.method === 'Runtime.exceptionThrown') {
    const d = msg.params.exceptionDetails;
    events.push({ kind: 'exception', text: (d.exception && (d.exception.description || d.exception.value)) || d.text });
  }
  if (msg.method === 'Log.entryAdded') {
    events.push({ kind: 'log', level: msg.params.entry.level, text: (msg.params.entry.text || '').slice(0, 200) });
  }
};

ws.onopen = async () => {
  try {
    await send('Network.enable');
    await send('Runtime.enable');
    await send('Log.enable');
    await send('Page.enable');
    await send('Page.reload', { ignoreCache: true });
    await new Promise(r => setTimeout(r, 20000));
    const info = await send('Runtime.evaluate', {
      expression: `(() => {
        const root = window.__NEXT_DATA__ || {};
        const pp = (root.props && root.props.pageProps) || {};
        return JSON.stringify({
          loc: location.href,
          nextKeys: Object.keys(pp),
          vest: pp.vestData ? {
            baseUrl: pp.vestData.baseUrl,
            playDomain: pp.vestData.playDomain,
            imgDomain: pp.vestData.imgDomain,
            host: pp.vestData.host
          } : null,
          nextHtml: (document.getElementById('__next') || {}).innerHTML ? document.getElementById('__next').innerHTML.length : -1
        });
      })()`,
      returnByValue: true
    });
    console.log('INFO:', info.result.value);
    const seen = new Set();
    for (const e of events) {
      const key = JSON.stringify(e);
      if (seen.has(key)) continue;
      seen.add(key);
      console.log('EV', key.slice(0, 300));
    }
    process.exit(0);
  } catch (e) {
    console.log('ERROR', e.message);
    process.exit(1);
  }
};
