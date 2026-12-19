// SPDX-License-Identifier: GPL-3.0-or-later
use crate::{Color32, Pos2, gfx::{Pixels, TexId, Textures}};
use std::rc::Rc;

// Keep cached sprites alive until their last in-flight particle expires.
pub struct Sprite(pub TexId, Textures);
pub type TextureHandle = Rc<Sprite>;
impl Sprite {
    pub fn upload(tx: &Textures, pixels: Pixels) -> TextureHandle {
        Rc::new(Sprite(tx.add(pixels, true), tx.clone()))
    }
}
impl Drop for Sprite {
    fn drop(&mut self) { self.1.free(self.0); }
}

#[derive(Clone, Copy)]
pub struct Rect { pub min: Pos2, size: Pos2 }
impl Rect {
    pub fn from_min_size(min: Pos2, size: Pos2) -> Self { Self { min, size } }
    pub fn width(self) -> f32 { self.size.x }
    pub fn height(self) -> f32 { self.size.y }
    pub fn center(self) -> Pos2 {
        pos2(self.min.x + self.size.x * 0.5, self.min.y + self.size.y * 0.5)
    }
}
pub fn pos2(x: f32, y: f32) -> Pos2 { Pos2 { x, y } }
pub use pos2 as vec2;

impl Color32 {
    pub const WHITE: Self = Self([255; 3]);
    pub fn from_rgb(r: u8, g: u8, b: u8) -> Self { Self([r, g, b]) }
    pub fn a(self) -> u8 { 255 }
    pub fn to_array(self) -> [u8; 4] { [self.r(), self.g(), self.b(), self.a()] }
}
