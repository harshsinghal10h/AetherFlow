use serde_json::{Value, json};
pub fn parse(s: &str) -> Value {
    if let Some(profile) = s.strip_prefix("/focus ") {
        return json!([format!("/focus {}", profile.trim())]);
    }
    let names = [
        "/fps",
        "/theme",
        "/backup",
        "/reload",
        "/focus",
        "/widgets",
        "/hidden",
        "/glass",
        "/arcade",
        "/settings",
        "/flow",
        "/canvas",
        "/hybrid",
    ];
    json!(
        names
            .iter()
            .filter(|n| n.starts_with(s))
            .collect::<Vec<_>>()
    )
}
