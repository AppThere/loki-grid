//! GridCraft's own: what a cell gets is what `sheet.read` gives back.

use super::*;

#[test]
fn a_value_typed_into_a_cell_is_read_back() {
    let s = loki_session_new();
    let r = call(s, "engine.execute", Some(r#"{"command":"cell.set","params":{"cell":"B2","input":"=6*7"}}"#));
    assert_eq!(r["ok"], true, "{r}");
    let r = call(s, "sheet.read", Some(r#"{"range":"A1:C3"}"#));
    assert_eq!(r["ok"], true, "{r}");
    assert!(r["result"].to_string().contains("42"), "{r}");
    assert_eq!(call(s, "loki.surface", None)["result"]["kind"], "cells");
    unsafe { loki_session_free(s) };
}

#[test]
fn a_toggle_shows_as_on_after_it_is_turned_on() {
    let s = loki_session_new();
    let on = |s| call(s, "loki.commandState", None)["result"]["on"].clone();
    assert!(!on(s).as_array().unwrap().iter().any(|v| v == "home.bold"), "{}", on(s));
    let r = call(s, "engine.execute", Some(r#"{"command":"home.bold","params":{}}"#));
    assert_eq!(r["ok"], true, "{r}");
    assert!(on(s).as_array().unwrap().iter().any(|v| v == "home.bold"), "{}", on(s));
    // Every id `on` names is one `toggles` lists, and an engine command.
    let st = call(s, "loki.commandState", None)["result"].clone();
    let toggles: Vec<&str> = st["toggles"].as_array().unwrap().iter().filter_map(Value::as_str).collect();
    let commands = call(s, "engine.commands", None)["result"].to_string();
    for id in &toggles {
        assert!(commands.contains(&format!("\"{id}\"")), "{id} is not an engine command");
    }
    for id in st["on"].as_array().unwrap().iter().filter_map(Value::as_str) {
        assert!(toggles.contains(&id), "{id} is on but not listed as a toggle");
    }
    unsafe { loki_session_free(s) };
}

#[test]
fn a_command_that_wants_a_file_asks_the_window_for_one() {
    let s = loki_session_new();
    let r = call(s, "engine.execute", Some(r#"{"command":"file.open","params":{}}"#));
    assert_eq!(r["ok"], true, "{r}");
    let q = call(s, "loki.uiRequests", None)["result"].clone();
    assert_eq!(q[0]["dialog"], "open", "{q}");
    assert_eq!(q[0]["command"], "file.open", "{q}");
    // Reading them clears them.
    assert_eq!(call(s, "loki.uiRequests", None)["result"], json!([]));
    unsafe { loki_session_free(s) };
}

#[test]
fn hiding_gridlines_changes_what_the_view_reports() {
    let s = loki_session_new();
    assert_eq!(call(s, "loki.view", None)["result"]["gridlines"], true);
    let r = call(s, "engine.execute", Some(r#"{"command":"view.gridlines","params":{"on":false}}"#));
    assert_eq!(r["ok"], true, "{r}");
    assert_eq!(call(s, "loki.view", None)["result"]["gridlines"], false);
    unsafe { loki_session_free(s) };
}

/// A fresh path for a workbook in the system's temporary folder.
fn temp_xlsx(name: &str) -> String {
    let dir = std::env::temp_dir().join(format!("loki-grid-ffi-{}-{name}", std::process::id()));
    std::fs::create_dir_all(&dir).unwrap();
    dir.join("book.xlsx").to_string_lossy().into_owned()
}

fn dirty(s: *mut LokiSession) -> bool {
    let r = call(s, "engine.execute", Some(r#"{"command":"file.info","params":{}}"#));
    r["result"]["dirty"].as_bool().unwrap()
}

#[test]
fn a_held_save_counts_as_saved_only_once_confirmed() {
    let s = loki_session_new();
    call(s, "engine.execute", Some(r#"{"command":"cell.set","params":{"cell":"A1","input":"7"}}"#));
    let path = temp_xlsx("held");
    let params = json!({"command": "file.saveAs", "params": {"path": path}}).to_string();
    assert_eq!(call(s, "engine.execute", Some(&params))["ok"], true);
    let info = call(s, "engine.execute", Some(r#"{"command":"file.info","params":{}}"#))["result"].clone();
    assert_eq!(info["path"], json!(path), "{info}");
    assert!(!dirty(s), "the engine has it saved");
    let held = call(s, "loki.holdUnsaved", None)["result"].clone();
    assert_eq!(held["keepsAll"], true, "{held}");
    assert!(dirty(s), "unsaved while the copy is on its way");
    let r = call(s, "loki.confirmSaved", Some(&held.to_string()));
    assert_eq!(r["result"]["saved"], true, "{r}");
    assert!(!dirty(s));
    // The token is used up.
    assert_eq!(call(s, "loki.confirmSaved", Some(&held.to_string()))["result"]["saved"], false);
    unsafe { loki_session_free(s) };
}

#[test]
fn a_change_made_while_a_save_was_copied_leaves_it_unsaved() {
    let s = loki_session_new();
    let path = temp_xlsx("changed");
    let params = json!({"command": "file.saveAs", "params": {"path": path}}).to_string();
    assert_eq!(call(s, "engine.execute", Some(&params))["ok"], true);
    let held = call(s, "loki.holdUnsaved", None)["result"].clone();
    call(s, "engine.execute", Some(r#"{"command":"cell.set","params":{"cell":"A1","input":"8"}}"#));
    assert_eq!(call(s, "loki.confirmSaved", Some(&held.to_string()))["result"]["saved"], false);
    assert!(dirty(s));
    unsafe { loki_session_free(s) };
}

#[test]
fn a_save_in_a_format_that_keeps_less_is_held_as_not_keeping_all() {
    let s = loki_session_new();
    call(s, "engine.execute", Some(r#"{"command":"cell.set","params":{"cell":"A1","input":"7"}}"#));
    let path = temp_xlsx("csv").replace(".xlsx", ".csv");
    let params = json!({"command": "file.saveAs", "params": {"path": path}}).to_string();
    assert_eq!(call(s, "engine.execute", Some(&params))["ok"], true);
    let held = call(s, "loki.holdUnsaved", None)["result"].clone();
    assert_eq!(held["keepsAll"], false, "{held}");
    assert_eq!(call(s, "loki.confirmSaved", Some(&held.to_string()))["result"]["saved"], false);
    assert!(dirty(s));
    unsafe { loki_session_free(s) };
}

/// Each setting reads back in `loki.formValues` as its command takes it, so a form started from them sets the same
/// again.
#[test]
fn form_values_read_back_as_their_commands_take_them() {
    let s = loki_session_new();
    let set = [
        ("home.fontName", r#"{"name":"Georgia"}"#, "fontName", json!("Georgia")),
        ("home.fontSize", r#"{"size":14}"#, "fontSize", json!(14.0)),
        ("home.fontColor", r##"{"color":"#C00000"}"##, "fontColor", json!("#C00000")),
        ("home.fillColor", r##"{"color":"#FFFF00"}"##, "fillColor", json!("#FFFF00")),
        ("home.numberFormat", r#"{"code":"0.00"}"#, "numberFormat", json!("0.00")),
        ("home.orientation", r#"{"angle":45}"#, "angle", json!(45)),
        ("home.columnWidth", r#"{"width":120}"#, "columnWidth", json!(120.0)),
        ("home.rowHeight", r#"{"height":40}"#, "rowHeight", json!(40.0)),
        ("sheet.rename", r#"{"name":"Budget"}"#, "sheetName", json!("Budget")),
        ("sheet.tabColor", r##"{"color":"#00B050"}"##, "tabColor", json!("#00B050")),
        ("view.zoom", r#"{"percent":150}"#, "zoom", json!(150)),
        ("pageLayout.orientation", r#"{"orientation":"landscape"}"#, "orientation", json!("landscape")),
    ];
    let before = call(s, "engine.execute", Some(r#"{"command":"loki.formValues"}"#))["result"].clone();
    for (command, params, _, _) in &set {
        assert_eq!(call(s, "engine.execute", Some(&format!(r#"{{"command":"{command}","params":{params}}}"#)))["ok"], true, "{command}");
    }
    let values = call(s, "engine.execute", Some(r#"{"command":"loki.formValues"}"#))["result"].clone();
    for (command, _, field, expected) in &set {
        assert_ne!(before[*field], *expected, "{command}: the blank workbook already had it");
        assert_eq!(values[*field], *expected, "{command} reads back as {field}: {values}");
    }
    unsafe { loki_session_free(s) };
}
