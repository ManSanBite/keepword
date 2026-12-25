// Copied from the model lab (engine.js): the word rules, the same ones the app uses in Kotlin.
/*
 * Keepword suggestion engine
 * --------------------------
 * Pure functions, no DOM, no network. Runs in a browser (window.KeepwordEngine)
 * and in Node (require('./engine.js')), so the same logic can be tested here
 * and later ported to the Android keyboard (Kotlin) line by line.
 *
 * Pipeline, every time the text or cursor changes:
 *   1. Read the text around the cursor (current sentence, word just typed).
 *   2. Detect the tone of the whole message (casual / neutral / formal).
 *   3. For every saved word card, look for a moment:
 *        replace: the words just typed are one of the card's triggers ("so tired")
 *        predict: the word just typed is a collocate ("completely ___")
 *   4. Run the blocking rules (negation, noun use, wrong neighbours, sentence start…).
 *   5. Score: trigger weight + context cues + intensifier bonus − tone − repetition.
 *   6. Put the saved word in the right form (exhaust → exhausted), fix a/an and capitals.
 *   7. Show the best card if its score reaches the threshold.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.KeepwordEngine = api;
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  const VERSION = '0.1.0';

  const CONFIG = {
    threshold: 0.5,          // show a saved word only at or above this score
    replaceWeight: 0.6,      // default weight of a trigger
    predictWeight: 0.4,      // weight of a "next word" collocation
    intensifierBonus: 0.15,  // "so funny" shows a strong feeling → strong word fits better
    cueBonus: 0.12,          // per context word that matches the card's subject
    cueMax: 0.3,
    tone: {                  // penalty[cardTone][messageTone]
      casual: { casual: 0, neutral: 0, formal: 0.45 },
      neutral: { casual: 0, neutral: 0, formal: 0 },
      formal: { casual: 0.4, neutral: 0.45, formal: 0 }, // formal words only in formal messages
    },
  };

  // ---------------------------------------------------------------- word lists
  const set = (s) => new Set(s.split(/\s+/).filter(Boolean));
  const INTENSIFIERS = set('very really so soo sooo super extremely incredibly totally rly');
  const NEGATORS = set('not never no hardly barely nor wun dun aint nvr');
  const DETERMINERS = set('a an the this that these those my your his her its our their new flat spare another every each no any some');
  const AUX_PP = set('have has had having been be is am are was were get gets got being');
  const BASE_CUE = set('to can could will would should must might may do does did dont didnt cant wont let lets i you we they please');
  const PRONOUN_OBJ = set('it them him me us');
  // "so hungry that I ate…", "so tired I can't": the "so" belongs to what follows
  const SO = /^so+$/;
  const RESULT = set("that i he she we they it you im i'm ive i've my the");
  // set phrases: the plain word must stay as it is before these words ("Happy birthday", "big brother")
  const FIXED_AFTER = {
    happy: set('birthday bday new eid anniversary holidays hour ending returns xmas christmas diwali easter lunar chinese journey deepavali ramadan friday weekend graduation valentines mothers fathers'), big: set('brother sister deal fan bang'),
    short: set('hair term cut story'), good: set('morning afternoon evening night luck bye'), hot: set('dog chocolate'),
    little: set('brother sister bit'), cold: set('war feet'),
    calm: set('down'), want: set('to'), rush: set('hour'), chance: set('of'), fear: set('factor'),
  };
  // before one of these, a noun card's word is really a verb ("I trip", "to fix")
  const BEFORE_VERB = set("i we they to dont don't cant can't will would should could lets let's didnt didn't");
  const HARD_WORK = set('work works worked working try tried trying'); // "work hard" is not "work tough"
  const PERSON_OBJ = set('me him her them us you'); // "it worries me" is the verb
  const DOING = set('do does did doing'); // "do checks" is the noun
  const BEG = set('beg begs begged begging'), BEG_THEN = set('for with to');
  const CASUAL = set('lol lmao lmfao haha hahaha omg gonna wanna gotta ya u ur bro dude tbh idk btw yeah yep nope hey cuz coz im ok okay pls plz thx kinda sorta yo mate');
  const FORMAL = set('dear sir madam regards sincerely kindly furthermore therefore hereby regarding attached request appreciate mr mrs ms dr colleagues accordingly');
  const FORM_NAMES = {
    base: 'base form', s: '-s form', past: 'past tense',
    pp: '-ed form', ing: '-ing form', pl: 'plural',
  };

  // ---------------------------------------------------------------- text helpers
  const norm = (s) => String(s).replace(/[\u2018\u2019\u02BC`]/g, "'");
  const WORD_RE = /[A-Za-z]+(?:'[A-Za-z]+)*/g;
  function tokenize(text) {
    const out = [];
    WORD_RE.lastIndex = 0;
    let m;
    while ((m = WORD_RE.exec(text))) out.push({ w: m[0].toLowerCase(), raw: m[0], start: m.index, end: m.index + m[0].length });
    return out;
  }
  const bare = (w) => w.replace(/'/g, '');
  const stem = (w) => {
    w = bare(w);
    if (w.length > 4 && w.endsWith('ies')) return w.slice(0, -3) + 'y';
    if (w.length > 5 && w.endsWith('ing')) return w.slice(0, -3);
    if (w.length > 4 && w.endsWith('ed')) return w.slice(0, -2);
    if (w.length > 4 && w.endsWith('es')) return w.slice(0, -2);
    if (w.length > 3 && w.endsWith('s') && !w.endsWith('ss')) return w.slice(0, -1);
    return w;
  };
  const isNeg = (w) => NEGATORS.has(w) || /n't$/.test(w);

  // ---------------------------------------------------------------- morphology
  const IRREGULAR = {
    be: ['was', 'been'], have: ['had', 'had'], do: ['did', 'done'], go: ['went', 'gone'], get: ['got', 'got'],
    make: ['made', 'made'], take: ['took', 'taken'], see: ['saw', 'seen'], come: ['came', 'come'], know: ['knew', 'known'],
    think: ['thought', 'thought'], give: ['gave', 'given'], find: ['found', 'found'], tell: ['told', 'told'], feel: ['felt', 'felt'],
    leave: ['left', 'left'], keep: ['kept', 'kept'], begin: ['began', 'begun'], break: ['broke', 'broken'], bring: ['brought', 'brought'],
    buy: ['bought', 'bought'], catch: ['caught', 'caught'], choose: ['chose', 'chosen'], drive: ['drove', 'driven'], eat: ['ate', 'eaten'],
    fall: ['fell', 'fallen'], fight: ['fought', 'fought'], fly: ['flew', 'flown'], forget: ['forgot', 'forgotten'], forgive: ['forgave', 'forgiven'],
    grow: ['grew', 'grown'], hear: ['heard', 'heard'], hide: ['hid', 'hidden'], hold: ['held', 'held'], hurt: ['hurt', 'hurt'],
    lead: ['led', 'led'], lose: ['lost', 'lost'], meet: ['met', 'met'], pay: ['paid', 'paid'], put: ['put', 'put'],
    ride: ['rode', 'ridden'], rise: ['rose', 'risen'], run: ['ran', 'run'], say: ['said', 'said'], sell: ['sold', 'sold'],
    send: ['sent', 'sent'], set: ['set', 'set'], shake: ['shook', 'shaken'], shut: ['shut', 'shut'], sing: ['sang', 'sung'],
    sit: ['sat', 'sat'], sleep: ['slept', 'slept'], speak: ['spoke', 'spoken'], spend: ['spent', 'spent'], stand: ['stood', 'stood'],
    steal: ['stole', 'stolen'], swim: ['swam', 'swum'], teach: ['taught', 'taught'], tear: ['tore', 'torn'], throw: ['threw', 'thrown'],
    understand: ['understood', 'understood'], wake: ['woke', 'woken'], wear: ['wore', 'worn'], win: ['won', 'won'], write: ['wrote', 'written'],
    seek: ['sought', 'sought'], bear: ['bore', 'borne'], cut: ['cut', 'cut'], let: ['let', 'let'], read: ['read', 'read'],
    mean: ['meant', 'meant'], build: ['built', 'built'], lend: ['lent', 'lent'], deal: ['dealt', 'dealt'], draw: ['drew', 'drawn'],
    show: ['showed', 'shown'], hit: ['hit', 'hit'], cost: ['cost', 'cost'], quit: ['quit', 'quit'], spread: ['spread', 'spread'],
    strive: ['strove', 'striven'], forbid: ['forbade', 'forbidden'], undertake: ['undertook', 'undertaken'],
  };
  const PREFIXES = ['over', 'under', 'with', 'for', 'mis', 'out', 're', 'up'];
  const STRESS_FINAL = set('prefer admit commit regret occur refer control forget begin permit submit omit upset compel expel propel equip patrol enrol fulfil distil instil appal transfer deter incur confer rebel');
  const syllables = (w) => (w.match(/[aeiouy]+/g) || []).length;
  const isCVC = (w) => /[^aeiou][aeiou][^aeiouwxy]$/.test(w) && !/[aeiou]{2}[^aeiou]$/.test(w);
  const doubles = (w) => isCVC(w) && (syllables(w) === 1 || STRESS_FINAL.has(w));

  function irregular(w) {
    if (IRREGULAR[w]) return IRREGULAR[w];
    for (const p of PREFIXES) {
      const rest = w.slice(p.length);
      if (w.startsWith(p) && IRREGULAR[rest]) return IRREGULAR[rest].map((f) => p + f);
    }
    return null;
  }
  function verbForms(w) {
    const irr = irregular(w);
    const s = w === 'be' ? 'is' : w === 'have' ? 'has'
      : /(s|x|z|ch|sh)$/.test(w) || w === 'go' || w === 'do' ? w + 'es'
      : /[^aeiou]y$/.test(w) ? w.slice(0, -1) + 'ies' : w + 's';
    const ed = /e$/.test(w) ? w + 'd' : /[^aeiou]y$/.test(w) ? w.slice(0, -1) + 'ied' : doubles(w) ? w + w.slice(-1) + 'ed' : w + 'ed';
    const ing = w === 'be' ? 'being' : /ie$/.test(w) ? w.slice(0, -2) + 'ying'
      : /e$/.test(w) && !/(ee|ye|oe)$/.test(w) ? w.slice(0, -1) + 'ing'
      : doubles(w) ? w + w.slice(-1) + 'ing' : w + 'ing';
    return { base: w, s, past: irr ? irr[0] : ed, pp: irr ? irr[1] : ed, ing };
  }
  function nounPlural(w) {
    const irr = { man: 'men', woman: 'women', child: 'children', person: 'people', foot: 'feet', tooth: 'teeth', mouse: 'mice' };
    if (irr[w]) return irr[w];
    if (/(s|x|z|ch|sh)$/.test(w)) return w + 'es';
    if (/[^aeiou]y$/.test(w)) return w.slice(0, -1) + 'ies';
    return w + 's';
  }
  /** All forms of a word or phrase. Phrasal verbs inflect their first word: figure out → figured out. */
  function inflect(word, pos, overrides) {
    word = String(word || '').trim().toLowerCase();
    const parts = word.split(/\s+/);
    const head = parts[0], tail = parts.slice(1).join(' ');
    const join = (h) => (tail ? h + ' ' + tail : h);
    let forms;
    if (pos === 'verb') {
      const v = verbForms(head);
      forms = { base: join(v.base), s: join(v.s), past: join(v.past), pp: join(v.pp), ing: join(v.ing) };
    } else if (pos === 'noun') {
      forms = { base: word, pl: tail ? word : nounPlural(word) };
    } else forms = { base: word };
    return Object.assign(forms, overrides || {});
  }

  // ---------------------------------------------------------------- rule syntax
  /*
   * Triggers and collocations are written one per line so they are easy to edit:
   *   tired -> pp           the exact words "tired" are replaced by the saved word's pp form
   *   ~tire                 every form of the verb "tire": tires→exhausts, tired→exhausted, tiring→exhausting
   *   ~think [base,s]       only some forms
   *   funny @0.4            a weaker trigger: needs context to reach the threshold
   *   excited to => eager to   literal replacement text
   */
  function parseRule(line) {
    let s = String(line).trim();
    if (!s || s.startsWith('#')) return null;
    const rule = { src: s, w: null, as: 'base', literal: null, verb: false, only: null };
    let m;
    if ((m = s.match(/=>\s*(.+)$/))) { rule.literal = m[1].trim(); s = s.slice(0, m.index).trim(); }
    if ((m = s.match(/@\s*([0-9.]+)/))) { rule.w = parseFloat(m[1]); s = s.replace(m[0], '').trim(); }
    if ((m = s.match(/\[([^\]]*)\]/))) { rule.only = m[1].split(/[\s,]+/).filter(Boolean); s = s.replace(m[0], '').trim(); }
    if ((m = s.match(/->\s*(\w+)\s*$/))) { rule.as = m[1]; s = s.slice(0, m.index).trim(); }
    if (s.startsWith('~')) { rule.verb = true; s = s.slice(1).trim(); }
    rule.phrase = norm(s).toLowerCase();
    if (!rule.phrase) return null;
    return rule;
  }
  /** Turn one rule into the concrete word sequences it matches, each with the form it maps to. */
  function expandRule(rule) {
    if (!rule.verb) return [{ toks: rule.phrase.split(/\s+/), forms: [rule.as], rule }];
    const f = inflect(rule.phrase, 'verb');
    const byText = new Map();
    for (const k of ['base', 's', 'past', 'pp', 'ing']) {
      if (rule.only && !rule.only.includes(k)) continue;
      if (!byText.has(f[k])) byText.set(f[k], []);
      byText.get(f[k]).push(k);
    }
    return [...byText].map(([t, forms]) => ({ toks: t.split(/\s+/), forms, rule }));
  }
  const lines = (v) => (Array.isArray(v) ? v : String(v || '').split('\n'));
  const words = (v) => (Array.isArray(v) ? v : String(v || '').split(/[\s,]+/)).map((x) => norm(x).toLowerCase().trim()).filter(Boolean);

  /** Prepare a card once (cached by the caller): forms, expanded triggers, sets. */
  function compile(card) {
    const forms = inflect(card.word, card.pos, card.forms);
    const triggers = lines(card.triggers).map(parseRule).filter(Boolean).flatMap(expandRule);
    const after = lines(card.after).map(parseRule).filter(Boolean).map((r) => ({ toks: r.phrase.split(/\s+/), forms: [r.as], rule: r }));
    const allForms = new Set(Object.values(forms).map((x) => x.toLowerCase()));
    return {
      card, forms, triggers, after, allForms,
      cues: new Set(words(card.cues).map(stem)),
      blockBefore: new Set(words(card.blockBefore)),
      blockAfter: new Set(words(card.blockAfter)),
      blockCues: new Set(words(card.blockCues).map(stem)),
      absorb: card.intense ? INTENSIFIERS : new Set(),
      tone: ['casual', 'neutral', 'formal'].includes(card.tone) ? card.tone : 'neutral',
      separable: card.pos === 'verb' && /\s/.test(String(card.word).trim()) && card.separable !== false,
    };
  }

  // ---------------------------------------------------------------- tone
  function detectTone(text) {
    const toks = tokenize(norm(text)).map((t) => t.w); // keep apostrophes: "I'm" is neutral, "im" is casual
    const casual = [], formal = [];
    toks.forEach((w, i) => {
      if (CASUAL.has(w) || /^(ha){2,}h?$/.test(w) || /^lo+l$/.test(w)) casual.push(w);
      if (FORMAL.has(w)) formal.push(w);
      if (w === 'would' && toks[i + 1] === 'like') formal.push('would like');
      if (w === 'please' && toks[i + 1] === 'find') formal.push('please find');
    });
    if (/\p{Extended_Pictographic}/u.test(text)) casual.push('emoji');
    if (/!!|\?\?/.test(text)) casual.push('!!');
    if (/(^|[.!?]\s+)i\b/.test(text) || /\bi\b/.test(text)) casual.push('lowercase “i”');
    const tone = casual.length > formal.length ? 'casual' : formal.length > casual.length ? 'formal' : 'neutral';
    return { tone, casual, formal };
  }

  // ---------------------------------------------------------------- helpers for output
  const needsAn = (w) => /^(hour|honest|honou?r|heir)/i.test(w) || (/^[aeiou]/i.test(w) && !/^(uni|use|usu|ura|eu|one|once)/i.test(w));
  const capitalize = (w) => w.charAt(0).toUpperCase() + w.slice(1);
  const round = (x) => Math.round(x * 1000) / 1000;

  function chooseForm(forms, prevWord) {
    if (forms.length === 1) return forms[0];
    const p = prevWord ? bare(prevWord) : '';
    if (forms.includes('pp') && AUX_PP.has(p)) return 'pp';
    if (forms.includes('base') && (!p || BASE_CUE.has(p))) return 'base';
    if (forms.includes('past')) return 'past';
    return forms[0];
  }
  const endsWith = (toks, seq) => seq.length <= toks.length && seq.every((w, i) => toks[toks.length - seq.length + i].w === w);

  // ---------------------------------------------------------------- main
  /**
   * analyze(text, cursor, cards) → { tone, mode, best, candidates, threshold }
   * cards may be raw cards or compiled ones (pass compiled for speed).
   */
  function analyze(text, cursor, cards, config) {
    const C = Object.assign({}, CONFIG, config || {});
    text = norm(text || '');
    if (cursor == null || cursor > text.length) cursor = text.length;
    const compiled = (cards || []).map((c) => (c && c.forms && c.triggers && c.card ? c : compile(c)));

    const all = tokenize(text);
    const before = all.filter((t) => t.start < cursor).map((t) => (t.end > cursor ? Object.assign({}, t, { end: cursor, raw: t.raw.slice(0, cursor - t.start), w: t.w.slice(0, cursor - t.start) }) : t));
    const afterTok = all.filter((t) => t.start >= cursor);
    const lastBreak = Math.max(...['.', '!', '?', '\n'].map((ch) => text.lastIndexOf(ch, cursor - 1)));
    const sentStart = lastBreak + 1;
    const sent = before.filter((t) => t.start >= sentStart);
    const last = sent[sent.length - 1];
    const gap = last ? text.slice(last.end, cursor) : text.slice(sentStart, cursor);
    const gapOk = /^\s*$/.test(gap);
    const hasSpace = gap.length > 0;
    const toneInfo = detectTone(text);
    const allStems = all.map((t) => stem(t.w));

    const candidates = compiled.map((cc) => evaluate(cc));
    candidates.sort((a, b) => b.score - a.score || (b.matched ? 1 : 0) - (a.matched ? 1 : 0));
    const best = candidates.find((c) => c.matched && !c.blocked && c.score >= C.threshold) || null;
    return {
      version: VERSION, tone: toneInfo, threshold: C.threshold, cursor,
      context: { sentence: text.slice(sentStart, cursor), lastWord: last ? last.raw : '', afterSpace: hasSpace },
      best: best ? best.suggestion : null,
      candidates,
    };

    function evaluate(cc) {
      const card = cc.card;
      const res = { id: card.id || card.word, word: card.word, matched: false, blocked: false, score: 0, steps: [], suggestion: null };
      const step = (ok, text, delta) => res.steps.push({ ok, text, delta: delta == null ? null : round(delta) });
      if (!last || !gapOk) { step(null, last ? 'You moved on after punctuation: no moment here.' : 'Nothing typed yet.'); return res; }

      // 1. find the moment
      let hit = null;
      for (const t of cc.triggers) {
        if (!endsWith(sent, t.toks)) continue;
        if (!hit || t.toks.length > hit.toks.length) hit = Object.assign({ kind: 'replace' }, t);
      }
      if (!hit && hasSpace && !C.noPredict) {
        for (const a of cc.after) if (endsWith(sent, a.toks) && (!hit || a.toks.length > hit.toks.length)) hit = Object.assign({ kind: 'predict' }, a);
      }
      if (!hit) { step(null, 'None of its triggers was just typed.'); return res; }
      res.matched = true;
      res.kind = hit.kind;

      const n = hit.toks.length;
      const idx = sent.length - n;                       // first token of the matched words
      let spanIdx = hit.kind === 'replace' ? idx : sent.length; // first token to replace
      const typed = sent.slice(idx).map((t) => t.raw).join(' ');
      let w = hit.rule.w != null ? hit.rule.w : hit.kind === 'replace' ? C.replaceWeight : C.predictWeight;
      if (hit.kind === 'replace') step(true, `You typed “${typed}”, a trigger for this word (${hit.rule.src}).`, w);
      else step(true, `You typed “${typed}”, which often comes right before this word.`, w);
      let score = w;

      // 2. absorb intensifiers: "so tired" → "exhausted"
      const absorbed = [];
      if (hit.kind === 'replace') {
        while (spanIdx > 0 && cc.absorb.has(bare(sent[spanIdx - 1].w))) { spanIdx--; absorbed.unshift(sent[spanIdx].raw); }
        if (absorbed.length) { score += C.intensifierBonus; step(true, `“${absorbed.join(' ')}” shows a strong feeling, and this word already means that, so it replaces “${absorbed.join(' ')} ${typed}”.`, C.intensifierBonus); }
      }
      const follower = afterTok[0];
      if (hit.kind === 'replace' && sent.length - spanIdx > 1 && SO.test(bare(sent[spanIdx].w)) && !SO.test(bare(sent[spanIdx + 1].w))
          && follower && RESULT.has(bare(follower.w)) && /^\s*$/.test(text.slice(last.end, follower.start))) {
        step(true, `“${sent[spanIdx].raw}” stays: it goes with what comes after (“${sent[spanIdx].raw} … ${follower.raw} …”).`);
        spanIdx++;
      }
      const prev = sent[spanIdx - 1];
      const prevW = prev ? bare(prev.w) : '';
      const next = afterTok[0];
      const nextW = next ? bare(next.w) : '';

      // 3. blocking rules
      const lastW0 = bare(last.w);
      const block = (why) => { res.blocked = true; step(false, why); };
      if (hit.kind === 'replace') {
        if (card.blockAtStart && spanIdx === 0) block(`It starts the sentence (“${typed} …”), which is usually a fixed phrase like “Happy birthday”.`);
        if (prev && isNeg(prev.w) && (card.intense || (w < C.replaceWeight && card.pos === 'adj'))) block(card.intense
          ? `“${prev.raw} ${typed}” is negative. “${prev.raw} ${cc.forms.base}” would change the meaning, because this word is much stronger.`
          : `“${prev.raw} ${typed}” is negative, and “${cc.forms.base}” is only close in meaning, so “${prev.raw} ${cc.forms.base}” could mean something else.`);
        if (hit.rule.verb && hit.forms.some((f) => f === 'base' || f === 's') && prev && DETERMINERS.has(prevW)) block(`After “${prev.raw}”, “${typed}” is a noun here, not the verb.`);
      }
      if (hit.kind === 'replace' && card.pos === 'noun' && prev && BEFORE_VERB.has(prev.w)) block(`After “${prev.raw}”, “${typed}” is a verb here, not the noun.`);
      if (hit.kind === 'replace' && card.pos === 'noun' && next && PERSON_OBJ.has(nextW) && lastW0.endsWith('s')) block(`“${last.raw} ${next.raw}” uses “${last.raw}” as a verb here, not the noun.`);
      if (hit.kind === 'replace' && hit.rule.verb && hit.forms.length === 1 && hit.forms[0] === 's' && DOING.has(prevW)) block(`After “${prev.raw}”, “${last.raw}” is a noun here.`);
      // "I miss you so bad" means "so much": "awful" would not fit
      if (hit.kind === 'replace' && card.pos === 'adj' && lastW0 === 'bad' && (PERSON_OBJ.has(prevW) || prevW === 'it')) block(`“${prev.raw} … bad” means “very much” here.`);
      if (hit.kind === 'replace' && BEG.has(lastW0) && next && !BEG_THEN.has(nextW)) block(`“Plead” needs “for” or “with” here.`);
      if (hit.kind === 'replace' && card.pos === 'adj' && lastW0 === 'hard' && prev && HARD_WORK.has(prevW)) block(`“${prev.raw} ${typed}” means with effort, not “difficult”.`);
      if (prev && cc.blockBefore.has(prevW)) block(`It doesn’t fit after “${prev.raw}”.`);
      if (next && cc.blockAfter.has(nextW)) block(`It doesn’t fit before “${next.raw}”.`);
      const lastW = bare(last.w);
      if (hit.kind === 'replace' && next && FIXED_AFTER[lastW] && FIXED_AFTER[lastW].has(nextW)) block(`“${last.raw} ${next.raw}” is a set phrase, so “${last.raw}” stays as it is.`);
      // words that change the meaning count only nearby (4 words either side), not anywhere in a long message
      const spanTok = sent[spanIdx] || last; // in next-word mode nothing is replaced yet
      const firstIdx = all.findIndex((t) => t.start === spanTok.start);
      const lastIdx = all.findIndex((t) => t.start === last.start);
      const badCue = all.slice(Math.max(0, firstIdx - 4), lastIdx + 5).find((t) => cc.blockCues.has(stem(t.w)));
      if (badCue) block(`The message mentions “${badCue.raw}”, so the meaning is different here.`);

      // 4. context cues
      const span = new Set(sent.slice(spanIdx).map((t) => t.start));
      const seen = new Set();
      const cueHits = [];
      all.forEach((t, i) => {
        if (span.has(t.start)) return;
        const st = allStems[i];
        if (cc.cues.has(st) && !seen.has(st)) { seen.add(st); cueHits.push(t.raw); }
      });
      if (cueHits.length) {
        const bonus = Math.min(C.cueMax, cueHits.length * C.cueBonus);
        score += bonus;
        step(true, `The topic fits: ${cueHits.map((x) => '“' + x + '”').join(', ')}.`, bonus);
      } else if (cc.cues.size) step(null, 'No topic words for this card in the message.', 0);

      // 5. tone
      const pen = C.tone[cc.tone][toneInfo.tone];
      if (pen) { score -= pen; step(false, `The message sounds ${toneInfo.tone}, but this word is ${cc.tone}.`, -pen); }
      else if (cc.tone !== 'neutral') step(true, `The ${cc.tone} tone of this word fits a ${toneInfo.tone} message.`, 0);

      // 6. repetition
      const used = all.find((t) => !span.has(t.start) && cc.allForms.has(t.w));
      if (used) block(`“${used.raw}” is already in this message, so it isn't offered again (no repeats).`);

      res.score = round(Math.max(0, Math.min(1, score)));
      if (res.blocked) res.score = 0;

      // 7. build the replacement in the right form
      const form = chooseForm(hit.forms, prev && prev.w);
      let out = hit.rule.literal ? (hit.rule.verb ? inflect(hit.rule.literal, 'verb')[form] : hit.rule.literal) : cc.forms[form] || cc.forms.base;
      let display = out;
      let start = hit.kind === 'replace' ? sent[spanIdx].start : cursor;
      let end = hit.kind === 'replace' ? last.end : cursor;
      const notes = [];
      if (hit.forms.length > 1 || form !== 'base') notes.push(`written as “${out}” (${FORM_NAMES[form] || form}) to fit the sentence`);
      const firstRaw = hit.kind === 'replace' ? sent[spanIdx].raw : '';
      if (/^[A-Z]/.test(firstRaw)) { out = capitalize(out); display = out; }
      if (prev && (prevW === 'a' || prevW === 'an') && hit.kind === 'replace') {
        const art = needsAn(out) ? 'an' : 'a';
        if (art !== prevW) {
          const artOut = /^A/.test(prev.raw) ? capitalize(art) : art;
          start = prev.start; out = artOut + ' ' + out;
          notes.push(`“${prev.raw}” becomes “${artOut}” before “${display}”`);
        }
      }
      let tail = '';
      if (cc.separable && next && PRONOUN_OBJ.has(nextW) && cursor <= next.start && /^\s*$/.test(text.slice(cursor, next.start))) {
        const parts = out.split(' ');
        out = parts[0] + ' ' + next.raw + ' ' + parts.slice(1).join(' ');
        end = next.end;
        notes.push(`“${next.raw}” goes in the middle: ${out}`);
      }
      if (hit.kind === 'predict') tail = ' ';
      res.form = form;
      res.suggestion = {
        id: res.id, word: card.word, display, kind: hit.kind, form, score: res.score,
        trigger: hit.rule.phrase, // which "replaces" rule fired, to pick its explanation
        replaced: hit.kind === 'replace' ? text.slice(sent[spanIdx].start, last.end) : '',
        start, end, insert: out + tail, notes,
      };
      if (notes.length) step(true, 'Form: ' + notes.join('; ') + '.');
      step(res.score >= C.threshold && !res.blocked, res.blocked ? 'Blocked.' : `Score ${res.score.toFixed(2)} ${res.score >= C.threshold ? '≥' : '<'} ${C.threshold}: ${res.score >= C.threshold ? 'suggest it' : 'stay quiet'}.`);
      return res;
    }
  }

  /**
   * scan(text, cards, { skip }) → every place in the whole message where a saved word fits,
   * first to last. Each word is judged with the full sentence around it (words before AND after).
   * Overlapping finds keep the higher score. After the user accepts one, scan again: the change
   * can make later finds stronger or weaker (e.g. the word is now used, so it isn't repeated).
   * opts.skip: a Set of keys (see keyOf) the user chose to skip.
   * opts.typing: cursor position of a word still being typed, which is left out.
   */
  const keyOf = (s) => s.id + ':' + s.replaced.toLowerCase();
  function scan(text, cards, opts) {
    opts = opts || {};
    text = norm(text || '');
    const compiled = (cards || []).map((c) => (c && c.forms && c.triggers && c.card ? c : compile(c)));
    const cfg = Object.assign({}, opts.config || {}, { noPredict: true });
    const hits = [];
    for (const t of tokenize(text)) {
      if (opts.typing != null && t.end === opts.typing && t.end === text.length) continue;
      const r = analyze(text, t.end, compiled, cfg);
      // opts.all: every card that could fit here, so a judge can choose between them
      const found = opts.all ? r.candidates.filter((c) => c.matched && !c.blocked && c.score >= r.threshold).map((c) => c.suggestion) : r.best ? [r.best] : [];
      for (const s of found) if (!(opts.skip && opts.skip.has(keyOf(s)))) hits.push(Object.assign({ at: t.end, key: keyOf(s) }, s));
    }
    return opts.all ? hits : pick(hits);
  }
  /** Overlapping finds keep the higher rank; the result reads first to last. */
  function pick(hits, rank) {
    rank = rank || ((h) => h.score);
    const chosen = [];
    for (const h of hits.slice().sort((a, b) => rank(b) - rank(a) || a.start - b.start)) if (!chosen.some((c) => h.start < c.end && c.start < h.end)) chosen.push(h);
    return chosen.sort((a, b) => a.start - b.start);
  }

  /** Apply a suggestion: returns the new text and where the cursor goes. */
  function apply(text, suggestion) {
    text = norm(text);
    const s = suggestion;
    const newText = text.slice(0, s.start) + s.insert + text.slice(s.end);
    let cursor = s.start + s.insert.length;
    return { text: newText, cursor };
  }

  // one explanation for each word it replaces, made from the card's meaning
  function compose(card, s) {
    if (!card.meaning) return '';
    const x = `“${card.word}”`, y = `“${s.replaced}”`, m = card.meaning.replace(/[.]+$/, '');
    if (!s.replaced) return `${x} means ${m}.`;
    if (card.intense) return `${x} is stronger than ${y}. It means ${m}.`;
    if (card.tone === 'formal') return `${x} is a more formal way to say ${y}. It means ${m}.`;
    if (card.tone === 'casual') return `${x} is a casual way to say ${y}. It means ${m}.`;
    return `${x} means ${m}. It says more exactly what you mean than ${y}.`;
  }

  /** Short explanation shown when the user taps the highlighted word. */
  function explain(card, suggestion) {
    const head = suggestion.kind === 'replace'
      ? `“${suggestion.display}” instead of “${suggestion.replaced}”`
      : `“${suggestion.display}” fits here`;
    const forThisPair = card.whyFor && card.whyFor[suggestion.trigger];
    return { head, why: forThisPair || card.why || compose(card, suggestion), ar: card.ar || '', notes: suggestion.notes || [] };
  }

  // ---------------------------------------------------------------- spelling (used when saving a word)
  // Substitutions Arabic speakers often make cost less, so they rank first.
  // Arabic script often leaves short vowels unwritten, so a missing vowel is a cheap fix too.
  const CHEAP = new Set(['bp', 'pb', 'ei', 'ie', 'ou', 'uo', 'ao', 'oa', 'vf', 'fv', 'ea', 'ae', 'ck', 'kc', 'sz', 'zs']);
  const VOWELS = new Set(['a', 'e', 'i', 'o', 'u']);
  // hitting the key next door is an easy slip, so it costs less too (as keyboards do)
  const NEIGHBOURS = new Set();
  const KEYS = ['qwertyuiop', 'asdfghjkl', 'zxcvbnm'].flatMap((row, y) => [...row].map((k, x) => ({ k, x: x + [0, 0.25, 0.75][y], y })));
  for (const a of KEYS) for (const b of KEYS) if (a.k !== b.k && Math.hypot(a.x - b.x, a.y - b.y) < 1.3) NEIGHBOURS.add(a.k + b.k);
  function distance(a, b, limit) {
    const n = a.length, m = b.length;
    if (Math.abs(n - m) > limit) return limit + 1;
    let d = [];
    for (let i = 0; i <= n; i++) { d[i] = [i]; }
    for (let j = 1; j <= m; j++) d[0][j] = j;
    for (let i = 1; i <= n; i++) {
      let rowMin = Infinity;
      for (let j = 1; j <= m; j++) {
        const pair = a[i - 1] + b[j - 1];
        const sub = a[i - 1] === b[j - 1] ? 0 : CHEAP.has(pair) ? 0.5 : NEIGHBOURS.has(pair) ? 0.7 : 1;
        // a letter missed out or typed extra; vowels and doubled letters ("realy", "untill") are the usual ones
        const ins = VOWELS.has(b[j - 1]) || b[j - 1] === b[j - 2] ? 0.5 : 1;
        const del = a[i - 1] === a[i - 2] ? 0.5 : 1;
        let v = Math.min(d[i - 1][j] + del, d[i][j - 1] + ins, d[i - 1][j - 1] + sub);
        if (i > 1 && j > 1 && a[i - 1] === b[j - 2] && a[i - 2] === b[j - 1]) v = Math.min(v, d[i - 2][j - 2] + 0.5);
        d[i][j] = v;
        if (v < rowMin) rowMin = v;
      }
      if (rowMin > limit) return limit + 1;
    }
    // People rarely get the first letter wrong, so changing it costs extra.
    const first = a[0] !== b[0] && !CHEAP.has(a[0] + b[0]) ? 0.5 : 0;
    return d[n][m] + first;
  }
  function makeDictionary(tiers) {
    const tierOf = new Map();
    tiers.forEach((list, t) => (Array.isArray(list) ? list : list.split(' ')).forEach((w) => { if (w && !tierOf.has(w)) tierOf.set(w, t); }));
    const byLen = new Map();
    for (const w of tierOf.keys()) { if (!byLen.has(w.length)) byLen.set(w.length, []); byLen.get(w.length).push(w); }
    return { tierOf, byLen, size: tierOf.size };
  }
  /** The dictionary words closest to a misspelled one, cheapest slip first. */
  function closeWords(p, dict, max) {
    const limit = p.length <= 4 ? 1 : 2;
    const found = [];
    for (let L = p.length - limit; L <= p.length + limit; L++) {
      for (const w of dict.byLen.get(L) || []) {
        const cost = distance(p, w, limit);
        if (cost <= limit) found.push({ word: w, cost, t: dict.tierOf.get(w) });
      }
    }
    found.sort((a, b) => a.cost - b.cost || a.t - b.t || a.word.localeCompare(b.word));
    return found.slice(0, max).map(({ word, cost }) => ({ word, cost }));
  }

  // ---------------------------------------------------------------- typos in a message
  // chat spellings that are style, not mistakes
  const NOT_TYPOS = set(`im ive ill dont didnt doesnt cant wont isnt arent wasnt werent havent hasnt couldnt wouldnt shouldnt
    youre theyre thats whats hes shes lets aint gimme lemme dunno okey okie wat dat tht wit wif hav gud nite tmr tmrw tomo abt juz oso`);
  /**
   * Misspelled words that might hide a word some card replaces ("hangry" may be "hungry").
   * This only shortlists: the language model picks which spelling fits the sentence.
   * opts.known(word): extra "this is a real word" check. opts.typing: cursor of a word still being typed.
   */
  function findTypos(text, cards, dict, opts) {
    opts = opts || {};
    text = norm(text || '');
    const targets = new Set(), cues = new Set();
    const toks = tokenize(text);
    const present = new Set(toks.map((t) => t.w));
    for (const c of cards) {
      for (const t of c.triggers) for (const w of t.toks) if (w.length > 2 && !INTENSIFIERS.has(w)) targets.add(w);
      // a topic word matters too ("meetnig" hides "short" → brief), if this card has a word to replace here
      if (c.triggers.some((t) => t.toks.every((w) => present.has(w)))) for (const w of c.cues) cues.add(w);
    }
    const out = [];
    for (const t of toks) {
      const w = t.w;
      if (w.length < 4 || w.includes("'") || /(.)\1\1/.test(w) || NOT_TYPOS.has(w) || CASUAL.has(w)) continue; // short words and "sooo" are left alone
      if (dict.tierOf.has(w) || (opts.known && opts.known(w))) continue;
      if (/in$/.test(w) && dict.tierOf.has(w + 'g')) continue; // "guessin" is "guessing" said casually
      if (opts.typing === t.end && t.end === text.length) continue;
      if (/^[A-Z]/.test(t.raw) && !/(^|[.!?\n])\s*$/.test(text.slice(0, t.start))) continue; // probably a name
      const candidates = closeWords(w, dict, 6);
      if (candidates.some((c) => targets.has(c.word) || cues.has(stem(c.word)))) out.push({ start: t.start, end: t.end, typed: t.raw, candidates });
    }
    return out;
  }
  /** The message with one typo corrected, keeping a capital letter. */
  const fixTypo = (text, typo, word) => norm(text).slice(0, typo.start) + (/^[A-Z]/.test(typo.typed) ? capitalize(word) : word) + norm(text).slice(typo.end);

  /**
   * Is the model sure enough of a spelling to show it? value = sentence fit minus 2 per slip.
   * A very likely slip (two letters swapped, a vowel or doubled letter) may score lower: in an open
   * sentence ("The ___ was short") even the right word has a low score. Cut-offs measured, see README.
   */
  const sureSpelling = (pick) => !!pick && (pick.value >= -8 || (pick.cost <= 0.5 && pick.value >= -12));

  /**
   * What correcting one typo would give: swaps on the corrected word itself, and swaps elsewhere
   * that the typo was hiding. Each is in the positions of the corrected text; `elsewhere` marks the second kind.
   */
  function typoUses(text, typo, word, cards, opts) {
    const fixed = fixTypo(text, typo, word);
    const shift = word.length - (typo.end - typo.start);
    const scanAll = (t) => scan(t, cards, Object.assign({}, opts, { all: true }));
    const already = new Set(scanAll(text).map((h) => h.key + '@' + (h.start > typo.start ? h.start + shift : h.start)));
    const uses = [];
    for (const h of scanAll(fixed)) {
      const onWord = h.start < typo.start + word.length && h.end > typo.start;
      if (onWord || !already.has(h.key + '@' + h.start)) uses.push(Object.assign(h, { elsewhere: !onWord }));
    }
    return { fixed, uses };
  }

  /** check('exaust', dict) → { ok:false, suggestions:['exhaust', …] }. Works on phrases word by word. */
  function checkSpelling(input, dict, max) {
    max = max || 3;
    const raw = norm(input).toLowerCase().trim().replace(/\s+/g, ' ');
    if (!raw) return { ok: false, input: raw, suggestions: [] };
    const parts = raw.split(' ');
    const fixes = parts.map((p) => {
      if (!dict || dict.tierOf.has(p) || !/^[a-z]+$/.test(p)) return { word: p, ok: true, options: [p] };
      return { word: p, ok: false, options: closeWords(p, dict, max).map((f) => f.word) };
    });
    const ok = fixes.every((f) => f.ok);
    const suggestions = [];
    if (!ok) {
      const firstBad = fixes.findIndex((f) => !f.ok);
      for (const o of fixes[firstBad].options) {
        suggestions.push(fixes.map((f, i) => (i === firstBad ? o : f.ok ? f.word : f.options[0] || f.word)).join(' '));
      }
    }
    return { ok, input: raw, suggestions };
  }

  return { VERSION, CONFIG, analyze, scan, findTypos, fixTypo, typoUses, sureSpelling, pick, keyOf, apply, explain, compile, inflect, parseRule, detectTone, tokenize, checkSpelling, makeDictionary, FORM_NAMES };
});
