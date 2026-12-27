//! Plain Rust logic of Rust Browser.
//!
//! This crate has no GUI dependency, so it builds and tests on any machine.
//! The app crate uses it to turn typed text into a URL and to read the
//! messages that the web view sends to Rust.

/// The HTML of the small address bar. It is markup only: every action it
/// takes is a text message that Rust reads and acts on.
pub const CHROME_HTML: &str = include_str!("chrome.html");

/// JavaScript that the app adds to every page it shows.
///
/// It only reports key presses to Rust. Rust does the work.
pub const KEY_SCRIPT: &str = r#"
(function () {
  if (window.__rustBrowserKeys) return;
  window.__rustBrowserKeys = true;
  window.addEventListener('keydown', function (e) {
    var k = e.key;
    var send = function (cmd) { e.preventDefault(); window.ipc.postMessage(cmd); };
    if (e.ctrlKey && !e.shiftKey && !e.altKey && (k === 'l' || k === 'L')) send('focus-url');
    else if (e.ctrlKey && (k === 'r' || k === 'R')) send('reload');
    else if (k === 'F5') send('reload');
    else if (e.altKey && k === 'ArrowLeft') send('back');
    else if (e.altKey && k === 'ArrowRight') send('forward');
  }, true);
})();
"#;

/// One action that the app must do on the web view.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Command {
    /// Go back in the history.
    Back,
    /// Go forward in the history.
    Forward,
    /// Load the current page again.
    Reload,
    /// Show the address bar and put the cursor in it.
    FocusUrlBar,
    /// Hide the address bar and give the focus back to the page.
    BlurUrlBar,
    /// Load this URL. It is already normalized.
    Navigate(String),
}

/// Reads a message from the web view.
///
/// The format is a plain text word, then a space and the payload:
/// `"back"`, `"forward"`, `"reload"`, `"focus-url"`, `"blur-url"`,
/// `"navigate https://example.com"`.
pub fn parse_message(raw: &str) -> Option<Command> {
    let raw = raw.trim();
    match raw {
        "back" => Some(Command::Back),
        "forward" => Some(Command::Forward),
        "reload" => Some(Command::Reload),
        "focus-url" => Some(Command::FocusUrlBar),
        "blur-url" => Some(Command::BlurUrlBar),
        _ => {
            let url = raw.strip_prefix("navigate ")?;
            normalize_url(url).map(Command::Navigate)
        }
    }
}

/// Turns what the user typed into a URL.
///
/// * `"example.com"` becomes `"https://example.com/"`.
/// * `"http://example.com"` stays as it is.
/// * `"localhost:8080"` gets `http://`, because local servers rarely have TLS.
/// * `"hello world"` becomes a web search, because it is not a URL.
/// * An empty string returns `None`.
pub fn normalize_url(input: &str) -> Option<String> {
    let text = input.trim();
    if text.is_empty() {
        return None;
    }

    // A real scheme, for example https:, file: or about:.
    if let Some((scheme, _rest)) = text.split_once(':') {
        if matches!(
            scheme.to_ascii_lowercase().as_str(),
            "http" | "https" | "file" | "about" | "data" | "view-source"
        ) {
            return Some(text.to_string());
        }
    }

    let looks_local = text.starts_with("localhost")
        || text.starts_with("127.0.0.1")
        || text.starts_with("0.0.0.0")
        || text.starts_with("[::1]");

    let has_space = text.chars().any(char::is_whitespace);
    let is_host_like = !has_space
        && (text.contains('.') || looks_local || text.contains(":") || text.starts_with("xn--"));

    if has_space || !is_host_like {
        return Some(search_url(text));
    }

    let scheme = if looks_local { "http://" } else { "https://" };
    let full = format!("{scheme}{text}");

    // A bare host name needs a trailing slash to count as a valid URL.
    // A port or a path means the text is a full authority already.
    if text.contains('/') || text.contains('?') || text.contains('#') || text.contains(':') {
        Some(full)
    } else {
        Some(format!("{full}/"))
    }
}

