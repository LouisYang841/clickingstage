    fn stack_origin(&self)->(f32,f32){((self.geo.w-self.geo.size)/2.,self.bz())}
    pub fn init(ch:Obj,decoded:&std::collections::HashMap<String,crate::img::Decoded>,tx:&Textures,ppp:f32)->Self{
        let mut p=Self{ch,ppp,pose_cur:["head1","body"],..Default::default()};
        p.cfg.size=p.geo.size;
        p.pet_imgs = ["petImg1","petImg2","petImg3"].map(|slot| decoded.get(slot).map(|d| {
            let mut im = d.first().clone();
            crate::img::premultiply(&mut im);
            crate::particles::Sprite::upload(tx,crate::img::to_pixels(im))
        }));
        p.assets=Some(CharAssets::build(tx,decoded,&p.ch,p.params()));
        p.rig.sync(&p.ch,decoded,tx,p.geo.size,p.ppp);p.schedule_blink(0.);p
    }
    pub fn event(&mut self,code:i32,x:f32,y:f32,now:f64)->Option<String>{
        let ms=now*1000.;let cur=[x/self.ppp,y/self.ppp];
        let mut line="";
        match code {
          1=>{self.press(now,ms);self.prev=cur;self.drag_t=now;}
          2=>{self.release(now);line="lines";}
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
             let started=self.pat.active;
             self.pat_move(Pos2{x:cur[0],y:cur[1]},now,ms);
             if !started&&self.pat.active {line="patLines";}
          }
          6=>{self.release(now);self.pat_rest(now);}
          _=>{}
        }
        if line!=""&&b(&self.ch,"bubble",true){return self.picker.pick(&self.ch,line)}None
    }
    pub fn tick(&mut self,now:f64,tx:&Textures)->DrawList{
       let ms=now*1000.;let mut wake=f64::INFINITY;
