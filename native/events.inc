    fn stack_origin(&self)->(f32,f32){((self.geo.w-self.geo.size)/2.,self.bz())}
    pub fn init(ch:Obj,decoded:&std::collections::HashMap<String,crate::img::Decoded>,tx:&Textures,ppp:f32)->Self{
        let mut p=Self{ch,ppp,nod_sign:1.0,last_beat:-9.0,pose_cur:["head1","body"],..Default::default()};
        p.cfg.size=p.geo.size;
        // Only auto-duration nods use a repeating phase. Authored fixed-length
        // gestures and press poses keep their original timing.
        let motion = p.ch.get("beatMotion").cloned().unwrap_or(Value::Null);
        let style = motion.get("style").and_then(Value::as_str).unwrap_or("nod");
        let duration = motion.get("dur").and_then(Value::as_f64).unwrap_or(0.);
        if duration <= 0. && style != "press" {
            p.shape.keys = p.motion_keys(style, &motion, false, 1.);
            p.shape.alternate = style != "custom" || motion.get("alt").and_then(Value::as_bool).unwrap_or(true);
            p.nod_sign = 1.;
        }
        p.has_idle = !lines::pool(&p.ch,"idleLines").is_empty();
        p.pet_imgs = ["petImg1","petImg2","petImg3"].map(|slot| decoded.get(slot).map(|d| {
            let mut im = d.first().clone();
            crate::img::premultiply(&mut im);
            crate::particles::Sprite::upload(tx,crate::img::to_pixels(im))
        }));
        p.assets=Some(CharAssets::build(tx,decoded,&p.ch,p.params()));
        p.rig.sync(&p.ch,decoded,tx,p.geo.size,p.ppp);p.schedule_blink(0.);p
    }
    fn say(&mut self, key: &'static str, now: f64) {
        if !b(&self.ch,"bubble",true) { return; }
        if let Some(text) = self.picker.pick(&self.ch,key) {
            self.last_source = key;
            self.bubble_until = now + f(&self.ch,"bubbleMs",1500.).clamp(500.,10000.) as f64 / 1000.;
            self.pending = Some(text);
        }
    }
    pub fn has_line(&self) -> bool { self.pending.is_some() }
    pub fn event(&mut self,code:i32,x:f32,y:f32,now:f64)->Option<String>{
        let ms=now*1000.;let cur=[x/self.ppp,y/self.ppp];

        match code {
          1=>{self.react_release=None;self.press(now,ms);self.prev=cur;self.drag_t=now;}
          2=>{self.release(now);self.say("lines",now);}
          3=>{
            if !self.dragging{
                self.dragging=true;
                CANCEL_PRESS
                self.hold_start(now); self.transition("pickup",now);
            }
            let dt=(now-self.drag_t).min(0.1);
            if dt>0.004{
                let inst=(cur[0]-self.prev[0])/(dt as f32).max(0.004);
                let instv=(cur[1]-self.prev[1])/(dt as f32).max(0.004);
                DRAG_SPEED
                self.prev=cur; self.drag_t=now;
            }
          }
          4=>{self.dragging=false;self.hold_end(now);self.transition("drop",now);}
          5=>{if self.down{CANCEL_PRESS}
             self.pat_move(Pos2{x:cur[0],y:cur[1]},now,ms);
          }
          6=>{self.release(now);self.pat_rest(now);}
          _=>{}
        }
        self.pending.take()
    }
    pub fn tick(&mut self,now:f64,tx:&Textures)->DrawList{
       let ms=now*1000.;let mut wake=f64::INFINITY;
       let (clock, signal) = crate::groove::current();
       let busy = self.down || self.dragging || self.pat.active || self.release_at.is_some();
       if self.drive.take_pulse(clock, signal) && !busy {
           self.beat(signal.amplitude, signal.strength, signal.period as f32, now, ms);
       }
       let one_shot = self.nod.as_ref().and_then(|track| track.sample(now)).unwrap_or_default();
       self.drive.advance(clock, signal, &self.shape, one_shot, busy);
