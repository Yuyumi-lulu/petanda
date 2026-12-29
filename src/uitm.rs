use crate::models::{Campus, Faculty, GroupBundle, HealthResponse, ListResponse, NormalizedSlot, SubjectItem};
use regex::Regex;
use reqwest::Client;
use scraper::{Html, Selector};
use serde_json::Value;
use std::collections::{BTreeMap, HashMap, HashSet};
use std::sync::{Arc, OnceLock};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};
use tokio::sync::RwLock;

const ICRESS_BASE: &str = "https://simsweb4.uitm.edu.my/estudent/class_timetable/";
const ICRESS_REFERER: &str = "https://simsweb4.uitm.edu.my/estudent/class_timetable/index.htm";
const MYSTUDENT_CDN: &str = "https://cdn.uitm.link/jadual/baru/";

struct CacheEntry<T> {
    value: T,
    expires_at: Instant,
}

impl<T: Clone> CacheEntry<T> {
    fn new(value: T, ttl: Duration) -> Self {
        Self {
            value,
            expires_at: Instant::now() + ttl,
        }
    }
    fn get_if_valid(&self) -> Option<T> {
        if Instant::now() < self.expires_at {
            Some(self.value.clone())
        } else {
            None
        }
    }
}

#[derive(Default)]
struct UitmCache {
    health: Option<CacheEntry<HealthResponse>>,
    campuses: Option<CacheEntry<ListResponse<Campus>>>,
    faculties: Option<CacheEntry<ListResponse<Faculty>>>,
    subjects: HashMap<String, CacheEntry<Vec<SubjectItem>>>,
    groups: HashMap<String, CacheEntry<Vec<GroupBundle>>>,
}

#[derive(Clone)]
pub struct UitmClient {
    http: Client,
    cache: Arc<RwLock<UitmCache>>,
}

