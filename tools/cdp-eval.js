// Evalúa una expresión en una pestaña de Chrome del teléfono vía CDP.
const wsUrl = process.argv[2];
const expression = process.argv[3];

const ws = new WebSocket(wsUrl);
let id = 0;
const pending = new Map();
const netLog = [];
const timer = setTimeout(() => {
  console.log('TIMEOUT');
  process.exit(2);
}, 30000);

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
    netLog.push({ url: r.url, status: r.status, mime: r.mimeType });
  }
};

ws.onerror = (e) => { console.log('WSERROR', e.message || 'err'); };

ws.onopen = async () => {
  try {
    await send('Network.enable');
    await send('Runtime.enable');
    const res = await send('Runtime.evaluate', {
      expression,
      awaitPromise: true,
      returnByValue: true,
      timeout: 20000,
    });
    clearTimeout(timer);
    console.log('RESULT:', JSON.stringify(res.result).slice(0, 3000));
    console.log('NET:', JSON.stringify(netLog.slice(-12)));
    process.exit(0);
  } catch (e) {
    console.log('ERROR', e.message);
    process.exit(1);
  }
};
