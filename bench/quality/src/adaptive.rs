//! Speaks a translation while its sentence is still being said. The unfinished sentence is translated again with every
//! new word; what three distinct growing versions agree on is said aloud, and from then on every version has to start with it.
use tinytranslate::{TranslateOptions, Translator};

/// The newest words of a version change most: they wait.
const HELD: usize = 3;
/// Fewer words than this sound chopped, unless a comma ends them. The first part is shorter: nothing is playing yet.
const FIRST: usize = 4;
const NEXT: usize = 5;

#[derive(Default)]
pub struct Live {
    said: Vec<u32>,
    last: Vec<u32>,
    previous: Vec<u32>,
    source: String,
    preview: String,
    control: u16,
}

impl Live {
    /// `text`: the sentence so far. Returns its whole translation and the part to say now (empty: nothing yet).
    /// `done`: it will not change any more; the rest is said, and the next call starts a new sentence.
    pub fn update(&mut self, tr: &Translator, text: &str, done: bool, ctrl: u16) -> (String, String) {
        let text = if done { text } else { first_sentence(text) };
        // Repeated ASR hypotheses are not independent evidence.
        if !done && text == self.source && ctrl == self.control {
            return (self.preview.clone(), String::new());
        }
        // A recognition revision invalidates agreement history.
        if !text.starts_with(&self.source) || ctrl != self.control {
            self.last.clear();
            self.previous.clear();
        }
        if done && self.said.is_empty() {
            let whole = tr.translate_with_options(text, TranslateOptions { beam: 4, ctrl_mask: ctrl, ..Default::default() });
            *self = Self::default();
            return (whole.clone(), whole);
        }
        let ids = tr.continue_from(text, &self.said, if done { 4 } else { 1 }, ctrl);
        let whole = tr.render(text, &ids, ctrl);
        let from = tr.render(text, &self.said, ctrl).len();
        if done {
            *self = Live::default();
            return (whole.clone(), rest(&whole, from));
        }
        // An observed clause boundary is stronger evidence than a bare growing prefix.
        // Still require two distinct ASR hypotheses and two agreeing translations.
        let has_clause = text.contains([',', ';', ':', '、', '，', '；', '：']);
        let agreed = if has_clause {
            ids.iter().zip(&self.last).take_while(|(a,b)| a == b).count()
        } else {
            stable_prefix(&ids, &self.last, &self.previous)
        };
        let mut now = String::new();
        for n in (self.said.len() + 1..=agreed).rev() {
            let to = tr.render(text, &ids[..n], ctrl).len();
            let Some(after) = whole.get(to..) else { continue };
            let part = rest(&whole[..to], from);
            // CJK uses punctuation, not spaces, to delimit speech chunks. Only
            // commit at a stable clause boundary, never in the middle of a word.
            if has_clause && part.ends_with(['、', '。', '，', '；', '：', '！', '？'])
                && part.chars().filter(|c| c.is_alphanumeric()).count() >= 6
                && after.chars().filter(|c| c.is_alphanumeric()).count() >= 4
            {
                self.said = ids[..n].to_vec();
                now = part;
                break;
            }
            if !after.starts_with(' ') || after.split_whitespace().count() < HELD { continue; }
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
        self.previous = std::mem::replace(&mut self.last, ids);
        self.source = text.to_owned();
        self.preview = whole.clone();
        self.control = ctrl;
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

fn stable_prefix(current: &[u32], last: &[u32], previous: &[u32]) -> usize {
    current.iter().zip(last).zip(previous).take_while(|((a, b), c)| a == b && a == c).count()
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn needs_three_distinct_hypotheses() {
        assert_eq!(stable_prefix(&[1, 2, 3], &[1, 2, 3], &[]), 0);
        assert_eq!(stable_prefix(&[1, 2, 3], &[1, 2, 4], &[1, 2, 5]), 2);
        assert_eq!(stable_prefix(&[2, 1], &[1, 2], &[1, 2]), 0);
        assert_eq!(stable_prefix(&[1, 2], &[1], &[1, 2]), 1);
    }
}
