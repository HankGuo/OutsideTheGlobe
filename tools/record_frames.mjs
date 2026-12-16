#!/usr/bin/env node
/**
 * 用 Chrome DevTools Protocol 逐帧录制 WebGL 原型的 15 秒循环，输出 PNG 序列。
 * 无第三方依赖（Node 22 自带 WebSocket / fetch）。
 *
 * 前置：
 *   1) 本地预览服务 python3 -m http.server 8931 --bind 127.0.0.1
 *   2) 无头 Chrome 带 --remote-debugging-port=9222 打开
 *      http://127.0.0.1:8931/prototype/index.html?freeze=1
 * 用法：node tools/record_frames.mjs [port] [outDir] [fps] [seconds]
 * 之后用 ffmpeg 合成：
 *   ffmpeg -framerate 15 -i out/%04d.png -c:v libx264 -pix_fmt yuv420p -crf 18 -movflags +faststart out.mp4
 */
import fs from 'node:fs';
import path from 'node:path';

const PORT = Number(process.argv[2] || 9222);
const OUT = process.argv[3] || '/tmp/otg-frames';
const FPS = Number(process.argv[4] || 15);
const SECONDS = Number(process.argv[5] || 15);
const N = FPS * SECONDS;

fs.mkdirSync(OUT, { recursive: true });
const list = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json();
const page = list.find((x) => x.type === 'page');
if (!page) throw new Error('没有找到可控制的页面标签');

const ws = new WebSocket(page.webSocketDebuggerUrl);
await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });
let id = 0;
const pending = new Map();
ws.onmessage = (e) => {
  const m = JSON.parse(e.data);
  if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id); }
};
function cmd(method, params = {}) {
  return new Promise((resolve, reject) => {
    const i = ++id;
    pending.set(i, (m) => (m.error ? reject(new Error(JSON.stringify(m.error))) : resolve(m.result)));
    ws.send(JSON.stringify({ id: i, method, params }));
  });
}

await cmd('Page.enable');
await cmd('Runtime.enable');
// 录制的是参赛画面，隐藏原型的操作控件（不影响正常预览）
await cmd('Runtime.evaluate', {
  expression: "document.querySelector('.tools').style.display='none'",
});
const t0 = Date.now();
for (let f = 0; f < N; f++) {
  const t = f / N;
  await cmd('Runtime.evaluate', { expression: `window.__forceT=${t};`, returnByValue: true });
  await cmd('Runtime.evaluate', {
    expression: 'new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)))',
    awaitPromise: true,
  });
  const { data } = await cmd('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false });
  fs.writeFileSync(path.join(OUT, String(f).padStart(4, '0') + '.png'), Buffer.from(data, 'base64'));
  if (f % 30 === 0) console.log(`frame ${f}/${N}  ${((Date.now() - t0) / 1000).toFixed(1)}s`);
}
ws.close();
console.log(`done: ${N} frames -> ${OUT}`);
