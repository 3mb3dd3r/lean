//! Windows 11 acrylic: the desktop behind the launcher shows through, blurred and darkened by
//! the system (DWM does the blur, so it costs the launcher nothing). Older Windows refuses the
//! backdrop and the launcher keeps its painted, opaque background.

use raw_window_handle::{HasWindowHandle, RawWindowHandle};
use windows_sys::Win32::Foundation::HWND;
use windows_sys::Win32::Graphics::Dwm::{
    DwmSetWindowAttribute, DWMSBT_NONE, DWMSBT_TRANSIENTWINDOW, DWMWA_SYSTEMBACKDROP_TYPE, DWMWA_USE_IMMERSIVE_DARK_MODE,
    DWMWA_WINDOW_CORNER_PREFERENCE, DWMWCP_ROUND,
};

/// Turns the acrylic backdrop on or off (on also asks for the dark variant and rounded window
/// corners). Returns false when this Windows has no system backdrop.
pub fn set(window: &impl HasWindowHandle, on: bool) -> bool {
    let Ok(handle) = window.window_handle() else { return false };
    let RawWindowHandle::Win32(h) = handle.as_raw() else { return false };
    let hwnd = h.hwnd.get() as HWND;
    if on {
        attribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, 1);
        attribute(hwnd, DWMWA_WINDOW_CORNER_PREFERENCE, DWMWCP_ROUND);
    }
    attribute(hwnd, DWMWA_SYSTEMBACKDROP_TYPE, if on { DWMSBT_TRANSIENTWINDOW } else { DWMSBT_NONE })
}

fn attribute(hwnd: HWND, attribute: i32, value: i32) -> bool {
    // SAFETY: hwnd is eframe's live window; these attributes take a 4-byte value by pointer.
    unsafe { DwmSetWindowAttribute(hwnd, attribute as u32, &value as *const i32 as *const _, 4) >= 0 }
}
