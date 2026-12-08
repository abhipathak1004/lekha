//! Token ids to text (SentencePiece pieces).

use std::collections::{BTreeMap, HashSet};

use anyhow::{Context, Result};

pub struct Vocabulary {
    pieces: Vec<String>,
    language_tags: HashSet<usize>,
}

impl Vocabulary {
    /// Parse `nemotron_vocab.json`, a `{"id": "piece"}` object.
    pub fn from_json(json: &str, language_tags: &[usize]) -> Result<Self> {
        let map: BTreeMap<String, String> =
            serde_json::from_str(json).context("parsing the vocabulary")?;
        let mut pieces = vec![String::new(); map.len()];
        for (id, piece) in map {
            let id: usize = id.parse().context("vocabulary ids must be numbers")?;
            *pieces.get_mut(id).context("vocabulary ids must be dense")? = piece;
        }
        Ok(Self {
            pieces,
            language_tags: language_tags.iter().copied().collect(),
        })
    }

    /// Join pieces into text, dropping blank, unknown and language-tag ids.
    pub fn decode(&self, ids: &[usize]) -> String {
        let joined: String = ids
            .iter()
            .filter(|id| !self.language_tags.contains(id))
            .filter_map(|&id| self.pieces.get(id))
            .map(String::as_str)
            .collect();
        // A bare word-boundary piece next to another leaves doubled spaces.
        joined
            .replace('\u{2581}', " ")
            .split_whitespace()
            .collect::<Vec<_>>()
            .join(" ")
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn joins_pieces_and_drops_tags() {
        let json = r#"{"0":"▁kal","1":"<hi-IN>","2":"▁त","3":"क","4":"▁"}"#;
        let vocab = Vocabulary::from_json(json, &[1]).unwrap();
        assert_eq!(vocab.decode(&[1, 0, 2, 3, 99]), "kal तक");
        assert_eq!(vocab.decode(&[0, 4, 1, 0]), "kal kal", "no doubled spaces");
    }
}
