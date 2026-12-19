// SPDX-License-Identifier: GPL-3.0-or-later
// Android adapter for the pinned Clickling 1.1.0 sources. Never edit the submodule.
const fs = require('node:fs');
const { execFileSync } = require('node:child_process');
const root = 'upstream/clickling';
const upstream = 'b5808dbd7b0a6a47f95baea1dc8aaa6a146d7e95';
if (!fs.existsSync(root + '/crates/app/src/pet.rs')) {
  throw Error('Run git submodule update --init --recursive first.');
}
const rev = execFileSync('git', ['-C', root, 'rev-parse', 'HEAD'], {encoding:'utf8'}).trim();
if (rev !== upstream) throw Error('Upstream changed. Review the adapter line ranges before updating.');
fs.mkdirSync('generated', { recursive: true });
const read = f => fs.readFileSync(root + '/crates/app/src/' + f + '.rs', 'utf8');
const out = (f, s) => fs.writeFileSync('generated/' + f + '.rs', s);
const pet = read('pet').split('\n');
const get = (a,b) => pet.slice(a-1,b).join('\n') + '\n';

// Use the upstream installer with the bundled artwork at its original path.
const defaults = read('defaults').split('\n');
out('defaults', [...defaults.slice(0,4), ...defaults.slice(5,17), ...defaults.slice(57,77)]
  .join('\n').replaceAll('../assets/', '../upstream/clickling/crates/app/assets/')
  .replace('fn install(', 'pub fn install('));

// Android supplies an ES 3.0 context instead of an egui paint callback.
out('gfx',read('gfx').split('/// Shared slot')[0].replace('let ver = egui_glow::ShaderVersion::get(gl);','').replaceAll('ver.is_new_shader_interface()','true').replaceAll('ver.is_embedded()','true').replaceAll('ver.version_declaration()','"#version 300 es"'));
out('rigview',read('rigview').replace('use egui::Pos2;','use crate::Pos2;'));
out('dolls',read('dolls').replace('egui::Color32','crate::Color32'));

// Keep the motion and drawing methods. Desktop window, menu and audio hooks
// have no equivalent in the Android player. Touch events enter via events.inc.
const methods = [
  get(1,5), get(9,9), "use crate::particles::{Rect, pos2, vec2};", get(8,8), get(10,10),
  'use crate::lines; use crate::{app,bubble,Pos2,Color32};',
  get(12,12), get(14,14), get(17,17), get(22,37), get(145,206), get(320,355),
  fs.readFileSync('native/state.inc','utf8'), 'impl Pet {',
  get(498,646), get(736,747),             // transitions, pose frames, parameters
  get(881,959), get(999,1059),           // head transform, breathing, press
  get(1300,1389), get(1390,1498)
    .replace(/let other = self.bubble.*;/,'let other = now < self.bubble_until && self.last_source != "patLines";')
    .replace('self.say("patLines", now, audio);','self.say("patLines", now);'), '}', get(1538,1564), get(1510,1523), get(2034,2046).replace('&egui::Context','&Textures'),        // lift, swing, petting
  get(2209,2282), get(2355,2601),   // layer order and OpenGL draw list
  fs.readFileSync('native/events.inc','utf8')
    .replaceAll('CANCEL_PRESS',get(1749,1759))
    .replace('DRAG_SPEED',get(1775,1778)),
  get(1817,1824), get(1835,1871), get(1872,1879).replace('!lines::pool(&self.ch, "idleLines").is_empty()', 'self.has_idle')
    .replace('self.bubble.is_none()', 'now >= self.bubble_until'),
  'self.say("idleLines", now);', get(1885,1889),
  get(1904,1917).replace('spawn_particle(&ctx','spawn_particle(tx'), get(1918,1923), get(1944,1949),
  ' self.trans_tick(now); self.pose_tick(now); let mut list=self.build_list(now,ms,tx);',
  get(2303,2312),
  ' self.fx.paint(tx, &mut list, &env); list } }',
  '#[cfg(feature="verify")] impl Pet {pub fn particles_active(&self)->bool{self.fx.active()} pub fn state_for_test(&self,t:f64)->String{format!("{} held={} petting={}",self.head_slot(t),self.held,self.pat.active)}}'
].join('\n');
out('pet', methods
  .replaceAll('egui::Color32','Color32')
  .replaceAll('self.drag.as_ref().is_some_and(|d| d.moved)','self.dragging')
  .replaceAll('self.drag.is_some()','self.dragging')
  .replaceAll('self.menu.open','false')
  .replaceAll(', ctx: &egui::Context, audio: &mut Audio','')
  .replaceAll(', audio: &mut Audio','')
  .replaceAll('now, ms, audio','now, ms')
  .replace(/^.*(self.sound_down\(audio|crate::react::quiet).*$/gm,'')
  .replace(/        if let Some\(eyes\) = &self.eyes \{[^]*?\n        \}/,'')
  .replace(/                if tok == "head" && let Some\(eyes\)[^]*?\n                \}/,''));

// Retain Clickling's shapes, rasterizer, color selection and keyframe motion.
// Replace desktop texture ownership and egui mesh submission with GLES quads.
out('fx', read('fx')
  .replace(/^use egui::.*$/m, 'use crate::{Color32, Pos2, particles::*, gfx::{Affine, DrawList, Mode, Textures}};')
  .replaceAll('&egui::Context', '&Textures')
  .replace('&egui::Painter', '&mut DrawList')
  .replace(/let ci = egui::ColorImage.*\n.*ctx.load_texture.*;/,
           'let tex = Sprite::upload(ctx, img::to_pixels(im));')
  .replace('round().max(8.0) as u32', 'round().clamp(8.0, 512.0) as u32')
  .replace(/let c = p.center[^]*?painter.add\(Shape::mesh\(m\)\);/,
    `let transform = Affine::scale(env.ppp, env.ppp)
                .then_apply(&Affine::translate(p.center.x + dx, p.center.y + dy))
                .then_apply(&Affine::rotate(rot.to_radians()));
            painter.quad(p.tex.0, Mode::Image, [-half, -half, half*2., half*2.],
                         [0., 0., 1., 1.], &transform, [op.clamp(0., 1.); 4], None);`))
