// Card factory: build + test the library.
//   node factory/build_library.js
// Reads library/batch-*.txt (cards written by Claude) and the 16 starter cards,
// adds automatic "must stay quiet" tests, runs every test, and writes:
//   library/library.json   all cards, each with its tests and test results
//   library/report.txt     what failed and why
const fs = require('fs');
const path = require('path');
const E = require('../engine.js');
const { CARDS: STARTER, TESTS: STARTER_TESTS } = require('../lexicon.js');

const ROOT = path.join(__dirname, '..');
const LIB = path.join(ROOT, 'library');
const files = fs.readdirSync(LIB).filter((f) => /^batch-\d+\.txt$/.test(f)).sort();

const POS = new Set(['adj', 'verb', 'noun', 'adv']);
const TONES = new Set(['casual', 'neutral', 'formal']);
const problems = [];

// Short format (batch 003 on): word|kind|replaces|meaning|test sentence
// With the language model judging fit, a card needs no topic or blocking words.
const KIND = { a: 'adj', v: 'verb', r: 'adv', n: 'noun' };
function parseShort(raw, file, n) {
  const [word, kind, trig, meaning, test] = raw.map((s) => s.trim());
  const pos = KIND[kind[0]], flags = kind.slice(1);
  if (!pos) { problems.push(`${file}:${n} ${word}: unknown kind "${kind}"`); return null; }
  // matches marked weak (0.35 or less) are dropped; the rest all go to the language model, which decides
  const parts = trig.split(';').map((x) => x.trim()).filter(Boolean);
  const notBefore = parts.filter((t) => t.startsWith('!')).map((t) => t.slice(1).trim()).join(' ');
  let triggers = parts.filter((t) => !t.startsWith('!'))
    .filter((t) => { const w = E.parseRule(t).w; return w == null || w > 0.35; })
    .map((t) => { const [a, b] = t.split('=>'); return a.replace(/@\s*[0-9.]+/, '').trim() + ' @0.7' + (b ? ' => ' + b.trim() : ''); });
  if (!triggers.length) return null;
  // (a "phrase => replacement" rule has no plural of its own)
  if (pos === 'noun') triggers = triggers.flatMap((t) => { if (t.includes('=>')) return [t]; const r = E.parseRule(t); return [t, `${E.inflect(r.phrase, 'noun').pl === r.phrase ? r.phrase + 's' : E.inflect(r.phrase, 'noun').pl} -> pl @${r.w}`]; });
  const card = {
    id: word.replace(/\s+/g, '-'), word, pos, tone: flags.includes('f') ? 'formal' : flags.includes('c') ? 'casual' : 'neutral',
    intense: flags.includes('*'), separable: !flags.includes('='), blockAtStart: flags.includes('s'), meaning, ar: '', why: '', triggers,
    after: [], cues: '', blockBefore: '', blockAfter: notBefore, blockCues: '', status: 'checked', batch: file.replace('.txt', ''),
  };
  const body = test.replace(/[.!?]+$/, '');
  return { card, tests: [{ text: card.tone === 'formal' ? 'Dear Sir, ' + body : body, expect: '*', kind: 'should suggest' }] };
}

function parseLine(line, file, n) {
  const raw = line.split('|');
  if (raw.length === 5) return parseShort(raw, file, n);
  if (raw.length < 11) { problems.push(`${file}:${n} has ${raw.length} fields, needs 11`); return null; }
  // the test sentence may contain | for the cursor, and its spaces matter
  const f = raw.slice(0, 10).map((s) => s.trim()).concat([raw.slice(10).join('|').trim()]);
  const [word, pos, tone, flags, trig, after, cues, blockAfter, ar, why, test] = f;
  if (!POS.has(pos)) problems.push(`${file}:${n} ${word}: unknown part of speech "${pos}"`);
  if (!TONES.has(tone)) problems.push(`${file}:${n} ${word}: unknown tone "${tone}"`);
  const fl = new Set(flags.split(/[,\s]+/).filter(Boolean));
  const list = (s) => s.split(';').map((x) => x.trim()).filter(Boolean);
  const card = {
    id: word.replace(/\s+/g, '-'), word, pos, tone, intense: fl.has('i'), blockAtStart: fl.has('s'), separable: !fl.has('n'),
    meaning: why, ar, why, triggers: list(trig), after: list(after), cues, blockBefore: '', blockAfter, blockCues: '',
    status: 'checked', batch: file.replace('.txt', ''),
  };
  const tests = [];
  if (test) {
    const m = test.split('=>');
    tests.push({ text: m[0], expect: (m[1] || '').trim() || null, kind: 'should suggest' });
  }
  return { card, tests };
}

