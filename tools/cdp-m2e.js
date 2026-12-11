// Captura las cabeceras COMPLETAS de la peticion /subject/play en m2box (incluye cookies).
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
async function evaluate(expression) {
  const r = await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true });
  return r && r.result ? r.result.value : undefined;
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
    requests.push({ id: msg.params.requestId, method: r.method, url: r.url, headers: r.headers || {} });
  }
};
ws.onerror = (e) => console.log('WSERR', e.message || 'err');
ws.onopen = async () => {
  try {
    await send('Network.enable');
    await send('Page.navigate', { url: target });
    await sleep(12000);
    await evaluate(`(function(){var b=Array.from(document.querySelectorAll('button')).find(x=>/play video|play|reproducir/i.test(x.innerText||''));if(b)b.click();var v=document.querySelector('video');if(v&&v.paused)v.play();return 'ok';})()`);
    await sleep(12000);
    const playReq = requests.filter((r) => /subject\/play/.test(r.url)).pop();
    if (playReq) {
      console.log('PLAY_URL', playReq.url);
      console.log('PLAY_HEADERS', JSON.stringify(playReq.headers, null, 1));
    } else {
      console.log('NO PLAY REQUEST');
    }
    console.log('COOKIE_NOW', await evaluate('document.cookie'));
    process.exit(0);
  } catch (e) {
    console.log('ERROR', e.message);
    process.exit(1);
  }
};
