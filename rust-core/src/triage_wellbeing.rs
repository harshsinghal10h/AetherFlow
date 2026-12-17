use serde_json::{Value, json};
pub fn classify(a: &Value) -> Value {
    let min = a["minutes"].as_i64().unwrap_or(0);
    let limit = a["limit"].as_i64().unwrap_or(15);
    let now = a["now"].as_i64().unwrap_or(0);
    let next = [540, 780, 1080, 1260, 1980]
        .into_iter()
        .find(|x| *x > now.rem_euclid(1440))
        .unwrap();
    json!({"break":limit>0&&min>=limit,"digest":a["chosen"]==true && a["urgent"]!=true,"next":next})
}
