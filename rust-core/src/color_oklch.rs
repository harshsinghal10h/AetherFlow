use serde_json::{Value, json};
pub fn palette(a: &Value) -> Value {
    let rgb = a.as_i64().unwrap_or(0) as u32;
    let linear = |n: u32| {
        let c = ((rgb >> n) & 255) as f64 / 255.;
        if c <= 0.04045 {
            c / 12.92
        } else {
            ((c + 0.055) / 1.055).powf(2.4)
        }
    };
    let (r, g, b) = (linear(16), linear(8), linear(0));
    let l = (0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b).cbrt();
    let m = (0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b).cbrt();
    let s = (0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b).cbrt();
    let x = 1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s;
    let y = 0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s;
    let lum = r * 0.2126 + g * 0.7152 + b * 0.0722;
    let black = (lum + 0.05) / 0.05;
    let white = 21. / black;
    json!({"light":black>white,"contrast":black.max(white),"l":0.2104542553*l+0.793617785*m-0.0040720468*s,"c":x.hypot(y),"h":y.atan2(x)})
}
