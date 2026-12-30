//! Speaks a translation while its sentence is still being said. The unfinished sentence is translated again with every
//! new word; what two versions agree on is said aloud, and from then on every version has to start with it.
use tinytranslate::Translator;

/// The newest words of a version change most: they wait.
const HELD: usize = 2;
/// Fewer words than this sound chopped, unless a comma ends them. The first part is shorter: nothing is playing yet.
const FIRST: usize = 4;
const NEXT: usize = 5;

#[derive(Default)]
pub struct Live {
    said: Vec<u32>,
    last: Vec<u32>,
}

impl Live {
    /// `text`: the sentence so far. Returns its whole translation and the part to say now (empty: nothing yet).
    /// `done`: it will not change any more; the rest is said, and the next call starts a new sentence.
    pub fn update(&mut self, tr: &Translator, text: &str, done: bool, ctrl: u16) -> (String, String) {
        let text = if done { text } else { first_sentence(text) };
        let ids = tr.continue_from(text, &self.said, if done { 4 } else { 1 }, ctrl);
        let whole = tr.render(text, &ids, ctrl);
        let from = tr.render(text, &self.said, ctrl).len();
        if done {
            *self = Live::default();
            return (whole.clone(), rest(&whole, from));
        }
        let agreed = ids.iter().zip(&self.last).take_while(|(a, b)| a == b).count();
        let mut now = String::new();
        for n in (self.said.len() + 1..=agreed).rev() {
            let to = tr.render(text, &ids[..n], ctrl).len();
            let Some(after) = whole.get(to..).filter(|s| s.starts_with(' ')) else { continue }; // inside a word
            if after.split_whitespace().count() < HELD {
                continue;
            }
            let part = rest(&whole[..to], from);
            let words = part.split_whitespace().count();
            let comma = part.ends_with([',', ';', ':']);
            // "the", "of", "כי": a small word belongs to what follows it
            let small = part.split_whitespace().last().is_none_or(|w| w.chars().count() < 4);
            if (comma && words >= 2) || (!small && words >= if self.said.is_empty() { FIRST } else { NEXT }) {
                self.said = ids[..n].to_vec();
                now = part;
                break;
            }
        }
        self.last = ids;
        (whole, now)
    }
}

fn rest(whole: &str, from: usize) -> String {
    // a comma after a part that was already said
    whole.get(from..).unwrap_or("").trim_start_matches([' ', ',', ';', ':']).trim_end().to_string()
}

/// The recognizer closes a sentence only a moment after the next one has begun.
fn first_sentence(text: &str) -> &str {
    text.match_indices(['.', '?', '!', '…']).map(|(i, m)| i + m.len()).find(|&i| text[i..].starts_with(' ')).map_or(text, |i| &text[..i])
}
