// The store screenshots: each of screens/*.png (taken by shoot.py) in a frame under a caption, on its background from
// backgrounds/, 1080×1920, in English and Swedish: `node android/fastlane/art/frame.js`. Google Play wants captions
// within the top 20 % and at least four 9:16 images. The backgrounds are generated images without text; the app in
// the frame is always the real screenshot.
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
// The captions, and the part of the screen to show, in its pixels: from and to, and scaled by. The glowing part of
// a background would be behind the frame, so it is moved down by `down` pixels (its mirror image fills the top)
// or turned upside down.
const SHOTS = {
  '1-github': { text: ['A few letters,<br>the right repository', 'Några bokstäver,<br>rätt repo'], from: 462, to: 2160, scale: 0.8 },
  '2-alarm': { text: ['Alarms and timers<br>in one line', 'Alarm och timer<br>på en rad'], from: 780, to: 2160, scale: 0.86, flip: true },
  '3-answer': { text: ['Answers<br>as you type', 'Svar<br>medan du skriver'], from: 780, to: 2160, scale: 0.86, down: 568 },
  '4-apps': { text: ['Open any app<br>by name', 'Öppna appar<br>med namnet'], from: 780, to: 2160, scale: 0.86, down: 684 },
  '5-rules': { text: ['Make your own<br>commands', 'Gör egna<br>kommandon'], from: 290, to: 1960, scale: 0.8, down: 330 },
  '6-home': { text: ['Right on<br>your home screen', 'Direkt<br>på hemskärmen'], from: 0, to: 1500, scale: 0.86, down: 268 },
};
const LANGS = ['en-US', 'sv-SE'];

const dataUrl = (type, ...file) =>
  `data:image/${type};base64,${fs.readFileSync(path.join(__dirname, ...file)).toString('base64')}`;

const page = (img, bg, text, { from, to, scale, down = 0, flip = false }) => `<!doctype html><html><head><style>
body{margin:0;width:1080px;height:1920px;overflow:hidden;color:#F3F4F6;font-family:Inter;display:flex;flex-direction:column}
body::before,body::after{content:'';position:fixed;inset:0;z-index:-1;background:url(${bg}) center/cover}
body::before{transform:${flip ? 'scaleY(-1)' : `translateY(${down}px)`}}
body::after{transform:translateY(${down - 1920}px) scaleY(-1)}
h1{margin:0;flex:1;display:flex;align-items:center;padding:0 72px;font-size:84px;line-height:1.12;font-weight:700;letter-spacing:-2.5px;text-shadow:0 2px 24px #1D2330}
h1::before{content:'>';color:#5EEAD4;margin-right:36px;font-family:'JetBrains Mono'}
div{align-self:center;margin-bottom:96px;width:${Math.round(1080 * scale)}px;height:${Math.round((to - from) * scale)}px;border-radius:52px;background:url(${img}) 0 ${-from * scale}px/${Math.round(1080 * scale)}px auto;box-shadow:0 0 0 2px #4A546B,0 0 0 10px #0E121B,0 0 0 11px #343C4F,0 40px 90px #000A}
</style></head><body><h1><span>${text}</span></h1><div></div></body></html>`;

(async () => {
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 1080, height: 1920 }, deviceScaleFactor: 1 });
  for (const [i, lang] of LANGS.entries()) {
    const out = path.join(__dirname, '../metadata/android', lang, 'images/phoneScreenshots');
    fs.rmSync(out, { recursive: true, force: true });
    fs.mkdirSync(out, { recursive: true });
    for (const [n, [name, shot]] of Object.entries(SHOTS).entries()) {
      const img = dataUrl('png', 'screens', name + '.png');
      const bg = dataUrl('jpeg', 'backgrounds', name + '.jpg');
      await p.setContent(page(img, bg, shot.text[i], shot), { waitUntil: 'load' });
      await p.evaluate(() => document.fonts.ready);
      await p.screenshot({ path: path.join(out, `${n + 1}.jpg`), type: 'jpeg', quality: 92 });
    }
  }
  await b.close();
})();
