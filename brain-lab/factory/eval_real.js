// Precision on real text messages nobody on this project wrote.
//   node factory/eval_real.js <sms.tsv> dev|test [--sample N] [--seed S]
// sms.tsv: the public SMS Spam Collection (label<TAB>text). Only "ham" (real) messages are used.
// dev = even-numbered messages (used to find and fix mistakes), test = odd-numbered (never fixed against).
const fs = require('fs');
const path = require('path');
const E = require('../engine.js');
const cards = require('../library/library.json').cards.map(E.compile);

const [file, split] = process.argv.slice(2);
const opt = (name, d) => { const i = process.argv.indexOf(name); return i < 0 ? d : Number(process.argv[i + 1]); };
if (!file || !['dev', 'test'].includes(split)) { console.error('usage: node factory/eval_real.js sms.tsv dev|test'); process.exit(1); }

const msgs = fs.readFileSync(file, 'utf8').split('\n')
  .filter((l) => l.startsWith('ham\t'))
  .map((l) => l.slice(4).replace(/&lt;#&gt;/g, '5').replace(/&amp;/g, '&'))
  .filter((_, i) => i % 2 === (split === 'dev' ? 0 : 1));

const finds = [];
for (const m of msgs) for (const h of E.scan(m, cards)) finds.push({ m, h });

// repeatable sample
let seed = opt('--seed', 7);
const rand = () => (seed = (seed * 48271) % 2147483647) / 2147483647;
const sample = finds.map((f) => [rand(), f]).sort((a, b) => a[0] - b[0]).slice(0, opt('--sample', finds.length)).map((x) => x[1]);

if (process.argv.includes('--json')) {
  console.log(JSON.stringify(sample.map(({ m, h }) => ({ m, start: h.start, end: h.end, old: m.slice(h.start, h.end), new: h.insert.trim(), id: h.id }))));
  process.exit(0);
}
sample.forEach(({ m, h }, i) => {
  const from = Math.max(0, h.start - 60), to = Math.min(m.length, h.end + 40);
  console.log(`${i + 1}. ${h.replaced}>${h.display} | ${m.slice(from, h.start)}[${m.slice(h.start, h.end)}]${m.slice(h.end, to)}`);
});
console.log(`\n${split}: ${msgs.length} messages · ${finds.length} suggestions (1 per ${(msgs.length / (finds.length || 1)).toFixed(0)} messages)`);
