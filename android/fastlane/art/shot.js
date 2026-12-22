// The store icon (512×512) and feature graphic (1024×500) for Google Play and F-Droid, rendered from
// icon.html and feature.html with Playwright: `node android/fastlane/art/shot.js`. The glyph is the launcher icon's
// (res/drawable/ic_launcher_foreground.xml) on its background colour.
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const out = path.join(__dirname, '../metadata/android/en-US/images');

// Google Play asks for the icon as a 32-bit PNG (with alpha) and the feature graphic as a 24-bit one (without).
// Screenshots are 24-bit, so the icon goes through a canvas.
const withAlpha = async (page, png) => {
  const url = await page.evaluate(async (src) => {
    const img = new Image();
    img.src = src;
    await img.decode();
    const c = document.createElement('canvas');
    c.width = img.width;
    c.height = img.height;
    c.getContext('2d').drawImage(img, 0, 0);
    return c.toDataURL('image/png');
  }, 'data:image/png;base64,' + png.toString('base64'));
  return Buffer.from(url.split(',')[1], 'base64');
};

(async () => {
  const b = await chromium.launch();
  for (const [src, dst, w, h] of [['icon', 'icon', 512, 512], ['feature', 'featureGraphic', 1024, 500]]) {
    const p = await b.newPage({ viewport: { width: w, height: h }, deviceScaleFactor: 1 });
    await p.goto('file://' + path.join(__dirname, src + '.html'));
    await p.evaluate(() => document.fonts.ready);
    const png = await p.screenshot({ clip: { x: 0, y: 0, width: w, height: h } });
    fs.writeFileSync(path.join(out, dst + '.png'), src === 'icon' ? await withAlpha(p, png) : png);
  }
  await b.close();
})();
