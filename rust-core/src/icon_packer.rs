use quick_xml::{Reader, events::Event};
use serde_json::{Value, json};
pub fn parse(s: &str) -> Value {
    let mut xml = Reader::from_str(s);
    let mut out = json!({});
    while let Ok(event) = xml.read_event() {
        match event {
            Event::Start(e) | Event::Empty(e) if e.name().as_ref() == b"item" => {
                let (mut c, mut d) = (String::new(), String::new());
                for a in e.attributes().flatten() {
                    if let Ok(v) = a.unescape_value() {
                        match a.key.as_ref() {
                            b"component" => {
                                c = v
                                    .trim_start_matches("ComponentInfo{")
                                    .trim_end_matches('}')
                                    .to_owned()
                            }
                            b"drawable" => d = v.into_owned(),
                            _ => {}
                        }
                    }
                }
                if !c.is_empty() && !d.is_empty() {
                    out[c] = json!(d)
                }
            }
            Event::Eof => break,
            _ => {}
        }
    }
    out
}
