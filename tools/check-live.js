// Opens the published page the way a visitor would and checks it: the demo loads its model and offers a
// saved word, Arabic works, a phone-sized screen fits, the download answers, and no other site is contacted.
//   node tools/check-live.js <page address> <folder for the screenshots>
const fs = require('fs');
const { chromium, devices } = require('playwright');

(async () => {
  const [url, out] = process.argv.slice(2);
  fs.mkdirSync(out, { recursive: true });
  const browser = await chromium.launch();
  const problems = [];
  const hosts = new Set();
  async function open(options) {
    const context = await browser.newContext(options);
    context.on('request', (r) => { const u = new URL(r.url()); if (u.protocol.startsWith('http')) hosts.add(u.host); });
    context.on('response', (r) => { if (r.status() >= 400) problems.push(`${r.status()} ${r.url()}`); });
    const page = await context.newPage();
    page.on('console', (m) => { if (m.type() === 'error') problems.push(`console: ${m.text()}`); });
    page.on('pageerror', (e) => problems.push(`page error: ${e}`));
    await page.goto(url, { waitUntil: 'load' });
    return page;
  }
  const check = (ok, what) => { console.log(`${ok ? 'ok  ' : 'FAIL'} ${what}`); if (!ok) problems.push(what); };

  const page = await open({ viewport: { width: 1100, height: 900 }, reducedMotion: 'reduce' });
  check((await page.title()).includes('Keepword'), 'the page opens');
  await page.screenshot({ path: `${out}/1-page.png` });
  const t0 = Date.now();
  await page.click('#start');
  await page.waitForFunction(() => /Ready|جاهز/.test(document.getElementById('status').textContent), null, { timeout: 180000 });
  check(true, `the demo's model is ready (${((Date.now() - t0) / 1000).toFixed(1)} s)`);
  await page.fill('#msg', 'I am so tired after work today');
  await page.locator('#bar .offer').first().waitFor({ timeout: 60000 });
  check((await page.locator('#bar').innerText()).includes('exhausted'), 'the demo offers "exhausted" for "tired"');
  await page.locator('#try').screenshot({ path: `${out}/2-demo.png` });
  await page.locator('#bar .offer').first().click();
  await page.locator('#bar .offer').last().click();
  await page.waitForTimeout(500);
  check((await page.inputValue('#msg')).includes('exhausted'), 'a tap puts the word in the message');
  await page.click('#lang');
  await page.waitForTimeout(500);
  check(await page.evaluate(() => document.documentElement.dir === 'rtl' || document.body.dir === 'rtl'), 'Arabic reads right to left');
  await page.screenshot({ path: `${out}/3-arabic.png` });

  const phone = await open({ ...devices['Pixel 7'], reducedMotion: 'reduce' });
  check(await phone.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1), 'nothing sticks out sideways on a phone');
  await phone.screenshot({ path: `${out}/4-phone.png` });

  const apk = await page.request.head(new URL('keepword.apk', url).href);
  check(apk.ok() && +apk.headers()['content-length'] > 30e6, `the download answers (${(+apk.headers()['content-length'] / 1e6).toFixed(1)} MB)`);
  check([...hosts].join() === new URL(url).host, `only ${[...hosts].join(', ')} was contacted`);
  await browser.close();
  if (problems.length) { console.log(problems.join('\n')); process.exit(1); }
})().catch((e) => { console.log(`FAIL ${e.message}`); process.exit(1); });
