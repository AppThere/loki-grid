//! What is GridCraft's own: the session and how methods reach it. A spreadsheet has no page to
//! render: the front end draws the grid itself from `sheet.read` (`loki.surface` says so).

use gridcraft_engine::UiRequest;
use gridcraft_engine::model::{HAlign, SheetViewMode, Underline, VAlign};
use gridcraft_mcp::{Backend, Headless};
use serde_json::{Value, json};

use crate::Rendered;
use crate::forms;
use crate::publish::{self, Held};

pub(crate) struct Inner {
    h: Headless,
    /// What commands asked of the front end since it last read them, each with the command that asked.
    requests: Vec<Value>,
    /// A save on its way to the user's file (`loki.holdUnsaved`).
    held: Held,
}

/// A session with a blank workbook open.
pub(crate) fn new() -> Inner {
    Inner { h: Headless::new(), requests: Vec::new(), held: Held::default() }
}

/// Every control-protocol method the headless backend answers (`engine.commands`, and the read-only commands by
/// id: `sheet.read`, `cell.get`, `document.inspect`, …), `engine.execute`, `loki.view`, and what the kit's saving
/// asks: `file.info`, `loki.holdUnsaved` and `loki.confirmSaved` (see [`publish`]); and `loki.formValues`, what a
/// command's form starts with (see [`forms`]).
///
/// `engine.execute` on the active window runs the command as the desktop front end does, so what it asks of the
/// window (a picker, a dialog, a message) is kept for [`ui_requests`] instead of being dropped or refused, as the
/// headless backend does for callers with no window. A command aimed at another window or workbook
/// (`window` or `doc` in the call) still goes through the headless backend.
pub(crate) fn call(inner: &mut Inner, method: &str, params: Value) -> Result<Value, String> {
    match method {
        "engine.execute" if params.get("window").is_none() && params.get("doc").is_none() => {
            let id = params.get("command").and_then(Value::as_str).ok_or("engine.execute: missing `command`")?.to_string();
            let p = params.get("params").cloned().unwrap_or_else(|| json!({}));
            if !(p.is_object() || p.is_null()) {
                return Err(format!("engine.execute: `params` of `{id}` must be an object"));
            }
            let p = if p.is_null() { json!({}) } else { p };
            if id == "file.info" {
                return Ok(publish::info(&inner.h.session));
            }
            if id == "loki.formValues" {
                return Ok(forms::values(&inner.h.session));
            }
            let result = inner.h.session.execute(&id, p).map_err(|e| e.to_string());
            let asked = inner.h.session.take_ui_requests();
            inner.requests.extend(asked.into_iter().map(|q| request_json(&id, q)));
            result
        }
        "loki.view" => Ok(view(inner)),
        "loki.holdUnsaved" => Ok(publish::hold(&mut inner.held, &mut inner.h.session)),
        "loki.confirmSaved" => Ok(publish::confirm(&mut inner.held, &mut inner.h.session, &params)),
        _ => inner.h.call(method, params),
    }
}

/// One request as the front end reads it: what to show, and the command that asked for it, so a picker's answer
/// can go back to that command (`file.open` and `data.getData` both ask for a file to open).
fn request_json(command: &str, q: UiRequest) -> Value {
    match q {
        UiRequest::Dialog(name, params) => json!({"dialog": name, "params": params, "command": command}),
        UiRequest::Message(text) => json!({"message": text, "command": command}),
        UiRequest::EditCell(text) => json!({"editCell": text, "command": command}),
        UiRequest::InsertName(name) => json!({"insertName": name, "command": command}),
        UiRequest::OpenUrl(url) => json!({"openUrl": url, "command": command}),
    }
}

/// What commands asked the front end to do since the last call, oldest first; reading them clears them.
/// `{"dialog": name, "params": {…}, "command": id}`, `{"message": text, …}`, `{"editCell": text|null, …}`,
/// `{"insertName": name, …}` or `{"openUrl": url, …}`.
pub(crate) fn ui_requests(inner: &mut Inner) -> Value {
    Value::Array(std::mem::take(&mut inner.requests))
}

