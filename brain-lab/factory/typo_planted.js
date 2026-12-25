// plant one realistic typo in the word a card replaces, in each card's clean sentence:  node factory/typo_planted.js > planted.json
const E = require('../engine.js');
const lib = require('../library/library.json').cards;
const cards = lib.map(E.compile);
const dict = E.makeDictionary(require('../words.json').tiers);
const freq = require('../freq.js');
let seed = 11;
const rand = (n) => (seed = (seed * 48271) % 2147483647) % n;
const NEAR = { a: 'sq', b: 'vn', c: 'xv', d: 'sf', e: 'wr', f: 'dg', g: 'fh', h: 'gj', i: 'uo', j: 'hk', k: 'jl', l: 'k', m: 'n', n: 'bm', o: 'ip', p: 'o', r: 'et', s: 'ad', t: 'ry', u: 'yi', v: 'cb', w: 'qe', y: 'tu' };
const slips = [
  (w) => { const i = 1 + rand(w.length - 2); return w.slice(0, i) + w[i + 1] + w[i] + w.slice(i + 2); },          // two letters swapped
  (w) => { const v = [...w].map((c, i) => (i && 'aeiou'.includes(c) ? i : 0)).filter(Boolean); if (!v.length) return w; const i = v[rand(v.length)]; return w.slice(0, i) + w.slice(i + 1); }, // vowel left out
  (w) => { const i = 1 + rand(w.length - 1); const n = NEAR[w[i]]; return n ? w.slice(0, i) + n[rand(n.length)] + w.slice(i + 1) : w; }, // key next door
  (w) => w.replace('p', 'b'),                                                                                      // p / b, common for Arabic speakers
];
const out = [];
let real = 0, total = 0;
for (const c of lib) {
  for (const t of c.tests.filter((t) => t.expect)) {
    const text = t.text.replace('|', '');
    const hit = E.scan(text, [E.compile(c)])[0];
    if (!hit) continue;
    const word = E.tokenize(hit.replaced).filter((x) => x.w.length >= 4).pop();
    if (!word) continue;
    const at = text.indexOf(word.raw, hit.start);
    const typo = slips[rand(slips.length)](word.w);
    if (typo === word.w) continue;
    total++;
    if (dict.tierOf.has(typo) || typo in freq) { real++; continue; } // the slip made another real word: out of reach
    const bad = text.slice(0, at) + typo + text.slice(at + word.w.length);
    const found = E.findTypos(bad, cards, dict, { known: (w) => w in freq }).find((x) => x.start === at);
    out.push({ m: bad, start: at, end: at + typo.length, typed: typo, meant: word.w, candidates: found ? found.candidates.map((k) => Object.assign(k, { uses: ['?'] })) : [] });
  }
}
process.stderr.write(`${total} planted typos, ${real} happened to spell another real word\n`);
console.log(JSON.stringify(out));
