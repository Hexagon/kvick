// The store screenshots: each of screens/*.png (taken by shoot.py) under a caption, 1080×1920, in English and Swedish:
// `node android/fastlane/art/frame.js`. Google Play wants captions within the top 20 % and at least four 9:16 images.
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const CAPTIONS = {
  '1-github': ['A few letters, the right repository', 'Några bokstäver, rätt repo'],
  '2-alarm': ['Alarms and timers in one line', 'Alarm och timer på en rad'],
  '3-answer': ['Answers as you type', 'Svar medan du skriver'],
  '4-apps': ['Open any app by name', 'Öppna appar med namnet'],
  '5-rules': ['Make your own commands', 'Gör egna kommandon'],
  '6-home': ['Right on your home screen', 'Direkt på hemskärmen'],
};
const LANGS = ['en-US', 'sv-SE'];

const page = (img, caption) => `<!doctype html><html><head><style>
body{margin:0;width:1080px;height:1920px;overflow:hidden;background:#1D2330;color:#F3F4F6;font-family:Inter;text-align:center}
h1{margin:0;height:250px;display:flex;align-items:center;justify-content:center;font-size:58px;font-weight:700;letter-spacing:-1.5px}
h1::before{content:'>';color:#5EEAD4;margin-right:22px;font-family:'JetBrains Mono'}
img{display:block;margin:0 auto;height:1610px;border-radius:44px;box-shadow:0 0 0 10px #0B0E14,0 0 0 12px #343C4F}
</style></head><body><h1>${caption}</h1><img src="data:image/png;base64,${img}"></body></html>`;

(async () => {
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 1080, height: 1920 }, deviceScaleFactor: 1 });
  for (const [i, lang] of LANGS.entries()) {
    const out = path.join(__dirname, '../metadata/android', lang, 'images/phoneScreenshots');
    fs.rmSync(out, { recursive: true, force: true });
    fs.mkdirSync(out, { recursive: true });
    for (const [n, name] of Object.keys(CAPTIONS).entries()) {
      const img = fs.readFileSync(path.join(__dirname, 'screens', name + '.png')).toString('base64');
      await p.setContent(page(img, CAPTIONS[name][i]), { waitUntil: 'load' });
      await p.evaluate(() => document.fonts.ready);
      await p.screenshot({ path: path.join(out, `${n + 1}.jpg`), type: 'jpeg', quality: 92 });
    }
  }
  await b.close();
})();
