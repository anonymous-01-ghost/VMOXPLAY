// Diagnostico del reproductor de m2box: captura botones, hace clic en play y captura la API/streams.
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
    requests.push({ id: msg.params.requestId, method: r.method, url: r.url, postData: r.postData });
  }
  if (msg.method === 'Network.responseReceived') {
    const r = requests.find((x) => x.id === msg.params.requestId);
    if (r) { r.status = msg.params.response.status; r.mime = msg.params.response.mimeType; }
  }
};
ws.onerror = (e) => console.log('WSERR', e.message || 'err');
ws.onopen = async () => {
  try {
    await send('Network.enable');
    await send('Page.enable');
    await send('Page.navigate', { url: target });
    await sleep(9000);
    console.log('STATE', await evaluate(`JSON.stringify({u:location.href,title:document.title,len:(document.body?document.body.innerText.length:0)})`));

    // Elementos clicables relacionados con play/episodios.
    console.log('CANDIDATOS', await evaluate(`(function(){
      var out=[];
      var els=Array.from(document.querySelectorAll('button,a,[role=button],svg,div'));
      for(var i=0;i<els.length && out.length<25;i++){
        var e=els[i];
        var t=((e.innerText||'')+'').trim().replace(/\\s+/g,' ').slice(0,40);
        var a=(e.getAttribute&&(e.getAttribute('aria-label')||e.getAttribute('title')||''))||'';
        var cls=(e.className&&e.className.baseVal!==undefined?e.className.baseVal:e.className)||'';
        var href=e.getAttribute&&e.getAttribute('href')||'';
        if(/play|watch|reproducir|episode|episodio|ver/i.test(t+' '+a+' '+cls+' '+href)){
          out.push({tag:e.tagName,lbl:(t||a).slice(0,30),cls:(''+cls).slice(0,40),href:href.slice(0,60)});
        }
      }
      return JSON.stringify(out);
    })()`));

    // Click en el primer candidato que parezca reproductor y luego en el episodio.
    console.log('CLICK1', await evaluate(`(function(){
      var els=Array.from(document.querySelectorAll('button,a,[role=button],[class*=play],[aria-label*=lay]'));
      for(var i=0;i<els.length;i++){
        var t=((els[i].innerText||'')+'').toLowerCase();
        var c=(''+(els[i].className||'')).toLowerCase();
        var a=((els[i].getAttribute&&(els[i].getAttribute('aria-label')||''))||'').toLowerCase();
        if(/play|reproducir|watch now|ver ahora/.test(t)||/play/.test(c)||/play/.test(a)){els[i].click();return els[i].tagName+':'+t.slice(0,25)+'|'+c.slice(0,30);}
      }
      return 'none';
    })()`));
    await sleep(8000);
    console.log('AFTER1', await evaluate(`JSON.stringify({vids:document.querySelectorAll('video').length,src:(document.querySelector('video')||{}).src||'',btns:Array.from(document.querySelectorAll('button')).map(b=>b.innerText).filter(Boolean).slice(0,15)})`));

    const interesting = requests.filter((r) => /wefeed|\/api\/|\.m3u8|\.mp4|\.mpd|play|stream/i.test(r.url));
    for (const r of interesting.slice(0, 30)) {
      console.log(`${r.method} ${r.status ?? '---'} ${r.url.slice(0, 200)}`);
    }
    for (const r of requests.filter((x) => /wefeed-h5api-bff\/subject\/play/.test(x.url)).slice(-4)) {
      try {
        const body = await send('Network.getResponseBody', { requestId: r.id });
        console.log('PLAYBODY', (body.body || '').slice(0, 1200));
      } catch (e) { console.log('PLAYBODY ERR'); }
    }
    console.log('VIDEO', await evaluate(`(function(){var v=document.querySelector('video');return v?JSON.stringify({src:v.currentSrc||v.src,dur:v.duration,playing:!v.paused}):'no-video';})()`));
    process.exit(0);
  } catch (e) {
    console.log('ERROR', e.message);
    process.exit(1);
  }
};
