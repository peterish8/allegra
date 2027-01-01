//! Where the window was when it last closed: its size, its spot on the desktop and the page it showed.

use crate::{clean_path, data_dir};
use serde_json::{json, Value};

#[derive(Debug, Clone, PartialEq)]
pub struct Place {
    pub x: i32,
    pub y: i32,
    /// In logical pixels, so the window keeps its size on a screen with another scale.
    pub w: f64,
    pub h: f64,
    pub maximized: bool,
    pub path: String,
}

impl Place {
    pub fn load() -> Option<Self> {
        Self::read(&std::fs::read_to_string(data_dir().join("place.json")).ok()?)
    }

    pub fn save(&self) {
        let _ = std::fs::create_dir_all(data_dir());
        let _ = std::fs::write(data_dir().join("place.json"), self.write());
    }

    fn write(&self) -> String {
        json!({"x": self.x, "y": self.y, "w": self.w, "h": self.h, "maximized": self.maximized, "path": self.path}).to_string()
    }

    fn read(text: &str) -> Option<Self> {
        let v: Value = serde_json::from_str(text).ok()?;
        let int = |k: &str| v[k].as_i64().and_then(|n| i32::try_from(n).ok());
        let size = |k: &str| v[k].as_f64().filter(|n| (300.0..=16_000.0).contains(n));
        Some(Self {
            x: int("x")?,
            y: int("y")?,
            w: size("w")?,
            h: size("h")?,
            maximized: v["maximized"].as_bool().unwrap_or(false),
            path: v["path"].as_str().and_then(page).unwrap_or_else(|| "/".into()),
        })
    }

    /// Whether enough of the title bar would be on one of these screens to take hold of it. A screen
    /// may have been unplugged since.
    pub fn reachable(&self, screens: &[(i32, i32, u32, u32)]) -> bool {
        let (x, y) = (self.x + 80, self.y + 16);
        screens.iter().any(|&(sx, sy, sw, sh)| {
            x >= sx && y >= sy && x < sx + sw as i32 && y < sy + sh as i32
        })
    }
}

/// The page of `url` worth coming back to, if it is one of the site's own. Invites and sign-in are
/// done once, so they are never opened again by themselves.
pub fn page_of(url: &str, site: &str) -> Option<String> {
    let rest = url.strip_prefix(site.trim_end_matches('/'))?;
    if !rest.is_empty() && !rest.starts_with(['/', '?', '#']) {
        return None;
    }
    page(rest.split(['?', '#']).next()?)
}

fn page(path: &str) -> Option<String> {
    let path = clean_path(path)?;
    let once = ["/api", "/auth", "/luvlink/join", "/blend/join"];
    (path.len() < 300 && !once.iter().any(|o| path.starts_with(o))).then_some(path)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn place() -> Place {
        Place { x: 100, y: 50, w: 1280.0, h: 820.0, maximized: false, path: "/playlist/abc".into() }
    }

    #[test]
    fn comes_back_as_it_was_saved() {
        assert_eq!(Place::read(&place().write()), Some(place()));
    }

    #[test]
    fn broken_or_silly_files_are_ignored() {
        assert_eq!(Place::read("{"), None);
        assert_eq!(Place::read(r#"{"x":1,"y":1,"w":2,"h":2}"#), None);
        let odd = Place::read(r#"{"x":1,"y":1,"w":900,"h":700,"path":"https://evil.example"}"#);
        assert_eq!(odd.map(|p| p.path), Some("/".into()));
    }

    #[test]
    fn only_the_sites_own_pages_are_kept() {
        let site = "https://allegravibe.vercel.app";
        let page = |u: &str| page_of(u, site);
        assert_eq!(page("https://allegravibe.vercel.app/liked?x=1#y"), Some("/liked".into()));
        assert_eq!(page("https://allegravibe.vercel.app"), Some("/".into()));
        assert_eq!(page("https://allegravibe.vercel.app.evil.example/liked"), None);
        assert_eq!(page("https://accounts.google.com/signin"), None);
        assert_eq!(page("https://allegravibe.vercel.app/luvlink/join/ABC123"), None);
    }

    #[test]
    fn a_window_on_a_missing_screen_is_not_reachable() {
        let one = [(0, 0, 1920, 1080)];
        assert!(place().reachable(&one));
        assert!(!Place { x: 2500, ..place() }.reachable(&one));
        assert!(!Place { y: -400, ..place() }.reachable(&one));
    }
}
