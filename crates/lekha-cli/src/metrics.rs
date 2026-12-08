//! Word and character error rates.

/// Lower-case and drop punctuation, leaving Devanagari vowel signs, virama and
/// nukta in place (they are marks, not letters, so they are listed by exclusion).
pub fn normalise(text: &str) -> String {
    let cleaned: String = text
        .chars()
        .flat_map(char::to_lowercase)
        .filter_map(|c| match c {
            // Apostrophes disappear, so "don't" and "dont" match.
            '\'' | '\u{2019}' => None,
            '\u{0964}' | '\u{0965}' | '\u{2010}'..='\u{2027}' => Some(' '),
            c if c.is_ascii_punctuation() => Some(' '),
            // Zero-width joiners only affect rendering.
            '\u{200c}' | '\u{200d}' => None,
            c => Some(c),
        })
        .collect();
    cleaned.split_whitespace().collect::<Vec<_>>().join(" ")
}

/// Edits needed, and the reference length they are measured against.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct Errors {
    pub edits: usize,
    pub reference: usize,
}

impl Errors {
    pub fn add(&mut self, other: Errors) {
        self.edits += other.edits;
        self.reference += other.reference;
    }

    /// Can exceed 1 when the output is much longer than the reference.
    pub fn rate(self) -> f64 {
        self.edits as f64 / self.reference.max(1) as f64
    }
}

fn distance<T: PartialEq>(reference: &[T], hypothesis: &[T]) -> usize {
    let mut row: Vec<usize> = (0..=hypothesis.len()).collect();
    for (i, r) in reference.iter().enumerate() {
        let mut diagonal = row[0];
        row[0] = i + 1;
        for (j, h) in hypothesis.iter().enumerate() {
            let substitute = diagonal + usize::from(r != h);
            diagonal = row[j + 1];
            row[j + 1] = substitute.min(row[j] + 1).min(diagonal + 1);
        }
    }
    row[hypothesis.len()]
}

pub fn word_errors(reference: &str, hypothesis: &str) -> Errors {
    let (reference, hypothesis) = (normalise(reference), normalise(hypothesis));
    let reference: Vec<&str> = reference.split(' ').filter(|w| !w.is_empty()).collect();
    let hypothesis: Vec<&str> = hypothesis.split(' ').filter(|w| !w.is_empty()).collect();
    Errors {
        edits: distance(&reference, &hypothesis),
        reference: reference.len(),
    }
}

/// Character errors, ignoring spaces.
pub fn char_errors(reference: &str, hypothesis: &str) -> Errors {
    let letters = |t: &str| {
        normalise(t)
            .chars()
            .filter(|c| *c != ' ')
            .collect::<Vec<_>>()
    };
    let (reference, hypothesis) = (letters(reference), letters(hypothesis));
    Errors {
        edits: distance(&reference, &hypothesis),
        reference: reference.len(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn punctuation_and_case_are_ignored() {
        assert_eq!(normalise("Don't stop — now!"), "dont stop now");
        assert_eq!(word_errors("Hello, world.", "hello world").edits, 0);
    }

    #[test]
    fn devanagari_marks_survive() {
        assert_eq!(normalise("क्या हाल है।"), "क्या हाल है");
        assert_eq!(char_errors("क्या", "कया").edits, 1);
    }

    #[test]
    fn counts_substitutions_insertions_and_deletions() {
        let errors = word_errors("kal tak share karna hai", "kal share karma hai ji");
        assert_eq!(
            errors,
            Errors {
                edits: 3,
                reference: 5
            }
        );
        assert!((errors.rate() - 0.6).abs() < 1e-9);
    }

    #[test]
    fn empty_cases() {
        assert_eq!(word_errors("", "").rate(), 0.0);
        assert_eq!(word_errors("one two", "").edits, 2);
        assert_eq!(word_errors("", "extra").edits, 1);
    }
}
