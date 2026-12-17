use base64::{Engine, engine::general_purpose::STANDARD as B64};
use chacha20poly1305::{
    ChaCha20Poly1305, KeyInit,
    aead::{Aead, OsRng, rand_core::RngCore},
};
use serde_json::{Value, json};
use sha2::{Digest, Sha256};
use std::io::{Cursor, Read, Write};
const INVALID: &str = "Wrong password or damaged backup";
fn cipher(password: &str, salt: &[u8]) -> Result<ChaCha20Poly1305, String> {
    let mut key = [0; 32];
    argon2::Argon2::default()
        .hash_password_into(password.as_bytes(), salt, &mut key)
        .map_err(|_| INVALID)?;
    Ok(ChaCha20Poly1305::new((&key).into()))
}
pub fn seal(a: &Value) -> Result<Value, String> {
    let pwd = a["password"].as_str().unwrap_or("");
    let data = a["data"].as_str().ok_or(INVALID)?.as_bytes();
    let mut out = b"AF01".to_vec();
    out.push((!pwd.is_empty()) as u8);
    if pwd.is_empty() {
        out.extend_from_slice(&Sha256::digest(data));
        out.extend_from_slice(data)
    } else {
        let mut buf = [0; 28];
        OsRng
            .try_fill_bytes(&mut buf)
            .map_err(|_| "Random source unavailable")?;
        out.extend_from_slice(&buf);
        out.extend(
            cipher(pwd, &buf[..16])?
                .encrypt(buf[16..].into(), data)
                .map_err(|_| INVALID)?,
        );
    }
    Ok(json!(B64.encode(out)))
}
pub fn open(a: &Value) -> Result<Value, String> {
    let data = B64
        .decode(a["data"].as_str().ok_or(INVALID)?)
        .map_err(|_| INVALID)?;
    if data.len() < 37 || &data[..4] != b"AF01" {
        return Err(INVALID.into());
    }
    let bytes = match data[4] {
        0 if Sha256::digest(&data[37..])[..] == data[5..37] => data[37..].to_owned(),
        1 => cipher(a["password"].as_str().unwrap_or(""), &data[5..21])?
            .decrypt(data[21..33].into(), &data[33..])
            .map_err(|_| INVALID)?,
        _ => return Err(INVALID.into()),
    };
    Ok(json!(String::from_utf8(bytes).map_err(|_| INVALID)?))
}
pub fn nova(a: &Value) -> Result<Value, Box<dyn std::error::Error>> {
    let mut z = zip::ZipArchive::new(Cursor::new(B64.decode(a["data"].as_str().ok_or(INVALID)?)?))?;
    let mut result = json!({"items":[],"folders":{},"hidden":[]});
    let mut cap = 16 * 1024 * 1024;
    for i in 0..z.len().min(100) {
        let f = z.by_index(i)?;
        if f.size() > cap {
            return Err("Archive too large".into());
        }
        let mut raw = vec![];
        f.take(cap + 1).read_to_end(&mut raw)?;
        cap = cap.checked_sub(raw.len() as u64).ok_or(INVALID)?;
        if raw.starts_with(b"SQLite format 3\0") {
            let mut tmp = tempfile::NamedTempFile::new_in(a["dir"].as_str().ok_or(INVALID)?)?;
            tmp.write_all(&raw)?;
            let db = rusqlite::Connection::open_with_flags(
                tmp.path(),
                rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY,
            )?;
            db.execute_batch("PRAGMA trusted_schema=OFF; PRAGMA query_only=ON;")?;
            if let Ok(mut st) = db.prepare("SELECT _id,title,screen,cellX,cellY,container FROM favorites WHERE itemType=2 LIMIT 500") {
            let rows=st.query_map([], |r|Ok((r.get::<_,i64>(0)?, r.get::<_,String>(1).unwrap_or_default(), r.get::<_,i32>(2)?,r.get::<_,i32>(3)?,r.get::<_,i32>(4)?,r.get::<_,i32>(5)?)))?;
            for (id,title,page,x,y,c) in rows.flatten(){
              result["folders"][id.to_string()]=json!([title.chars().take(40).collect::<String>(),page,x,y,c]);
            }
        }
            if let Ok(mut st)=db.prepare("SELECT intent,screen,cellX,cellY,container FROM favorites WHERE itemType=0 ORDER BY container DESC,screen,cellY,cellX LIMIT 1000"){
 let rows=st.query_map([],|r|Ok((r.get::<_,String>(0)?,r.get::<_,i32>(1)?,r.get::<_,i32>(2)?,r.get::<_,i32>(3)?,r.get::<_,i32>(4)?)))?;
 for (intent,page,x,y,c) in rows.flatten(){
 if let Some(component)=intent.split("component=").nth(1).and_then(|s|s.split(';').next()){
 result["items"].as_array_mut().unwrap().push(json!([component,page,x,y,c]));
 }}
 }
        } else if let Ok(text) = std::str::from_utf8(&raw) {
            let mut hidden = false;
            let mut xml = quick_xml::Reader::from_str(text);
            while let Ok(e) = xml.read_event() {
                match e {
                    quick_xml::events::Event::Empty(el) | quick_xml::events::Event::Start(el) => {
                        let mut key = String::new();
                        let mut val = None;
                        for attr in el.attributes().flatten() {
                            let v = String::from_utf8_lossy(&attr.value);
                            if attr.key.as_ref() == b"name" {
                                key = v.into_owned()
                            } else if attr.key.as_ref() == b"value" {
                                val = v.parse::<u8>().ok()
                            }
                        }
                        if el.name().as_ref() == b"set" {
                            hidden = matches!(
                                key.as_str(),
                                "drawer_hidden_apps" | "hidden_apps" | "drawer_hide_apps"
                            )
                        }
                        if let Some(n) = val {
                            match key.as_str() {
                                "desktop_grid_rows" | "desktop_rows" => result["rows"] = json!(n),
                                "desktop_grid_cols" | "desktop_columns" => {
                                    result["cols"] = json!(n)
                                }
                                _ => {}
                            }
                        }
                    }
                    quick_xml::events::Event::End(el) if el.name().as_ref() == b"set" => {
                        hidden = false
                    }
                    quick_xml::events::Event::Text(t) if hidden => {
                        let v = t.unescape()?;
                        let v = v
                            .trim()
                            .trim_start_matches("ComponentInfo{")
                            .trim_end_matches('}');
                        if !v.is_empty()
                            && v.len() < 512
                            && result["hidden"].as_array().unwrap().len() < 2000
                        {
                            result["hidden"].as_array_mut().unwrap().push(json!(v));
                        }
                    }
                    quick_xml::events::Event::Eof => break,
                    _ => {}
                }
            }
        }
    }
    if result["items"].as_array().unwrap().is_empty()
        && result["hidden"].as_array().unwrap().is_empty()
        && result["rows"].is_null()
        && result["cols"].is_null()
    {
        return Err("No compatible Nova records".into());
    }
    Ok(result)
}

