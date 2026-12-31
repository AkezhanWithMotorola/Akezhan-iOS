//! Glass which truly bends what lies under it, and the moving light behind the player. Drawn with OpenGL in the middle of what egui draws.
use eframe::{egui::{self, Color32, Rect}, egui_glow, glow::{self, HasContext}};
use std::{collections::HashMap, sync::{Arc, Mutex}};

const TOP: &str = "out vec2 at; void main(){ vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2)); at = p; gl_Position = vec4(p * 2. - 1., 0., 1.); }";
const BLUR: &str = "in vec2 at; out vec4 o; uniform sampler2D t; uniform vec2 step; void main(){ vec4 c = texture(t, at) * .1784; c += (texture(t, at + step * 1.45) + texture(t, at - step * 1.45)) * .2442; c += (texture(t, at + step * 3.38) + texture(t, at - step * 3.38)) * .1186; c += (texture(t, at + step * 5.32) + texture(t, at - step * 5.32)) * .048; o = c; }";
const GLASS: &str = "in vec2 at; out vec4 o; uniform sampler2D t; uniform vec4 box; uniform vec4 port; uniform vec4 from; uniform float r; uniform vec4 tint; uniform float bend; uniform float dark; uniform float alpha;
float sd(vec2 p, vec2 b){ vec2 q = abs(p) - b + r; return min(max(q.x, q.y), 0.) + pow(pow(max(q.x, 0.), 2.6) + pow(max(q.y, 0.), 2.6), 1. / 2.6) - r; }
void main(){ vec2 px = port.xy + at * port.zw; vec2 b = box.zw * .5; vec2 p = px - box.xy - b; float d = sd(p, b); float a = clamp(.5 - d, 0., 1.); if (a <= 0.) discard;
 vec2 e = vec2(.75, 0.); vec2 n = normalize(vec2(sd(p + e, b) - sd(p - e, b), sd(p + e.yx, b) - sd(p - e.yx, b)) + 1e-5); float wide = min(r, 26.); float edge = 1. - clamp(-d / wide, 0., 1.);
 float lens = 1. - sqrt(max(0., 1. - edge * edge)); vec2 q = (px - n * lens * bend - from.xy) / from.zw; vec2 k = n * lens * 2.5 / from.zw; vec3 c = vec3(texture(t, q - k).r, texture(t, q).g, texture(t, q + k).b);
 float l = dot(c, vec3(.299, .587, .114)); c = mix(vec3(l), c, 1.45); c = mix(c, tint.rgb, tint.a); float rim = smoothstep(2.2, 0., -d); float light = .35 + .65 * abs(dot(n, normalize(vec2(-.6, .8)))); c += rim * light * mix(.55, .30, dark) * vec3(1.); c += edge * edge * edge * mix(.05, .03, dark); o = vec4(clamp(c, 0., 1.) * a * alpha, a * alpha); }";
const LIGHT: &str = "in vec2 at; out vec4 o; uniform sampler2D a; uniform sampler2D b; uniform float mixed; uniform float time; uniform float beat; uniform vec2 size; uniform float alpha; uniform float shade; uniform float white;
vec3 leaf(sampler2D t, vec2 p, float turn, float zoom, vec2 off){ float c = cos(turn), s = sin(turn); vec2 q = mat2(c, -s, s, c) * (p - off) / zoom; q += .10 * vec2(sin(q.y * 3.1 + time * .31), cos(q.x * 2.7 - time * .27)); return texture(t, abs(fract(q * .5 + .25) * 2. - 1.)).rgb; }
vec3 all(sampler2D t, vec2 p){ float z = 1. + beat * .05; vec3 c = leaf(t, p, time * .06, 1.55 * z, vec2(0.)); vec3 d = leaf(t, p, -time * .085 + 2., 1.0 * z, vec2(.45, -.3)); vec3 e = leaf(t, p, time * .11 + 4., .9 * z, vec2(-.5, .35)); float x = smoothstep(.95, .1, length(p - vec2(.55 * sin(time * .13), .4 * cos(time * .11)))); float y = smoothstep(.9, .1, length(p + vec2(.6 * cos(time * .1), .35 * sin(time * .15)))); return mix(mix(c, d, x * .75), e, y * .7); }
void main(){ vec2 p = (at - .5) * vec2(size.x / size.y, 1.) * 1.1; vec3 c = mix(all(a, p), all(b, p), mixed); float l = dot(c, vec3(.299, .587, .114)); c = mix(vec3(l), c, 1.35); c *= shade * (1. + beat * .10); c = mix(c, vec3(1.), white); c += (fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - .5) / 200.; o = vec4(clamp(c, 0., 1.) * alpha, alpha); }";

