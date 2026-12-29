// SPDX-License-Identifier: MIT
// Draws the icon and the TV banner: node tools/icon.js "App name" (needs Playwright, and the Inter font).
const { chromium } = require('playwright'), fs = require('fs');
const name = process.argv[2] || 'Volume';
const sound = (x, y, k, ink) => `<g transform="translate(${x} ${y}) scale(${k})"><path d="M-40-13h18l22-19v64l-22-19h-18z" fill="${ink}" stroke="${ink}" stroke-width="6" stroke-linejoin="round"/>
<path d="M15-15a22 22 0 0 1 0 30M28-28a40 40 0 0 1 0 56" fill="none" stroke="${ink}" stroke-width="9" stroke-linecap="round"/></g>`;
const tv = (x, y, w, h) => `<rect x="${x + w / 2 - 62}" y="${y + h + 16}" width="124" height="18" rx="9" fill="#1b1524"/><rect x="${x + w / 2 - 14}" y="${y + h - 4}" width="28" height="26" fill="#1b1524"/>
<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="26" fill="#1b1524"/>`;
const column = (x, y, w, h, r, id) => `<clipPath id="${id}"><rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${r}"/></clipPath><g clip-path="url(#${id})"><rect x="${x}" y="${y}" width="${w}" height="${h}" fill="#f5eef7"/><rect x="${x}" y="${y + h * .4}" width="${w}" height="${h * .6}" fill="#7a3fc8"/></g>`;
const remote = (x, y, w, h) => `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${w * .3}" fill="#f5eef7"/><circle cx="${x + w / 2}" cy="${y + w / 2}" r="${w * .29}" fill="#7a3fc8"/><circle cx="${x + w / 2}" cy="${y + w / 2}" r="${w * .1}" fill="#f5eef7"/>
<rect x="${x + w * .32}" y="${y + w * 1.05}" width="${w * .36}" height="${h - w * 1.35}" rx="${w * .18}" fill="#c9506a"/>
<path d="M${x + w * .4} ${y + w * 1.25}h${w * .2}m${-w * .1} ${-w * .1}v${w * .2}M${x + w * .4} ${y + h - w * .5}h${w * .2}" stroke="#f5eef7" stroke-width="${w * .05}" stroke-linecap="round"/>`;
const arts = {
  // The TV, with the volume column in front.
  A: tv(150, 128, 290, 216) + `<rect x="262" y="172" width="138" height="20" rx="10" fill="#c9506a"/><rect x="262" y="208" width="92" height="16" rx="8" fill="#b9aac8"/><circle cx="376" cy="290" r="22" fill="#f2c66d"/>` + column(84, 96, 142, 320, 40, 'k') + sound(153, 350, .85, '#f5eef7'),
  // The TV and the remote.
  B: tv(72, 122, 300, 220) + `<rect x="108" y="284" width="190" height="18" rx="9" fill="#4a3f5c"/><rect x="108" y="284" width="116" height="18" rx="9" fill="#f2c66d"/>` + sound(206, 212, 1.15, '#f5eef7') + `<g>${remote(322, 150, 116, 270)}</g>`,
  // The TV alone, showing the volume.
  C: tv(76, 112, 360, 256) + `<rect x="116" y="306" width="280" height="22" rx="11" fill="#4a3f5c"/><rect x="116" y="306" width="172" height="22" rx="11" fill="#f2c66d"/><circle cx="288" cy="317" r="20" fill="#f5eef7"/>` + sound(250, 208, 1.55, '#f5eef7'),
};
const art = arts[process.argv[3] || 'B'];
const icon = (size, r) => `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 512 512" style="display:block">
<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#ff6650"/><stop offset="1" stop-color="#873ddc"/></linearGradient></defs>
<rect width="512" height="512" rx="${r}" fill="url(#g)"/>${art}</svg>`;
(async () => {
  const b = await chromium.launch(), p = await b.newPage();
  const shot = async (html, w, h, path) => {
    await p.setViewportSize({ width: w, height: h });
    await p.setContent(`<body style="margin:0;background:transparent">${html}`);
    await p.screenshot({ path, omitBackground: true });
  };
  if (process.argv[4]) { // only a picture of this one
    await shot(icon(512, 116), 512, 512, process.argv[4]);
    return b.close();
  }
  await shot(icon(512, 0), 512, 512, 'icon_512.png');
  fs.mkdirSync('res/drawable-nodpi', { recursive: true });
  await shot(icon(264, 116), 264, 264, 'res/drawable-nodpi/icon.png');
  for (const [d, s] of [['xhdpi', 96], ['xxhdpi', 144], ['xxxhdpi', 192]]) {
    fs.mkdirSync(`res/mipmap-${d}`, { recursive: true });
    await shot(icon(s, 116), s, s, `res/mipmap-${d}/ic_launcher.png`);
  }
  for (const [d, k] of [['xhdpi', 2], ['xxhdpi', 3]]) {
    fs.mkdirSync(`res/drawable-${d}`, { recursive: true });
    const words = name.split(' ').map(w => `<div>${w.replace(/[<&]/g, '')}</div>`).join('');
    await shot(`<div style="width:${320 * k}px;height:${180 * k}px;background:linear-gradient(135deg,#ff6650,#873ddc);display:flex;align-items:center;gap:${17 * k}px;box-sizing:border-box;padding-left:${22 * k}px">
<svg width="${120 * k}" height="${120 * k}" viewBox="56 90 400 340">${art}</svg><div style="font:700 ${36 * k}px/1.1 Inter;color:#fff;letter-spacing:-.01em">${words}</div></div>`, 320 * k, 180 * k, `res/drawable-${d}/banner.png`);
  }
  await b.close();
})();
