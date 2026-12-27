//! Desktop app: one window with an address bar web view on top and the page
//! web view below it. Both use the web engine of the operating system.

use std::cell::RefCell;
use std::rc::Rc;

use browser_core::{js_string, parse_message, Command, CHROME_HTML, KEY_SCRIPT};
use tao::dpi::{LogicalPosition, LogicalSize};
use tao::event::{Event, WindowEvent};
use tao::event_loop::{ControlFlow, EventLoop};
use tao::window::{Window, WindowBuilder};
use wry::{PageLoadEvent, Rect, WebView, WebViewBuilder};

/// Height of the address bar in logical pixels.
const BAR_HEIGHT: f64 = 40.0;

type Shared = Rc<RefCell<Option<WebView>>>;

/// Runs the window. It returns only when the app fails to start.
pub fn run(start_url: String) -> wry::Result<()> {
    let event_loop = EventLoop::new();
    let window = WindowBuilder::new()
        .with_title("Rust Browser")
        .with_inner_size(LogicalSize::new(1100.0, 760.0))
        .with_min_inner_size(LogicalSize::new(360.0, 240.0))
        .build(&event_loop)
        .expect("could not create the window");

    let chrome: Shared = Rc::new(RefCell::new(None));
    let content: Shared = Rc::new(RefCell::new(None));

    let window_area = area(&window);

    // The address bar web view gets a small strip at the top of the window.
    let bar = WebViewBuilder::new()
        .with_html(CHROME_HTML)
        .with_ipc_handler(ipc_handler(chrome.clone(), content.clone()))
        .with_focused(false)
        .with_bounds(bar_rect(window_area.width))
        .build_as_child(&window)?;
    *chrome.borrow_mut() = Some(bar);

    // The page web view fills the rest of the window.
    let new_window_handler = {
        let content = content.clone();
        move |url: String, _features: wry::NewWindowFeatures| {
            if let Some(page) = content.borrow().as_ref() {
                let _ = page.load_url(&url);
            }
            wry::NewWindowResponse::Deny
        }
    };
    let url_handler = {
        let chrome = chrome.clone();
        move |event: PageLoadEvent, url: String| {
            if matches!(event, PageLoadEvent::Finished) {
                if let Some(bar) = chrome.borrow().as_ref() {
                    let _ = bar.evaluate_script(&format!("setUrl({})", js_string(&url)));
                }
            }
        }
    };
    let page = WebViewBuilder::new()
        .with_url(&start_url)
        .with_initialization_script(KEY_SCRIPT)
        .with_ipc_handler(ipc_handler(chrome.clone(), content.clone()))
        .with_new_window_req_handler(new_window_handler)
        .with_on_page_load_handler(url_handler)
        .with_bounds(page_rect(window_area))
        .build_as_child(&window)?;
    *content.borrow_mut() = Some(page);

    let bar = chrome.clone();
    let page = content.clone();
    event_loop.run(move |event, _, control_flow| {
        *control_flow = ControlFlow::Wait;
        let Event::WindowEvent { event, .. } = event else {
            return;
        };
        match event {
            WindowEvent::Resized(_) | WindowEvent::ScaleFactorChanged { .. } => {
                let window_area = area(&window);
                if let Some(bar) = bar.borrow().as_ref() {
                    let _ = bar.set_bounds(bar_rect(window_area.width));
                }
                if let Some(page) = page.borrow().as_ref() {
                    let _ = page.set_bounds(page_rect(window_area));
                }
            }
            WindowEvent::CloseRequested => *control_flow = ControlFlow::Exit,
            _ => {}
        }
    })
}

/// Reads the messages that the address bar and the page send, and acts on them.
fn ipc_handler(chrome: Shared, content: Shared) -> impl Fn(wry::http::Request<String>) + 'static {
    move |request| {
        if let Some(cmd) = parse_message(request.body()) {
            apply(cmd, &chrome, &content);
        }
    }
}

/// Logically sized inner area of the window.
fn area(window: &Window) -> LogicalSize<f64> {
    window.inner_size().to_logical(window.scale_factor())
}

fn bar_rect(width: f64) -> Rect {
    Rect {
        position: LogicalPosition::new(0.0, 0.0).into(),
        size: LogicalSize::new(width.max(1.0), BAR_HEIGHT).into(),
    }
}

fn page_rect(area: LogicalSize<f64>) -> Rect {
    Rect {
        position: LogicalPosition::new(0.0, BAR_HEIGHT).into(),
        size: LogicalSize::new(
            area.width.max(1.0),
            (area.height - BAR_HEIGHT).max(1.0),
        )
        .into(),
    }
}

/// Does one command on the two web views. This is the only place that acts.
fn apply(cmd: Command, chrome: &Shared, content: &Shared) {
    let content = content.borrow();
    let Some(page) = content.as_ref() else {
        return;
    };
    match cmd {
        Command::Back => {
            let _ = page.go_back();
        }
        Command::Forward => {
            let _ = page.go_forward();
        }
        Command::Reload => {
            let _ = page.reload();
        }
        Command::BlurUrlBar => {
            let _ = page.focus();
        }
        Command::FocusUrlBar => {
            let chrome = chrome.borrow();
            if let Some(bar) = chrome.as_ref() {
                let url = page.url().unwrap_or_default();
                let _ = bar.evaluate_script(&format!("showUrl({})", js_string(&url)));
                let _ = bar.focus();
            }
        }
        Command::Navigate(url) => {
            let _ = page.load_url(&url);
            let _ = page.focus();
        }
    }
}
