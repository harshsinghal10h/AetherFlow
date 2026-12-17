use serde_json::{Value, json};
pub fn wave(a: &Value) -> Value {
    let t = a["at"].as_f64().unwrap_or(0.);
    json!(
        (0..a["length"].as_u64().unwrap_or(28).clamp(1, 64))
            .map(|i| (-0.19 * (i as f64 - t).powi(2)).exp())
            .collect::<Vec<_>>()
    )
}
pub fn fit(a: &Value) -> Value {
    let n = |k: &str, b: i64| a[k].as_i64().unwrap_or(b).clamp(0, 24);
    let (w, h) = (n("w", 2).max(1), n("h", 2).max(1));
    let (x, y) = (n("x", 0), n("y", 0));
    let step = if a["half"] == false { 2 } else { 1 };
    let mut best = None;
    let mut distance = i64::MAX;
    for j in (0..=n("rows", 12) - h).step_by(step) {
        for i in (0..=n("cols", 10) - w).step_by(step) {
            let d = (i - x).pow(2) + (j - y).pow(2);
            if d >= distance {
                continue;
            }
            if a["overlap"] != true
                && a["taken"].as_array().into_iter().flatten().any(|r| {
                    let val = |k: usize, b| r[k].as_i64().unwrap_or(b).clamp(0, 24);
                    i < val(0, 0) + val(2, 2)
                        && i + w > val(0, 0)
                        && j < val(1, 0) + val(3, 2)
                        && j + h > val(1, 0)
                })
            {
                continue;
            }
            best = Some([i, j]);
            distance = d;
        }
    }
    json!(best)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn bounds_and_full_page() {
        let mut args = json!({"w":6,"h":4,"cols":8,"rows":8,"x":7,"y":7,"taken":[[0,0,8,4]]});
        assert_eq!(fit(&args), json!([2, 4]));
        args["h"] = json!(6);
        assert_eq!(fit(&args), Value::Null);
        args["overlap"] = json!(true);
        assert_eq!(fit(&args), json!([2, 2]));
    }
    #[test]
    fn extra_rail_entries() {
        let a = wave(&json!({"at":29,"length":30}));
        assert_eq!(a.as_array().unwrap().len(), 30);
        assert_eq!(a[29], 1.0);
    }
}
