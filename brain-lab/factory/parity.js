// What the lab's JavaScript does on many messages, so the phone's Kotlin can be checked against it:
//   node factory/parity.js <out.json>
const fs = require('fs');
const E = require('../engine.js');
const lib = require('../library/library.json').cards;
const cards = lib.map(E.compile);
const tiers = require('../words.json').tiers;
const freq = require('../freq.js');
const dict = E.makeDictionary(tiers);

const messages = lib.flatMap((c) => (c.tests || []).map((t) => t.text.replace('|', '')));
for (const l of fs.readFileSync(__dirname + '/eval-messages.txt', 'utf8').split('\n')) if (l && !l.startsWith('#')) messages.push(l.split('=>')[0].trim());
messages.push('Happy birthday, I hope you have a happy day', "I'm not tired, I am very tired!", 'Dear Sir, I want to get the report. He said no to the offer.',
  'my dog keeps barking non stop', 'that kinda worries me. please hand it in', 'i miss you so bad 😂 lol', 'She had to beg for more time\nThen she was so happy',
  'I was so hungry that I ate two meals', 'so tired i cant even', 'She was so alone that she cried', 'we are so happy that you came');

const scans = [...new Set(messages)].map((m) => ({
  m,
  found: E.scan(m, cards, { all: true }).map((s) => [s.id, s.start, s.end, s.insert, s.score]),
}));

const typoMessages = ['im so hangry since yesterday.', 'The meetnig was short and useful.', 'i am realy tierd today', 'Can you help me finsh the reprot?',
  'She was very happpy with the resluts', 'i dont wanna go lah, u wif me?', 'Sooo boooring', 'I met Sarah and Jonh yesterday', 'the wether is verry bad'];
const typos = typoMessages.map((m) => ({
  m,
  found: E.findTypos(m, cards, dict, { known: (w) => w in freq }).map((t) => [t.start, t.typed, t.candidates.map((c) => c.word + ':' + c.cost).join(' ')]),
}));
fs.writeFileSync(process.argv[2], JSON.stringify({ scans, typos }));
console.log(`${scans.length} messages, ${scans.reduce((n, s) => n + s.found.length, 0)} swaps, ${typos.reduce((n, t) => n + t.found.length, 0)} typos`);