/// Which toggles are on, by command id: the same sources the desktop ribbon reads (the active cell's style, the
/// active sheet's and workbook's display flags, the application's options).
pub(crate) fn on(inner: &mut Inner) -> Vec<&'static str> {
    let s = &inner.h.session;
    let mut on = Vec::new();
    let mut set = |id: &'static str, v: bool| {
        if v {
            on.push(id);
        }
    };
    set("view.formulaBar", s.prefs.formula_bar);
    set("view.ruler", !s.hide_ruler);
    set("edit.formatPainter", s.format_painter.is_some());
    let Some(d) = s.active() else { return on };
    set("view.showSheetTabs", d.wb.view.show_sheet_tabs);
    set("view.showHorizontalScrollBar", d.wb.view.show_horizontal_scroll);
    set("view.showVerticalScrollBar", d.wb.view.show_vertical_scroll);
    let Some(sh) = d.wb.active() else { return on };
    set("view.gridlines", sh.show_gridlines);
    set("view.headings", sh.show_headings);
    set("view.showZeros", sh.show_zeros);
    set("view.showOutlineSymbols", sh.show_outline_symbols);
    set("view.rightToLeft", sh.right_to_left);
    set("pageLayout.printGridlines", sh.print.gridlines);
    set("pageLayout.printHeadings", sh.print.headings);
    set("view.normal", sh.view == SheetViewMode::Normal);
    set("view.pageLayout", sh.view == SheetViewMode::PageLayout);
    set("view.pageBreakPreview", sh.view == SheetViewMode::PageBreakPreview);
    let st = d.wb.styles.get(sh.style_id(d.selection.active));
    set("home.bold", st.font.bold);
    set("home.italic", st.font.italic);
    set("home.underline", st.font.underline != Underline::None);
    set("home.strikethrough", st.font.strike);
    set("home.wrapText", st.align.wrap);
    set("home.alignLeft", st.align.h == HAlign::Left);
    set("home.alignCenter", st.align.h == HAlign::Center);
    set("home.alignRight", st.align.h == HAlign::Right);
    set("home.alignTop", st.align.v == VAlign::Top);
    set("home.alignMiddle", st.align.v == VAlign::Center);
    set("home.alignBottom", st.align.v == VAlign::Bottom);
    on
}

/// Every command [`on`] can name: a button for one shows whether it is on, off as well as on.
pub(crate) const TOGGLES: &[&str] = &[
    "view.formulaBar",
    "view.ruler",
    "edit.formatPainter",
    "view.showSheetTabs",
    "view.showHorizontalScrollBar",
    "view.showVerticalScrollBar",
    "view.gridlines",
    "view.headings",
    "view.showZeros",
    "view.showOutlineSymbols",
    "view.rightToLeft",
    "pageLayout.printGridlines",
    "pageLayout.printHeadings",
    "view.normal",
    "view.pageLayout",
    "view.pageBreakPreview",
    "home.bold",
    "home.italic",
    "home.underline",
    "home.strikethrough",
    "home.wrapText",
    "home.alignLeft",
    "home.alignCenter",
    "home.alignRight",
    "home.alignTop",
    "home.alignMiddle",
    "home.alignBottom",
];

/// What the front end draws itself and the desktop front end hides or shows by option: `gridlines`, `headings`
/// and `zeros` for the active sheet, `formulaBar` for the window.
fn view(inner: &mut Inner) -> Value {
    let s = &inner.h.session;
    let sheet = s.active().and_then(|d| d.wb.active());
    json!({
        "gridlines": sheet.is_none_or(|sh| sh.show_gridlines),
        "headings": sheet.is_none_or(|sh| sh.show_headings),
        "zeros": sheet.is_none_or(|sh| sh.show_zeros),
        "formulaBar": s.prefs.formula_bar,
    })
}

/// `cells`: the front end draws the active sheet from `sheet.read`; `pages` is the sheet count.
pub(crate) fn surface(inner: &mut Inner) -> Value {
    match inner.h.session.doc() {
        Ok(d) => json!({"kind": "cells", "pages": d.wb.sheets.len(), "current": d.wb.active_sheet()}),
        Err(_) => json!({"kind": "cells", "pages": 0, "current": 0}),
    }
}

pub(crate) fn render(_inner: &mut Inner, _page: u32, _scale: f32, _max_pixels: u64) -> Option<Rendered> {
    None
}
