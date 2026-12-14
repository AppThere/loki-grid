//! A save that isn't done until a copy reaches the user's file. On Android and iOS the engine writes a copy in the
//! app's storage and calls the workbook saved; the front end then copies that to the file the user picked, which can
//! fail. `loki.holdUnsaved`, straight after the engine's save, puts the workbook back to unsaved (so closing asks),
//! and `loki.confirmSaved` takes that back once the user's file holds it. The kit's `saveToUsersFile` calls both.

use std::sync::Arc;

use gridcraft_engine::Session;
use gridcraft_engine::model::Workbook;
use serde_json::{Value, json};

/// What a held save wrote: the workbook as it was, to tell whether it has changed since. GridCraft's edits replace the
/// workbook's `Arc` (copy on write), and this one is shared with the session's, so any edit gives a new pointer.
struct Written {
    token: u64,
    uid: u64,
    wb: Arc<Workbook>,
}

/// A session's latest held save. A newer hold replaces the older one, whose confirmation then leaves the workbook
/// unsaved.
#[derive(Default)]
pub(crate) struct Held {
    next: u64,
    written: Option<Written>,
}

/// Marks the active workbook unsaved, and answers `{token, keepsAll}`: the token for `loki.confirmSaved`, and whether
/// the engine had the workbook as saved. Only then can it be confirmed: a copy in a format that keeps less (CSV, a PDF)
/// leaves it unsaved, and `keepsAll` false tells that apart from a change made while copying.
pub(crate) fn hold(held: &mut Held, session: &mut Session) -> Value {
    held.next = held.next.wrapping_add(1);
    let Some(d) = session.active_mut() else {
        held.written = None;
        return json!({"token": held.next, "keepsAll": false});
    };
    let clean = !d.is_dirty();
    held.written = clean.then(|| Written { token: held.next, uid: d.uid, wb: Arc::clone(&d.wb) });
    // Unsaved: `saved` only has to be another workbook than the one on screen.
    d.saved = Arc::new(Workbook::default());
    json!({"token": held.next, "keepsAll": clean})
}

/// Marks the held workbook saved again: only if it is the one on screen and nothing has changed it since. Answers
/// `{saved}`.
pub(crate) fn confirm(held: &mut Held, session: &mut Session, params: &Value) -> Value {
    let token = params.get("token").and_then(Value::as_u64);
    let Some(written) = held.written.take_if(|w| Some(w.token) == token) else {
        return json!({"saved": false});
    };
    let Some(d) = session.active_mut() else { return json!({"saved": false}) };
    let saved = d.uid == written.uid && Arc::ptr_eq(&d.wb, &written.wb);
    if saved {
        d.saved = Arc::clone(&d.wb);
    }
    json!({"saved": saved})
}

/// `file.info` as the kit asks it: the active workbook's file (`path`, null for one that has none), whether it has
/// changes that aren't saved (`dirty`) and its `title`. GridCraft has no command of that name; the kit's saving needs it.
pub(crate) fn info(session: &Session) -> Value {
    match session.active() {
        Some(d) => json!({"path": d.path, "dirty": d.is_dirty(), "title": d.display_title()}),
        None => json!({"path": null, "dirty": false, "title": ""}),
    }
}
