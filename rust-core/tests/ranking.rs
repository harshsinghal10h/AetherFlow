use aetherflow_core::search_engine::{index, search};
use serde_json::json;
use std::time::Instant;

#[test]
fn query_sample() {
    let rows: Vec<_> = (0..1000)
        .map(|i| {
            json!([
                i.to_string(),
                format!("Reader {i}"),
                format!("dev.reader.{i}"),
                i % 10,
                i % 24
            ])
        })
        .collect();
    index(&json!(rows));
    let mut times = vec![];
    for i in 0..200 {
        let query = json!({"q":format!("Reader {}",(i*41)%1000)});
        let before = Instant::now();
        let result = search(&query);
        times.push(before.elapsed().as_micros());
        assert_eq!(result[0], ((i * 41) % 1000).to_string());
    }
    times.sort();
    println!(
        "1,000-item synthetic exact-name queries, host only, p50 = {} µs, p95 = {} µs",
        times[100], times[189]
    );
}