#[cfg(test)]
mod migration_tests {
    use super::*;
    #[test]
    fn nested_icons_and_privacy() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("launcher.db");
        let db = rusqlite::Connection::open(&path).unwrap();
        db.execute_batch("CREATE TABLE favorites (_id INTEGER, title TEXT, itemType INTEGER, intent TEXT, screen INTEGER, cellX INTEGER, cellY INTEGER, container INTEGER);
        INSERT INTO favorites VALUES (14,'Tools',2,NULL,1,2,3,-100),(1,'A',0,'#Intent;component=p/.A;end',0,0,0,14),(2,'B',0,'#Intent;component=p/.B;end',0,1,0,-101);").unwrap();
        drop(db);
        let mut z = zip::ZipWriter::new(Cursor::new(Vec::new()));
        z.start_file("db", zip::write::SimpleFileOptions::default())
            .unwrap();
        z.write_all(&std::fs::read(path).unwrap()).unwrap();
        z.start_file("prefs.xml", zip::write::SimpleFileOptions::default())
            .unwrap();
        z.write_all(br#"<map><int name="desktop_grid_cols" value="6"/><set name="hidden_apps"><string>p/.C</string></set><string>ignore</string></map>"#).unwrap();
        let result =
            nova(&json!({"data":B64.encode(z.finish().unwrap().into_inner()),"dir":dir.path()}))
                .unwrap();
        assert_eq!(result["folders"]["14"], json!(["Tools", 1, 2, 3, -100]));
        assert_eq!(result["items"][0][4], 14);
        assert_eq!(result["items"][1][4], -101);
        assert_eq!(result["cols"], 6);
        assert_eq!(result["hidden"], json!(["p/.C"]));
    }
}