struct Pane { size: (i32, i32), textures: [glow::Texture; 3], buffers: [glow::Framebuffer; 3], seen: u64 }
struct Tools { blur: glow::Program, glass: glow::Program, light: glow::Program, shape: glow::VertexArray, panes: HashMap<u64, Pane>, covers: HashMap<u64, (glow::Texture, u64)>, count: u64 }
/// Everything that lives in the graphics card. None: it can do too little, then there are plain surfaces.
#[derive(Clone, Default)] pub struct Glass(Arc<Mutex<Option<Tools>>>, bool);
pub type Small = Arc<Vec<u8>>;

#[derive(Clone, Copy)] pub struct Look { pub radius: f32, pub tint: Color32, pub strength: f32, pub dark: bool, pub alpha: f32 }

unsafe fn program(gl: &glow::Context, head: &str, part: &str) -> Result<glow::Program, String> {
    let p = gl.create_program()?;
    for (kind, text) in [(glow::VERTEX_SHADER, TOP), (glow::FRAGMENT_SHADER, part)] { let s = gl.create_shader(kind)?; gl.shader_source(s, &format!("{head}\n{text}")); gl.compile_shader(s); if !gl.get_shader_compile_status(s) { return Err(gl.get_shader_info_log(s)); } gl.attach_shader(p, s); gl.delete_shader(s); }
    gl.link_program(p); if gl.get_program_link_status(p) { Ok(p) } else { Err(gl.get_program_info_log(p)) }
}
unsafe fn picture(gl: &glow::Context, w: i32, h: i32, data: Option<&[u8]>, wrap: u32) -> Result<glow::Texture, String> {
    let t = gl.create_texture()?; gl.bind_texture(glow::TEXTURE_2D, Some(t)); gl.pixel_store_i32(glow::UNPACK_ALIGNMENT, 1);
    gl.tex_image_2d(glow::TEXTURE_2D, 0, glow::RGBA8 as i32, w, h, 0, glow::RGBA, glow::UNSIGNED_BYTE, glow::PixelUnpackData::Slice(data));
    for (k, v) in [(glow::TEXTURE_MIN_FILTER, glow::LINEAR), (glow::TEXTURE_MAG_FILTER, glow::LINEAR), (glow::TEXTURE_WRAP_S, wrap), (glow::TEXTURE_WRAP_T, wrap)] { gl.tex_parameter_i32(glow::TEXTURE_2D, k, v as i32); } Ok(t)
}

impl Glass {
    pub fn new(gl: Option<&Arc<glow::Context>>) -> Glass {
        let Some(gl) = gl else { return Glass::default() };
        let made = unsafe {
            let v = gl.version(); let good = if v.is_embedded { v.major >= 3 } else { (v.major, v.minor) >= (3, 3) }; let head = if v.is_embedded { "#version 300 es\nprecision highp float; precision highp int;" } else { "#version 330 core" };
            if !good { Err(format!("OpenGL {}.{}", v.major, v.minor)) } else { (|| Ok(Tools { blur: program(gl, head, BLUR)?, glass: program(gl, head, GLASS)?, light: program(gl, head, LIGHT)?, shape: gl.create_vertex_array()?, panes: HashMap::new(), covers: HashMap::new(), count: 0 }))() }
        };
        match made { Ok(t) => Glass(Arc::new(Mutex::new(Some(t))), true), Err(e) => { eprintln!("no glass: {e}"); Glass::default() } }
    }