// automatic negative tests: places where a good card must stay quiet
function autoTests(card) {
  const out = [];
  const rules = (card.triggers || []).map(E.parseRule).filter(Boolean);
  const plain = rules.find((r) => !r.literal && !r.phrase.includes(' '));
  if (!plain) return out;
  if (card.intense && card.pos === 'adj') out.push({ text: `Honestly I'm not ${plain.phrase}`, expect: null, kind: 'quiet after “not”' });
  if (plain.verb) out.push({ text: `I saw the ${plain.phrase}`, expect: null, kind: 'quiet when it is a noun' });
  if (card.tone === 'formal') out.push({ text: `lol gonna ${plain.phrase}`, expect: null, kind: 'quiet in casual chat' });
  if (card.tone === 'casual') out.push({ text: `Dear Sir, I would like to say that I ${plain.phrase}`, expect: null, kind: 'quiet in a formal email' });
  return out;
}

// ---- collect cards
const entries = [];
const seen = new Map();
for (const c of STARTER) {
  const tests = STARTER_TESTS.filter((t) => {
    const r = E.analyze(t.text.replace('|', ''), t.text.indexOf('|') < 0 ? undefined : t.text.indexOf('|'), [c]);
    return t.expect && r.best && r.best.id === c.id;
  }).map((t) => ({ text: t.text, expect: t.expect, kind: 'should suggest' }));
  entries.push({ card: Object.assign({ status: 'checked', batch: 'starter' }, c), tests });
  seen.set(c.word, 'starter');
}
for (const f of files) {
  fs.readFileSync(path.join(LIB, f), 'utf8').split('\n').forEach((line, i) => {
    if (!line.trim() || line.startsWith('#')) return;
    const e = parseLine(line, f, i + 1);
    if (!e) return;
    if (seen.has(e.card.word)) { problems.push(`${f}:${i + 1} ${e.card.word}: already in ${seen.get(e.card.word)}, skipped`); return; }
    seen.set(e.card.word, f);
    entries.push(e);
  });
}
for (const e of entries) e.tests = e.tests.concat(autoTests(e.card));

// one explanation for each "plain word -> saved word" pair
const why = new Map();
fs.readFileSync(path.join(LIB, 'explanations.txt'), 'utf8').split('\n').forEach((line) => {
  if (!line.trim() || line.startsWith('#')) return;
  const [word, plain, ...text] = line.split('|');
  why.set(word + '|' + plain, text.join('|').trim());
});
const unexplained = [];
for (const { card } of entries) {
  const rules = [].concat(card.triggers || []).map((t) => E.parseRule(t)).filter(Boolean);
  card.whyFor = {};
  for (const r of rules) {
    // a plural rule ("trips") shares the explanation of its singular ("trip")
    const plain = r.as === 'pl' ? (rules.find((o) => o !== r && o.as !== 'pl' && (o.phrase + 's' === r.phrase || E.inflect(o.phrase, 'noun').pl === r.phrase)) || r).phrase : r.phrase;
    const text = why.get(card.word + '|' + plain);
    if (text) card.whyFor[r.phrase] = text; else unexplained.push(card.word + ' ← ' + r.phrase);
  }
}

// the Arabic meaning of every word, and the Arabic explanation of each pair
const read = (name) => fs.readFileSync(path.join(LIB, name), 'utf8').split('\n').filter((l) => l.trim() && !l.startsWith('#')).map((l) => l.split('|'));
const meaningAr = new Map(read('arabic.txt').map(([word, ...ar]) => [word, ar.join('|').trim()]));
const whyAr = new Map(read('explanations_ar.txt').map(([word, plain, ...text]) => [word + '|' + plain, text.join('|').trim()]));
for (const { card } of entries) {
  card.ar = card.ar || meaningAr.get(card.word) || '';
  card.whyForAr = {};
  for (const phrase of Object.keys(card.whyFor)) {
    const rules = [].concat(card.triggers || []).map((t) => E.parseRule(t)).filter(Boolean);
    const r = rules.find((x) => x.phrase === phrase);
    const plain = r && r.as === 'pl' ? (rules.find((o) => o !== r && o.as !== 'pl' && (o.phrase + 's' === r.phrase || E.inflect(o.phrase, 'noun').pl === r.phrase)) || r).phrase : phrase;
    const text = whyAr.get(card.word + '|' + plain);
    if (text) card.whyForAr[phrase] = text;
  }
}

