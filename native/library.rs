// SPDX-License-Identifier: GPL-3.0-or-later
use crate::diagnostics::fail;
use crate::{Source, assets::CharAssets, dolls::PREFIXES};
use clickling_core::{bundle, store::Store};
use serde_json::{json, Value};
use std::path::Path;

// 0..11 belong to Clickling rigs. Leave room before the three doll slots.
const TOP: usize = 16;

fn kind(part: &Value) -> &str {
    let settings = &part["s"];
    match part["kind"].as_str() {
        Some("ear") if settings["drop"] == true => "floppy_ears",
        Some("ear") if settings["ant"] == true => "antennae",
        Some("ear") => "ears",
        Some("tail") if settings["head"] == true => "hair_tuft",
        Some("tail") => "tail",
        Some("wing") => "wings",
        _ => "prop",
    }
}

pub fn options(source: &Source) -> Vec<Value> {
    let mut list = Vec::new();
    if let Some(parts) = source.ch.get("rig").and_then(Value::as_array) {
        for (i, part) in parts.iter().enumerate().take(TOP) {
            list.push(json!({"index": i, "id": part["id"], "name": part["s"]["name"].as_str().unwrap_or(""),
                             "kind": kind(part),
                             "on": part["on"] != false}));
        }
    }
    for (i, &prefix) in PREFIXES.iter().enumerate() {
        if source.decoded.contains_key(prefix) {
            list.push(json!({"index": TOP+i, "id": prefix, "slot": i+1,
                "on": source.ch.get(&format!("{prefix}On")) != Some(&Value::Bool(false))}));
        }
    }
    list
}

// Apply visibility only to a scene copy. The imported character stays untouched.
pub fn visible(source: &Source, mask: u32) -> clickling_core::js::Obj {
    let mut ch = source.ch.clone();
    if let Some(parts) = ch.get_mut("rig").and_then(Value::as_array_mut) {
        for (i, part) in parts.iter_mut().enumerate().take(TOP) {
            part["on"] = json!(mask & (1 << i) != 0);
        }
    }
    for (i, &prefix) in PREFIXES.iter().enumerate() {
        if source.decoded.contains_key(prefix) {
            ch.insert(format!("{prefix}On"), json!(mask & (1 << (TOP+i)) != 0));
        }
    }
    ch
}

// -2 imports a document, -1 resumes, nonnegative indices select from Store::list.
pub fn load(dir: &Path, choice: i32) -> Result<(Source, String), i32> {
    let store = Store::open(dir).map_err(|e| fail(-2, format!("Could not open the library: {e}")))?;
    let active = dir.join("active");
    let mut report = bundle::ImportResult::default();
    let mut bundled = false;
    let ids = match choice {
        -2 => {
            report = bundle::import_file(&store, &dir.join("input.cvclk"), &|_| None,
                                         &Default::default()).map_err(|e| fail(-3, format!("Clickling import failed: {e}")))?;
            if report.added.is_empty() {
                let reason = report.skipped.first().map(|(_, r)| r.as_str()).unwrap_or("No usable characters");
                return Err(fail(-4, format!("No characters imported. Skipped: {}, missing assets: {}. {reason}",
                    report.skipped.len(), report.missing)));
            }
            report.added.clone()
        }
        -1 => {
            let mut ids = store.ids();
            if let Ok(last) = std::fs::read_to_string(&active) {
                if let Some(i) = ids.iter().position(|id| id == &last) { ids.swap(0, i); }
            }
            if ids.is_empty() {
                bundled = true;
                ids.push(crate::defaults::install(&store, false).map_err(|e| fail(-5, format!("Could not install the built-in character: {e}")))?);
            }
            ids
        }
        n if n >= 0 => vec![store.ids().get(n as usize).ok_or_else(|| fail(-7, "The selected character is no longer in the library"))?.clone()],
        _ => return Err(-7),
    };
    for id in ids {
        let ch = store.read(&id);
        let decoded = CharAssets::decode(&store, &id, &ch);
        if !decoded.contains_key("body") && !decoded.contains_key("head1") { continue; }
        let source = Source { ch, decoded };
        let ch = &source.ch;
        let info = json!({
            "id": id, "name": ch.get("name"),
            "bundled": bundled, "addedIds": report.added,
            "author": ch.get("author"), "locked": ch.get("locked"), "protected": ch.get("protected"),
            "lines": ch.get("lines").and_then(Value::as_array).map_or(0, Vec::len),
            "poses": (["head1","head2","head3","head4","head5","body","body2"].iter().filter(|s| source.decoded.contains_key(**s)).count()),
            "artist": ch.get("author").and_then(|a| a.get("name")).and_then(Value::as_str).unwrap_or(""),
            "options": options(&source), "bubbleMs": ch.get("bubbleMs"),
            "library": store.list(), "added": report.added.len(), "skipped": report.skipped.len(),
            "skipReasons": report.skipped.iter().take(10).collect::<Vec<_>>(),
            "missing": report.missing, "unknown": report.unknown_parts, "dropped": report.dropped_parts
        });
        std::fs::write(&active, &id).map_err(|e| fail(-6, format!("Could not save the current character: {e}")))?;
        return Ok((source, info.to_string()));
    }
    Err(fail(-5, "Cannot decode the body or head image (body / head1)"))
}

// Use the confirmed identifier, never a row index that can shift on import.
pub fn remove(dir: &Path, id: &str) -> Result<(), i32> {
    let store = Store::open(dir).map_err(|e| fail(-2, format!("Could not open the library: {e}")))?;
    if !store.exists(id) || !store.ids().iter().any(|entry| entry == id) {
        return Err(fail(-7, "Character not found or already deleted"));
    }
    store.remove(id).map_err(|e| fail(-9, format!("Could not delete the character files: {e}")))
}
