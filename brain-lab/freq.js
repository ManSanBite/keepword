// How common each word is (from wordfreq): the same list the app ships.
const fs = require('fs');
const path = require('path');
module.exports = Object.fromEntries(fs.readFileSync(path.join(__dirname, '../learning/src/main/assets/brain/freq.tsv'), 'utf8')
  .split('\n').filter((l) => l.includes('\t')).map((l) => [l.split('\t')[0], +l.split('\t')[1]]));
