use serde_json::{Value, json};
use std::sync::RwLock;
struct Entry {
    id: String,
    name: String,
    initials: String,
    extra: String,
    weight: f64,
}
static INDEX: RwLock<Vec<Entry>> = RwLock::new(Vec::new());
fn normalize(text: &str) -> String {
    let ascii = deunicode::deunicode(text);
    if ascii.trim().is_empty() {
        text.to_lowercase()
    } else {
        ascii.to_lowercase()
    }
}
fn entries(rows: &Value) -> Vec<Entry> {
    rows.as_array()
        .into_iter()
        .flatten()
        .filter_map(|row| {
            let raw = row[1].as_str()?;
            let initials = raw
                .split_whitespace()
                .flat_map(|w| {
                    w.chars()
                        .enumerate()
                        .filter(|(i, c)| *i == 0 || c.is_uppercase())
                        .map(|(_, c)| c)
                })
                .collect::<String>()
                .to_lowercase();
            let count = row[3].as_f64().unwrap_or(0.).max(0.);
            let age = row[4].as_f64().unwrap_or(0.).max(0.);
            let weight = count.ln_1p() * (-age / 168.).exp() * 3.;
            Some(Entry {
                id: row[0].as_str()?.into(),
                name: normalize(raw),
                initials,
                extra: normalize(row[2].as_str().unwrap_or("")),
                weight,
            })
        })
        .collect()
}
pub fn index(rows: &Value) -> Value {
    let data = entries(rows);
    let n = data.len();
    *INDEX.write().unwrap() = data;
    json!(n)
}
pub fn search(a: &Value) -> Value {
    let local = entries(&a["rows"]);
    let lock = INDEX.read().unwrap();
    let data = if a["rows"].is_array() { &local } else { &*lock };
    let q = normalize(a["q"].as_str().unwrap_or("").trim());
    let mut scores = Vec::new();
    for e in data {
        let score = if q.is_empty() {
            0.
        } else if e.name == q {
            100.
        } else if e.name.starts_with(&q) {
            80.
        } else if e.initials == q {
            74.
        } else if e.name.contains(&q) {
            64.
        } else if e.extra.contains(&q) {
            42.
        } else if q.len() >= 3
            && q.len() <= 40
            && e.name.len().abs_diff(q.len()) <= 2
            && typo(&e.name, &q, if q.len() > 5 { 2 } else { 1 })
        {
            38.
        } else {
            continue;
        };
        scores.push((score + e.weight.min(18.), e));
    }
    scores.sort_by(|a, b| b.0.total_cmp(&a.0).then(a.1.name.cmp(&b.1.name)));
    json!(scores.iter().take(100).map(|s| &s.1.id).collect::<Vec<_>>())
}

// Bounded optimal string alignment. A candidate within k edits can never
// leave the 2k+1 diagonal band. Rotate three rows to retain transpositions.
fn typo(a: &str, b: &str, k: usize) -> bool {
    if a.len().abs_diff(b.len()) > k {
        return false;
    }
    if !a.is_ascii() || !b.is_ascii() || b.len() > 40 {
        return strsim::osa_distance(a, b) <= k;
    }
    let (mut x, mut y) = (a.as_bytes(), b.as_bytes());
    while !x.is_empty() && !y.is_empty() && x[0] == y[0] {
        x = &x[1..];
        y = &y[1..]
    }
    if x.is_empty() || y.is_empty() {
        return x.len().max(y.len()) <= k;
    }
    let mut rows = [[80u8; 42]; 3];
    for j in 0..=k.min(y.len()) {
        rows[0][j] = j as u8
    }
    for i in 1..=x.len() {
        let lo = i.saturating_sub(k).max(1);
        let hi = (i + k).min(y.len());
        let (curr, prev, older) = (i % 3, (i + 2) % 3, (i + 1) % 3);
        rows[curr][lo - 1] = if lo == 1 { i as u8 } else { 80 };
        let mut best = 80;
        for j in lo..=hi {
            let mut cost = (rows[prev][j - 1] + u8::from(x[i - 1] != y[j - 1]))
                .min(1 + rows[prev][j].min(rows[curr][j - 1]));
            if i > 1 && j > 1 && x[i - 1] == y[j - 2] && x[i - 2] == y[j - 1] {
                cost = cost.min(rows[older][j - 2] + 1);
            }
            rows[curr][j] = cost;
            best = best.min(cost);
        }
        if best > k as u8 {
            return false;
        }
    }
    rows[x.len() % 3][y.len()] <= k as u8
}
#[cfg(test)]
mod tests {
    #[test]
    fn bounded_matches_reference() {
        let mut words = vec![String::new()];
        for _ in 0..5 {
            let mut next = vec![];
            for prefix in &words {
                for c in ["x", "y", "z"] {
                    next.push(prefix.to_string() + c)
                }
            }
            words.extend(next);
            words.sort();
            words.dedup();
        }
        for a in &words {
            for b in &words {
                let expected = strsim::osa_distance(a, b);
                for k in 1..=2 {
                    assert_eq!(super::typo(a, b, k), expected <= k, "{a} {b} {k}")
                }
            }
        }
    }
}