impl UitmClient {
    pub fn new() -> Self {
        let http = Client::builder()
            .timeout(Duration::from_secs(15))
            .user_agent("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
            .build()
            .expect("failed to build reqwest client");
        Self {
            http,
            cache: Arc::new(RwLock::new(UitmCache::default())),
        }
    }

    pub async fn health(&self) -> HealthResponse {
        if let Some(entry) = self.cache.read().await.health.as_ref() {
            if let Some(val) = entry.get_if_valid() {
                return val;
            }
        }

        let url = format!(
            "{}cfc/select.cfc?method=CAM_lII1II11I1lIIII11IIl1I111I&key=All&page=1&page_limit=5",
            ICRESS_BASE
        );
        let up = match self
            .http
            .get(url)
            .header("Referer", ICRESS_REFERER)
            .timeout(Duration::from_secs(8))
            .send()
            .await
        {
            Ok(resp) => match resp.text().await {
                Ok(text) => text.contains("results"),
                Err(_) => false,
            },
            Err(_) => false,
        };

        let epoch = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_secs();
        let res = HealthResponse {
            up,
            checked_at_epoch: epoch,
        };
        self.cache.write().await.health = Some(CacheEntry::new(res.clone(), Duration::from_secs(60)));
        res
    }

    pub async fn get_campuses(&self) -> ListResponse<Campus> {
        if let Some(entry) = self.cache.read().await.campuses.as_ref() {
            if let Some(val) = entry.get_if_valid() {
                return val;
            }
        }

        let url = format!(
            "{}cfc/select.cfc?method=CAM_lII1II11I1lIIII11IIl1I111I&key=All&page=1&page_limit=40",
            ICRESS_BASE
        );
        let fetched = self.fetch_select_json(&url).await;
        let response = match fetched {
            Ok(val) => {
                let items = parse_campuses_json(&val);
                if items.is_empty() {
                    fallback_campuses("UiTM campus list returned empty; showing common campuses.")
                } else {
                    ListResponse {
                        items,
                        fallback: false,
                        notice: None,
                    }
                }
            }
            Err(_) => fallback_campuses(
                "UiTM iCRESS is currently unreachable from the server. Showing common campuses for reference.",
            ),
        };

        let ttl = if response.fallback {
            Duration::from_secs(120)
        } else {
            Duration::from_secs(6 * 3600)
        };
        self.cache.write().await.campuses = Some(CacheEntry::new(
            ListResponse {
                items: response.items.clone(),
                fallback: response.fallback,
                notice: response.notice.clone(),
            },
            ttl,
        ));
        response
    }

    pub async fn get_faculties(&self) -> ListResponse<Faculty> {
        if let Some(entry) = self.cache.read().await.faculties.as_ref() {
            if let Some(val) = entry.get_if_valid() {
                return val;
            }
        }

        let url = format!(
            "{}cfc/select.cfc?method=FAC_lII1II11I1lIIII11IIl1I111I&key=All&page=1&page_limit=40",
            ICRESS_BASE
        );
        let fetched = self.fetch_select_json(&url).await;
        let response = match fetched {
            Ok(val) => {
                let items = parse_faculties_json(&val);
                if items.is_empty() {
                    fallback_faculties("UiTM faculty list returned empty; showing common faculties.")
                } else {
                    ListResponse {
                        items,
                        fallback: false,
                        notice: None,
                    }
                }
            }
            Err(_) => fallback_faculties(
                "UiTM iCRESS is currently unreachable. Showing common Selangor faculties for reference.",
            ),
        };

        let ttl = if response.fallback {
            Duration::from_secs(120)
        } else {
            Duration::from_secs(6 * 3600)
        };
        self.cache.write().await.faculties = Some(CacheEntry::new(
            ListResponse {
                items: response.items.clone(),
                fallback: response.fallback,
                notice: response.notice.clone(),
            },
            ttl,
        ));
        response
    }

    pub async fn get_subjects(&self, campus: &str, faculty: &str) -> Result<Vec<SubjectItem>, String> {
        let campus = campus.trim();
        let faculty = faculty.trim();
        if campus.is_empty() || campus.len() > 24 || faculty.len() > 24 {
            return Err("Invalid campus or faculty code.".into());
        }

        let cache_key = format!("{}|{}", campus, faculty);
        if let Some(entry) = self.cache.read().await.subjects.get(&cache_key) {
            if let Some(val) = entry.get_if_valid() {
                return Ok(val);
            }
        }

        let page_info = self.fetch_main_page_info().await?;
        if page_info.submission_path.is_empty() {
            return Err("Could not locate UiTM iCRESS subject submission endpoint.".into());
        }
        if !is_safe_icress_path(&page_info.submission_path) {
            return Err("Rejected unexpected UiTM submission path.".into());
        }

        let mut form = page_info.hidden_inputs;
        form.insert("search_campus".to_string(), campus.to_string());
        form.insert("search_faculty".to_string(), faculty.to_string());
        form.insert("search_course".to_string(), String::new());

        let submit_url = format!("{}{}", ICRESS_BASE, page_info.submission_path);
        let mut req = self
            .http
            .post(submit_url)
            .header("Referer", ICRESS_REFERER)
            .form(&form);
        if !page_info.cookie_header.is_empty() {
            req = req.header("Cookie", page_info.cookie_header);
        }

        let resp = req
            .send()
            .await
            .map_err(|_| "UiTM iCRESS timed out while loading subjects. Please try again later.".to_string())?;
        let html = resp
            .text()
            .await
            .map_err(|_| "Failed to read UiTM subject response.".to_string())?;

        let subjects = parse_subjects_html(&html);
        self.cache.write().await.subjects.insert(
            cache_key,
            CacheEntry::new(subjects.clone(), Duration::from_secs(15 * 60)),
        );
        Ok(subjects)
    }

    pub async fn get_groups(&self, path: &str, subject: &str) -> Result<Vec<GroupBundle>, String> {
        let path = path.trim();
        if !is_safe_icress_path(path) {
            return Err("Invalid timetable path.".into());
        }

        let cache_key = format!("{}|{}", path, subject.trim().to_uppercase());
        if let Some(entry) = self.cache.read().await.groups.get(&cache_key) {
            if let Some(val) = entry.get_if_valid() {
                return Ok(val);
            }
        }

        let page_info = self.fetch_main_page_info().await?;
        let url = format!("{}{}", ICRESS_BASE, path);
        let mut req = self.http.get(url).header("Referer", ICRESS_REFERER);
        if !page_info.cookie_header.is_empty() {
            req = req.header("Cookie", page_info.cookie_header);
        }

        let resp = req
            .send()
            .await
            .map_err(|_| "UiTM iCRESS timed out while loading class groups.".to_string())?;
        let html = resp
            .text()
            .await
            .map_err(|_| "Failed to read UiTM class group response.".to_string())?;

        let bundles = parse_groups_html(&html, subject);
        self.cache.write().await.groups.insert(
            cache_key,
            CacheEntry::new(bundles.clone(), Duration::from_secs(15 * 60)),
        );
        Ok(bundles)
    }

    pub async fn fetch_by_matric(&self, matric_no: &str) -> Result<Vec<NormalizedSlot>, String> {
        let trimmed = matric_no.trim();
        if !is_valid_matric(trimmed) {
            return Err("Matric number must contain 6 to 16 digits only.".into());
        }

        // Never log the student's matric number
        let url = format!("{}{}.json", MYSTUDENT_CDN, trimmed);
        let resp = self
            .http
            .get(url)
            .header("Referer", "https://mystudent.uitm.edu.my/")
            .send()
            .await
            .map_err(|_| "Could not reach UiTM MyStudent timetable feed right now.".to_string())?;

        if !resp.status().is_success() {
            return Err("No timetable found for that matric number yet. Try iCRESS Course Browser instead.".into());
        }

        let data: Value = resp
            .json()
            .await
            .map_err(|_| "Unexpected response from UiTM MyStudent timetable feed.".to_string())?;

        let slots = parse_matric_json(&data);
        if slots.is_empty() {
            return Err("No classes found for that matric number yet.".into());
        }
        Ok(slots)
    }

    async fn fetch_select_json(&self, url: &str) -> Result<Value, String> {
        let resp = self
            .http
            .get(url)
            .header("Referer", ICRESS_REFERER)
            .send()
            .await
            .map_err(|e| e.to_string())?;
        resp.json::<Value>().await.map_err(|e| e.to_string())
    }

    async fn fetch_main_page_info(&self) -> Result<MainPageInfo, String> {
        let url = format!("{}index.cfm", ICRESS_BASE);
        let resp = self
            .http
            .get(url)
            .header("Referer", ICRESS_REFERER)
            .send()
            .await
            .map_err(|_| "UiTM iCRESS is unreachable right now. Please try again later.".to_string())?;

        let mut cookie_pairs: Vec<String> = Vec::new();
        for header_val in resp.headers().get_all(reqwest::header::SET_COOKIE).iter() {
            if let Ok(raw) = header_val.to_str() {
                if let Some(pair) = raw.split(';').next() {
                    let pair = pair.trim();
                    if pair.contains('=') {
                        cookie_pairs.push(pair.to_string());
                    }
                }
            }
        }
        let cookie_header = cookie_pairs.join("; ");
        let html = resp
            .text()
            .await
            .map_err(|_| "Failed to read UiTM iCRESS landing page.".to_string())?;

        Ok(parse_main_page_info(&html, cookie_header))
    }
}

struct MainPageInfo {
    hidden_inputs: HashMap<String, String>,
    submission_path: String,
    cookie_header: String,
}

fn parse_main_page_info(html: &str, cookie_header: String) -> MainPageInfo {
    let doc = Html::parse_document(html);
    let mut hidden_inputs = HashMap::new();
    let mut submission_path = String::new();

    if let Ok(sel) = Selector::parse("input") {
        for el in doc.select(&sel) {
            let ty = el.value().attr("type").unwrap_or("");
            if ty.eq_ignore_ascii_case("hidden") {
                if let Some(name) = el.value().attr("name") {
                    hidden_inputs.insert(
                        name.to_string(),
                        el.value().attr("value").unwrap_or("").to_string(),
                    );
                }
            }
        }
    }

    if let Ok(sel) = Selector::parse("select") {
        for el in doc.select(&sel) {
            if let Some(name) = el.value().attr("name") {
                hidden_inputs.entry(name.to_string()).or_insert_with(|| {
                    el.value().attr("value").unwrap_or("").to_string()
                });
            }
        }
    }

    static RE_SET_VAL: OnceLock<Regex> = OnceLock::new();
    static RE_URL: OnceLock<Regex> = OnceLock::new();
    let re_set = RE_SET_VAL.get_or_init(|| {
        Regex::new(r#"document\.getElementById\(['"]([^'"]+)['"]\)\.value\s*=\s*['"]([^'"]+)['"]"#)
            .unwrap()
    });
    let re_url = RE_URL.get_or_init(|| Regex::new(r#"url:\s*['"]([^'"]+\.cfm[^'"]*)['"]"#).unwrap());

    if let Ok(sel) = Selector::parse("script") {
        for el in doc.select(&sel) {
            let js = el.text().collect::<String>();
            if !js.contains("check_form_before_submit") {
                continue;
            }
            for cap in re_set.captures_iter(&js) {
                hidden_inputs.insert(cap[1].to_string(), cap[2].to_string());
            }
            if let Some(cap) = re_url.captures(&js) {
                submission_path = cap[1].to_string();
            }
        }
    }

    MainPageInfo {
        hidden_inputs,
        submission_path,
        cookie_header,
    }
}

pub fn is_valid_matric(s: &str) -> bool {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(r"^[0-9]{6,16}$").unwrap())
        .is_match(s)
}

pub fn is_safe_icress_path(path: &str) -> bool {
    if path.is_empty() || path.len() > 300 {
        return false;
    }
    if path.starts_with('/') || path.contains("..") || path.contains("://") || path.contains('\\') {
        return false;
    }
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(r"^[a-zA-Z0-9_./?&=%+-]+$").unwrap())
        .is_match(path)
}

fn parse_campuses_json(data: &Value) -> Vec<Campus> {
    let Some(arr) = data.get("results").and_then(|v| v.as_array()) else {
        return vec![];
    };
    let mut out = Vec::new();
    for item in arr {
        let id = item.get("id").and_then(|v| v.as_str()).unwrap_or("").trim();
        let text = item.get("text").and_then(|v| v.as_str()).unwrap_or("").trim();
        if id.is_empty() || id == "X" || text.is_empty() {
            continue;
        }
        if text.to_ascii_uppercase().contains("SELANGOR") {
            out.push(Campus {
                code: id.to_string(),
                fullname: text.to_string(),
                needs_faculty: true,
            });
        } else if let Some((code, name)) = text.split_once('-') {
            out.push(Campus {
                code: code.trim().to_string(),
                fullname: name.trim().to_string(),
                needs_faculty: false,
            });
        } else {
            out.push(Campus {
                code: id.to_string(),
                fullname: text.to_string(),
                needs_faculty: false,
            });
        }
    }
    out
}

fn parse_faculties_json(data: &Value) -> Vec<Faculty> {
    let Some(arr) = data.get("results").and_then(|v| v.as_array()) else {
        return vec![];
    };
    let mut out = Vec::new();
    for item in arr {
        let id = item.get("id").and_then(|v| v.as_str()).unwrap_or("").trim();
        let text = item.get("text").and_then(|v| v.as_str()).unwrap_or("").trim();
        if text.is_empty() {
            continue;
        }
        if let Some((code, name)) = text.split_once('-') {
            out.push(Faculty {
                code: code.trim().to_string(),
                fullname: name.trim().to_string(),
            });
        } else if !id.is_empty() {
            out.push(Faculty {
                code: id.to_string(),
                fullname: text.to_string(),
            });
        }
    }
    out
}

pub fn parse_subjects_html(html: &str) -> Vec<SubjectItem> {
    let doc = Html::parse_document(html);
    let tr_sel = Selector::parse("tr").unwrap();
    let td_sel = Selector::parse("td").unwrap();
    let a_sel = Selector::parse("a").unwrap();

    let mut out = Vec::new();
    for (idx, row) in doc.select(&tr_sel).enumerate() {
        if idx == 0 {
            continue;
        }
        let tds: Vec<_> = row.select(&td_sel).collect();
        if tds.len() < 2 {
            continue;
        }
        let subject = tds[1]
            .text()
            .collect::<String>()
            .replace('.', "")
            .split_whitespace()
            .collect::<Vec<_>>()
            .join(" ");
        let href = row
            .select(&a_sel)
            .next()
            .and_then(|a| a.value().attr("href"))
            .unwrap_or("")
            .trim()
            .to_string();
        if !subject.is_empty() && !href.is_empty() && is_safe_icress_path(&href) {
            out.push(SubjectItem {
                subject,
                path: href,
            });
        }
    }
    out
}

pub fn parse_groups_html(html: &str, course_code: &str) -> Vec<GroupBundle> {
    let doc = Html::parse_document(html);
    let tr_sel = Selector::parse("tr").unwrap();
    let td_sel = Selector::parse("td").unwrap();
    let code = course_code.trim().to_uppercase();

    let mut map: BTreeMap<String, Vec<NormalizedSlot>> = BTreeMap::new();
    for (idx, row) in doc.select(&tr_sel).enumerate() {
        if idx == 0 {
            continue;
        }
        let cells: Vec<String> = row
            .select(&td_sel)
            .map(|td| {
                td.text()
                    .collect::<String>()
                    .split_whitespace()
                    .collect::<Vec<_>>()
                    .join(" ")
            })
            .collect();
        if cells.len() < 3 {
            continue;
        }
        let day_time = &cells[1];
        let group = cells[2].trim().to_string();
        if group.is_empty() {
            continue;
        }
        let Some((day, start_min, end_min)) = parse_day_time(day_time) else {
            continue;
        };

        let mode_or_type = cells.get(3).cloned().unwrap_or_default();
        let venue = cells.get(5).cloned().unwrap_or_default();
        let extra = cells.get(6).cloned().unwrap_or_default();
        let session_type = infer_session_type(&format!("{} {}", mode_or_type, extra));
        let lecturer = if extra.is_empty()
            || extra.eq_ignore_ascii_case("LECTURE")
            || extra.eq_ignore_ascii_case("TUTORIAL")
            || extra.eq_ignore_ascii_case("LAB")
        {
            String::new()
        } else {
            extra
        };

        let ext_key = format!("icress|{}|{}|{}|{}-{}", code, group, day, start_min, end_min);
        map.entry(group.clone()).or_default().push(NormalizedSlot {
            course_code: code.clone(),
            title: String::new(),
            group,
            session_type,
            day,
            start_min,
            end_min,
            venue,
            lecturer,
            external_key: ext_key,
            source: "uitm_icress".to_string(),
            source_ref: code.clone(),
        });
    }

    map.into_iter()
        .map(|(group, sessions)| GroupBundle { group, sessions })
        .collect()
}

pub fn parse_matric_json(data: &Value) -> Vec<NormalizedSlot> {
    let Some(days) = data.as_array() else {
        return vec![];
    };

    let mut seen: HashSet<String> = HashSet::new();
    let mut out = Vec::new();

    for day_obj in days {
        let hari = day_obj.get("hari").and_then(|v| v.as_str()).unwrap_or("");
        let Some(classes) = day_obj.get("jadual").and_then(|v| v.as_array()) else {
            continue;
        };
        for cls in classes {
            let course_code = cls
                .get("courseid")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .trim()
                .to_uppercase();
            let title = cls
                .get("course_desc")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .trim()
                .to_string();
            let masa = cls.get("masa").and_then(|v| v.as_str()).unwrap_or("");
            let group = cls
                .get("groups")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .trim()
                .to_string();
            let venue = cls
                .get("bilik")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .trim()
                .to_string();
            let lecturer = cls
                .get("lecturer")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .trim()
                .to_string();

            let combined = format!("{} ( {} )", hari, masa);
            let Some((day, start_min, end_min)) = parse_day_time(&combined) else {
                continue;
            };

            let dedup_key = format!("matric|{}|{}|{}|{}-{}", course_code, group, day, start_min, end_min);
            if !seen.insert(dedup_key.clone()) {
                continue;
            }

            out.push(NormalizedSlot {
                course_code,
                title,
                group,
                session_type: "lecture".to_string(),
                day,
                start_min,
                end_min,
                venue,
                lecturer,
                external_key: dedup_key,
                source: "uitm_matric".to_string(),
                source_ref: "MyStudent".to_string(),
            });
        }
    }

    out
}

fn infer_session_type(s: &str) -> String {
    let up = s.to_ascii_uppercase();
    if up.contains("LAB") || up.contains("MAKMAL") {
        "lab".to_string()
    } else if up.contains("TUT") {
        "tutorial".to_string()
    } else if up.contains("EXAM") || up.contains("TEST") {
        "exam".to_string()
    } else {
        "lecture".to_string()
    }
}

pub fn parse_day_time(input: &str) -> Option<(u8, u16, u16)> {
    let up = input.to_ascii_uppercase();
    let day = if up.contains("SUNDAY") || up.contains("AHAD") || up.starts_with("SUN ") || up.contains(" SUN") {
        0
    } else if up.contains("MONDAY") || up.contains("ISNIN") || up.starts_with("MON ") || up.contains(" MON") {
        1
    } else if up.contains("TUESDAY") || up.contains("SELASA") || up.starts_with("TUE") {
        2
    } else if up.contains("WEDNESDAY") || up.contains("RABU") || up.starts_with("WED") {
        3
    } else if up.contains("THURSDAY") || up.contains("KHAMIS") || up.starts_with("THU") {
        4
    } else if up.contains("FRIDAY") || up.contains("JUMAAT") || up.starts_with("FRI") {
        5
    } else if up.contains("SATURDAY") || up.contains("SABTU") || up.starts_with("SAT") {
        6
    } else {
        return None;
    };

    static RE_RANGE: OnceLock<Regex> = OnceLock::new();
    let re = RE_RANGE.get_or_init(|| {
        Regex::new(r"(\d{1,2})[:.](\d{2})\s*(AM|PM)?\s*[-–]\s*(\d{1,2})[:.](\d{2})\s*(AM|PM)?")
            .unwrap()
    });
    let cap = re.captures(&up)?;

    let sh: u16 = cap[1].parse().ok()?;
    let sm: u16 = cap[2].parse().ok()?;
    let s_mer = cap.get(3).map(|m| m.as_str());

    let eh: u16 = cap[4].parse().ok()?;
    let em: u16 = cap[5].parse().ok()?;
    let e_mer = cap.get(6).map(|m| m.as_str());

    let start_min = normalize_time_to_min(sh, sm, s_mer)?;
    let mut end_min = normalize_time_to_min(eh, em, e_mer)?;

    if end_min <= start_min && e_mer.is_none() && end_min + 720 <= 1440 {
        end_min += 720;
    }
    if end_min <= start_min || end_min > 1440 {
        return None;
    }
    Some((day, start_min, end_min))
}

fn normalize_time_to_min(hour: u16, min: u16, meridiem: Option<&str>) -> Option<u16> {
    if min >= 60 {
        return None;
    }
    let h24 = if (13..=23).contains(&hour) {
        // Fix UiTM's quirky "14:00 PM" / "13:00 PM" notation
        hour
    } else if hour == 24 && min == 0 {
        24
    } else if hour == 12 {
        match meridiem {
            Some("AM") => 0,
            _ => 12,
        }
    } else if (1..=11).contains(&hour) {
        match meridiem {
            Some("PM") => hour + 12,
            _ => hour,
        }
    } else if hour == 0 {
        0
    } else {
        return None;
    };
    Some(h24 * 60 + min)
}

fn fallback_campuses(notice: &str) -> ListResponse<Campus> {
    let items = vec![
        Campus { code: "B".into(), fullname: "SELANGOR - Shah Alam".into(), needs_faculty: true },
        Campus { code: "BA".into(), fullname: "SELANGOR - Puncak Alam".into(), needs_faculty: true },
        Campus { code: "BB".into(), fullname: "SELANGOR - Puncak Perdana".into(), needs_faculty: true },
        Campus { code: "BD".into(), fullname: "SELANGOR - Dengkil".into(), needs_faculty: true },
        Campus { code: "BS".into(), fullname: "SELANGOR - Sungai Buloh".into(), needs_faculty: true },
        Campus { code: "M".into(), fullname: "Melaka (Alor Gajah / Jasin / Bandaraya)".into(), needs_faculty: false },
        Campus { code: "J".into(), fullname: "Johor (Segamat / Pasir Gudang)".into(), needs_faculty: false },
        Campus { code: "K".into(), fullname: "Kedah (Sungai Petani / Merbok)".into(), needs_faculty: false },
        Campus { code: "D".into(), fullname: "Kelantan (Machang / Kota Bharu)".into(), needs_faculty: false },
        Campus { code: "T".into(), fullname: "Terengganu (Dungun / Chendering / Bukit Besi)".into(), needs_faculty: false },
        Campus { code: "C".into(), fullname: "Pahang (Jengka / Raub)".into(), needs_faculty: false },
        Campus { code: "N".into(), fullname: "Negeri Sembilan (Kuala Pilah / Seremban / Rembau)".into(), needs_faculty: false },
        Campus { code: "P".into(), fullname: "Pulau Pinang (Permatang Pauh / Bertam)".into(), needs_faculty: false },
        Campus { code: "A".into(), fullname: "Perak (Seri Iskandar / Tapah)".into(), needs_faculty: false },
        Campus { code: "R".into(), fullname: "Perlis (Arau)".into(), needs_faculty: false },
        Campus { code: "Q".into(), fullname: "Sarawak (Samarahan / Mukah)".into(), needs_faculty: false },
        Campus { code: "S".into(), fullname: "Sabah (Kota Kinabalu / Tawau)".into(), needs_faculty: false },
    ];
    ListResponse {
        items,
        fallback: true,
        notice: Some(notice.to_string()),
    }
}

fn fallback_faculties(notice: &str) -> ListResponse<Faculty> {
    let items = vec![
        Faculty { code: "CS".into(), fullname: "College of Computing, Informatics & Mathematics".into() },
        Faculty { code: "CE".into(), fullname: "College of Engineering".into() },
        Faculty { code: "BM".into(), fullname: "Faculty of Business & Management".into() },
        Faculty { code: "AC".into(), fullname: "Faculty of Accountancy".into() },
        Faculty { code: "LW".into(), fullname: "Faculty of Law".into() },
        Faculty { code: "AP".into(), fullname: "College of Built Environment".into() },
        Faculty { code: "AS".into(), fullname: "Faculty of Applied Sciences".into() },
        Faculty { code: "MC".into(), fullname: "Faculty of Communication & Media Studies".into() },
        Faculty { code: "PH".into(), fullname: "Faculty of Pharmacy".into() },
        Faculty { code: "HS".into(), fullname: "Faculty of Health Sciences".into() },
        Faculty { code: "LG".into(), fullname: "Academy of Language Studies".into() },
        Faculty { code: "IC".into(), fullname: "Academy of Contemporary Islamic Studies".into() },
    ];
    ListResponse {
        items,
        fallback: true,
        notice: Some(notice.to_string()),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_uitm_quirky_times_and_malay_days() {
        assert_eq!(parse_day_time("MONDAY ( 14:00 PM-16:00 PM )"), Some((1, 840, 960)));
        assert_eq!(parse_day_time("WEDNESDAY 12:00 PM - 13:00 PM"), Some((3, 720, 780)));
        assert_eq!(parse_day_time("THURSDAY ( 08:00 AM-10:00 AM )"), Some((4, 480, 600)));
        assert_eq!(parse_day_time("ISNIN 2:00 PM-4:00 PM"), Some((1, 840, 960)));
        assert_eq!(parse_day_time("AHAD 10:00 AM - 12:00 PM"), Some((0, 600, 720)));
        assert_eq!(parse_day_time("JUMAAT 14:00 - 16:00"), Some((5, 840, 960)));
        assert_eq!(parse_day_time("INVALID 08:00 - 10:00"), None);
    }

    #[test]
    fn rejects_ssrf_paths() {
        assert!(is_safe_icress_path("list.cfm?course=CSC404&campus=B"));
        assert!(is_safe_icress_path("21_timetable_report_view.cfm?id=123"));
        assert!(!is_safe_icress_path("https://evil.com/x"));
        assert!(!is_safe_icress_path("../secret.cfm"));
        assert!(!is_safe_icress_path("/etc/passwd"));
        assert!(!is_safe_icress_path("foo\\bar.cfm"));
    }

    #[test]
    fn parses_icress_groups_html_table() {
        let html = r#"
        <table>
          <tr><th>No</th><th>Day/Time</th><th>Group</th><th>Mode</th><th>Attempt</th><th>Room</th></tr>
          <tr><td>1</td><td>MONDAY ( 14:00 PM-16:00 PM )</td><td>CS2403A</td><td>Full-Time</td><td>1</td><td>DK1</td></tr>
          <tr><td>2</td><td>WEDNESDAY ( 08:00 AM-10:00 AM )</td><td>CS2403A</td><td>Lab</td><td>1</td><td>MK2</td></tr>
        </table>"#;
        let groups = parse_groups_html(html, "csc404");
        assert_eq!(groups.len(), 1);
        assert_eq!(groups[0].group, "CS2403A");
        assert_eq!(groups[0].sessions.len(), 2);
        assert_eq!(groups[0].sessions[0].start_min, 840);
        assert_eq!(groups[0].sessions[0].venue, "DK1");
        assert_eq!(groups[0].sessions[1].session_type, "lab");
    }

    #[test]
    fn validates_matric_number() {
        assert!(is_valid_matric("2024123456"));
        assert!(!is_valid_matric("2024/abc"));
        assert!(!is_valid_matric("123"));
    }
}
