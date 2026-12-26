// The app's model, running in the browser beside the page. Same steps as the phone (learning module, Judge.kt).
// In:  {id, text, start, end, insert} or {id, text, start, end, candidates}
// Out: {progress, total} | {ready, threshold, typoBar, likelyTypoBar} | {id, score} | {id, pick} | {error}
import * as ort from './ort/ort.bundle.min.mjs';

let session, ids, words, judge, freq;
const TOTAL = 5;

async function load() {
  let done = 0;
  const get = async (url, type) => {
    const r = await fetch(url);
    if (!r.ok) throw new Error(url + ' ' + r.status);
    const body = await r[type]();
    postMessage({ progress: ++done, total: TOTAL });
    return body;
  };
  const [vocab, settings, frequencies, wasm, ...parts] = await Promise.all([
    fetch('brain/vocab.txt').then((r) => r.text()), fetch('brain/judge.json').then((r) => r.json()),
    get('brain/freq.tsv', 'text'), get('ort/ort-wasm-simd-threaded.wasm', 'arrayBuffer'),
    get('brain/model-0.bin', 'arrayBuffer'), get('brain/model-1.bin', 'arrayBuffer'),
  ]);
  words = vocab.split('\n');
  ids = new Map(words.map((w, i) => [w, i]));
  judge = settings;
  freq = new Map(frequencies.split('\n').filter(Boolean).map((l) => { const [w, v] = l.split('\t'); return [w, +v]; }));
  const model = new Uint8Array(parts.reduce((n, p) => n + p.byteLength, 0));
  parts.reduce((at, p) => (model.set(new Uint8Array(p), at), at + p.byteLength), 0);
  ort.env.wasm.wasmBinary = wasm;
  ort.env.wasm.numThreads = 1;
  session = await ort.InferenceSession.create(model, { executionProviders: ['wasm'] });
  postMessage({ progress: TOTAL, total: TOTAL });
  postMessage({ ready: true, threshold: judge.threshold, typoBar: judge.typoBar ?? -8, likelyTypoBar: judge.likelyTypoBar ?? -12 });
}

// BERT word pieces
function tokenize(text) {
  const clean = text.toLowerCase().replace(/’/g, "'").normalize('NFD').replace(/\p{Mn}/gu, '');
  const out = [];
  for (const word of clean.match(/[a-z0-9]+|[^\sa-z0-9]/gu) || []) {
    let start = 0;
    const pieces = [];
    while (start < word.length) {
      let end = word.length;
      for (; end > start; end--) if (ids.has((start ? '##' : '') + word.slice(start, end))) break;
      if (end === start) { pieces.length = 0; pieces.push(ids.get('[UNK]')); break; }
      pieces.push(ids.get((start ? '##' : '') + word.slice(start, end)));
      start = end;
    }
    out.push(...pieces);
  }
  return out;
}

const tensor = (values, shape) => new ort.Tensor('int64', BigInt64Array.from(values, (v) => BigInt(v)), shape);

// one row or several of the same length; `old`/`new` mark the words being compared
function run(rows, pos, target, old, neu) {
  const width = rows[0].length;
  const marks = (m) => new ort.Tensor('float32', m || new Float32Array(rows.length * width), [rows.length, width]);
  return session.run({
    ids: tensor(rows.flat(), [rows.length, width]), pos: tensor(pos, [rows.length]), target: tensor(target, [rows.length]),
    old: marks(old), new: marks(neu),
  });
}

const endsSentence = (list) => list.length > 0 && '.!?'.includes(words[list[list.length - 1]]);

// how strongly the sentence predicts `word` in the gap between left and right
async function fit(left, word, right) {
  const l = tokenize(left).slice(-40), t = tokenize(word);
  let r = tokenize(right).slice(0, 40);
  if (!endsSentence(r)) r = [...r, ids.get('.')];
  const row = [ids.get('[CLS]'), ...l, ...t.map(() => ids.get('[MASK]')), ...r, ids.get('[SEP]')];
  const out = await run(t.map(() => row), t.map((_, i) => 1 + l.length + i), t);
  return out.score.data.reduce((a, b) => a + b, 0) / t.length;
}

// the judge reads the sentence with the old words and with the new ones, side by side
async function sideBySide(left, old, neu, right) {
  const l = tokenize(left).slice(-32);
  let r = tokenize(right).slice(0, 32);
  if (!endsSentence(r)) r = [...r, ids.get('.')];
  const a = tokenize(old), b = tokenize(neu), cls = ids.get('[CLS]'), sep = ids.get('[SEP]');
  const row = [cls, ...l, ...a, ...r, sep, ...l, ...b, ...r, sep];
  const oldAt = 1 + l.length, newAt = oldAt + a.length + r.length + 1 + l.length;
  const span = (at, n) => new Float32Array(row.length).fill(1 / n, at, at + n);
  const out = await run([row], [0], [0], span(oldAt, a.length), span(newAt, b.length));
  return out.judge.data[0];
}

const rarity = (s) => {
  const list = s.toLowerCase().match(/[a-z']+/g) || [];
  return list.reduce((a, w) => a + (freq.get(w) ?? Math.log(1e-8)), 0) / (list.length || 1);
};

async function score({ text, start, end, insert }) {
  const left = text.slice(0, start), right = text.slice(end), old = text.slice(start, end), neu = insert.trim();
  let z = judge.w[0];
  for (const [i, name] of judge.names.entries()) { // only the signals this formula uses are computed
    let v;
    if (name === 'judge') {
      const p = 1 / (1 + Math.exp(-(await sideBySide(left, old, neu, right))));
      v = Math.log((p + 1e-6) / (1 - p + 1e-6));
    } else if (name === 'rarity') v = rarity(neu) - rarity(old);
    else if (name === 'old') v = await fit(left, old, right);
    else v = (await fit(left, neu, right)) - (await fit(left, old, right));
    z += judge.w[i + 1] * (v - judge.mu[i]) / judge.sd[i];
  }
  return 1 / (1 + Math.exp(-z));
}

// which close spelling did the typist mean? How well it fits, how big the slip is, how common the word is
async function choose({ text, start, end, candidates }) {
  let best = null;
  for (const c of candidates) {
    const common = (judge.commonWordWeight ?? 0) * (freq.get(c.word) ?? Math.log(1e-8));
    const value = (await fit(text.slice(0, start), c.word, text.slice(end))) - (judge.slipCost ?? 2) * c.cost + common;
    if (!best || value > best.value) best = { word: c.word, cost: c.cost, value };
  }
  return best;
}

let queue = load().catch((e) => postMessage({ error: String((e && e.message) || e) }));
onmessage = ({ data }) => {
  queue = queue.then(async () => {
    try {
      postMessage({ id: data.id, ...(data.candidates ? { pick: await choose(data) } : { score: await score(data) }) });
    } catch (e) {
      postMessage({ id: data.id, error: String((e && e.message) || e) });
    }
  });
};
