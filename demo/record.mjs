// Grava o vídeo de demonstração do LumiLauncher a partir do preview (só dados de exemplo).
// Uso: node demo/record.mjs http://localhost:8765  → gera lumilauncher-demo.mp4
// Precisa de: chromium e ffmpeg no PATH, Node 22+ (WebSocket nativo).
import { spawn, execFileSync } from 'node:child_process';
import { mkdtempSync, writeFileSync, rmSync, mkdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const BASE = process.argv[2] || 'http://localhost:8765';
const OUT = process.argv[3] || 'lumilauncher-demo.mp4';
const W = 540, H = 960, DPR = 2; // vídeo 1080x1920 (vertical)
const work = mkdtempSync(join(tmpdir(), 'lumilauncher-demo-'));
const frames = join(work, 'frames'); mkdirSync(frames);
const sleep = ms => new Promise(r => setTimeout(r, ms));

// ---- Chromium + CDP ----
const port = 9333;
const chrome = spawn('chromium', [`--headless=new`, `--remote-debugging-port=${port}`, `--user-data-dir=${join(work, 'profile')}`,
  `--window-size=${W},${H}`, '--hide-scrollbars', '--mute-audio', 'about:blank'], { stdio: 'ignore' });
let targets;
for (let i = 0; i < 50 && !targets; i++) { await sleep(200); try { targets = await (await fetch(`http://127.0.0.1:${port}/json`)).json(); } catch {} }
const ws = new WebSocket(targets.find(t => t.type === 'page').webSocketDebuggerUrl);
await new Promise(r => ws.onopen = r);
let seq = 0; const waiting = new Map(), handlers = {};
ws.onmessage = e => { const m = JSON.parse(e.data); if (m.id && waiting.has(m.id)) { waiting.get(m.id)(m.result); waiting.delete(m.id); } else if (m.method) handlers[m.method]?.(m.params); };
const cdp = (method, params = {}) => new Promise(r => { const id = ++seq; waiting.set(id, r); ws.send(JSON.stringify({ id, method, params })); });
const js = async expr => (await cdp('Runtime.evaluate', { expression: expr, awaitPromise: true, returnByValue: true }))?.result?.value;

await cdp('Page.enable');
await cdp('Emulation.setDeviceMetricsOverride', { width: W, height: H, deviceScaleFactor: DPR, mobile: false });

// ---- gravação: screencast com o horário de cada quadro ----
const shots = [];
handlers['Page.screencastFrame'] = p => {
  const f = join(frames, `${String(shots.length).padStart(5, '0')}.jpg`);
  writeFileSync(f, Buffer.from(p.data, 'base64'));
  shots.push({ f, t: p.metadata.timestamp });
  cdp('Page.screencastFrameAck', { sessionId: p.sessionId });
};

// ---- palco: legenda + círculo de toque (injetados na página) ----
const STAGE = `(() => {
  const s=document.createElement('style'); s.textContent=\`
    #cap{position:fixed;left:0;right:0;bottom:34px;text-align:center;color:#fff;font:300 22px Selawik,'Segoe UI',sans-serif;letter-spacing:.3px;opacity:0;transition:opacity .35s;z-index:99;pointer-events:none}
    #cap b{color:var(--accent);font-weight:400}
    #dot{position:fixed;width:46px;height:46px;margin:-23px 0 0 -23px;border-radius:50%;background:rgba(255,255,255,.35);border:2px solid rgba(255,255,255,.7);pointer-events:none;z-index:100;opacity:0;transform:scale(.6);transition:opacity .15s, transform .15s}
    #dot.on{opacity:1;transform:scale(1)}
    body{align-content:center}\`;
  document.head.append(s);
  const c=document.createElement('div'); c.id='cap'; document.body.append(c);
  const d=document.createElement('div'); d.id='dot'; document.body.append(d);
  addEventListener('pointerdown',e=>{d.style.left=e.clientX+'px';d.style.top=e.clientY+'px';d.classList.add('on')},true);
  addEventListener('pointermove',e=>{d.style.left=e.clientX+'px';d.style.top=e.clientY+'px'},true);
  addEventListener('pointerup',()=>d.classList.remove('on'),true);
  window.cap=t=>{ c.style.opacity=0; setTimeout(()=>{ c.innerHTML=t; c.style.opacity=t?1:0; },250); };
  document.querySelector('.phone').style.transform='scale(1.12)'; document.querySelector('.phone').style.marginTop='-40px';
})()`;

// ---- dedo de mentira: eventos de mouse reais (aciona tilt, segurar, deslizar) ----
const center = async sel => js(`(() => { const e=${sel}; if(!e) return null; const r=e.getBoundingClientRect(); return [r.left+r.width/2, r.top+r.height/2]; })()`);
const mouse = (type, x, y, extra = {}) => cdp('Input.dispatchMouseEvent', { type, x, y, button: 'left', buttons: type === 'mouseReleased' ? 0 : 1, clickCount: 1, ...extra });
async function tap(sel, hold = 120) {
  const p = await center(sel); if (!p) throw new Error('não achei: ' + sel);
  await mouse('mouseMoved', ...p, { buttons: 0 }); await mouse('mousePressed', ...p); await sleep(hold); await mouse('mouseReleased', ...p); await mouse('mouseMoved', 2, 2, { buttons: 0 }); await sleep(250); // tira o "hover" do item
}
const press = sel => tap(sel, 750); // segurar
async function swipe(x1, y1, x2, y2, ms = 260) {
  await mouse('mousePressed', x1, y1);
  for (let i = 1; i <= 12; i++) { await mouse('mouseMoved', x1 + (x2 - x1) * i / 12, y1 + (y2 - y1) * i / 12); await sleep(ms / 12); }
  await mouse('mouseReleased', x2, y2); await mouse('mouseMoved', 2, 2, { buttons: 0 }); await sleep(300);
}
async function type(text) { for (const ch of text) { await cdp('Input.insertText', { text: ch }); await sleep(90); } }
const q = s => `document.querySelector(${JSON.stringify(s)})`;
const item = (list, text) => `[...document.querySelectorAll(${JSON.stringify(list)})].find(e=>e.textContent.trim()===${JSON.stringify(text)})`;
const cap = t => js(`cap(${JSON.stringify(t)})`);

// ================= roteiro =================
await cdp('Page.navigate', { url: `${BASE}/launcher.html` });
await sleep(800);
await js(`localStorage.clear(); localStorage.setItem('accent','#1ba1e2'); localStorage.setItem('onboarded','true'); localStorage.setItem('lang','"pt"')`); // pula a introdução; dados de exemplo são em português
await cdp('Page.reload'); await sleep(600);
await js(STAGE);
await js(`document.querySelectorAll('.fav li').forEach(e=>e.style.opacity=0)`); // a entrada fica pra quando a gravação começar
await cdp('Page.startScreencast', { format: 'jpeg', quality: 88, everyNthFrame: 1 });
await sleep(300);
await js(`document.querySelectorAll('.fav li').forEach(e=>e.style.opacity=''); onShow()`);
await cap('<b>LumiLauncher</b> — um launcher minimalista no estilo windows phone'); await sleep(2600);

await cap('toque no relógio pra escolher a <b>cor de realce</b>'); await sleep(600);
await tap(q('#clock')); await sleep(900);
await tap(`[...document.querySelectorAll('#grid button')][9]`); await sleep(700);
await tap(`[...document.querySelectorAll('#grid button')][12]`); await sleep(700);
await tap(`[...document.querySelectorAll('#grid button')][2]`); await sleep(700);
await tap(`[...document.querySelectorAll('#grid button')][12]`); await sleep(500);
await tap(`${q('#picker')}.querySelector('.hint')`); await sleep(700);

await cap('deslize pro lado: <b>todos os apps</b>'); await sleep(400);
{ const p = await center(q('.phone')); await swipe(p[0] + 120, p[1] + 60, p[0] - 120, p[1] + 60); }
await sleep(1300);
await cap('ícones na cor de realce · toque numa letra pra pular'); await sleep(900);
await tap(q('#all li.letter')); await sleep(1000);
await tap(item('#jump button', 'u')); await sleep(1200);

await cap('segure um app pra <b>fixar na tela inicial</b>'); await sleep(500);
await press(item('#all li', 'uber')); await sleep(1100);
await tap(`${q('#menu')}.children[0]`); await sleep(1200);

await cap('a busca só filtra — nada abre sozinho'); await sleep(300);
await tap(q('#q')); await type('ca'); await sleep(1300);
await js(`$('q').value=''; renderAll(); $('q').blur()`); await sleep(300);
await tap(`${q('.drawer')}.querySelector('.hint')`); await sleep(1300);

await cap('<b>telefone</b>, <b>mensagens</b> e <b>notas</b> embutidos'); await sleep(500);
await tap(item('#fav li', 'telefone1')); await sleep(1400);
{ const p = await center(q('#app-telefone .pivots')); await swipe(p[0] + 120, p[1], p[0] - 120, p[1]); await sleep(1000); await swipe(p[0] + 120, p[1], p[0] - 120, p[1]); }
await sleep(700);
for (const k of '11987') { await tap(`[...document.querySelectorAll('#keys button')].find(b=>b.firstChild.textContent===${JSON.stringify(k)})`, 80); }
await sleep(900);
await js(`back()`); await sleep(1300);

await tap(item('#fav li', 'mensagens2')); await sleep(1400);
await tap(`${q('#threads')}.children[0]`); await sleep(1300);
await tap(q('#msg')); await type('combinado, até lá!'); await sleep(300);
await tap(`${q('.compose')}.querySelector('.btn')`); await sleep(1300);
await js(`back()`); await sleep(1100); await js(`back()`); await sleep(1300);

await tap(item('#fav li', 'notas')); await sleep(1300);
await tap(q('#app-notas .fab')); await sleep(900);
await type('lembrar: o LumiLauncher é open-source'); await sleep(1100);
await js(`back()`); await sleep(1200); await js(`back()`); await sleep(1300);

await cap('e uma tela de ligação no mesmo estilo');
await cdp('Page.navigate', { url: `${BASE}/call.html` }); await sleep(700);
await js(STAGE); await js(`cap('e uma tela de ligação no mesmo estilo')`); await sleep(1600);
await tap(item('button', 'atender')); await sleep(1500);
await tap(item('button', 'viva-voz')); await sleep(900);
await tap(item('button', 'encerrar')); await sleep(1600);
await js(`cap('<b>LumiLauncher</b> · open-source')`); await sleep(2200);

await cdp('Page.stopScreencast'); await sleep(300);
ws.close(); chrome.kill();

// ---- monta o MP4: cada quadro dura até o próximo ----
const list = shots.map((s, i) => `file '${s.f}'\nduration ${Math.max(0.001, ((shots[i + 1]?.t ?? s.t + 0.5) - s.t)).toFixed(4)}`).join('\n') + `\nfile '${shots.at(-1).f}'\n`;
writeFileSync(join(work, 'list.txt'), list);
execFileSync('ffmpeg', ['-y', '-loglevel', 'error', '-f', 'concat', '-safe', '0', '-i', join(work, 'list.txt'),
  '-vf', 'fps=30,scale=1080:1920:flags=lanczos,format=yuv420p', '-c:v', 'libx264', '-crf', '20', '-preset', 'slow', '-movflags', '+faststart', OUT], { stdio: 'inherit' });
rmSync(work, { recursive: true, force: true });
console.log(`ok: ${OUT} (${shots.length} quadros)`);
