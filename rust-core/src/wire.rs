use super::*;
use serde_json::Value;
pub fn call(bytes: &[u8]) -> Result<Value, String> {
    if bytes.len() > 32 * 1024 * 1024 {
        return Err("Input too large".into());
    }
    let v: Value = serde_json::from_slice(bytes).map_err(|e| e.to_string())?;
    let a = &v["args"];
    let s = a.as_str().unwrap_or("");
    Ok(match v["fn"].as_str().unwrap_or("") {
        "search" => search_engine::search(a),
        "index" => search_engine::index(a),
        "micro" => micro_results::parse(s),
        "slash" => slash_commands::parse(s),
        "wave" => layout_solver::wave(a),
        "fit" => layout_solver::fit(a),
        "palette" => color_oklch::palette(a),
        "triage" => triage_wellbeing::classify(a),
        "icons" => icon_packer::parse(s),
        "seal" => backup_codec::seal(a)?,
        "open" => backup_codec::open(a)?,
        "nova" => backup_codec::nova(a).map_err(|e| e.to_string())?,
        _ => return Err("Unknown native operation".into()),
    })
}
