// Run the test cases in Node: node run-tests.js
const E = require('./engine.js');
const { CARDS, TESTS } = require('./lexicon.js');

function runCase(t, cards) {
  const i = t.text.indexOf('|');
  const text = t.text.replace('|', '');
  const cursor = i < 0 ? text.length : i;
  const r = E.analyze(text, cursor, cards);
  const got = r.best ? r.best.display : null;
  let pass = got === t.expect;
  let result = null;
  if (r.best) result = E.apply(text, r.best).text;
  if (pass && t.result) pass = result === t.result;
  return { pass, got, result, r };
}

const compiled = CARDS.map(E.compile);
let failed = 0;
for (const t of TESTS) {
  const { pass, got, result, r } = runCase(t, compiled);
  if (!pass) failed++;
  console.log(`${pass ? 'PASS' : 'FAIL'}  ${JSON.stringify(t.text)}  expect=${t.expect} got=${got}${result ? ' → ' + JSON.stringify(result) : ''}`);
  if (!pass || process.argv.includes('-v')) {
    for (const c of r.candidates.filter((c) => c.matched)) {
      console.log(`      ${c.word} ${c.score}${c.blocked ? ' BLOCKED' : ''}`);
      c.steps.forEach((s) => console.log(`        ${s.ok === true ? '+' : s.ok === false ? '-' : '·'} ${s.text}${s.delta != null ? ' (' + s.delta + ')' : ''}`));
    }
    console.log('      tone:', r.tone.tone, r.tone.casual, r.tone.formal);
  }
}

// whole-message scan: every place, first to last, re-checked after each change
{
  const lib = require('./library/library.json').cards.map(E.compile);
  const scanCases = [
    ["I'm so tired and the meeting was short, can we put off the next one?", ['exhausted', 'brief', 'postpone']],
    ['She has short hair and we had a short meeting', ['brief']],
    ['That was a big mistake and I was so angry', ['enormous', 'furious']],
    // found by the blind evaluation (factory/eval.js); kept here so they stay fixed
    ['Happy birthday bro, have a great day!', []],
    ["That joke wasn't funny", []],
    ["I don't understand this question", []],
  ];
  for (const [text, want] of scanCases) {
    const got = E.scan(text, compiled).map((h) => h.display);
    const ok = JSON.stringify(got) === JSON.stringify(want);
    if (!ok) failed++;
    console.log(`${ok ? 'PASS' : 'FAIL'}  scan ${JSON.stringify(text)} → ${got.join(', ')} (want ${want.join(', ')})`);
  }
  // accepting the first find changes the rest: the second "tired" is not turned into a repeat
  let text = "I'm so tired, my legs are so tired";
  const first = E.scan(text, compiled);
  text = E.apply(text, first[0]).text;
  const after = E.scan(text, compiled);
  const ok = first.length === 2 && after.length === 0 && text === "I'm exhausted, my legs are so tired";
  if (!ok) failed++;
  console.log(`${ok ? 'PASS' : 'FAIL'}  scan again after accepting: ${first.length} finds → accept first → ${after.length} left (“${text}”)`);
  // the full library saved at once, on a long message
  const t0 = Date.now();
  const big = E.scan("Honestly the meeting was short but I'm so tired and stressed out, the kitchen is so dirty and I can't put up with the noise, can we put off dinner?", lib);
  console.log(`INFO  scan with ${lib.length} cards: ${big.map((h) => h.replaced + '→' + h.display).join(', ')} (${Date.now() - t0} ms)`);
}

// typos: what correcting one spelling unlocks, on the word itself or elsewhere
{
  const lib = require('./library/library.json').cards.map(E.compile);
  const dict = E.makeDictionary(require('./words.json').tiers), freq = require('./freq.js');
  const known = (w) => w in freq;
  for (const [text, spelling, want] of [
    ['im so hangry since yesterday', 'hungry', ['starving']],
    ['The meetnig was short and useful', 'meeting', ['brief']],   // the typo is a clue for another word
    ['It was short, the meetnig', 'meeting', ['brief']],
    ['The meetnig was long', 'meeting', []],
  ]) {
    const typo = E.findTypos(text, lib, dict, { known })[0];
    const got = typo ? [...new Set(E.typoUses(text, typo, spelling, lib).uses.map((u) => u.display))] : [];
    const ok = JSON.stringify(got.filter((g) => want.includes(g))) === JSON.stringify(want) && (want.length > 0 || got.length === 0);
    if (!ok) failed++;
    console.log(`${ok ? 'PASS' : 'FAIL'}  typo ${JSON.stringify(text)} → ${got.join(', ') || 'nothing'} (want ${want.join(', ') || 'nothing'})`);
  }
}

for (const [pick, want] of [[{ value: -4.7, cost: 1 }, true], [{ value: -10.8, cost: 0.5 }, true], [{ value: -10.8, cost: 1.5 }, false], [{ value: -13, cost: 0.5 }, false]]) {
  const ok = E.sureSpelling(pick) === want;
  if (!ok) failed++;
  console.log(`${ok ? 'PASS' : 'FAIL'}  spelling shown at score ${pick.value}, slip ${pick.cost}: ${want}`);
}

// morphology + spelling checks
const f = (w, p) => E.inflect(w, p);
const checks = [
  [f('exhaust', 'verb').pp, 'exhausted'], [f('figure out', 'verb').past, 'figured out'], [f('put off', 'verb').ing, 'putting off'],
  [f('stop', 'verb').ing, 'stopping'], [f('visit', 'verb').past, 'visited'], [f('prefer', 'verb').past, 'preferred'],
  [f('argue', 'verb').ing, 'arguing'], [f('overcome', 'verb').past, 'overcame'], [f('study', 'verb').s, 'studies'], [f('die', 'verb').ing, 'dying'],
];
const words = require('./words.json');
const dict = E.makeDictionary(words.tiers);
const sp = [['exaust', 'exhaust'], ['postpon', 'postpone'], ['recieve', 'receive'], ['furios', 'furious'], ['probelm', 'problem'], ['figure aut', 'figure out']];
for (const [a, b] of checks) { const ok = a === b; if (!ok) failed++; console.log(`${ok ? 'PASS' : 'FAIL'}  inflect → ${a} (want ${b})`); }
for (const [a, b] of sp) { const s = E.checkSpelling(a, dict); const ok = s.suggestions[0] === b; if (!ok) failed++; console.log(`${ok ? 'PASS' : 'FAIL'}  spell ${a} → ${s.suggestions.join(', ')} (want ${b})`); }
console.log(`\n${failed ? failed + ' failed' : 'all passed'}`);
process.exitCode = failed ? 1 : 0;
