// Abre una URL en el Chrome del telefono, pulsa play y captura red (incluye cuerpos de API).
const wsUrl = process.argv[2];
const target = process.argv[3];
const ws = new WebSocket(wsUrl);
let id = 0;
const pending = new Map();
const requests = [];

function send(method, params = {}) {
  return new Promise((resolve, reject) => {
    const reqId = ++id;
    pending.set(reqId, { resolve, reject });
    ws.send(JSON.stringify({ id: reqId, method, params }));
  });
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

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
  if (msg.method === 'Network.responseReceived') {
    const r = requests.find((x) => x.id === msg.params.requestId);
    if (r) {
      r.status = msg.params.response.status;
      r.mime = msg.params.response.mimeType;
    }
  }
};

ws.onerror = (e) => console.log('WSERR', e.message || 'err');

ws.onopen = async () => {
  try {
    await send('Network.enable');
    await send('Page.enable');
    await send('Page.navigate', { url: target });
    await sleep(9000);

    // Intentar pulsar el boton de play / primer episodio.
    await send('Runtime.evaluate', {
      expression: `(function(){
        var els=Array.from(document.querySelectorAll('button,a,div[role=button]'));
        for(var i=0;i<els.length;i++){
          var t=((els[i].textContent||'')+'').toLowerCase();
          if(/play|reproducir|ver ahora|watch/.test(t)){els[i].click();return 'clicked:'+t.slice(0,20);}
        }
        var big=document.querySelector('[class*=play],[aria-label*=lay],[title*=lay]');
        if(big){big.click();return 'clicked-icon';}
        return 'no-play-button';
      })()`,
      returnByValue: true,
    }).then((r) => console.log('CLICK', JSON.stringify(r && r.result && r.result.value)));

    await sleep(15000);

    const interesting = requests.filter((r) => /wefeed|\/api\/|\.m3u8|\.mp4|play|stream|aoneroom|media/i.test(r.url));
    for (const r of interesting.slice(0, 40)) {
      console.log(`${r.method} ${r.status ?? '---'} ${r.mime ?? ''} ${r.url.slice(0, 220)}`);
      const cookie = r.headers['Cookie'] || r.headers['cookie'];
      if (cookie && /wefeed/.test(r.url)) console.log('   cookie:', cookie.slice(0, 200));
    }

    // Cuerpos de las respuestas de API (subject/play y detail).
    for (const r of requests.filter((x) => /wefeed-h5api-bff/.test(x.url)).slice(-6)) {
      try {
        const body = await send('Network.getResponseBody', { requestId: r.id });
        const text = (body.body || '').slice(0, 700);
        console.log('BODY', r.url.slice(0, 140), '=>', text);
      } catch (e) {
        console.log('BODY ERR', r.url.slice(0, 100));
      }
    }

    // Estado del <video> si existe.
    const vid = await send('Runtime.evaluate', {
      expression: `(function(){var v=document.querySelector('video');return v?JSON.stringify({src:v.currentSrc||v.src,dur:v.duration,playing:!v.paused}):'no-video';})()`,
      returnByValue: true,
    });
    console.log('VIDEO', JSON.stringify(vid && vid.result && vid.result.value));
    process.exit(0);
  } catch (e) {
    console.log('ERROR', e.message);
    process.exit(1);
  }
};
