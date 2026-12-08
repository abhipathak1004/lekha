//! Lekha desktop shell. Phase 0: a window with placeholder screens.
//!
//! Tray, recording commands and destroying the WebView when hidden are Phase 3.

// No console window behind the app in release builds on Windows.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

#[tauri::command]
fn app_version() -> &'static str {
    env!("CARGO_PKG_VERSION")
}

fn main() {
    tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![app_version])
        .run(tauri::generate_context!())
        .expect("the Tauri application failed to start");
}
