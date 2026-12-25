//! Reads the `==UserScript==` header and decides which pages a script runs on.

/// Values of one header key, such as `match` or `name`.
fn values<'a>(source: &'a str, key: &'a str) -> impl Iterator<Item = &'a str> + 'a {
    source
        .lines()
        .map(str::trim)
        .skip_while(|l| *l != "// ==UserScript==")
        .take_while(|l| *l != "// ==/UserScript==")
        .filter_map(move |l| {
            let rest = l.strip_prefix("//")?.trim_start().strip_prefix('@')?;
            let (k, v) = rest.split_once(char::is_whitespace)?;
            (k == key).then(|| v.trim())
        })
}

pub fn name(source: &str) -> &str {
    values(source, "name").next().unwrap_or("Unnamed script")
}

/// `*` stands for any run of characters.
fn glob(pattern: &str, text: &str) -> bool {
    let (p, t) = (pattern.as_bytes(), text.as_bytes());
    let (mut i, mut j, mut back) = (0, 0, None::<(usize, usize)>);
    while j < t.len() {
        if i < p.len() && p[i] == b'*' {
            back = Some((i, j));
            i += 1;
        } else if i < p.len() && p[i] == t[j] {
            i += 1;
            j += 1;
        } else if let Some((star, from)) = back {
            back = Some((star, from + 1));
            i = star + 1;
            j = from + 1;
        } else {
            return false;
        }
    }
    p[i..].iter().all(|&c| c == b'*')
}

/// Splits a web address into scheme, host without port, and path.
fn split(url: &str) -> Option<(&str, &str, &str)> {
    let (scheme, rest) = url.split_once("://")?;
    let end = rest.find(['/', '?', '#']).unwrap_or(rest.len());
    let (authority, path) = rest.split_at(end);
    let host = authority.rsplit('@').next()?.split(':').next()?;
    Some((scheme, host, if path.is_empty() { "/" } else { path }))
}

/// `@match` rules are checked part by part, so a host cannot be faked in a path.
fn matches(pattern: &str, url: &str) -> bool {
    let Some((scheme, host, path)) = split(url) else {
        return false;
    };
    if scheme != "http" && scheme != "https" {
        return false;
    }
    if pattern == "<all_urls>" {
        return true;
    }
    let Some((want_scheme, rest)) = pattern.split_once("://") else {
        return false;
    };
    let Some(slash) = rest.find('/') else {
        return false;
    };
    let (want_host, want_path) = rest.split_at(slash);
    let host = host.to_ascii_lowercase();
    let host_ok = match want_host.strip_prefix("*.") {
        Some(base) => host == base || host.ends_with(&format!(".{base}")),
        None => want_host == "*" || want_host == host,
    };
    (want_scheme == "*" || want_scheme == scheme) && host_ok && glob(want_path, path)
}

/// A script with no `@match` or `@include` runs on every web page.
pub fn applies(source: &str, url: &str) -> bool {
    if !(url.starts_with("http://") || url.starts_with("https://")) {
        return false;
    }
    if values(source, "exclude").any(|p| glob(p, url)) {
        return false;
    }
    let mut ruled = false;
    for p in values(source, "match") {
        ruled = true;
        if matches(p, url) {
            return true;
        }
    }
    for p in values(source, "include") {
        ruled = true;
        if glob(p, url) {
            return true;
        }
    }
    !ruled
}

#[cfg(test)]
mod tests {
    use super::*;

    fn script(rules: &str) -> String {
        format!("// ==UserScript==\n// @name  Test\n{rules}\n// ==/UserScript==\nalert(1)")
    }

    #[test]
    fn reads_name() {
        assert_eq!(name(&script("")), "Test");
        assert_eq!(name("alert(1)"), "Unnamed script");
    }

    #[test]
    fn match_checks_the_real_host() {
        let s = script("// @match *://*.example.com/*");
        assert!(applies(&s, "https://example.com/"));
        assert!(applies(&s, "http://a.example.com:8080/x?y=1"));
        assert!(!applies(&s, "https://evil.com/?u=.example.com/"));
        assert!(!applies(&s, "https://notexample.com/"));
        assert!(!applies(&s, "https://example.com@evil.com/"));
    }

    #[test]
    fn include_exclude_and_default() {
        let s = script("// @include https://x.org/*\n// @exclude *private*");
        assert!(applies(&s, "https://x.org/a"));
        assert!(!applies(&s, "https://x.org/private"));
        assert!(!applies(&s, "https://y.org/"));
        assert!(applies(&script(""), "https://y.org/"));
        assert!(!applies(&script(""), "about:blank"));
    }
}
