// SPDX-License-Identifier: GPL-3.0-or-later
#![allow(dead_code,unused_imports,unused_variables,unused_assignments)]
#[cfg(feature="verify")] include!("../tests/verify.rs");
#[path="../upstream/clickling/crates/app/src/anim.rs"] mod anim;
#[path="../upstream/clickling/crates/app/src/assets.rs"] mod assets;
#[path="../upstream/clickling/crates/app/src/img.rs"] mod img;
#[path="../upstream/clickling/crates/app/src/lines.rs"] mod lines;
#[path="../generated/dolls.rs"] mod dolls;
#[path="../generated/rigview.rs"] mod rigview;
#[path="../generated/gfx.rs"] mod gfx;
#[path="../generated/pet.rs"] mod pet;
#[derive(Clone,Copy)]pub struct Pos2{x:f32,y:f32}
impl std::ops::Sub for Pos2{type Output=Self;fn sub(self,b:Self)->Self{Self{x:self.x-b.x,y:self.y-b.y}}}
impl Pos2{fn length(self)->f32{self.x.hypot(self.y)}}
mod particles;
#[path="../generated/fx.rs"] mod fx;
#[derive(Clone, Copy)]
struct Color32([u8;3]);
impl Color32{const BLACK:Self=Self([0;3]);fn r(&self)->u8{self.0[0]} fn g(&self)->u8{self.0[1]} fn b(&self)->u8{self.0[2]}}
mod bubble{use super::Color32;pub fn color(s:&str)->Option<Color32>{let h=s.strip_prefix('#')?;let p=|i:usize|u8::from_str_radix(h.get(i..i+2)?,16).ok();Some(Color32([p(0)?,p(2)?,p(4)?]))}}
mod app{pub fn reduce_motion()->bool{false}pub fn lite()->bool{false}}
#[path="../generated/defaults.rs"] mod defaults;
mod library;
mod diagnostics;
mod music;
use clickling_core::{store::Store,bundle,js::Obj};
use std::{sync::{Mutex,Arc},cell::RefCell,ffi::{c_void,c_char,CStr},path::Path,collections::HashMap,time::Instant};
use glow::HasContext;
use serde_json::json;
struct Source {ch:Obj,decoded:HashMap<String,img::Decoded>}
static SOURCE:Mutex<Option<Arc<Source>>>=Mutex::new(None);
struct Scene{gl:glow::Context,renderer:gfx::Renderer,tex:gfx::Textures,pet:pet::Pet,t:Instant}
thread_local!{static SCENE:RefCell<Option<Scene>>=const{RefCell::new(None)};}
unsafe extern "C" {
 fn deliver(ctx:*mut c_void,idx:i32,bytes:*const u8,len:i32);
 fn glproc(name:*const c_char)->*const c_void;
}
#[unsafe(no_mangle)]
pub unsafe extern "C" fn load_pet(ctx:*mut c_void,path:*const c_char,choice:i32)->i32 {
 diagnostics::clear();
 let Ok(path)=unsafe{CStr::from_ptr(path)}.to_str() else{return -1};
 let (source,info) = match library::load(Path::new(path), choice) {
    Ok(value) => value,
    Err(code) => return code,
 };
 *SOURCE.lock().unwrap()=Some(Arc::new(source));
 unsafe{deliver(ctx,-1,info.as_ptr(),info.len() as i32)};1
}
#[unsafe(no_mangle)]
pub extern "C" fn scene_init(px:i32,enabled:u32)->i32{
 diagnostics::clear();
 let Some(src)=SOURCE.lock().unwrap().clone()else{return diagnostics::fail(-1,"No character loaded")};
 let c=library::visible(&src,enabled);
 let gl=unsafe{glow::Context::from_loader_function_cstr(|n|glproc(n.as_ptr()))};
 let tx=gfx::Textures::default();
 let renderer=match unsafe{gfx::Renderer::new(&gl,tx.clone())}{Ok(r)=>r,Err(e)=>{return diagnostics::fail(-2,e)}};
 let mut p=pet::Pet::init(c,&src.decoded,&tx,px as f32/220.);
 p.transition("appear",0.);
 SCENE.with(|slot|*slot.borrow_mut()=Some(Scene{gl,renderer,tex:tx,pet:p,t:Instant::now()}));0
}
#[unsafe(no_mangle)]
pub extern "C" fn scene_draw(px:i32,dx:i32,dy:i32)->i32{
 SCENE.with(|slot|{if let Some(sc)=slot.borrow_mut().as_mut(){
    let mut list=sc.pet.tick(sc.t.elapsed().as_secs_f64(),&sc.tex);
    if dx!=0||dy!=0 {for v in &mut list.verts {v.pos[0]+=dx as f32;v.pos[1]+=dy as f32;}}
    unsafe{sc.gl.clear_color(0.,0.,0.,0.);sc.gl.clear(glow::COLOR_BUFFER_BIT);sc.renderer.paint(&sc.gl,[px as u32;2],&list);}
    return sc.pet.has_line() as i32;
 } 0 })
}
#[unsafe(no_mangle)]
pub unsafe extern "C" fn scene_event(ctx:*mut c_void,code:i32,x:f32,y:f32){
 SCENE.with(|slot|{if let Some(sc)=slot.borrow_mut().as_mut(){
   if let Some(t)=sc.pet.event(code,x,y,sc.t.elapsed().as_secs_f64()){
     let txt=lines::split_seq(&t).join("\n");
     unsafe{deliver(ctx,-2,txt.as_ptr(),txt.len() as i32)};
   }
 }})
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn remove_pet(path: *const c_char, id: *const u8, len: usize) -> i32 {
    diagnostics::clear();
    let Ok(path) = unsafe { CStr::from_ptr(path) }.to_str() else { return -1 };
    let bytes = unsafe { std::slice::from_raw_parts(id, len) };
    let Ok(id) = std::str::from_utf8(bytes) else { return -1 };
    match library::remove(Path::new(path), id) {
        Ok(()) => 1,
        Err(code) => code,
    }
}

#[unsafe(no_mangle)]
pub extern "C" fn scene_beat(strength: f32, interval: f32, amplitude: f32) {
    SCENE.with(|slot| {
        if let Some(sc) = slot.borrow_mut().as_mut() {
            let now = sc.t.elapsed().as_secs_f64();
            sc.pet.beat(amplitude, strength, interval, now, now * 1000.0);
        }
    });
}
