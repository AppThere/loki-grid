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
