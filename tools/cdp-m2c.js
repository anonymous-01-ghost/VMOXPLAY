// Reproduce un capitulo en m2box y muestra las cabeceras exactas de /subject/play y /player.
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
    requests.push({ id: msg.params.requestId, method: r.method, url: r.url, headers: r.headers || {}, postData: r.postData });
  }
};
ws.onerror = (e) => console.log('WSERR', e.message || 'err');
ws.onopen = async () => {
  try {
    await send('Network.enable');
    await send('Page.enable');
    // Ir directo a la pagina del reproductor del episodio 1.
    await send('Page.navigate', { url: target });
    await sleep(12000);
    // Si hay que pulsar "Play" en el reproductor.
    console.log('CLICK', await evaluate(`(function(){
      var b=Array.from(document.querySelectorAll('button')).find(x=>/play video|play|reproducir/i.test((x.innerText||'')));
      if(b){b.click();return 'play:'+b.innerText.slice(0,20);}
      var v=document.querySelector('video'); if(v){v.play&&v.play();return 'video.play';}
      return 'none';
    })()`));
    await sleep(12000);

    const playReqs = requests.filter((r) => /subject\/play|wefeed-h5api-bff\/detail|\.mp4|\.m3u8/.test(r.url));
    for (const r of playReqs.slice(0, 8)) {
      console.log('===', r.method, r.url.slice(0, 160));
      const h = Object.entries(r.headers).filter(([k]) => !/^(User-Agent|Accept|Accept-Encoding|Accept-Language|Referer|sec-|Sec-|Origin|Connection|Host)/.test(k));
      console.log('HEADERS', JSON.stringify(Object.fromEntries(h)).slice(0, 1500));
      if (r.postData) console.log('POSTDATA', String(r.postData).slice(0, 300));
    }
    console.log('VIDEO', await evaluate(`(function(){var v=document.querySelector('video');return v?JSON.stringify({src:(v.currentSrc||v.src).slice(0,160),dur:v.duration}):'no-video';})()`));
    process.exit(0);
  } catch (e) {
    console.log('ERROR', e.message);
    process.exit(1);
  }
};