/// The page where a query goes with the built-in search key.
pub fn search_url(query: &str) -> String {
    let mut encoded = String::with_capacity(query.len() + 32);
    for byte in query.trim().as_bytes() {
        match byte {
            b'a'..=b'z' | b'A'..=b'Z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                encoded.push(*byte as char)
            }
            b' ' => encoded.push('+'),
            _ => encoded.push_str(&format!("%{byte:02X}")),
        }
    }
    format!("https://duckduckgo.com/?q={encoded}")
}

/// Makes a Rust string safe to put inside a JavaScript string literal.
pub fn js_string(value: &str) -> String {
    let mut out = String::with_capacity(value.len() + 2);
    out.push('"');
    for ch in value.chars() {
        match ch {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            '<' => out.push_str("\\u003c"),
            '>' => out.push_str("\\u003e"),
            '&' => out.push_str("\\u0026"),
            c if (c as u32) < 0x20 => out.push_str(&format!("\\u{:04x}", c as u32)),
            c => out.push(c),
        }
    }
    out.push('"');
    out
}

/// Picks the starting URL from the command line (`browser example.com`).
pub fn start_url(args: &[String]) -> String {
    args.iter()
        .skip(1)
        .find(|arg| !arg.starts_with('-'))
        .and_then(|arg| normalize_url(arg))
        .unwrap_or_else(|| "about:blank".to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn keeps_full_urls() {
        assert_eq!(
            normalize_url("https://example.com/a?b=c").unwrap(),
            "https://example.com/a?b=c"
        );
        assert_eq!(normalize_url("file:///tmp/x.html").unwrap(), "file:///tmp/x.html");
    }

    #[test]
    fn adds_https_to_a_host() {
        assert_eq!(normalize_url("example.com").unwrap(), "https://example.com/");
        assert_eq!(
            normalize_url("  example.com/docs  ").unwrap(),
            "https://example.com/docs"
        );
    }

    #[test]
    fn uses_http_for_local_hosts() {
        assert_eq!(normalize_url("localhost:8080").unwrap(), "http://localhost:8080");
        assert_eq!(normalize_url("127.0.0.1:3000/x").unwrap(), "http://127.0.0.1:3000/x");
    }

    #[test]
    fn sends_plain_words_to_search() {
        assert_eq!(
            normalize_url("rust webview").unwrap(),
            "https://duckduckgo.com/?q=rust+webview"
        );
        assert!(normalize_url("hello").unwrap().starts_with("https://duckduckgo.com/?q="));
    }

    #[test]
    fn rejects_empty_input() {
        assert_eq!(normalize_url(""), None);
        assert_eq!(normalize_url("   "), None);
    }

    #[test]
    fn reads_messages() {
        assert_eq!(parse_message("back"), Some(Command::Back));
        assert_eq!(parse_message(" forward "), Some(Command::Forward));
        assert_eq!(parse_message("reload"), Some(Command::Reload));
        assert_eq!(parse_message("focus-url"), Some(Command::FocusUrlBar));
        assert_eq!(
            parse_message("navigate example.com"),
            Some(Command::Navigate("https://example.com/".into()))
        );
        assert_eq!(parse_message("navigate   "), None);
        assert_eq!(parse_message("what"), None);
    }

    #[test]
    fn escapes_javascript_strings() {
        assert_eq!(js_string("a\"b\\c"), "\"a\\\"b\\\\c\"");
        assert_eq!(js_string("</script>"), "\"\\u003c/script\\u003e\"");
    }

    #[test]
    fn reads_the_start_url() {
        let args = vec!["browser".to_string(), "example.com".to_string()];
        assert_eq!(start_url(&args), "https://example.com/");
        let empty = vec!["browser".to_string()];
        assert_eq!(start_url(&empty), "about:blank");
    }
}
