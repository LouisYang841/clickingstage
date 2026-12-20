// SPDX-License-Identifier: GPL-3.0-or-later
// Optional regeneration only (Node 18+, curl and unzip). Never unpickle a model.
const fs = require('node:fs');
const {execFileSync} = require('node:child_process');
const {createHash} = require('node:crypto');
const rev = '81cedd4beeb7235262db80969a0c9ce9a48a0ed4';
const file = 'build/beatnet/model_1_weights.pt';
fs.mkdirSync('build/beatnet', {recursive:true});
if (!fs.existsSync(file)) execFileSync('curl', ['-fsSL',
  'https://raw.githubusercontent.com/mjhydri/BeatNet/' + rev + '/src/BeatNet/models/model_1_weights.pt',
  '-o', file]);
if (createHash('sha256').update(fs.readFileSync(file)).digest('hex') !==
    '619091bc317ca3e83b45591d46f6de3d5a41588bcb39fe9fe7be30cffa6aca84')
  throw Error('Unexpected checkpoint');
const raw = Buffer.concat([20,2,39300,150,362400,450,3].map((n,i) => {
  const data = execFileSync('unzip', ['-p',file,'archive/data/'+i], {maxBuffer:2<<20});
  if (data.length !== n*4) throw Error('Unexpected tensor storage size');
  return data;
}));
fs.writeFileSync('models/beatnet-1.f32', raw);
