// The page: two languages, the little phone that types by itself, and the demo that runs the app's own model.
(() => {
  'use strict';
  const $ = (id) => document.getElementById(id);
  const E = window.KeepwordEngine;

  // ---------------------------------------------------------------- two languages (English is in the HTML)
  const AR = {
    heroTitle: 'كلماتك الجديدة تعود إليك في اللحظة التي تحتاجها',
    heroSub: 'احفظ كلمة إنجليزية مرة واحدة. لاحقًا، وأنت تدردش، يعرضها عليك Keepword حين تناسب ويخبرك لماذا. صُمّم أولًا للمتحدثين بالعربية.',
    download: 'حمّله لأندرويد', tryIt: 'جرّبه هنا', facts: 'مجاني · بلا إذن إنترنت · أندرويد 7 فأحدث',
    tryTitle: 'جرّب بنفسك', trySub: 'هنا يعمل النموذج نفسه الذي في تطبيق الهاتف، داخل متصفحك. لا يُرسل أي شيء تكتبه.',
    savedLabel: 'كلماتك المحفوظة', add: 'أضف', addPh: 'أضف كلمة أخرى', msgPh: 'اكتب رسالة بالإنجليزية', samples: 'جرّب جملة',
    start: 'ابدأ التجربة (نحو 15 ميغابايت)',
    howTitle: 'كيف يعمل',
    step1: 'احفظ كلمة', step1Text: 'اضغط «+ الكلمة» أثناء الكتابة، أو اختر من مجموعات مثل المشاعر أو الإيميلات الرسمية.',
    step2: 'تعود إليك', step2Text: 'حين تناسب كلمتك تظهر بالذهبي في شريط الاقتراحات. اضغطها لتستخدمها، وتسكت حين تكون خطأ.',
    step3: 'تعرف السبب', step3Text: 'سطر قصير يشرح الفرق، بالعربية أو الإنجليزية.',
    insideTitle: 'ماذا فيه',
    f1: '668 كلمة مع العربية', f1t: 'معانٍ وشروح بالعربية، ومجموعات حسب الموضوع، وبحث بأي من اللغتين.',
    f2: 'يلتقط خطأً يخفي كلمة', f2t: '«hangry» تصبح «hungry»، ثم كلمتك «starving». لا يتغير شيء دون ضغطة.',
    f3: 'تقدّمك', f3t: 'كم مرة تستخدم كلماتك، تُحسب على هاتفك. شارك الأرقام فقط إن أردت.',
    f4: 'لوحة مفاتيح كاملة', f4t: 'العربية والإنجليزية، والكتابة بالتمرير وبالصوت، والحافظة، والإيموجي، وألوانك وارتفاع اللوحة.',
    f5: 'احفظ من أي تطبيق', f5t: 'حدّد كلمة في أي مكان واختر «احفظ في Keepword».',
    f6: 'لا يزعجك أبدًا', f6t: 'لا نوافذ منبثقة ولا إشعارات. أوقفه مؤقتًا، أو اطلب اقتراحات أقل.',
    installTitle: 'ثبّته على هاتف أندرويد',
    i1: 'اضغط «حمّله لأندرويد» وافتح الملف.',
    i2: 'إن سألك الهاتف، فاسمح بالتثبيت من المتصفح ثم اضغط «تثبيت».',
    i3: 'افتح Keepword واتبع الخطوات الثلاث. يحذّرك أندرويد من أي لوحة مفاتيح جديدة، وهذه لا يمكنها استخدام الإنترنت.',
    i4: 'اكتب “I am so tired today” في أي محادثة وانظر إلى الاقتراح الذهبي.',
    privacyTitle: 'رسائلك لا تغادر هاتفك أبدًا',
    privacyText: 'لا تملك لوحة المفاتيح إذن الإنترنت، فلا تستطيع إرسال شيء. كلماتك المحفوظة وأرقامك تبقى على الهاتف. ميزتان تختار استخدامهما تعملان عبر تطبيقات أخرى: الكتابة بالصوت تستخدم إدخال Google الصوتي الذي يرسل كلامك إلى Google، و«انطق الكلمة» تستخدم محرك النطق في هاتفك.',
    source: 'الشيفرة المصدرية على GitHub', credits: 'برنامج حر (GPL-3.0) مبني على HeliBoard. الكلمات والنموذج تعمل دون إنترنت.',
  };
  const SAY = {
    en: {
      empty: 'Suggestions appear here.', quiet: 'Quiet: none of your words fits better here.', thinking: 'Thinking…',
      loading: 'Loading the model: {n} of {t}', ready: 'Ready. It runs in your browser; nothing is sent.',
      failed: 'The demo could not load in this browser.', unknown: '“{w}” is not in the built-in library yet.', added: 'Saved “{w}”.',
      skip: 'Skip', why: '“Exhausted” is much stronger than “tired”: you have no energy left.', mb: '{n}\u00a0MB',
    },
    ar: {
      empty: 'تظهر الاقتراحات هنا.', quiet: 'صامت: لا كلمة من كلماتك أنسب هنا.', thinking: 'يفكّر…',
      loading: 'تحميل النموذج: {n} من {t}', ready: 'جاهز. يعمل في متصفحك ولا يُرسل شيئًا.',
      failed: 'تعذّر تحميل التجربة في هذا المتصفح.', unknown: '«{w}» ليست في المكتبة المدمجة بعد.', added: 'حُفظت «{w}».',
      skip: 'تخطَّ', why: '«exhausted» أقوى بكثير من «tired»: لم تبقَ لديك أي طاقة.', mb: '{n}\u00a0ميغابايت',
    },
  };
  const say = (key, values = {}) => SAY[lang][key].replace(/\{(\w+)\}/g, (_, k) => values[k]);

  const texts = [...document.querySelectorAll('[data-t]')].map((el) => ({ el, en: el.textContent }));
  const holders = [...document.querySelectorAll('[data-ph]')].map((el) => ({ el, en: el.placeholder }));
  const stored = (key, value) => {
    try {
      if (value === undefined) return JSON.parse(localStorage.getItem(key));
      localStorage.setItem(key, JSON.stringify(value));
    } catch (e) { /* private mode: nothing is remembered */ }
    return null;
  };
  let lang = 'en';

  function setLang(next) {
    lang = next;
    document.documentElement.lang = lang;
    document.documentElement.dir = lang === 'ar' ? 'rtl' : 'ltr';
    for (const t of texts) t.el.textContent = lang === 'ar' ? AR[t.el.dataset.t] : t.en;
    for (const h of holders) { h.el.placeholder = lang === 'ar' ? AR[h.el.dataset.ph] : h.en; h.el.setAttribute('aria-label', h.el.placeholder); }
    const button = $('lang');
    button.textContent = lang === 'ar' ? 'English' : 'العربية';
    button.lang = lang === 'ar' ? 'en' : 'ar';
    $('heroWhy').textContent = say('why');
    $('heroWhy').dir = lang === 'ar' ? 'rtl' : 'ltr';
    showSize();
    renderStatus();
    render(shown);
    renderExplain();
  }
  $('lang').addEventListener('click', () => { const next = lang === 'ar' ? 'en' : 'ar'; stored('kw-lang', next); setLang(next); });

  // ---------------------------------------------------------------- the download's size, once it is published
  let apkBytes = 0;
  const showSize = () => { $('size').textContent = apkBytes ? ' · ' + say('mb', { n: Math.round(apkBytes / 1e6) }) : ''; };
  fetch('keepword.apk', { method: 'HEAD' }).then((r) => { if (r.ok) { apkBytes = +r.headers.get('content-length') || 0; showSize(); } }).catch(() => {});

  // ---------------------------------------------------------------- the phone at the top
  const keyRows = ['qwertyuiop', 'asdfghjkl', 'zxcvbnm', ' '];
  $('heroKeys').append(...keyRows.map((row) => {
    const line = document.createElement('div');
    line.append(...[...row].map((k) => Object.assign(document.createElement('span'), { textContent: k === ' ' ? '' : k, className: k === ' ' ? 'wide' : '' })));
    return line;
  }));
  const keys = new Map(keyRows.join('').split('').map((k, i) => [k, $('heroKeys').querySelectorAll('span')[i]]));
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const flash = (ch) => { const key = keys.get(ch.toLowerCase()); if (!key) return; key.classList.add('hit'); setTimeout(() => key.classList.remove('hit'), 110); };
  async function hero() {
    if (matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    const text = $('heroText'), chip = $('heroChip'), why = $('heroWhy'), sentence = 'I am so tired today';
    await sleep(2500);
    for (;;) {
      text.textContent = '';
      chip.classList.add('off');
      why.classList.add('off');
      await sleep(700);
      for (const ch of sentence) { text.textContent += ch; flash(ch); await sleep(85); }
      await sleep(500);
      chip.classList.remove('off');
      await sleep(1500);
      chip.classList.add('tap');
      await sleep(220);
      chip.classList.remove('tap');
      chip.classList.add('off');
      text.replaceChildren('I am ', Object.assign(document.createElement('span'), { className: 'new', textContent: 'exhausted' }), ' today');
      why.classList.remove('off');
      await sleep(4000);
    }
  }

  // ---------------------------------------------------------------- the demo
  const msg = $('msg'), bar = $('bar');
  const START = ['exhausted', 'starving', 'brief', 'delighted', 'grateful', 'postpone', 'anxious', 'thrilled'];
  const saved = new Set(stored('kw-words') || ['exhausted', 'starving', 'brief', 'delighted', 'grateful']);
  const skip = new Set();
  let library = null, byForm = null, compiled = [], dict = null, freq = null;
  let worker = null, ready = false, failed = false, progress = null, bars = null, shown = null, explained = null;

  function renderWords() {
    const all = [...new Set([...START, ...saved])];
    $('words').replaceChildren(...all.map((w) => {
      const b = Object.assign(document.createElement('button'), { type: 'button', textContent: w, lang: 'en' });
      b.setAttribute('aria-pressed', saved.has(w));
      b.addEventListener('click', () => {
        if (saved.has(w)) saved.delete(w); else saved.add(w);
        stored('kw-words', [...saved]);
        b.setAttribute('aria-pressed', saved.has(w));
        compile();
        check();
      });
      return b;
    }));
  }

  const compile = () => {
    if (!byForm) return;
    compiled = [...new Set([...saved].map((w) => byForm.get(w)).filter(Boolean))].map((c) => E.compile(c));
  };

  function renderStatus() {
    const status = $('status');
    if (!worker) return; // the start button is there
    status.textContent = failed ? say('failed') : ready ? say('ready') : say('loading', progress || { n: 0, t: 5 });
  }

  async function start() {
    if (worker) return;
    try {
      worker = new Worker('demo-worker.js', { type: 'module' });
    } catch (e) { failed = true; worker = {}; renderStatus(); return; }
    renderStatus();
    worker.onerror = () => { failed = true; renderStatus(); };
    worker.onmessage = ({ data }) => {
      if (data.progress != null) { progress = { n: data.progress, t: data.total }; renderStatus(); } else if (data.ready) {
        bars = data;
        whenReady();
      } else if (data.id != null) { pending.get(data.id)?.(data); pending.delete(data.id); } else if (data.error) { failed = true; renderStatus(); }
    };
    const load = (url) => fetch(url).then((r) => { if (!r.ok) throw new Error(url); return r; });
    data = Promise.all([
      load('brain/library.json').then((r) => r.json()), load('brain/spelling.txt').then((r) => r.text()), load('brain/freq.tsv').then((r) => r.text()),
    ]);
    data.catch(() => { failed = true; renderStatus(); });
  }
  let data = null;

  async function whenReady() {
    const [json, spelling, frequencies] = await data;
    library = json.cards;
    byForm = new Map(library.map((c) => [c.word.toLowerCase(), c]));
    for (const c of library) for (const f of Object.values(E.inflect(c.word, c.pos, c.forms))) if (!byForm.has(String(f).toLowerCase())) byForm.set(String(f).toLowerCase(), c);
    dict = E.makeDictionary(spelling.trim().split('\n').map((l) => l.split(' ')));
    freq = new Set(frequencies.split('\n').filter(Boolean).map((l) => l.split('\t')[0]));
    $('library').replaceChildren(...library.map((c) => Object.assign(document.createElement('option'), { value: c.word })));
    ready = true;
    renderStatus();
    compile();
    check();
  }

  // the worker answers one question at a time; answers are remembered while typing goes on
  const pending = new Map(), memo = new Map();
  let nextId = 0;
  const ask = (question) => new Promise((resolve) => { const id = ++nextId; pending.set(id, resolve); worker.postMessage({ ...question, id }); });
  async function score(text, h) {
    const key = [text, h.start, h.end, h.insert].join('\u0001');
    if (!memo.has(key)) memo.set(key, ask({ text, start: h.start, end: h.end, insert: h.insert }).then((a) => a.score ?? 0));
    if (memo.size > 600) memo.delete(memo.keys().next().value);
    return memo.get(key);
  }

  let latest = 0;
  async function check() {
    const token = ++latest;
    const text = msg.value;
    if (!text) skip.clear();
    if (!ready || !text.trim()) return render(null);
    const cursor = msg.selectionStart ?? text.length;
    const found = E.scan(text, compiled, { all: true, skip });
    const suspects = E.findTypos(text, compiled, dict, { known: (w) => freq.has(w), typing: cursor })
      .filter((t) => !skip.has('typo:' + t.typed.toLowerCase()));
    if (found.length || suspects.length) bar.replaceChildren(quiet(say('thinking')));
    const passed = [];
    for (const h of found) {
      const p = await score(text, h);
      if (token !== latest) return null;
      if (p >= bars.threshold) passed.push({ ...h, p });
    }
    const swaps = E.pick(passed, (h) => h.p).map((use) => ({ start: use.start, end: use.end, typed: text.slice(use.start, use.end), use, text }));
    const typos = [];
    for (const t of suspects) {
      const { pick } = await ask({ text, start: t.start, end: t.end, candidates: t.candidates });
      if (token !== latest) return null;
      if (!pick || !(pick.value >= bars.typoBar || (pick.cost <= 0.5 && pick.value >= bars.likelyTypoBar))) continue;
      const { fixed, uses } = E.typoUses(text, t, pick.word, compiled, { skip });
      if (!uses.length) continue;
      const good = [];
      for (const u of uses) {
        const p = await score(fixed, u);
        if (token !== latest) return null;
        if (p >= bars.threshold) good.push({ ...u, p });
      }
      good.sort((a, b) => a.elsewhere - b.elsewhere || b.p - a.p);
      if (!good.length && uses.every((u) => u.elsewhere)) continue;
      typos.push({ start: t.start, end: t.end, typed: t.typed, word: fixed.slice(t.start, t.start + pick.word.length), use: good[0] || null, fixed, text });
    }
    return render([...typos, ...swaps].sort((a, b) => a.start - b.start)[0] || null);
  }

  const quiet = (text) => Object.assign(document.createElement('span'), { className: 'quiet', textContent: text, dir: 'auto' });
  const button = (label, className, tap) => {
    const b = Object.assign(document.createElement('button'), { type: 'button', textContent: label, className });
    b.addEventListener('click', tap);
    return b;
  };

  function render(offer) {
    shown = offer;
    if (!offer) return bar.replaceChildren(quiet(say(ready && msg.value.trim() ? 'quiet' : 'empty')));
    const to = offer.word || offer.use.display;
    return bar.replaceChildren(button(`${offer.typed} → ${to}`, 'offer', () => review(offer)));
  }

  function review(offer) {
    const context = Object.assign(document.createElement('span'), { className: 'context' });
    const before = offer.text.slice(0, offer.start).trim().split(' ').slice(-2).join(' ');
    const after = offer.text.slice(offer.end).trim().split(' ').slice(0, 3).join(' ');
    context.append(before ? '…' + before + ' ' : '', Object.assign(document.createElement('mark'), { textContent: offer.typed }), after ? ' ' + after + '…' : '');
    const buttons = [];
    if (offer.word) buttons.push(button('✓ ' + offer.word, 'offer', () => apply(offer, false)));
    if (offer.use) buttons.push(button('✓ ' + offer.use.display, 'offer', () => apply(offer, true)));
    const skipIt = button('✕', 'skip', () => {
      skip.add(offer.word ? 'typo:' + offer.typed.toLowerCase() : E.keyOf(offer.use));
      check();
    });
    skipIt.setAttribute('aria-label', say('skip'));
    bar.replaceChildren(context, ...buttons, skipIt);
  }

  function apply(offer, useWord) {
    if (offer.word) msg.value = useWord && offer.use ? E.apply(offer.fixed, offer.use).text : offer.fixed;
    else msg.value = E.apply(offer.text, offer.use).text;
    explained = useWord && offer.use ? offer.use : null;
    renderExplain();
    check();
  }

  let explainArabic = null;
  function renderExplain() {
    const box = $('explain');
    box.hidden = !explained;
    if (!explained) return;
    const card = byForm.get(explained.word.toLowerCase());
    const arabic = explainArabic ?? lang === 'ar';
    const p = $('explainText');
    p.textContent = arabic ? card.whyForAr?.[explained.trigger] || `«${card.word}» تعني: ${card.ar}` : E.explain(card, explained).why;
    p.dir = arabic ? 'rtl' : 'ltr';
    $('explainLang').textContent = arabic ? 'EN' : 'ع';
  }
  $('explainLang').addEventListener('click', () => { explainArabic = !(explainArabic ?? lang === 'ar'); renderExplain(); });

  let timer = 0;
  msg.addEventListener('input', () => {
    start();
    explained = null;
    renderExplain();
    clearTimeout(timer);
    timer = setTimeout(check, 300);
  });
  $('start').addEventListener('click', () => { start(); msg.focus(); });
  for (const b of document.querySelectorAll('.samples button')) {
    b.addEventListener('click', () => {
      start();
      msg.value = b.dataset.msg;
      explained = null;
      renderExplain();
      msg.setSelectionRange(msg.value.length, msg.value.length);
      check();
    });
  }
  $('addForm').addEventListener('submit', (event) => {
    event.preventDefault();
    const w = $('addWord').value.trim().toLowerCase();
    if (!w) return;
    start();
    if (!byForm) { $('addNote').textContent = say('loading', progress || { n: 0, t: 5 }); return; } // the word stays in the box
    if (!byForm.has(w)) { $('addNote').textContent = say('unknown', { w }); return; }
    saved.add(w);
    stored('kw-words', [...saved]);
    $('addWord').value = '';
    $('addNote').textContent = say('added', { w });
    renderWords();
    compile();
    check();
  });

  // ---------------------------------------------------------------- go
  const asked = new URLSearchParams(location.search).get('lang') || (location.hash === '#ar' ? 'ar' : null);
  renderWords();
  setLang(asked === 'ar' || asked === 'en' ? asked : stored('kw-lang') || ((navigator.language || '').startsWith('ar') ? 'ar' : 'en'));
  hero();
})();
