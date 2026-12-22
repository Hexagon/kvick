// The store screenshots: each of screens/*.png (taken by shoot.py) under a caption, 1080×1920, in English and Swedish:
// `node android/fastlane/art/frame.js`. Google Play wants captions within the top 20 % and at least four 9:16 images.
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
// The captions, and the part of the screen to show, in its pixels: from and to (and scaled down,
// if that is too tall). The input box and the keyboard are cut
// out of the screen at full size, without the home screen above them.
const SHOTS = {
  '1-github': { text: ['A few letters,<br>the right repository', 'Några bokstäver,<br>rätt repo'], from: 445, to: 2160, scale: 0.88 },
  '2-alarm': { text: ['Alarms and timers<br>in one line', 'Alarm och timer<br>på en rad'], from: 770, to: 2160 },
  '3-answer': { text: ['Answers<br>as you type', 'Svar<br>medan du skriver'], from: 770, to: 2160 },
  '4-apps': { text: ['Open any app<br>by name', 'Öppna appar<br>med namnet'], from: 770, to: 2160 },
  '5-rules': { text: ['Make your own commands', 'Gör egna kommandon'], from: 290, to: 1900 },
  '6-home': { text: ['Right on<br>your home screen', 'Direkt<br>på hemskärmen'], from: 0, to: 1500 },
};
const LANGS = ['en-US', 'sv-SE'];

// The image stands on the bottom edge, and the caption has what is left above it.
const page = (img, text, from, to, scale = 1) => `<!doctype html><html><head><style>
body{margin:0;width:1080px;height:1920px;overflow:hidden;background:#1D2330;color:#F3F4F6;font-family:Inter;display:flex;flex-direction:column}
h1{margin:0;flex:1;display:flex;align-items:center;padding:0 72px;font-size:84px;line-height:1.12;font-weight:700;letter-spacing:-2.5px}
h1::before{content:'>';color:#5EEAD4;margin-right:36px;font-family:'JetBrains Mono';align-self:center}
div{width:1080px;zoom:${scale};align-self:center;height:${to - from}px;background:url(data:image/png;base64,${img}) 0 -${from}px;border-radius:56px 56px 0 0;box-shadow:0 0 0 2px #343C4F}
</style></head><body><h1><span>${text}</span></h1><div></div></body></html>`;

(async () => {
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 1080, height: 1920 }, deviceScaleFactor: 1 });
  for (const [i, lang] of LANGS.entries()) {
    const out = path.join(__dirname, '../metadata/android', lang, 'images/phoneScreenshots');
    fs.rmSync(out, { recursive: true, force: true });
    fs.mkdirSync(out, { recursive: true });
    for (const [n, name] of Object.keys(SHOTS).entries()) {
      const img = fs.readFileSync(path.join(__dirname, 'screens', name + '.png')).toString('base64');
      await p.setContent(page(img, SHOTS[name].text[i], SHOTS[name].from, SHOTS[name].to, SHOTS[name].scale), { waitUntil: 'load' });
      await p.evaluate(() => document.fonts.ready);
      await p.screenshot({ path: path.join(out, `${n + 1}.jpg`), type: 'jpeg', quality: 92 });
    }
  }
  await b.close();
})();
