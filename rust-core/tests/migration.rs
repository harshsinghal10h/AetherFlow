use aetherflow_core::{backup_codec, layout_solver};
use base64::{Engine, engine::general_purpose::STANDARD};
use serde_json::json;
use std::io::{Cursor, Write};

#[test]
fn desktop_and_dock_records_from_sqlite() {
    let dir = tempfile::tempdir().unwrap();
    let path = dir.path().join("layout.db");
    {
        let db = rusqlite::Connection::open(&path).unwrap();
        db.execute_batch(
            "
            CREATE TABLE favorites (intent TEXT, screen INTEGER, cellX INTEGER,
                cellY INTEGER, container INTEGER, itemType INTEGER);
            INSERT INTO favorites VALUES
                ('#Intent;component=demo.reader/.Main;end', 2, 1, 3, -100, 0),
                ('#Intent;component=demo.music/.Main;end', 0, 1, 0, -101, 0),
                ('not an app', 3, 6, 9, -100, 4);
        ",
        )
        .unwrap();
    }
    let mut zip = zip::ZipWriter::new(Cursor::new(Vec::new()));
    zip.start_file(
        "databases/launcher.db",
        zip::write::SimpleFileOptions::default(),
    )
    .unwrap();
    zip.write_all(&std::fs::read(&path).unwrap()).unwrap();
    let data = STANDARD.encode(zip.finish().unwrap().into_inner());
    let result = backup_codec::nova(&json!({"data":data,"dir":dir.path()})).unwrap();
    assert_eq!(
        result["items"],
        json!([
            ["demo.reader/.Main", 2, 1, 3, -100],
            ["demo.music/.Main", 0, 1, 0, -101]
        ])
    );
    assert_eq!(std::fs::read_dir(dir.path()).unwrap().count(), 1);
}

#[test]
fn rejects_invalid_archives() {
    let bad = STANDARD.encode("invalid backup");
    assert!(backup_codec::nova(&json!({"data":bad})).is_err());
}

#[test]
fn all_grid_sizes_stay_inside_bounds() {
    for cols in 3..=12 {
        for rows in 4..=12 {
            for n in 0..24 {
                let r = layout_solver::fit(&json!({
                    "cols":2*cols,"rows":2*rows,"x":n,"y":23-n,
                    "taken":[[0,0,4,4],[2,4,2,2]]
                }));
                let x = r[0].as_i64().unwrap();
                let y = r[1].as_i64().unwrap();
                assert!(x >= 0 && y >= 0 && x + 2 <= cols * 2 && y + 2 <= rows * 2);
                assert!(!(x < 4 && y < 4));
                assert!(!(x < 4 && x + 2 > 2 && y < 6 && y + 2 > 4));
            }
        }
    }
}
