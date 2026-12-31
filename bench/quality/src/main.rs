//! Compare beam widths and streaming policies on the same text/model weights.
#[path = "../../../native/src/live.rs"]
mod candidate;
mod original;
mod adaptive;
use std::{path::Path, sync::Arc, time::Instant};
use tinytranslate::{SharedCore, TranslateOptions, Translator};

fn clean(s: &str) -> String { s.replace(['\t', '\n', '\r'], " ") }

fn main() {
    let a: Vec<String> = std::env::args().skip(1).collect();
    assert_eq!(a.len(), 5, "usage: MODELS FROM TO CASES.tsv THREADS");
    let (dir, from, to) = (&a[0], &a[1], &a[2]);
    let f = |n: String| format!("{dir}/{n}.ttpack");
    let core = Arc::new(SharedCore::from_file(Path::new(&f("core".into()))).unwrap());
    let mut tr = Translator::load_with_core(core, f(from.clone()), f(format!("{from}_in")), f(to.clone()), f(format!("{to}_out"))).unwrap();
    tr.set_threads(a[4].parse::<usize>().unwrap().max(1));
    let cases = std::fs::read_to_string(&a[3]).unwrap();
    println!("id\tmode\tms\tfirst_partial\tspoken\thypothesis\treference");
    for line in cases.lines().skip(1).filter(|l| !l.is_empty()) {
        let fields: Vec<_> = line.split('\t').collect();
        assert_eq!(fields.len(), 4);
        let (id, source, reference, partials) = (fields[0], fields[1], fields[2], fields[3]);
        let _ = tr.translate(source, false);
        for beam in [1, 4, 6, 8] {
            for _ in 0..3 {
                let start = Instant::now();
                let t = tr.translate_with_options(source, TranslateOptions { beam, ..Default::default() });
                println!("{id}\tbeam{beam}\t{:.3}\t-\t\t{}\t{reference}", start.elapsed().as_secs_f64()*1000., clean(&t));
            }
        }
        let mut old = original::Live::default();
        let mut new = candidate::Live::default();
        let mut adapt = adaptive::Live::default();
        let mut old_update = |s: &str, d: bool| old.update(&tr, s, d, 0);
        let mut new_update = |s: &str, d: bool| new.update(&tr, s, d, 0);
        let mut adaptive_update = |s: &str, d: bool| adapt.update(&tr, s, d, 0);
        let updates: [(&str, &mut dyn FnMut(&str, bool) -> (String, String)); 3] = [
            ("original", &mut old_update), ("candidate", &mut new_update), ("adaptive", &mut adaptive_update)
        ];
        for (mode, update) in updates {
            let mut spoken = Vec::new();
            let mut first = None;
            let start = Instant::now();
            for (i,p) in partials.split('|').filter(|p| !p.is_empty()).enumerate() {
                let (_, say) = update(p,false);
                if !say.is_empty() { first.get_or_insert(i+1); spoken.push(say); }
            }
            let (whole, say) = update(source,true);
            if !say.is_empty() { spoken.push(say); }
            println!("{id}\t{mode}\t{:.3}\t{}\t{}\t{}\t{reference}", start.elapsed().as_secs_f64()*1000., first.map(|n|n.to_string()).unwrap_or("-".into()), clean(&spoken.join(" ")), clean(&whole));
        }
    }
}
