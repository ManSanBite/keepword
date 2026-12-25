// suggestions the word rules shortlist on real messages, to be labelled good or wrong:
//   node factory/pool.js --cap 8 --max 900 a.tsv b.tsv ...   (at most `cap` examples per word pair)
const fs = require('fs');
const E = require('../engine.js');
const cards = require('../library/library.json').cards.map(E.compile);
const args = process.argv.slice(2);
const opt = (n, d) => { const i = args.indexOf(n); if (i < 0) return d; const v = Number(args[i + 1]); args.splice(i, 2); return v; };
const cap = opt('--cap', 8), max = opt('--max', 900), seedArg = opt('--seed', 3);
let seed = seedArg;
const rand = () => (seed = (seed * 48271) % 2147483647) / 2147483647;
const all = [];
for (const f of args) {
  for (const l of fs.readFileSync(f, 'utf8').split('\n')) {
    if (!l.startsWith('ham\t')) continue;
    const m = l.slice(4).replace(/&lt;#&gt;/g, '5').replace(/&amp;/g, '&');
    for (const h of E.scan(m, cards, { all: true })) {
      if (h.kind !== 'replace') continue;
      all.push({ m, start: h.start, end: h.end, old: m.slice(h.start, h.end), new: h.insert.trim(), id: h.id });
    }
  }
}
const seen = new Set(), per = new Map(), out = [];
for (const [, x] of all.map((x) => [rand(), x]).sort((a, b) => a[0] - b[0])) {
  const pair = x.old.toLowerCase() + '>' + x.id, key = x.m.slice(Math.max(0, x.start - 30), x.end + 30).toLowerCase() + '|' + x.id;
  if (seen.has(key) || (per.get(pair) || 0) >= cap) continue;
  seen.add(key); per.set(pair, (per.get(pair) || 0) + 1); out.push(x);
  if (out.length >= max) break;
}
process.stderr.write(`${all.length} shortlisted, ${per.size} different pairs in the sample of ${out.length}\n`);
console.log(JSON.stringify(out));
