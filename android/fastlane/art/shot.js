// The store icon (512×512) and feature graphic (1024×500) for Google Play, IzzyOnDroid and F-Droid, rendered from
// icon.html and feature.html with Playwright: `node android/fastlane/art/shot.js`. The glyph is the launcher icon's
// (res/drawable/ic_launcher_foreground.xml) on its background colour.
const { chromium } = require('playwright');
const path = require('path');
const out = path.join(__dirname, '../metadata/android/en-US/images');
(async () => {
  const b = await chromium.launch();
  for (const [src, dst, w, h] of [['icon', 'icon', 512, 512], ['feature', 'featureGraphic', 1024, 500]]) {
    const p = await b.newPage({ viewport: { width: w, height: h }, deviceScaleFactor: 1 });
    await p.goto('file://' + path.join(__dirname, src + '.html'));
    await p.evaluate(() => document.fonts.ready);
    await p.screenshot({ path: path.join(out, dst + '.png'), clip: { x: 0, y: 0, width: w, height: h } });
  }
  await b.close();
})();
