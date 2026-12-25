// every swap the word rules shortlist, for the judge to decide on:  node factory/candidates.js messages.tsv [--test50]
const fs = require('fs');
const path = require('path');
const E = require('../engine.js');
const cards = require('../library/library.json').cards.map(E.compile);
const file = process.argv[2];
const msgs = fs.readFileSync(file, 'utf8').split('\n').filter((l) => l && !l.startsWith('#'))
  .map((l) => (l.startsWith('ham\t') ? { m: l.slice(4) } : l.includes('=>') ? { m: l.split('=>')[0].trim(), want: l.split('=>')[1].trim() } : null)).filter(Boolean);
console.log(JSON.stringify(msgs.map((x) => Object.assign(x, {
  found: E.scan(x.m, cards, { all: true }).filter((h) => h.kind === 'replace')
    .map((h) => ({ start: h.start, end: h.end, old: x.m.slice(h.start, h.end), new: h.insert.trim(), id: h.id })),
}))));
