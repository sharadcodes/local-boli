//! transcribe <models dir> <model file> <lang> <audio.f32> [phrase...]: checks recognition on a desktop.
use std::time::Instant;
use localboli::core::{Detector, Live, Recognizer};
fn main() {
    let a: Vec<String> = std::env::args().collect();
    let d = &a[1];
    let raw = std::fs::read(&a[4]).unwrap();
    let pcm: Vec<f32> = raw.chunks_exact(4).map(|b| f32::from_le_bytes(b.try_into().unwrap())).collect();
    let phrases: Vec<&str> = a[5..].iter().map(|s| s.as_str()).collect();
    let threads = std::env::var("THREADS").ok().and_then(|t| t.parse().ok()).unwrap_or(4);
    let vad = format!("{d}/silero_vad.onnx");
    let t = Instant::now();
    let r = Recognizer::load(&a[2], &vad, Some(&format!("{d}/tinypar.tpar")), threads).unwrap();
    println!("load {:?}, langs {:?}, audio {:.1}s", t.elapsed(), (r.languages(), r.can_stream()), pcm.len() as f32 / 16000.0);
    let lid = Detector::load(&format!("{d}/tinylid.bin"), &vad, threads).unwrap();
    let t = Instant::now();
    println!("lid  {:?} {:?}", lid.detect(&pcm, &["en", "hi", "ru", "es", "mr"]), t.elapsed());
    let t = Instant::now();
    println!("file {:?}\n     {:?}", r.transcribe(&pcm, &a[3], &phrases).unwrap(), t.elapsed());
    if !r.can_stream() { return; }
    let t = Instant::now();
    let mut l = Live::new(&r, &a[3], false, &phrases).unwrap();
    let mut last = String::new();
    for c in pcm.chunks(1600) {
        let s = l.push(c).unwrap();
        if s != last && std::env::var("V").is_ok() { println!("  .. {s}"); }
        last = s;
    }
    println!("live {:?}\n     {:?}", l.finish().unwrap(), t.elapsed());
}