// ---- run tests
const all = entries.map((e) => E.compile(e.card));
function run(t, cards) {
  const i = t.text.indexOf('|');
  const text = t.text.replace('|', '');
  const r = E.analyze(text, i < 0 ? text.length : i, cards);
  return { got: r.best ? r.best.display : null, by: r.best ? r.best.word : null, result: r.best ? E.apply(text, r.best).text : null };
}
let alone = 0, together = 0, total = 0;
const report = [];
entries.forEach((e, k) => {
  const own = [all[k]];
  e.card.tests = e.tests.map((t) => {
    if (t.expect === '*') { // short cards: put the cursor right after the first word this card can replace
      const hit = E.scan(t.text, own)[0];
      t = Object.assign({}, t, hit ? { text: t.text.slice(0, hit.at) + (hit.at < t.text.length ? '|' + t.text.slice(hit.at) : ''), expect: hit.display } : { expect: e.card.word });
    }
    const a = run(t, own);
    const b = run(t, all);
    // a "stay quiet" test only checks that THIS card stays quiet; another card may rightly speak
    const quietOk = (x) => t.expect === null && t.kind !== 'should suggest' ? x.by !== e.card.word : (x.got || null) === (t.expect || null);
    const passAlone = quietOk(a);
    const passAll = quietOk(b);
    total++; if (passAlone) alone++; if (passAll) together++;
    if (!passAlone) report.push(`FAIL alone     ${e.card.word.padEnd(16)} ${t.kind}: "${t.text}" expected ${t.expect} got ${a.got}`);
    else if (!passAll) report.push(`CLASH library  ${e.card.word.padEnd(16)} "${t.text}" expected ${t.expect} got ${b.got} (from “${b.by}”)`);
    return Object.assign({}, t, { passAlone, passAll });
  });
  e.card.testsPassed = e.card.tests.every((t) => t.passAlone);
});

// only cards that pass their own tests ship
const cards = entries.filter((e) => e.card.testsPassed).map((e) => e.card);
const rejected = entries.filter((e) => !e.card.testsPassed).map((e) => e.card.word);
fs.writeFileSync(path.join(LIB, 'library.json'), JSON.stringify({
  version: 1, built: new Date().toISOString().slice(0, 10), count: cards.length,
  sources: 'Cards written by Claude; candidate words from WordNet 3.0 and wordfreq; Arabic checked by Claude.',
  cards,
}));
const summary = `${cards.length} cards shipped · ${rejected.length} rejected (${rejected.join(', ')}) · ${total} tests · ${alone} pass with the card alone · ${together} pass with the whole library saved`;
fs.writeFileSync(path.join(LIB, 'report.txt'), [summary, '', ...problems, '', ...report].join('\n'));
console.log(summary);
const missing = unexplained.filter((u) => cards.some((c) => c.word === u.split(' ← ')[0]));
console.log(`explanations: ${missing.length} shipped pairs without one${missing.length ? ': ' + missing.join(', ') : ''}`);
problems.forEach((p) => console.log('  ' + p));
report.forEach((r) => console.log('  ' + r));
const noAr = cards.filter((c) => !c.ar).map((c) => c.word);
const noWhyAr = cards.flatMap((c) => Object.keys(c.whyFor).filter((p) => !c.whyForAr[p]).map((p) => c.word + '|' + p));
console.log(`Arabic: ${noAr.length} words without a meaning${noAr.length ? ' (' + noAr.slice(0, 20).join(', ') + ')' : ''}; ${noWhyAr.length} pairs without an explanation`);
if (process.argv.includes('--pairs')) fs.writeFileSync(process.argv[process.argv.indexOf('--pairs') + 1], cards.flatMap((c) => Object.entries(c.whyFor).filter(([p]) => !c.whyForAr[p]).map(([p, why]) => `${c.word}|${p}|${why}`)).join('\n') + '\n');
