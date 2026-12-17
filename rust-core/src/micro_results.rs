use regex::Regex;
use serde_json::{Value, json};
use std::sync::LazyLock;
struct Expr<'a>(&'a str);
impl Expr<'_> {
    fn take(&mut self, token: &str) -> bool {
        self.0 = self.0.trim_start();
        if let Some(rest) = self.0.strip_prefix(token) {
            self.0 = rest;
            true
        } else {
            false
        }
    }
    fn eval(&mut self, p: u8, depth: u8) -> Option<f64> {
        if depth > 32 {
            return None;
        }
        let mut lhs = if self.take("-") {
            -self.eval(3, depth + 1)?
        } else if self.take("pi") {
            std::f64::consts::PI
        } else if self.take("e") {
            std::f64::consts::E
        } else {
            let f = ["sqrt", "sin", "cos", "tan", "log", "ln", "abs"]
                .into_iter()
                .find(|s| self.take(s));
            if self.take("(") {
                let v = self.eval(0, depth + 1)?;
                if !self.take(")") {
                    return None;
                }
                match f {
                    Some("sqrt") => v.sqrt(),
                    Some("sin") => v.sin(),
                    Some("cos") => v.cos(),
                    Some("tan") => v.tan(),
                    Some("log") => v.log10(),
                    Some("ln") => v.ln(),
                    Some("abs") => v.abs(),
                    _ => v,
                }
            } else {
                if f.is_some() {
                    return None;
                }
                let n = self
                    .0
                    .bytes()
                    .take_while(|b| b.is_ascii_digit() || *b == b'.')
                    .count();
                let v = self.0[..n].parse().ok()?;
                self.0 = &self.0[n..];
                v
            }
        };
        loop {
            if self.take("%") {
                lhs /= 100.;
                continue;
            }
            let op = self.0.chars().next().unwrap_or(' ');
            let prec = match op {
                '+' | '-' => 1,
                '*' | '/' => 2,
                '^' => 3,
                _ => break,
            };
            if prec < p {
                break;
            }
            self.0 = &self.0[1..];
            let rhs = self.eval(prec + u8::from(op != '^'), depth + 1)?;
            lhs = match op {
                '+' => lhs + rhs,
                '-' => lhs - rhs,
                '*' => lhs * rhs,
                '/' => lhs / rhs,
                _ => lhs.powf(rhs),
            };
        }
        lhs.is_finite().then_some(lhs)
    }
}
fn unit(u: &str) -> Option<(u8, f64, f64)> {
    let (g, k, b) = match u {
        "c" | "°c" => (0, 1., 0.),
        "f" | "°f" => (0, 5. / 9., -32. * 5. / 9.),
        "k" => (0, 1., -273.15),
        "km" => (1, 1000., 0.),
        "m" => (1, 1., 0.),
        "mi" | "miles" | "mile" => (1, 1609.344, 0.),
        "ft" | "feet" => (1, 0.3048, 0.),
        "in" => (1, 0.0254, 0.),
        "cm" => (1, 0.01, 0.),
        "mm" => (1, 0.001, 0.),
        "g" => (2, 1., 0.),
        "kg" => (2, 1000., 0.),
        "oz" => (2, 28.349523125, 0.),
        "lb" | "lbs" => (2, 453.59237, 0.),
        "gb" => (3, 1000., 0.),
        "mb" => (3, 1., 0.),
        "kb" => (3, 0.001, 0.),
        "tb" => (3, 1e6, 0.),
        "s" | "sec" => (4, 1., 0.),
        "min" => (4, 60., 0.),
        "h" | "hr" => (4, 3600., 0.),
        "days" => (4, 86400., 0.),
        "ml" => (5, 1., 0.),
        "l" => (5, 1000., 0.),
        "gal" => (5, 3785.411784, 0.),
        "m2" => (6, 1., 0.),
        "ft2" => (6, 0.09290304, 0.),
        "acre" => (6, 4046.856, 0.),
        "mph" => (7, 1.609344, 0.),
        "km/h" | "kph" => (7, 1., 0.),
        "m/s" => (7, 3.6, 0.),
        "j" => (8, 1., 0.),
        "kj" => (8, 1000., 0.),
        "kcal" => (8, 4184., 0.),
        _ => return None,
    };
    Some((g, k, b))
}
fn display(n: f64) -> String {
    format!("{n:.8}")
        .trim_end_matches('0')
        .trim_end_matches('.')
        .to_owned()
}
static TYPES: LazyLock<Vec<(&str, Regex)>> = LazyLock::new(|| {
    [
        ("email", r"^[^\s@]+@[^\s@]+\.[^\s@]+$"),
        (
            "url",
            r"^(https?://)?[a-z0-9][a-z0-9.-]*\.[a-z]{2,}([/?#]\S*)?$",
        ),
        ("eth", r"^0x[0-9a-f]{40}$"),
        ("btc", r"^(bc1|[13])[a-z0-9]{25,61}$"),
        (
            "parcel",
            r"^(1z[a-z0-9]{16}|[a-z]{2}\d{9}[a-z]{2}|\d{12}|\d{15}|\d{20,22})$",
        ),
        ("phone", r"^\+?[\d ()-]{7,19}$"),
        ("flight", r"^[a-z][a-z0-9] ?\d{1,4}$|^\d[a-z] ?\d{2,4}$"),
        (
            "map",
            r"^\d+ .+ (st|street|road|rd|avenue|ave|lane|drive|blvd)\b.*$",
        ),
        ("sol", r"^[a-z0-9]{32,44}$"),
    ]
    .into_iter()
    .map(|(k, r)| (k, Regex::new(r).unwrap()))
    .collect()
});
pub fn parse(raw: &str) -> Value {
    let raw = raw.trim();
    if raw.is_empty() || raw.len() > 240 {
        return Value::Null;
    }
    let s = raw.to_lowercase();
    if let Some((a, b)) = s.split_once(" to ") {
        let end = a
            .find(|c: char| !c.is_ascii_digit() && !".-+".contains(c))
            .unwrap_or(a.len());
        if let (Ok(v), Some((g, m, t)), Some((h, k, z))) = (
            a[..end].parse::<f64>(),
            unit(a[end..].trim()),
            unit(b.trim()),
        ) {
            let n = (v * m + t - z) / k;
            if g == h && n.is_finite() {
                return json!(["copy", format!("{} {}", display(n), b.trim())]);
            }
        }
    }
    if s.contains(['+', '-', '*', '/', '^', '%', '(']) || s == "pi" || s == "e" {
        let mut e = Expr(&s);
        if let Some(v) = e.eval(0, 0) {
            if e.0.trim().is_empty() {
                return json!(["copy", display(v)]);
            }
        }
    }
    for (kind, re) in TYPES.iter() {
        if re.is_match(&s) {
            return json!([kind, raw]);
        }
    }
    Value::Null
}
