//! Browser logic in plain Rust, with no Android types.

use std::collections::HashSet;
use std::sync::OnceLock;

/// One domain per line, or hosts-file lines. The cloud build replaces this
/// short list with a much larger public one.
const LIST: &str = include_str!("../blocklist.txt");

/// Entries borrow from the embedded text, so no domain is copied.
fn blocklist() -> &'static HashSet<&'static str> {
    static SET: OnceLock<HashSet<&'static str>> = OnceLock::new();
    SET.get_or_init(|| parse(LIST))
}

fn parse(list: &str) -> HashSet<&str> {
    list.lines()
        .filter_map(|line| line.split('#').next()?.split_whitespace().last())
        .filter(|d| d.contains('.') && *d != "0.0.0.0")
        .collect()
}

/// Original night-sky picture drawn behind the start page.
const SKY: &str = r##"<svg style="position:fixed;inset:0;width:100%;height:100%;z-index:-1" viewBox="0 0 400 800" preserveAspectRatio="xMidYMid slice">
<defs><linearGradient id="s" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#0b1026"/><stop offset="1" stop-color="#3b2d5e"/></linearGradient></defs>
<rect width="400" height="800" fill="url(#s)"/>
<circle cx="318" cy="92" r="30" fill="#fdf3c4"/><circle cx="306" cy="82" r="27" fill="#0f142d"/>
<g fill="#fff"><circle cx="40" cy="60" r="2"/><circle cx="110" cy="130" r="1.5"/><circle cx="190" cy="45" r="1"/><circle cx="250" cy="170" r="2"/><circle cx="70" cy="250" r="1"/><circle cx="360" cy="230" r="1.5"/><circle cx="160" cy="300" r="1"/><circle cx="330" cy="350" r="1"/><circle cx="30" cy="390" r="1.5"/></g>
<path d="M0 640L90 540L160 620L260 500L400 650V800H0Z" fill="#242047"/>
<path d="M0 710L120 620L230 720L320 650L400 710V800H0Z" fill="#141230"/>
</svg>"##;

/// HTML for the start page.
pub fn home_page() -> String {
    const SITES: &[(&str, &str, &str)] = &[
        ("YouTube", "https://m.youtube.com", "#ff4d4d"),
        ("Wikipedia", "https://m.wikipedia.org", "#8a8f98"),
        ("GitHub", "https://github.com", "#8b5cf6"),
        ("Reddit", "https://www.reddit.com", "#ff7a2f"),
        ("Rust", "https://www.rust-lang.org", "#d9822b"),
        ("News", "https://news.ycombinator.com", "#f59e0b"),
    ];
    let tiles: String = SITES
        .iter()
        .map(|(name, url, color)| {
            let letter = &name[..1];
            format!("<a href=\"{url}\"><b style=\"background:{color}\">{letter}</b>{name}</a>")
        })
        .collect();
    format!(
        "<!doctype html><meta charset=utf-8>\
<meta name=viewport content=\"width=device-width,initial-scale=1\">\
<style>body{{margin:0;min-height:100vh;font-family:sans-serif;color:#eef;text-align:center;\
background:transparent}}\
h1{{margin:0;padding:18vh 0 24px;font-size:38px;color:#a5b4fc}}\
input{{width:80%;padding:15px 20px;border:0;border-radius:30px;background:#262b40;color:#fff;font-size:16px}}\
nav{{display:grid;grid-template-columns:repeat(3,1fr);gap:22px;padding:36px 24px}}\
a{{color:#cbd0e8;text-decoration:none;font-size:13px}}\
b{{display:block;width:54px;height:54px;line-height:54px;margin:0 auto 8px;border-radius:18px;\
color:#fff;font-size:22px}}</style>\
<h1>Rust Browser</h1>\
<form action=https://www.google.com/search><input name=q placeholder=\"Search Google\"></form>\
<nav>{tiles}</nav>{SKY}"
    )
}

/// Turns address bar text into a URL to load.
pub fn resolve(input: &str) -> String {
    let s = input.trim();
    if s.is_empty() {
        return "about:blank".to_string();
    }
    let lower = s.to_ascii_lowercase();
    if lower.starts_with("https://") || lower.starts_with("http://") || lower == "about:blank" {
        return s.to_string();
    }
    let host = s.split(['/', '?', '#']).next().unwrap_or("");
    let looks_like_host = !s.contains(char::is_whitespace)
        && host.contains('.')
        && !host.starts_with('.')
        && !host.ends_with('.');
    if looks_like_host {
        format!("https://{s}")
    } else {
        format!("https://www.google.com/search?q={}", encode(s))
    }
}

fn encode(s: &str) -> String {
    s.bytes()
        .map(|b| match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                (b as char).to_string()
            }
            _ => format!("%{b:02X}"),
        })
        .collect()
}

/// True if the URL's host or one of its parent domains is on the list.
pub fn is_blocked(url: &str) -> bool {
    let Some((_, rest)) = url.split_once("://") else {
        return false;
    };
    let authority = rest.split(['/', '?', '#']).next().unwrap_or("");
    let host_port = authority.rsplit('@').next().unwrap_or("");
    let host = host_port.split(':').next().unwrap_or("").to_ascii_lowercase();
    let mut domain = host.as_str();
    loop {
        if blocklist().contains(domain) {
            return true;
        }
        match domain.split_once('.') {
            Some((_, parent)) => domain = parent,
            None => return false,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn resolves_urls_and_searches() {
        assert_eq!(resolve(" example.com/a "), "https://example.com/a");
        assert_eq!(resolve("http://x.org"), "http://x.org");
        assert_eq!(resolve("rust & android"), "https://www.google.com/search?q=rust%20%26%20android");
        assert_eq!(resolve("hello"), "https://www.google.com/search?q=hello");
        assert_eq!(resolve(""), "about:blank");
    }

    #[test]
    fn home_page_has_search_and_sites() {
        let h = home_page();
        assert!(h.contains("name=q"));
        assert!(h.contains("<svg"));
        assert!(h.contains("https://github.com"));
    }

    #[test]
    fn parses_hosts_and_plain_lines() {
        let set = parse("# note\n0.0.0.0 0.0.0.0\n0.0.0.0 ads.example.com\ntracker.net # x\n");
        assert_eq!(set.len(), 2);
        assert!(set.contains("ads.example.com") && set.contains("tracker.net"));
    }

    #[test]
    fn blocks_only_listed_hosts() {
        assert!(is_blocked("https://ad.doubleclick.net/x"));
        assert!(is_blocked("https://adnxs.com:443"));
        assert!(!is_blocked("https://notadnxs.com/"));
        assert!(!is_blocked("https://example.com/?u=doubleclick.net"));
    }
}