    /// A pane of glass over what was drawn until now. @param id each pane keeps its own pictures.
    pub fn pane(&self, p: &egui::Painter, id: u64, rect: Rect, look: Look) {
        if look.alpha <= 0.01 { return; }
        if !self.1 { let c = look.tint; p.rect_filled(rect, look.radius, Color32::from_rgb(c.r(), c.g(), c.b()).gamma_multiply(0.97 * look.alpha)); return; }
        let me = self.clone(); let cb = egui_glow::CallbackFn::new(move |info, painter| unsafe { if let Ok(mut t) = me.0.lock() { if let Some(t) = t.as_mut() { let _ = t.pane(painter.gl(), painter.intermediate_fbo(), &info, id, rect, look); } } });
        p.add(egui::PaintCallback { rect: rect.expand(1.0), callback: Arc::new(cb) });
    }
    /// The light of two covers, one going over into the other. The covers are 32 x 32 points.
    pub fn light(&self, p: &egui::Painter, rect: Rect, covers: [Option<(u64, Small)>; 2], mixed: f32, time: f32, beat: f32, alpha: f32, shade: f32, white: f32) {
        if !self.1 || alpha <= 0.01 { return; }
        let me = self.clone(); let cb = egui_glow::CallbackFn::new(move |info, painter| unsafe { if let Ok(mut t) = me.0.lock() { if let Some(t) = t.as_mut() { let _ = t.light(painter.gl(), &info, &covers, mixed, time, beat, alpha, shade, white); } } });
        p.add(egui::PaintCallback { rect, callback: Arc::new(cb) });
    }
}

impl Tools {
    unsafe fn set(&self, gl: &glow::Context, p: glow::Program, n: &str, v: &[f32]) { let l = gl.get_uniform_location(p, n); match *v { [a] => gl.uniform_1_f32(l.as_ref(), a), [a, b] => gl.uniform_2_f32(l.as_ref(), a, b), [a, b, c, d] => gl.uniform_4_f32(l.as_ref(), a, b, c, d), _ => {} } }
    unsafe fn draw(&self, gl: &glow::Context) { gl.bind_vertex_array(Some(self.shape)); gl.draw_arrays(glow::TRIANGLES, 0, 3); }

    unsafe fn pane(&mut self, gl: &glow::Context, screen: Option<glow::Framebuffer>, info: &egui::PaintCallbackInfo, id: u64, rect: Rect, look: Look) -> Result<(), String> {
        let k = info.pixels_per_point; let (sw, sh) = (info.screen_size_px[0] as i32, info.screen_size_px[1] as i32);
        // What is taken from the screen reaches further than the pane: the blur and the bend look over its edge.
        let more = 40.0 * k; let x0 = ((rect.left() * k - more) as i32).clamp(0, sw); let x1 = ((rect.right() * k + more) as i32).clamp(0, sw); let y0 = (sh - (rect.bottom() * k + more) as i32).clamp(0, sh); let y1 = (sh - (rect.top() * k - more) as i32).clamp(0, sh);
        let (w, h) = (x1 - x0, y1 - y0); if w < 8 || h < 8 { return Ok(()); }
        let part = (2.0 * k).max(2.0) as i32; let size = ((w / part).max(4), (h / part).max(4)); self.count += 1; let count = self.count;
        if self.panes.get(&id).is_none_or(|p| p.size != size) {
            self.drop(gl, id); let mut textures = Vec::new(); let mut buffers = Vec::new();
            for _ in 0..3 { let t = picture(gl, size.0, size.1, None, glow::CLAMP_TO_EDGE)?; let b = gl.create_framebuffer()?; gl.bind_framebuffer(glow::FRAMEBUFFER, Some(b)); gl.framebuffer_texture_2d(glow::FRAMEBUFFER, glow::COLOR_ATTACHMENT0, glow::TEXTURE_2D, Some(t), 0); textures.push(t); buffers.push(b); }
            self.panes.insert(id, Pane { size, textures: textures.try_into().map_err(|_| "")?, buffers: buffers.try_into().map_err(|_| "")?, seen: count });
            let old: Vec<u64> = self.panes.iter().filter(|(_, p)| count - p.seen > 600).map(|(k, _)| *k).collect(); for o in old { self.drop(gl, o); }
        }
        let pane = self.panes.get_mut(&id).ok_or("")?; pane.seen = count; let (t, b) = (pane.textures, pane.buffers);
        let mut port = [0i32; 4]; gl.get_parameter_i32_slice(glow::VIEWPORT, &mut port);
        gl.disable(glow::SCISSOR_TEST); gl.disable(glow::BLEND);
        gl.bind_framebuffer(glow::READ_FRAMEBUFFER, screen); gl.bind_framebuffer(glow::DRAW_FRAMEBUFFER, Some(b[0])); gl.blit_framebuffer(x0, y0, x1, y1, 0, 0, size.0, size.1, glow::COLOR_BUFFER_BIT, glow::LINEAR);
        gl.use_program(Some(self.blur)); gl.active_texture(glow::TEXTURE0); gl.uniform_1_i32(gl.get_uniform_location(self.blur, "t").as_ref(), 0); gl.viewport(0, 0, size.0, size.1);
        let soft = 0.35 + look.strength * 1.5;
        for i in 0..3 { let s = soft * (1.0 + i as f32 * 0.8); let from = if i == 0 { 0 } else { 2 };
            gl.bind_framebuffer(glow::FRAMEBUFFER, Some(b[1])); gl.bind_texture(glow::TEXTURE_2D, Some(t[from])); self.set(gl, self.blur, "step", &[s / size.0 as f32, 0.0]); self.draw(gl);
            gl.bind_framebuffer(glow::FRAMEBUFFER, Some(b[2])); gl.bind_texture(glow::TEXTURE_2D, Some(t[1])); self.set(gl, self.blur, "step", &[0.0, s / size.1 as f32]); self.draw(gl); }
        gl.bind_framebuffer(glow::FRAMEBUFFER, screen); gl.viewport(port[0], port[1], port[2], port[3]); gl.enable(glow::SCISSOR_TEST); gl.enable(glow::BLEND); gl.blend_func(glow::ONE, glow::ONE_MINUS_SRC_ALPHA);
        let g = self.glass; gl.use_program(Some(g)); gl.bind_texture(glow::TEXTURE_2D, Some(t[2])); gl.uniform_1_i32(gl.get_uniform_location(g, "t").as_ref(), 0); let c = look.tint.to_srgba_unmultiplied();
        self.set(gl, g, "port", &[port[0] as f32, port[1] as f32, port[2] as f32, port[3] as f32]); self.set(gl, g, "from", &[x0 as f32, y0 as f32, w as f32, h as f32]); self.set(gl, g, "box", &[rect.left() * k, sh as f32 - rect.bottom() * k, rect.width() * k, rect.height() * k]); self.set(gl, g, "r", &[(look.radius * k).min(rect.height() * k / 2.0)]);
        self.set(gl, g, "tint", &[c[0] as f32 / 255.0, c[1] as f32 / 255.0, c[2] as f32 / 255.0, c[3] as f32 / 255.0]); self.set(gl, g, "bend", &[28.0 * k]); self.set(gl, g, "dark", &[look.dark as u8 as f32]); self.set(gl, g, "alpha", &[look.alpha]); self.draw(gl); Ok(())
    }
    unsafe fn drop(&mut self, gl: &glow::Context, id: u64) { if let Some(p) = self.panes.remove(&id) { for t in p.textures { gl.delete_texture(t); } for b in p.buffers { gl.delete_framebuffer(b); } } }

