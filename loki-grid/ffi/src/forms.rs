//! `loki.formValues`: what the selection and its sheet have now, in the shape the setting commands take, so a command's
//! form can start with them (the kit's `formDefaults`). The engine's own readers report a cell's style as stored
//! (colours as theme slots) and a sheet's settings in a list of every sheet; this picks the active cell and sheet and
//! words each value as its command's parameter is written: colours as `#RRGGBB`, sizes in pixels, margins in inches.

use gridcraft_engine::Session;
use gridcraft_engine::model::{Color, Orientation, PatternType};
use serde_json::{Value, json};

/// The active cell's and sheet's values, or `{}` with no workbook open. Read-only.
pub(crate) fn values(session: &Session) -> Value {
    let Some(d) = session.active() else { return json!({}) };
    let wb = &d.wb;
    let Some(sh) = wb.active() else { return json!({}) };
    let at = d.selection.active;
    let st = wb.styles.get(sh.style_id(at));
    let theme = &wb.theme;
    let font_color = match st.font.color {
        Color::Auto => Some("auto".to_string()),
        c => c.hex(theme),
    };
    let fill_color = if st.fill.pattern == PatternType::None { Some("none".to_string()) } else { st.fill.fg.hex(theme) };
    let [left, right, top, bottom, header, footer] = sh.print.margins;
    json!({
        "fontName": st.font.name,
        "fontSize": st.font.size,
        "fontColor": font_color,
        "fillColor": fill_color,
        "numberFormat": st.num_fmt.0.as_ref(),
        "angle": st.align.rotation,
        "rowHeight": sh.row_height(at.row),
        "columnWidth": sh.col_width(at.col),
        "sheetName": sh.name,
        "tabColor": sh.tab_color.map_or(Some("none".to_string()), |c| c.hex(theme)),
        "zoom": sh.zoom,
        "orientation": if sh.print.orientation == Orientation::Landscape { "landscape" } else { "portrait" },
        "paper": sh.print.paper,
        "margins": {"left": left, "right": right, "top": top, "bottom": bottom, "header": header, "footer": footer},
    })
}
