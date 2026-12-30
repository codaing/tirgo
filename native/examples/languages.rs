//! Checks every language: its recognizer, and translation from Hebrew and back.
//! cargo run --release --example languages -- <models> [Hebrew sentence] < lines of "<language> <recognizer file> [16 kHz mono wav]..."
use std::{io::BufRead, path::Path, sync::Arc};
use tinyasr::{Event, Models, Options, Session};
use tinytranslate::{SharedCore, Translator};

fn main() {
    let dir = std::env::args().nth(1).unwrap();
    let said = std::env::args().nth(2).unwrap_or("סליחה, איפה תחנת הרכבת? אני צריך להגיע לשם לפני שמונה בערב.".into());
    let f = |n: String| format!("{dir}/{n}.ttpack");
    let core = Arc::new(SharedCore::from_file(Path::new(&f("core".into()))).unwrap());
    let mt = |s: &str, t: &str| Translator::load_with_core(core.clone(), f(s.into()), f(format!("{s}_in")), f(t.into()), f(format!("{t}_out"))).unwrap();
    for line in std::io::stdin().lock().lines() {
        let line = line.unwrap();
        let a: Vec<&str> = line.split_whitespace().collect();
        let models = Models::load_file(&format!("{dir}/{}.tzf", a[1]), &format!("{dir}/silero_vad.onnx")).unwrap();
        // some are listed by variety, such as "no-Bokmål"; the app takes the first
        let Some(lang) = models.langs().into_iter().find(|l| *l == a[0] || l.starts_with(&format!("{}-", a[0]))).map(str::to_string) else {
            println!("{}\tMISSING in {}: {:?}", a[0], a[1], models.langs());
            continue;
        };
        println!("{}\tname\t{lang}\t{:?}", a[0], models.langs());
        if a[0] != "he" {
            let there = mt("he", a[0]).translate(&said, false);
            println!("{}\tmt\t{there}\t{}", a[0], mt(a[0], "he").translate(&there, false));
        }
        for wav in &a[2..] {
            let b = std::fs::read(wav).unwrap();
            let at = b.windows(4).position(|w| w == b"data").unwrap() + 8;
            let mut pcm: Vec<f32> = b[at..].chunks_exact(2).map(|c| i16::from_le_bytes([c[0], c[1]]) as f32 / 32768.0).collect();
            pcm.resize(pcm.len() + 32000, 0.0);
            let mut s = Session::new(&models, &lang, Options { beam: 4, ..Default::default() }).unwrap();
            let mut events: Vec<Event> = pcm.chunks(640).flat_map(|c| s.push(c)).collect();
            events.extend(s.finish());
            let mut t = String::new();
            for e in events { if let Event::Commit(ws) = e { for w in ws { if !t.is_empty() && !w.join { t.push(' ') } t += &w.text } } }
            println!("{}\tasr\t{wav}\t{t}", a[0]);
        }
    }
}
