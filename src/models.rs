use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct NormalizedSlot {
    pub course_code: String,
    pub title: String,
    pub group: String,
    pub session_type: String,
    pub day: u8,
    pub start_min: u16,
    pub end_min: u16,
    pub venue: String,
    pub lecturer: String,
    pub external_key: String,
    pub source: String,
    pub source_ref: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Campus {
    pub code: String,
    pub fullname: String,
    pub needs_faculty: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Faculty {
    pub code: String,
    pub fullname: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SubjectItem {
    pub subject: String,
    pub path: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct GroupBundle {
    pub group: String,
    pub sessions: Vec<NormalizedSlot>,
}

#[derive(Debug, Clone, Serialize)]
pub struct HealthResponse {
    pub up: bool,
    pub checked_at_epoch: u64,
}

#[derive(Debug, Clone, Serialize)]
pub struct ListResponse<T> {
    pub items: Vec<T>,
    pub fallback: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub notice: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct MatricRequest {
    pub matric_no: String,
}

#[derive(Debug, Deserialize)]
pub struct SubjectsQuery {
    pub campus: String,
    #[serde(default)]
    pub faculty: String,
    #[serde(default)]
    pub course: String,
}

#[derive(Debug, Deserialize)]
pub struct GroupsQuery {
    pub path: String,
    #[serde(default)]
    pub subject: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct ExportSlot {
    #[serde(default)]
    pub course_code: String,
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub group: String,
    #[serde(default)]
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
}

fn default_parity() -> String {
    "all".to_string()
}

fn default_color() -> String {
    "#3b5bff".to_string()
}

#[derive(Debug, Deserialize)]
pub struct ExportSiteRequest {
    #[serde(default = "default_site_title")]
    pub site_title: String,
    #[serde(default)]
    pub subtitle: String,
    #[serde(default)]
    pub author_label: String,
    #[serde(default = "default_color")]
    pub accent_color: String,
    #[serde(default = "default_theme_mode")]
    pub theme_mode: String,
    #[serde(default = "default_week_preset")]
    pub week_preset: String,
    #[serde(default)]
    pub slots: Vec<ExportSlot>,
}

fn default_site_title() -> String {
    "Petanda Timetable".to_string()
}

fn default_theme_mode() -> String {
    "system".to_string()
}

fn default_week_preset() -> String {
    "mon_fri".to_string()
}

#[derive(Debug, Deserialize)]
pub struct ExportIcsRequest {
    #[serde(default = "default_site_title")]
    pub calendar_name: String,
    #[serde(default)]
    pub slots: Vec<ExportSlot>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GenerateCourseInput {
    #[serde(alias = "course_code")]
    pub course_code: String,
    pub groups: Vec<GroupBundle>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GenerateRequest {
    pub courses: Vec<GenerateCourseInput>,
    #[serde(default, alias = "existing_slots")]
    pub existing_slots: Vec<crate::schedule::ScheduleSlot>,
    #[serde(default = "default_strategy")]
    pub strategy: String,
    #[serde(default, alias = "max_results")]
    pub max_results: Option<usize>,
}

fn default_strategy() -> String {
    "balanced".to_string()
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GeneratedOption {
    pub rank: usize,
    pub score: i32,
    pub campus_days: usize,
    pub free_days: Vec<u8>,
    pub earliest_start_min: u16,
    pub total_gap_min: u16,
    pub selections: BTreeMap<String, String>,
    pub slots: Vec<crate::schedule::ScheduleSlot>,
}
