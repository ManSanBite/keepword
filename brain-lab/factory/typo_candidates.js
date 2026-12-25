// possible typos in real messages, for the language model to decide on:  node factory/typo_candidates.js messages.tsv dev|test|all
const fs = require('fs');
const E = require('../engine.js');
const cards = require('../library/library.json').cards.map(E.compile);
const dict = E.makeDictionary(require('../words.json').tiers);
const freq = require('../freq.js');
const [file, split = 'all'] = process.argv.slice(2);
const msgs = fs.readFileSync(file, 'utf8').split('\n').filter((l) => l.startsWith('ham\t'))
  .map((l) => l.slice(4).replace(/&lt;#&gt;/g, '5').replace(/&amp;/g, '&'))
  .filter((_, i) => split === 'all' || i % 2 === (split === 'dev' ? 0 : 1));
const out = [];
for (const m of msgs) {
  for (const t of E.findTypos(m, cards, dict, { known: (w) => w in freq })) {
    // for each possible spelling: would a saved word then fit there?
    t.candidates = t.candidates.map((c) => Object.assign(c, { uses: E.typoUses(m, t, c.word, cards).uses.map((h) => h.display) }));
    out.push({ m, start: t.start, end: t.end, typed: t.typed, candidates: t.candidates });
  }
}
console.log(JSON.stringify(out));
