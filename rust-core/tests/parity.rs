use aetherflow_core::{backup_codec::*, color_oklch::palette, wire::call};
use serde_json::{Value, json};
#[test]
fn fixtures() {
    for row in include_str!("parity_cases.jsonl").lines() {
        let v: Value = serde_json::from_str(row).unwrap();
        assert_eq!(call(row.as_bytes()).unwrap(), v["ok"], "{row}");
    }
}
#[test]
fn contrast() {
    for i in (0..=0xffffff).step_by(941) {
        assert!(palette(&json!(i))["contrast"].as_f64().unwrap() >= 4.5)
    }
}
#[test]
fn backups() {
    for p in ["", "secret"] {
        let blob = seal(&json!({"data":"東京","password":p})).unwrap();
        assert_eq!(open(&json!({"data":blob,"password":p})).unwrap(), "東京");
        if !p.is_empty() {
            assert!(open(&json!({"data":blob,"password":"incorrect"})).is_err())
        }
        let mut damaged = blob.as_str().unwrap().to_owned();
        damaged.replace_range(15..17, "??");
        assert!(open(&json!({"data":damaged,"password":p})).is_err())
    }
}
#[test]
fn nova_xml() {
    use base64::Engine;
    use std::io::{Cursor, Write};
    let mut z = zip::ZipWriter::new(Cursor::new(vec![]));
    z.start_file("settings.xml", zip::write::SimpleFileOptions::default())
        .unwrap();
    z.write_all(br#"<map><int name="desktop_grid_rows" value="9"/></map>"#)
        .unwrap();
    let s = base64::engine::general_purpose::STANDARD.encode(z.finish().unwrap().into_inner());
    assert_eq!(nova(&json!({"data":s})).unwrap()["rows"], 9);
}
#[test]
fn malformed() {
    assert!(call(b"bad").is_err());
    assert!(call(br#"{"fn":"unknown"}"#).is_err())
}
