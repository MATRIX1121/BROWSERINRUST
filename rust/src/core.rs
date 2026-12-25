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

/// Search page for each engine number used by the settings screen.
pub fn search_url(engine: i32) -> &'static str {
    match engine {
        1 => "https://duckduckgo.com/",
        2 => "https://www.bing.com/search",
        3 => "https://search.brave.com/search",
        _ => "https://www.google.com/search",
    }
}

/// HTML for the new tab page.
pub fn home_page(dark: bool, engine: i32) -> String {
    const SITES: &[(&str, &str)] = &[
        ("YouTube", "https://m.youtube.com"),
        ("Wikipedia", "https://m.wikipedia.org"),
        ("GitHub", "https://github.com"),
        ("Reddit", "https://www.reddit.com"),
        ("Rust", "https://www.rust-lang.org"),
        ("News", "https://news.ycombinator.com"),
        ("Maps", "https://www.openstreetmap.org"),
        ("Weather", "https://wttr.in"),
    ];
    let tiles: String = SITES
        .iter()
        .map(|(name, url)| {
            // The letter stays if the icon cannot load.
            format!(
                "<a href=\"{url}\"><b>{}<img alt=\"\" src=\"{url}/favicon.ico\"></b>{name}</a>",
                &name[..1]
            )
        })
        .collect();
    let (bg, fg, card) = if dark {
        ("#202124", "#e8eaed", "#303134")
    } else {
        ("#ffffff", "#202124", "#f1f3f4")
    };
    let action = search_url(engine);
    // Built-in night or day hills, shown when no picture has been chosen.
    let (sky, far, near, veil) = if dark {
        ("%230b1026", "%231c2550", "%23111733", "rgba(0,0,0,.35)")
    } else {
        ("%23bfe3ff", "%2390c695", "%235fa872", "rgba(255,255,255,.35)")
    };
    let hills = format!(
        "data:image/svg+xml,<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 100 200' preserveAspectRatio='xMidYMid slice'>\
<path fill='{sky}' d='M0 0H100V200H0z'/><path fill='{far}' d='M0 150Q25 120 55 145T100 135V200H0z'/>\
<path fill='{near}' d='M0 175Q35 145 70 172T100 165V200H0z'/></svg>"
    );
    format!(
        "<!doctype html><meta charset=utf-8>\
<meta name=viewport content=\"width=device-width,initial-scale=1\">\
<style>body{{margin:0;min-height:100vh;font-family:sans-serif;color:{fg};text-align:center;\
background:linear-gradient({veil},{veil}),url(https://appbg.invalid/bg) center/cover,url(\"{hills}\") center/cover,{bg}}}\
h1{{margin:0;padding:13vh 0 24px;font-size:34px;font-weight:500}}\
input{{box-sizing:border-box;width:88%;padding:15px 22px;border:0;border-radius:28px;\
background:{card};color:{fg};font-size:16px}}\
nav{{display:grid;grid-template-columns:repeat(4,1fr);gap:22px 4px;padding:34px 12px}}\
a{{color:{fg};text-decoration:none;font-size:12px}}\
b img{{position:absolute;left:11px;top:11px;width:28px;height:28px;border-radius:6px;background:{card}}}\
b{{position:relative;display:block;width:50px;height:50px;line-height:50px;margin:0 auto 8px;border-radius:50%;\
background:{card};font-size:20px;font-weight:500}}</style>\
<h1>Rust Browser</h1>\
<form action=\"{action}\"><input name=q placeholder=\"Search or type web address\"></form>\
<nav>{tiles}</nav>"
    )
}

/// Turns address bar text into a URL to load.
pub fn resolve(input: &str, engine: i32) -> String {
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
        format!("{}?q={}", search_url(engine), encode(s))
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
        assert_eq!(resolve(" example.com/a ", 0), "https://example.com/a");
        assert_eq!(resolve("http://x.org", 0), "http://x.org");
        assert_eq!(resolve("a & b", 0), "https://www.google.com/search?q=a%20%26%20b");
        assert_eq!(resolve("hi", 1), "https://duckduckgo.com/?q=hi");
        assert_eq!(resolve("", 0), "about:blank");
    }

    #[test]
    fn home_page_follows_settings() {
        let h = home_page(true, 2);
        assert!(h.contains("#202124") && h.contains("bing.com") && h.contains("name=q"));
        assert!(home_page(false, 0).contains("google.com"));
    }

    #[test]
    fn parses_hosts_and_plain_lines() {
        let set = parse("# note\n0.0.0.0 0.0.0.0\n0.0.0.0 ads.example.com\ntracker.net # x\n");
        assert_eq!(set.len(), 2);
    }

    #[test]
    fn blocks_only_listed_hosts() {
        assert!(is_blocked("https://ad.doubleclick.net/x"));
        assert!(!is_blocked("https://notadnxs.com/"));
        assert!(!is_blocked("https://example.com/?u=doubleclick.net"));
    }
}