    #[allow(clippy::too_many_arguments)]
    unsafe fn light(&mut self, gl: &glow::Context, info: &egui::PaintCallbackInfo, covers: &[Option<(u64, Small)>; 2], mixed: f32, time: f32, beat: f32, alpha: f32, shade: f32, white: f32) -> Result<(), String> {
        self.count += 1; let l = self.light; gl.use_program(Some(l));
        for (i, c) in covers.iter().enumerate() { let Some((id, data)) = c.as_ref().or(covers[1 - i].as_ref()) else { return Ok(()) };
            if !self.covers.contains_key(id) { if data.len() < 32 * 32 * 4 { return Ok(()); } let t = picture(gl, 32, 32, Some(data), glow::CLAMP_TO_EDGE)?; self.covers.insert(*id, (t, 0)); if self.covers.len() > 12 { if let Some(o) = self.covers.iter().filter(|(k, _)| *k != id).min_by_key(|(_, v)| v.1).map(|(k, _)| *k) { if let Some((t, _)) = self.covers.remove(&o) { gl.delete_texture(t); } } } }
            let e = self.covers.get_mut(id).ok_or("")?; e.1 = self.count; let t = e.0; gl.active_texture(glow::TEXTURE0 + i as u32); gl.bind_texture(glow::TEXTURE_2D, Some(t)); gl.uniform_1_i32(gl.get_uniform_location(l, ["a", "b"][i]).as_ref(), i as i32); }
        gl.active_texture(glow::TEXTURE0); gl.enable(glow::BLEND); gl.blend_func(glow::ONE, glow::ONE_MINUS_SRC_ALPHA); let v = info.viewport;
        for (n, x) in [("mixed", mixed), ("time", time), ("beat", beat), ("alpha", alpha), ("shade", shade), ("white", white)] { self.set(gl, l, n, &[x]); } self.set(gl, l, "size", &[v.width(), v.height()]); self.draw(gl); Ok(())
    }
}
