#[derive(Default)]struct PetCfg{size:f32,flip:bool}
#[derive(Default)]pub struct Pet{
 fx:crate::fx::Fx,pet_imgs:[Option<crate::particles::TextureHandle>;3],
 ch:Obj,assets:Option<CharAssets>,rig:RigView,dolls:Dolls,cfg:PetCfg,geo:Geometry,ppp:f32,off:[f32;2],shiver_head:[f32;3],shiver_body:[f32;3],shiver_next:f64,
 drive:crate::groove::Drive, shape:crate::groove::Shape,
 last_beat:f64,beat_n:u32,nod_sign:f32,react_release:Option<f64>,
 swing:Swing,pat:Pat,nod:Option<Track<2>>,pose:Tween,lift_fade:Tween,held:bool,held_face_until:f64,
 down:bool,pressed_vis:bool,press_at:f64,release_at:Option<f64>,blink_until:f64,blink2_at:Option<f64>,next_blink:f64,resting:bool,dragging:bool,
 trans:Option<Playing>,pose_play:[Option<PoseFrames>;2],pose_cur:[&'static str;2],shape_dirty:bool,float_tex:Option<TexId>,
 idle_next:f64,has_idle:bool,bubble_until:f64,last_source:&'static str,pending:Option<String>,
 picker:lines::Picker,prev:[f32;2],drag_t:f64,
}
impl Default for Geometry{fn default()->Self{Self{size:200.,side:10.,bz:20.,below:0.,w:220.,h:220.}}}
