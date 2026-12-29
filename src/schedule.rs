use crate::models::NormalizedSlot;
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct ScheduleSlot {
    #[serde(default)]
    pub id: String,
    #[serde(default = "default_source")]
    pub source: String,
    #[serde(default)]
    pub source_ref: String,
    #[serde(default)]
    pub external_key: String,
    #[serde(default)]
    pub course_code: String,
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub group: String,
    #[serde(default = "default_session_type")]
    pub session_type: String,
    pub day: u8,
    pub start_min: u16,
    pub end_min: u16,
    #[serde(default)]
    pub venue: String,
    #[serde(default)]
    pub lecturer: String,
    #[serde(default = "default_parity")]
    pub week_parity: String,
    #[serde(default)]
    pub start_date: String,
    #[serde(default)]
    pub end_date: String,
    #[serde(default = "default_color")]
    pub color: String,
    #[serde(default)]
    pub notes: String,
    #[serde(default)]
    pub meeting_url: String,
    #[serde(default)]
    pub is_private: bool,
    #[serde(default)]
    pub user_locked: bool,
}

fn default_source() -> String {
    "custom".to_string()
}

fn default_session_type() -> String {
    "lecture".to_string()
}

fn default_parity() -> String {
    "all".to_string()
}

fn default_color() -> String {
    "#2563eb".to_string()
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ConflictPair {
    pub a_id: String,
    pub b_id: String,
    pub a_label: String,
    pub b_label: String,
    pub day: u8,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ConflictReport {
    pub conflict_ids: Vec<String>,
    pub pairs: Vec<ConflictPair>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct NowNextResult {
    pub current: Option<ScheduleSlot>,
    pub next: Option<ScheduleSlot>,
    pub next_day_offset: Option<u8>,
    pub next_day_label: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SlotPatch {
    pub id: String,
    pub course_code: String,
    pub title: String,
    pub group: String,
    pub session_type: String,
    pub day: u8,
    pub start_min: u16,
    pub end_min: u16,
    pub venue: String,
    pub lecturer: String,
    pub source_ref: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MergePlan {
    pub to_create: Vec<ScheduleSlot>,
    pub to_update: Vec<SlotPatch>,
    pub to_delete_ids: Vec<String>,
    pub preserved_count: usize,
}

const COLOR_SWATCHES: [&str; 12] = [
    "#2563eb", "#0ea5e9", "#0d9488", "#16a34a", "#65a30d", "#d97706",
    "#ea580c", "#dc2626", "#db2777", "#7c3aed", "#4f46e5", "#475569",
];

pub fn hash_color_for_code(code: &str) -> String {
    let up = if code.trim().is_empty() {
        "CLASS".to_string()
    } else {
        code.trim().to_ascii_uppercase()
    };
    let mut h: u32 = 0;
    for b in up.bytes() {
        h = h.wrapping_mul(31).wrapping_add(b as u32);
    }
    COLOR_SWATCHES[(h as usize) % COLOR_SWATCHES.len()].to_string()
}

pub fn normalize_session_type(raw: &str) -> String {
    match raw.trim().to_ascii_lowercase().as_str() {
        "lecture" => "lecture".to_string(),
        "tutorial" => "tutorial".to_string(),
        "lab" => "lab".to_string(),
        "exam" => "exam".to_string(),
        "custom" => "custom".to_string(),
        _ => "lecture".to_string(),
    }
}

fn day_name(day: u8) -> &'static str {
    match day {
        0 => "Sunday",
        1 => "Monday",
        2 => "Tuesday",
        3 => "Wednesday",
        4 => "Thursday",
        5 => "Friday",
        6 => "Saturday",
        _ => "Monday",
    }
}

fn truncate_chars(s: &str, max: usize) -> String {
    s.chars().take(max).collect()
}

fn parity_overlaps(a: &str, b: &str) -> bool {
    let pa = if a.is_empty() { "all" } else { a };
    let pb = if b.is_empty() { "all" } else { b };
    pa == "all" || pb == "all" || pa == pb
}

fn date_range_overlaps(a_start: &str, a_end: &str, b_start: &str, b_end: &str) -> bool {
    if !a_end.is_empty() && !b_start.is_empty() && a_end < b_start {
        return false;
    }
    if !b_end.is_empty() && !a_start.is_empty() && b_end < a_start {
        return false;
    }
    true
}

pub fn slot_matches_parity_and_date(slot: &ScheduleSlot, parity: &str, date_str: &str) -> bool {
    if !slot.week_parity.is_empty()
        && slot.week_parity != "all"
        && !parity.is_empty()
        && slot.week_parity != parity
    {
        return false;
    }
    if !date_str.is_empty() {
        if !slot.start_date.is_empty() && date_str < slot.start_date.as_str() {
            return false;
        }
        if !slot.end_date.is_empty() && date_str > slot.end_date.as_str() {
            return false;
        }
    }
    true
}

pub fn detect_conflicts(slots: &[ScheduleSlot]) -> ConflictReport {
    let valid: Vec<&ScheduleSlot> = slots
        .iter()
        .filter(|s| s.start_min < s.end_min && s.end_min <= 1440 && s.day <= 6)
        .collect();
    let mut id_set = HashSet::new();
    let mut pairs = Vec::new();

    for i in 0..valid.len() {
        for j in (i + 1)..valid.len() {
            let a = valid[i];
            let b = valid[j];
            if a.day != b.day {
                continue;
            }
            if !(a.start_min < b.end_min && b.start_min < a.end_min) {
                continue;
            }
            if !parity_overlaps(&a.week_parity, &b.week_parity) {
                continue;
            }
            if !date_range_overlaps(&a.start_date, &a.end_date, &b.start_date, &b.end_date) {
                continue;
            }
            if !a.id.is_empty() {
                id_set.insert(a.id.clone());
            }
            if !b.id.is_empty() {
                id_set.insert(b.id.clone());
            }
            pairs.push(ConflictPair {
                a_id: a.id.clone(),
                b_id: b.id.clone(),
                a_label: if a.course_code.is_empty() {
                    a.title.clone()
                } else {
                    a.course_code.clone()
                },
                b_label: if b.course_code.is_empty() {
                    b.title.clone()
                } else {
                    b.course_code.clone()
                },
                day: a.day,
            });
        }
    }

    let mut conflict_ids: Vec<String> = id_set.into_iter().collect();
    conflict_ids.sort();
    ConflictReport { conflict_ids, pairs }
}

pub fn find_now_and_next(
    slots: &[ScheduleSlot],
    day: u8,
    minute_of_day: u16,
    parity: &str,
    date_str: &str,
) -> NowNextResult {
    let mut today_slots: Vec<&ScheduleSlot> = slots
        .iter()
        .filter(|s| {
            s.day == day
                && s.start_min < s.end_min
                && s.end_min <= 1440
                && slot_matches_parity_and_date(s, parity, date_str)
        })
        .collect();
    today_slots.sort_by_key(|s| (s.start_min, s.end_min));

    let current = today_slots
        .iter()
        .find(|s| s.start_min <= minute_of_day && minute_of_day < s.end_min)
        .map(|s| (*s).clone());
    let next_today = today_slots
        .iter()
        .find(|s| s.start_min > minute_of_day)
        .map(|s| (*s).clone());

    if current.is_some() || next_today.is_some() {
        return NowNextResult {
            current,
            next_day_offset: if next_today.is_some() { Some(0) } else { None },
            next_day_label: if next_today.is_some() {
                Some("Today".to_string())
            } else {
                None
            },
            next: next_today,
        };
    }

    for offset in 1..=7u8 {
        let target_day = (day + offset) % 7;
        let mut day_matches: Vec<&ScheduleSlot> = slots
            .iter()
            .filter(|s| s.day == target_day && s.start_min < s.end_min && s.end_min <= 1440)
            .collect();
        day_matches.sort_by_key(|s| (s.start_min, s.end_min));
        if let Some(first) = day_matches.first() {
            return NowNextResult {
                current: None,
                next: Some((*first).clone()),
                next_day_offset: Some(offset),
                next_day_label: Some(if offset == 1 {
                    "Tomorrow".to_string()
                } else {
                    day_name(target_day).to_string()
                }),
            };
        }
    }

    NowNextResult {
        current: None,
        next: None,
        next_day_offset: None,
        next_day_label: None,
    }
}

pub fn merge_uitm_slots(
    existing: &[ScheduleSlot],
    incoming: &[NormalizedSlot],
    source_key: &str,
    source_ref: &str,
) -> MergePlan {
    let mut existing_by_ext: HashMap<&str, &ScheduleSlot> = HashMap::new();
    for s in existing {
        if s.source == source_key && !s.external_key.is_empty() {
            existing_by_ext.insert(s.external_key.as_str(), s);
        }
    }

    let mut matched_ids = HashSet::new();
    let mut to_create = Vec::new();
    let mut to_update = Vec::new();
    let mut to_delete_ids = Vec::new();
    let mut preserved_count = 0usize;

    for inc in incoming {
        if let Some(ex) = existing_by_ext.get(inc.external_key.as_str()) {
            matched_ids.insert(ex.id.as_str());
            if ex.user_locked {
                preserved_count += 1;
                continue;
            }
            let day = inc.day.min(6);
            let start_min = inc.start_min.min(1439);
            let end_min = inc.end_min.clamp(start_min + 1, 1440);
            let next_title = if inc.title.is_empty() {
                ex.title.clone()
            } else {
                truncate_chars(&inc.title, 140)
            };
            let next_ref = if !source_ref.is_empty() {
                source_ref
            } else if !inc.source_ref.is_empty() {
                &inc.source_ref
            } else {
                &ex.source_ref
            };
            to_update.push(SlotPatch {
                id: ex.id.clone(),
                course_code: truncate_chars(&inc.course_code, 40),
                title: next_title,
                group: truncate_chars(&inc.group, 60),
                session_type: normalize_session_type(&inc.session_type),
                day,
                start_min,
                end_min,
                venue: truncate_chars(&inc.venue, 120),
                lecturer: truncate_chars(&inc.lecturer, 140),
                source_ref: truncate_chars(next_ref, 120),
            });
        } else {
            let day = inc.day.min(6);
            let start_min = inc.start_min.min(1439);
            let end_min = inc.end_min.clamp(start_min + 1, 1440);
            let next_ref = if !source_ref.is_empty() {
                source_ref
            } else {
                &inc.source_ref
            };
            let color_seed = if !inc.course_code.is_empty() {
                &inc.course_code
            } else {
                &inc.title
            };
            to_create.push(ScheduleSlot {
                id: String::new(),
                source: source_key.to_string(),
                source_ref: truncate_chars(next_ref, 120),
                external_key: truncate_chars(&inc.external_key, 200),
                course_code: truncate_chars(&inc.course_code, 40),
                title: truncate_chars(&inc.title, 140),
                group: truncate_chars(&inc.group, 60),
                session_type: normalize_session_type(&inc.session_type),
                day,
                start_min,
                end_min,
                venue: truncate_chars(&inc.venue, 120),
                lecturer: truncate_chars(&inc.lecturer, 140),
                week_parity: "all".to_string(),
                start_date: String::new(),
                end_date: String::new(),
                color: hash_color_for_code(color_seed),
                notes: String::new(),
                meeting_url: String::new(),
                is_private: false,
                user_locked: false,
            });
        }
    }

    if source_key == "uitm_matric" {
        for s in existing {
            if s.source == source_key && !matched_ids.contains(s.id.as_str()) {
                if s.user_locked {
                    preserved_count += 1;
                } else if !s.id.is_empty() {
                    to_delete_ids.push(s.id.clone());
                }
            }
        }
    }

    MergePlan {
        to_create,
        to_update,
        to_delete_ids,
        preserved_count,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample(id: &str, code: &str, day: u8, start: u16, end: u16, parity: &str) -> ScheduleSlot {
        ScheduleSlot {
            id: id.into(),
            source: "uitm_matric".into(),
            source_ref: "MyStudent".into(),
            external_key: format!("matric|{}|A|{}|{}-{}", code, day, start, end),
            course_code: code.into(),
            title: "Course".into(),
            group: "A".into(),
            session_type: "lecture".into(),
            day,
            start_min: start,
            end_min: end,
            venue: "DK1".into(),
            lecturer: "Dr. A".into(),
            week_parity: parity.into(),
            start_date: String::new(),
            end_date: String::new(),
            color: "#2563eb".into(),
            notes: "My note".into(),
            meeting_url: String::new(),
            is_private: false,
            user_locked: false,
        }
    }

    #[test]
    fn detects_overlapping_slots_respecting_parity() {
        let slots = vec![
            sample("1", "CSC404", 1, 480, 600, "odd"),
            sample("2", "MAT421", 1, 540, 660, "even"),
            sample("3", "ITT400", 1, 540, 660, "all"),
        ];
        let report = detect_conflicts(&slots);
        assert_eq!(report.pairs.len(), 2);
        assert_eq!(report.conflict_ids, vec!["1", "2", "3"]);
    }

    #[test]
    fn finds_now_and_next_class_across_days() {
        let slots = vec![
            sample("1", "CSC404", 1, 480, 600, "all"),
            sample("2", "ITT400", 3, 600, 720, "all"),
        ];
        let during = find_now_and_next(&slots, 1, 500, "odd", "2026-10-05");
        assert_eq!(during.current.as_ref().unwrap().course_code, "CSC404");
        assert!(during.next.is_none());

        let after = find_now_and_next(&slots, 1, 700, "odd", "2026-10-05");
        assert!(after.current.is_none());
        assert_eq!(after.next.as_ref().unwrap().course_code, "ITT400");
        assert_eq!(after.next_day_offset, Some(2));
        assert_eq!(after.next_day_label.as_deref(), Some("Wednesday"));
    }

    #[test]
    fn merge_preserves_locked_and_custom_slots() {
        let mut locked = sample("lock1", "CSC404", 1, 480, 600, "all");
        locked.user_locked = true;
        let mut custom = sample("cust1", "STUDY", 2, 600, 720, "all");
        custom.source = "custom".into();
        let stale = sample("old1", "OLD101", 4, 480, 540, "all");
        let existing = vec![locked.clone(), custom, stale];

        let incoming = vec![
            NormalizedSlot {
                course_code: "CSC404".into(),
                title: "Updated".into(),
                group: "A".into(),
                session_type: "lecture".into(),
                day: 1,
                start_min: 480,
                end_min: 600,
                venue: "NEWROOM".into(),
                lecturer: "Dr. B".into(),
                external_key: locked.external_key.clone(),
                source: "uitm_matric".into(),
                source_ref: "MyStudent".into(),
            },
            NormalizedSlot {
                course_code: "MAT421".into(),
                title: "Calculus".into(),
                group: "A".into(),
                session_type: "tutorial".into(),
                day: 3,
                start_min: 600,
                end_min: 720,
                venue: "BK2".into(),
                lecturer: "Pn. C".into(),
                external_key: "matric|MAT421|A|3|600-720".into(),
                source: "uitm_matric".into(),
                source_ref: "MyStudent".into(),
            },
        ];

        let plan = merge_uitm_slots(&existing, &incoming, "uitm_matric", "MyStudent");
        assert_eq!(plan.to_create.len(), 1);
        assert_eq!(plan.to_update.len(), 0);
        assert_eq!(plan.preserved_count, 1);
        assert_eq!(plan.to_delete_ids, vec!["old1"]);
    }
}
