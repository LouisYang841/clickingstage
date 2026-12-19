#[unsafe(no_mangle)]
pub extern "C" fn verify()->i32{
 verify_packages();
 let src=SOURCE.lock().unwrap().clone().unwrap();
 verify_lines(&src);
 let tx=gfx::Textures::default();
 let mut p=pet::Pet::init(src.ch.clone(),&src.decoded,&tx,2.);
 let mut n=0;
 for i in 0..180 {
   let now=i as f64/60.;
   match i{
    6=>{p.event(1,180.,150.,now);}
    16=>{p.event(2,180.,150.,now);}
    28=>{p.event(1,160.,120.,now);}
    29..=48=>{p.event(3,160.+(i-28) as f32*6.,120.,now);}
    49=>{p.event(4,280.,120.,now);}
    78=>{p.event(1,160.,160.,now);}
    79..=133=>{p.event(5,220.+(i as f32*0.4).sin()*40.,160.,now);}
    134=>{p.event(6,220.,160.,now);}
    _=>{}
   }
   let list=p.tick(now,&tx);
   if i==12 { assert!(!p.particles_active()); }
   if i==112 { assert!(p.particles_active()); assert!(p.state_for_test(now).starts_with("head4")); }
   if [1,30,42,48,49,60].contains(&i) {let mut r=[1e6f32,1e6f32,-1e6f32,-1e6f32];for v in &list.verts {for j in 0..2 {r[j]=r[j].min(v.pos[j]/2.);r[j+2]=r[j+2].max(v.pos[j]/2.)}}eprintln!("bounds {i} {r:?}");}
   if list.verts.is_empty()||list.verts.iter().any(|v|!v.pos.iter().all(|x|x.is_finite())){return -1}
   if [1,12,42,112,175].contains(&i){eprintln!("frame {i}: {} triangles {}",list.verts.len()/3,p.state_for_test(now));}
   n+=1;
 }
 n
}

// Generate a two-character document in a temporary directory. No user files.
fn verify_packages() {
    use serde_json::Value;
    let base = std::env::temp_dir().join(format!("clickingstage-{}",std::process::id()));
    let output=base.join("reader");
    std::fs::create_dir_all(&output).unwrap();
    let writer=Store::open(&base.join("writer")).unwrap();
    let mut image=std::io::Cursor::new(Vec::new());
    image::RgbaImage::from_pixel(32,32,image::Rgba([84,128,255,255]))
        .write_to(&mut image,image::ImageFormat::Png).unwrap();
    let a=writer.create("Blue").unwrap();
    let b=writer.create("Sky").unwrap();
    for id in [&a,&b] {
        writer.put_slot_image(id,"body",image.get_ref(),false).unwrap();
        writer.put_slot_image(id,"head1",image.get_ref(),false).unwrap();
    }
    for top in dolls::PREFIXES {
        writer.put_slot_image(&b,top,image.get_ref(),false).unwrap();
    }
    let parts:Vec<Value>=["ear","wing","prop","tail"].iter().enumerate()
        .map(|(i,k)|json!({"id":format!("r{i}"),"kind":k,"on":i!=2,"s":{"name":format!("Test {i}")}}))
        .collect();
    writer.write_kv(&b,&[("rig",json!(parts)),
        ("author",json!({"name":"Example Artist"}))]).unwrap();
    for i in 0..4 { writer.set_rig_image(&b,&format!("r{i}"),image.get_ref(),false,false).unwrap(); }
    bundle::export_to(&writer,&[a,b],&output.join("input.cvclk"),
        &bundle::ExportOptions{allow_reexport:true,..Default::default()}).unwrap();
    let (_,report)=library::load(&output,-2).unwrap();
    let meta:Value=serde_json::from_str(&report).unwrap();
    assert_eq!(meta["added"],2);
    let list=meta["library"].as_array().unwrap();
    assert_eq!(list.len(),2);
    let mut counts=vec![];
    for (i,row) in list.iter().enumerate() {
        let (source,info)=library::load(&output,i as i32).unwrap();
        let data:Value=serde_json::from_str(&info).unwrap();
        assert_eq!(data["id"],row[0]);
        let options=library::options(&source);
        counts.push(options.len());
        if row[1]=="Sky" {
            assert_eq!(data["artist"],"Example Artist");
            assert_eq!(options[2]["on"],false);
            assert_eq!(options[2]["name"],"Test 2");
            assert_eq!(options[5]["index"],17);
            assert_eq!(options[5]["on"],true);
            assert_eq!(library::visible(&source,0)["partTop2On"],false);
            let visible=library::visible(&source,(1<<2)|(1<<17));
            assert_eq!(visible["partTop2On"],true);
            assert_eq!(visible["rig"][2]["on"],true);
            assert_eq!(visible["rig"][0]["on"],false);
            assert_eq!(source.ch["rig"][2]["on"],false);
        }
        let tx=gfx::Textures::default();
        let mut p=pet::Pet::init(source.ch,&source.decoded,&tx,2.);
        assert!(!p.tick(0.,&tx).verts.is_empty());
    }
    counts.sort();
    assert_eq!(counts,[0,7]);
    let (_,resumed)=library::load(&output,-1).unwrap();
    let resume:Value=serde_json::from_str(&resumed).unwrap();
    assert_eq!(resume["id"],list[1][0]);
    assert!(library::remove(&output, "..").is_err());
    let first = list[0][0].as_str().unwrap();
    let second = list[1][0].as_str().unwrap();
    library::remove(&output, second).unwrap();
    assert!(library::remove(&output, second).is_err());
    let (_, remaining) = library::load(&output, -1).unwrap();
    let current: Value = serde_json::from_str(&remaining).unwrap();
    assert_eq!(current["id"], first);
    assert_eq!(current["library"].as_array().unwrap().len(), 1);
    library::remove(&output, first).unwrap();
    let (_, fallback) = library::load(&output, -1).unwrap();
    assert_eq!(serde_json::from_str::<Value>(&fallback).unwrap()["bundled"], true);
    assert!(output.join("input.cvclk").exists());
    eprintln!("Delete active, stale ID, final fallback and original document passed");
    eprintln!("Two characters, 0/7 options, metadata, toggles and resume passed");
}

fn verify_lines(src: &Source) {
    let tx = gfx::Textures::default();
    let mut ch = src.ch.clone();
    ch.insert("bubble".into(), json!(true));
    ch.insert("idleMs".into(), json!(1000));
    ch.insert("idleLines".into(), json!(["idle"]));
    ch.insert("patLineGap".into(), json!(3));
    ch.insert("patLines".into(), json!(["pat"]));
    let mut pet = pet::Pet::init(ch, &src.decoded, &tx, 2.);
    pet.tick(0., &tx);
    assert!(!pet.has_line());
    pet.tick(1.5, &tx);
    assert_eq!(pet.event(7, 0., 0., 1.5).as_deref(), Some("idle"));
    assert!(!pet.has_line());
    let mut replies = Vec::new();
    for i in 0..60 {
        let t = 10. + i as f64 / 60.;
        let x = 220. + (i as f32 * 0.4).sin() * 40.;
        if let Some(text) = pet.event(5, x, 160., t) {
            assert!(t >= 10.5);
            replies.push(text);
        }
    }
    assert_eq!(replies, ["pat"]);
    eprintln!("Idle timer and pat cooldown passed");
}
