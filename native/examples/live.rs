//! Recognizes and translates a recording as if it were being said now, and prints when each part would be spoken.
//! cargo run --release --example live -- <models> <from> <to> <asr> <16 kHz mono wav>...
#[path = "../src/live.rs"]
mod live;
use std::{path::Path, sync::Arc};
use tinyasr::{Event, Models, Options, Session, Word};
use tinytranslate::{SharedCore, Translator};

fn join(words: &[Word]) -> String {
    words.iter().fold(String::new(), |s, w| if s.is_empty() || w.join { s + &w.text } else { s + " " + &w.text })
}

fn main() {
    let a: Vec<String> = std::env::args().skip(1).collect();
    let (dir, from, to) = (&a[0], &a[1], &a[2]);
    let f = |n: String| format!("{dir}/{n}.ttpack");
    let core = Arc::new(SharedCore::from_file(Path::new(&f("core".into()))).unwrap());
    let mut tr = Translator::load_with_core(core, f(from.clone()), f(format!("{from}_in")), f(to.clone()), f(format!("{to}_out"))).unwrap();
    tr.set_threads(4);
    let mut models = Models::load_file(&format!("{dir}/{}.tzf", a[3]), &format!("{dir}/silero_vad.onnx")).unwrap();
    models.set_threads(4);
    for wav in &a[4..] {
        println!("\n=== {wav}");
        let b = std::fs::read(wav).unwrap();
        let at = b.windows(4).position(|w| w == b"data").unwrap() + 8;
        let mut pcm: Vec<f32> = b[at..].chunks_exact(2).map(|c| i16::from_le_bytes([c[0], c[1]]) as f32 / 32768.0).collect();
        pcm.resize(pcm.len() + 32000, 0.0);
        let mut s = Session::new(&models, from, Options { beam: 4, ..Default::default() }).unwrap();
        let mut live = live::Live::default();
        let mut spoken = Vec::new();
        for (i, c) in pcm.chunks(640).enumerate() {
            for e in s.push(c) {
                let (text, done) = match e {
                    Event::Commit(w) => (join(&w), true),
                    Event::Partial { mut open, tail } => { open.extend(tail); (join(&open), false) }
                    _ => continue,
                };
                if !text.chars().any(char::is_alphanumeric) { continue }
                let (whole, now) = live.update(&tr, &text, done, 0);
                if !now.is_empty() { println!("{:6.2}s  say  {now}", i as f32 * 0.04); spoken.push(now) }
                if done {
                    println!("{:6.2}s  end  {text}\n         live {whole}\n         full {}", i as f32 * 0.04, tr.translate(&text, false));
                    let letters = |s: &str| s.chars().filter(|c| c.is_alphanumeric()).collect::<String>();
                    assert_eq!(letters(&spoken.concat()), letters(&whole), "what was said is not what is shown");
                    spoken.clear();
                }
            }
        }
    }
}
