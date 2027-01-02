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
const ICRESS_DEFAULT_SUBMIT: &str = "INDEX_RESULT_lII1II11I1lIIII11IIl1I111I.cfm";
const ICRESS_DEFAULT_CAMPUS_METHOD: &str =
    "cfc/select.cfc?method=CAM_lII1II11I1lIIII11IIl1I111I&key=All&page=1&page_limit=100";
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

#[derive(Clone)]
struct MainPageInfo {
    hidden_inputs: HashMap<String, String>,
    submission_path: String,
    campus_select_location: String,
    cookie_header: String,
}

#[derive(Default)]
struct UitmCache {
    health: Option<CacheEntry<HealthResponse>>,
    main_page: Option<CacheEntry<MainPageInfo>>,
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

impl Default for UitmClient {
    fn default() -> Self {
        Self::new()
    }
}

impl UitmClient {
    pub fn new() -> Self {
        let http = Client::builder()
            .timeout(Duration::from_secs(30))
            .connect_timeout(Duration::from_secs(12))
            .user_agent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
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

        let url = format!("{}{}", ICRESS_BASE, ICRESS_DEFAULT_CAMPUS_METHOD);
        let up = match self
            .http
            .get(url)
            .header("Referer", ICRESS_REFERER)
            .timeout(Duration::from_secs(12))
            .send()
            .await
        {
            Ok(resp) => {
                let status = resp.status();
                match resp.text().await {
                    Ok(text) => status.is_success() && (text.contains("results") || text.contains("DATA") || text.contains(" - ")),
                    Err(e) => {
                        tracing::warn!("iCRESS health body read failed: {}", e);
                        false
                    }
                }
            }
            Err(e) => {
                tracing::warn!("iCRESS health check unreachable: {}", e);
                false
            }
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

        let dynamic_path = match self.fetch_main_page_info(false).await {
            Ok(info) if !info.campus_select_location.is_empty() => info.campus_select_location,
            _ => ICRESS_DEFAULT_CAMPUS_METHOD.to_string(),
        };
        let url = if dynamic_path.contains('?') {
            if dynamic_path.contains("page_limit=") {
                format!("{}{}", ICRESS_BASE, dynamic_path)
            } else {
                format!("{}{}&key=All&page=1&page_limit=100", ICRESS_BASE, dynamic_path)
            }
        } else {
            format!("{}{}?key=All&page=1&page_limit=100", ICRESS_BASE, dynamic_path)
        };

        let fetched = self.fetch_select_campuses(&url).await;
        let response = match fetched {
            Ok(items) if !items.is_empty() => ListResponse {
                items,
                fallback: false,
                notice: None,
            },
            Ok(_) => fallback_campuses("UiTM campus list returned empty; showing common campuses."),
            Err(e) => {
                tracing::warn!("UiTM campus fetch failed: {}", e);
                fallback_campuses(
                    "UiTM iCRESS is currently unreachable from this network. Showing common campuses — Matric Auto-Fetch or Custom Generator options still work.",
                )
            }
        };

        let ttl = if response.fallback {
            Duration::from_secs(90)
        } else {
            Duration::from_secs(6 * 3600)
        };
        self.cache.write().await.campuses = Some(CacheEntry::new(response.clone(), ttl));
        response
    }

    pub async fn get_faculties(&self) -> ListResponse<Faculty> {
        if let Some(entry) = self.cache.read().await.faculties.as_ref() {
            if let Some(val) = entry.get_if_valid() {
                return val;
            }
        }

        let url = format!(
            "{}cfc/select.cfc?method=FAC_lII1II11I1lIIII11IIl1I111I&key=All&page=1&page_limit=100",
            ICRESS_BASE
        );
        let fetched = self.fetch_select_faculties(&url).await;
        let response = match fetched {
            Ok(items) if !items.is_empty() => ListResponse {
                items,
                fallback: false,
                notice: None,
            },
            Ok(_) => fallback_faculties("UiTM faculty list returned empty; showing common faculties."),
            Err(e) => {
                tracing::warn!("UiTM faculty fetch failed: {}", e);
                fallback_faculties(
                    "UiTM iCRESS is currently unreachable from this network. Showing common Selangor faculties for reference.",
                )
            }
        };

        let ttl = if response.fallback {
            Duration::from_secs(90)
        } else {
            Duration::from_secs(6 * 3600)
        };
        self.cache.write().await.faculties = Some(CacheEntry::new(response.clone(), ttl));
        response
    }

    pub async fn get_subjects(
        &self,
        campus: &str,
        faculty: &str,
        course: &str,
    ) -> Result<Vec<SubjectItem>, String> {
        let campus = campus.trim();
        let faculty = faculty.trim();
        let course = course.trim().to_uppercase();
        if campus.is_empty() || campus.len() > 24 || faculty.len() > 24 || course.len() > 24 {
            return Err("Invalid campus, faculty, or course code.".into());
        }

        let cache_key = format!("{}|{}|{}", campus, faculty, course);
        if let Some(entry) = self.cache.read().await.subjects.get(&cache_key) {
            if let Some(val) = entry.get_if_valid() {
                return Ok(val);
            }
        }

        let page_info = self.fetch_main_page_info(false).await?;
        let submit_path = if page_info.submission_path.is_empty() {
            ICRESS_DEFAULT_SUBMIT.to_string()
        } else {
            page_info.submission_path.clone()
        };
        if !is_safe_icress_path(&submit_path) {
            return Err("Rejected unexpected UiTM submission path.".into());
        }

        let mut search_order = vec![campus.to_string()];
        if campus == "B" && !course.is_empty() {
            search_order.extend(["HEP", "APB", "CITU"].into_iter().map(String::from));
        }

        let mut subjects = Vec::new();
        for cand_campus in search_order {
            let mut form = page_info.hidden_inputs.clone();
            form.insert("search_campus".to_string(), cand_campus);
            if !faculty.is_empty() {
                form.insert("search_faculty".to_string(), faculty.to_string());
            } else {
                form.entry("search_faculty".to_string()).or_default();
            }
            form.insert("search_course".to_string(), course.clone());

            let submit_url = format!("{}{}", ICRESS_BASE, submit_path);
            let mut req = self
                .http
                .post(submit_url)
                .header("Referer", ICRESS_REFERER)
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .form(&form);
            if !page_info.cookie_header.is_empty() {
                req = req.header("Cookie", &page_info.cookie_header);
            }

            let resp = req
                .send()
                .await
                .map_err(|e| {
                    tracing::warn!("iCRESS subject request failed: {}", e);
                    "UiTM iCRESS timed out while loading subjects. Please try again later.".to_string()
                })?;
            let html = resp
                .text()
                .await
                .map_err(|_| "Failed to read UiTM subject response.".to_string())?;

            subjects = parse_subjects_html(&html);
            if !subjects.is_empty() {
                break;
            }
        }

        if !subjects.is_empty() {
            self.cache.write().await.subjects.insert(
                cache_key,
                CacheEntry::new(subjects.clone(), Duration::from_secs(20 * 60)),
            );
        }
        Ok(subjects)
    }

    pub async fn get_groups(&self, path: &str, subject: &str) -> Result<Vec<GroupBundle>, String> {
        let path = path.trim().trim_start_matches('/');
        if !is_safe_icress_path(path) {
            return Err("Invalid timetable path.".into());
        }

        let cache_key = format!("{}|{}", path, subject.trim().to_uppercase());
        if let Some(entry) = self.cache.read().await.groups.get(&cache_key) {
            if let Some(val) = entry.get_if_valid() {
                return Ok(val);
            }
        }

        let page_info = self.fetch_main_page_info(false).await.ok();
        let url = format!("{}{}", ICRESS_BASE, path);
        let mut req = self.http.get(url).header("Referer", ICRESS_REFERER);
        if let Some(info) = page_info {
            if !info.cookie_header.is_empty() {
                req = req.header("Cookie", info.cookie_header);
            }
        }

        let resp = req
            .send()
            .await
            .map_err(|e| {
                tracing::warn!("iCRESS groups request failed: {}", e);
                "UiTM iCRESS timed out while loading class groups.".to_string()
            })?;
        let html = resp
            .text()
            .await
            .map_err(|_| "Failed to read UiTM class group response.".to_string())?;

        let bundles = parse_groups_html(&html, subject);
        if !bundles.is_empty() {
            self.cache.write().await.groups.insert(
                cache_key,
                CacheEntry::new(bundles.clone(), Duration::from_secs(20 * 60)),
            );
        }
        Ok(bundles)
    }

    pub async fn fetch_by_matric(&self, matric_no: &str) -> Result<Vec<NormalizedSlot>, String> {
        let trimmed = matric_no.trim();
        if !is_valid_matric(trimmed) {
            return Err("Matric number must contain 6 to 16 digits only.".into());
        }

        // Never log the student's matric number
        let url = format!("{}{}.json", MYSTUDENT_CDN, trimmed);
        let mut last_err = String::from("Could not reach UiTM MyStudent timetable feed right now.");
        let mut payload: Option<Value> = None;

        for attempt in 0..3 {
            match self
                .http
                .get(&url)
                .header("Referer", "https://mystudent.uitm.edu.my/")
                .header("Accept", "application/json")
                .send()
                .await
            {
                Ok(resp) => {
                    if resp.status().as_u16() == 404 {
                        return Err("No timetable found for that matric number yet. Try iCRESS Course Browser or add courses in the Generator.".into());
                    }
                    if !resp.status().is_success() {
                        last_err = format!("UiTM MyStudent returned HTTP {}.", resp.status().as_u16());
                    } else {
                        match resp.json::<Value>().await {
                            Ok(val) => {
                                payload = Some(val);
                                break;
                            }
                            Err(e) => {
                                tracing::warn!("MyStudent JSON parse failed: {}", e);
                                last_err = "Unexpected response from UiTM MyStudent timetable feed.".into();
                            }
                        }
                    }
                }
                Err(e) => {
                    tracing::warn!("MyStudent request attempt {} failed: {}", attempt + 1, e);
                    last_err = "Could not reach UiTM MyStudent timetable feed right now.".into();
                }
            }
            if attempt < 2 {
                tokio::time::sleep(Duration::from_millis(500)).await;
            }
        }

        let data = payload.ok_or(last_err)?;
        let slots = parse_matric_json(&data);
        if slots.is_empty() {
            return Err("No classes found for that matric number yet.".into());
        }
        Ok(slots)
    }

    async fn fetch_select_campuses(&self, url: &str) -> Result<Vec<Campus>, String> {
        let resp = self
            .http
            .get(url)
            .header("Referer", ICRESS_REFERER)
            .header("Accept", "application/json, text/javascript, */*")
            .send()
            .await
            .map_err(|e| e.to_string())?;
        let text = resp.text().await.map_err(|e| e.to_string())?;
        if let Ok(val) = serde_json::from_str::<Value>(&text) {
            return Ok(parse_campuses_json(&val));
        }
        Ok(parse_campuses_text(&text))
    }

    async fn fetch_select_faculties(&self, url: &str) -> Result<Vec<Faculty>, String> {
        let resp = self
            .http
            .get(url)
            .header("Referer", ICRESS_REFERER)
            .header("Accept", "application/json, text/javascript, */*")
            .send()
            .await
            .map_err(|e| e.to_string())?;
        let text = resp.text().await.map_err(|e| e.to_string())?;
        if let Ok(val) = serde_json::from_str::<Value>(&text) {
            return Ok(parse_faculties_json(&val));
        }
        Ok(parse_faculties_text(&text))
    }

    async fn fetch_main_page_info(&self, force_refresh: bool) -> Result<MainPageInfo, String> {
        if !force_refresh {
            if let Some(entry) = self.cache.read().await.main_page.as_ref() {
                if let Some(val) = entry.get_if_valid() {
                    return Ok(val);
                }
            }
        }

        let url = format!("{}index.cfm", ICRESS_BASE);
        let resp = self
            .http
            .get(url)
            .header("Referer", ICRESS_REFERER)
            .send()
            .await
            .map_err(|e| {
                tracing::warn!("iCRESS index.cfm fetch failed: {}", e);
                "UiTM iCRESS is unreachable right now. Please try again later.".to_string()
            })?;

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

        let info = parse_main_page_info(&html, cookie_header);
        self.cache.write().await.main_page =
            Some(CacheEntry::new(info.clone(), Duration::from_secs(10 * 60)));
        Ok(info)
    }
}

fn extract_ajax_url(script: &str) -> Option<String> {
    static RE_URL: OnceLock<Vec<Regex>> = OnceLock::new();
    let patterns = RE_URL.get_or_init(|| {
        vec![
            Regex::new(r#"url\s*:\s*['"]([^'"]+)['"]"#).unwrap(),
            Regex::new(r#"\$\.ajax\(\s*['"]([^'"]+)['"]"#).unwrap(),
            Regex::new(r#"\$\.post\(\s*['"]([^'"]+)['"]"#).unwrap(),
            Regex::new(r#"fetch\(\s*['"]([^'"]+)['"]"#).unwrap(),
        ]
    });
    for re in patterns {
        if let Some(cap) = re.captures(script) {
            let val = cap[1].trim().trim_start_matches('/');
            if !val.is_empty() {
                return Some(val.to_string());
            }
        }
    }
    None
}

fn parse_main_page_info(html: &str, cookie_header: String) -> MainPageInfo {
    let doc = Html::parse_document(html);
    let mut hidden_inputs = HashMap::new();
    let mut id_to_name = HashMap::new();
    let mut submission_path = String::new();
    let mut campus_select_location = String::new();

    if let Ok(sel) = Selector::parse("input") {
        for el in doc.select(&sel) {
            let ty = el.value().attr("type").unwrap_or("");
            if ty.eq_ignore_ascii_case("hidden") {
                let name = el.value().attr("name").unwrap_or("").trim();
                let id = el.value().attr("id").unwrap_or("").trim();
                let value = el.value().attr("value").unwrap_or("").to_string();
                if !name.is_empty() {
                    hidden_inputs.insert(name.to_string(), value);
                    if !id.is_empty() {
                        id_to_name.insert(id.to_string(), name.to_string());
                    }
                }
            }
        }
    }

    if let Ok(sel) = Selector::parse("select") {
        for el in doc.select(&sel) {
            if let Some(name) = el.value().attr("name") {
                hidden_inputs
                    .entry(name.to_string())
                    .or_insert_with(|| el.value().attr("value").unwrap_or("").to_string());
            }
        }
    }

    static RE_SET_VAL: OnceLock<Regex> = OnceLock::new();
    let re_set = RE_SET_VAL.get_or_init(|| {
        Regex::new(r#"document\.getElementById\(\s*['"]([^'"]+)['"]\s*\)\.value\s*=\s*['"]([^'"]*)['"]"#)
            .unwrap()
    });

    if let Ok(sel) = Selector::parse("script") {
        for el in doc.select(&sel) {
            let js = el.text().collect::<String>();
            if let Some(idx) = js.find("check_form_before_submit") {
                let block = &js[idx..];
                for cap in re_set.captures_iter(block) {
                    let id = cap[1].trim();
                    let val = cap[2].to_string();
                    let target_name = id_to_name
                        .get(id)
                        .cloned()
                        .unwrap_or_else(|| id.to_string());
                    hidden_inputs.insert(target_name, val);
                }
                if submission_path.is_empty() {
                    if let Some(u) = extract_ajax_url(block) {
                        if u.to_ascii_lowercase().contains(".cfm") {
                            submission_path = u;
                        }
                    }
                }
            }
            if campus_select_location.is_empty() {
                if let Some(idx) = js.find("find_cam_icress_student") {
                    if let Some(u) = extract_ajax_url(&js[idx..]) {
                        campus_select_location = u;
                    }
                }
            }
        }
    }

    if submission_path.is_empty() {
        if let Ok(sel) = Selector::parse("form") {
            if let Some(form) = doc.select(&sel).next() {
                if let Some(action) = form.value().attr("action") {
                    let cleaned = action
                        .trim()
                        .trim_start_matches('/')
                        .replace("estudent/class_timetable/", "");
                    if !cleaned.is_empty() && is_safe_icress_path(&cleaned) {
                        submission_path = cleaned;
                    }
                }
            }
        }
    }

    MainPageInfo {
        hidden_inputs,
        submission_path,
        campus_select_location,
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

fn extract_rows(data: &Value) -> Vec<(String, String)> {
    // Shape 1: { "results": [{ "id": "...", "text": "..." }] }
    if let Some(arr) = data
        .get("results")
        .or_else(|| data.get("rows"))
        .or_else(|| data.get("data"))
        .or_else(|| data.get("items"))
        .and_then(|v| v.as_array())
    {
        return arr
            .iter()
            .map(|item| {
                let id = item
                    .get("id")
                    .or_else(|| item.get("code"))
                    .and_then(|v| v.as_str())
                    .unwrap_or("")
                    .trim()
                    .to_string();
                let text = item
                    .get("text")
                    .or_else(|| item.get("name"))
                    .and_then(|v| v.as_str())
                    .unwrap_or("")
                    .trim()
                    .to_string();
                (id, text)
            })
            .collect();
    }
    // Shape 2: ColdFusion { "COLUMNS": [...], "DATA": [[...]] }
    if let (Some(cols), Some(rows)) = (
        data.get("COLUMNS").and_then(|v| v.as_array()),
        data.get("DATA").and_then(|v| v.as_array()),
    ) {
        let id_idx = cols
            .iter()
            .position(|c| {
                matches!(
                    c.as_str().unwrap_or("").to_ascii_lowercase().as_str(),
                    "id" | "code"
                )
            })
            .unwrap_or(0);
        let text_idx = cols
            .iter()
            .position(|c| {
                matches!(
                    c.as_str().unwrap_or("").to_ascii_lowercase().as_str(),
                    "text" | "name" | "fullname"
                )
            })
            .unwrap_or(1);
        return rows
            .iter()
            .filter_map(|r| {
                let arr = r.as_array()?;
                let id = arr.get(id_idx)?.as_str().unwrap_or("").trim().to_string();
                let text = arr.get(text_idx)?.as_str().unwrap_or("").trim().to_string();
                Some((id, text))
            })
            .collect();
    }
    vec![]
}

fn parse_campuses_json(data: &Value) -> Vec<Campus> {
    let mut out = Vec::new();
    for (id, text) in extract_rows(data) {
        if id.is_empty() || id == "X" || text.is_empty() {
            continue;
        }
        if text.to_ascii_uppercase().contains("SELANGOR") {
            out.push(Campus {
                code: id,
                fullname: text,
                needs_faculty: true,
            });
        } else if let Some((code, name)) = text.split_once('-') {
            out.push(Campus {
                code: if id.is_empty() { code.trim().to_string() } else { id },
                fullname: name.trim().to_string(),
                needs_faculty: false,
            });
        } else {
            out.push(Campus {
                code: id,
                fullname: text,
                needs_faculty: false,
            });
        }
    }
    out
}

fn parse_campuses_text(raw: &str) -> Vec<Campus> {
    static RE_BR: OnceLock<Regex> = OnceLock::new();
    let re_br = RE_BR.get_or_init(|| Regex::new(r"(?i)<br\s*/?>").unwrap());
    let mut out = Vec::new();
    for line in re_br.split(raw) {
        let trimmed = line.trim();
        if let Some((code, name)) = trimmed.split_once('-') {
            let code = code.trim();
            let name = name.trim();
            if !code.is_empty() && code != "X" && !name.is_empty() && code.len() <= 8 {
                out.push(Campus {
                    code: code.to_string(),
                    fullname: name.to_string(),
                    needs_faculty: name.to_ascii_uppercase().contains("SELANGOR"),
                });
            }
        }
    }
    out
}

fn parse_faculties_json(data: &Value) -> Vec<Faculty> {
    let mut out = Vec::new();
    for (id, text) in extract_rows(data) {
        if text.is_empty() {
            continue;
        }
        if let Some((code, name)) = text.split_once('-') {
            out.push(Faculty {
                code: if id.is_empty() { code.trim().to_string() } else { id },
                fullname: name.trim().to_string(),
            });
        } else if !id.is_empty() {
            out.push(Faculty {
                code: id,
                fullname: text,
            });
        }
    }
    out
}

fn parse_faculties_text(raw: &str) -> Vec<Faculty> {
    static RE_BR: OnceLock<Regex> = OnceLock::new();
    let re_br = RE_BR.get_or_init(|| Regex::new(r"(?i)<br\s*/?>").unwrap());
    let mut out = Vec::new();
    for line in re_br.split(raw) {
        if let Some((code, name)) = line.trim().split_once('-') {
            let code = code.trim();
            let name = name.trim();
            if !code.is_empty() && !name.is_empty() && code.len() <= 8 {
                out.push(Faculty {
                    code: code.to_string(),
                    fullname: name.to_string(),
                });
            }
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
    let mut seen = HashSet::new();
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
            .trim_start_matches('/')
            .to_string();
        if !subject.is_empty()
            && !href.is_empty()
            && is_safe_icress_path(&href)
            && seen.insert(href.clone())
        {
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
    let mut seen = HashSet::new();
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
        let session_type = infer_session_type(&mode_or_type);

        // In UiTM iCRESS, cells[6] is the program/subject code (not the lecturer name)
        let ext_key = format!("icress|{}|{}|{}|{}-{}", code, group, day, start_min, end_min);
        if !seen.insert(ext_key.clone()) {
            continue;
        }
        map.entry(group.clone()).or_default().push(NormalizedSlot {
            course_code: code.clone(),
            title: String::new(),
            group,
            session_type,
            day,
            start_min,
            end_min,
            venue,
            lecturer: String::new(),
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
    // Support BOTH real cdn.uitm.link date-keyed Object {"2026-12-28": {"hari": ..., "jadual": [...]}}
    // AND legacy Array [{"hari": ..., "jadual": [...]}].
    let day_objects: Vec<&Value> = match data {
        Value::Array(arr) => arr.iter().collect(),
        Value::Object(map) => {
            let mut entries: Vec<(&String, &Value)> = map.iter().collect();
            entries.sort_by_key(|(k, _)| *k);
            entries.into_iter().map(|(_, v)| v).collect()
        }
        _ => return vec![],
    };

    let mut index_by_key: HashMap<String, usize> = HashMap::new();
    let mut out: Vec<NormalizedSlot> = Vec::new();

    for day_obj in day_objects {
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
            if course_code.is_empty() {
                continue;
            }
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

            let dedup_key = format!(
                "matric|{}|{}|{}|{}-{}",
                course_code, group, day, start_min, end_min
            );
            if let Some(&idx) = index_by_key.get(&dedup_key) {
                // Merge richer metadata if an earlier week had null room/lecturer/title
                if out[idx].venue.is_empty() && !venue.is_empty() {
                    out[idx].venue = venue;
                }
                if out[idx].lecturer.is_empty() && !lecturer.is_empty() {
                    out[idx].lecturer = lecturer;
                }
                if out[idx].title.is_empty() && !title.is_empty() {
                    out[idx].title = title;
                }
                continue;
            }

            index_by_key.insert(dedup_key.clone(), out.len());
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
        // Fix UiTM's quirky "14:00 PM" / "16:00 PM" notation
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
    fn parses_date_keyed_mystudent_object_and_merges_null_rooms() {
        let json = serde_json::json!({
            "2026-12-28": {
                "hari": "Monday",
                "jadual": [
                    {"course_desc": "PEMBELAJARAN MESIN", "courseid": "ISP560", "groups": "CS2594A", "masa": "08:00 AM - 10:00 AM", "bilik": null},
                    {"course_desc": "BAHASA INGGERIS", "courseid": "LCC500", "groups": "CSLCC500-01", "masa": "14:00 PM - 16:00 PM", "bilik": "Bilik BK28"}
                ]
            },
            "2027-01-04": {
                "hari": "Monday",
                "jadual": [
                    {"course_desc": "PEMBELAJARAN MESIN", "courseid": "ISP560", "groups": "CS2594A", "masa": "08:00 AM - 10:00 AM", "bilik": "MK3", "lecturer": "Dr. Amir"}
                ]
            }
        });
        let slots = parse_matric_json(&json);
        assert_eq!(slots.len(), 2);
        assert_eq!(slots[0].course_code, "ISP560");
        assert_eq!(slots[0].venue, "MK3");
        assert_eq!(slots[0].lecturer, "Dr. Amir");
        assert_eq!(slots[1].course_code, "LCC500");
        assert_eq!(slots[1].start_min, 840);
        assert_eq!(slots[1].end_min, 960);
    }

    #[test]
    fn maps_distinct_hidden_input_id_to_name_in_main_page() {
        let html = r#"
        <html><body>
          <input type="hidden" id="tok_id_1" name="tok_name_1" value="" />
          <script>
            function check_form_before_submit() {
              document.getElementById('tok_id_1').value = 'secret_val';
              $.ajax({ url: 'INDEX_RESULT_CUSTOM.cfm' });
            }
            function find_cam_icress_student() {
              $.ajax({ url: 'AJAX_campus.cfm' });
            }
          </script>
        </body></html>"#;
        let info = parse_main_page_info(html, "CFID=1".into());
        assert_eq!(info.hidden_inputs.get("tok_name_1").map(String::as_str), Some("secret_val"));
        assert_eq!(info.submission_path, "INDEX_RESULT_CUSTOM.cfm");
        assert_eq!(info.campus_select_location, "AJAX_campus.cfm");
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
    fn parses_icress_groups_without_putting_program_code_in_lecturer() {
        let html = r#"
        <table>
          <tr><th>No</th><th>Day/Time</th><th>Group</th><th>Mode</th><th>Attempt</th><th>Room</th><th>Program</th></tr>
          <tr><td>1</td><td>MONDAY ( 14:00 PM-16:00 PM )</td><td>CS2403A</td><td>Full-Time</td><td>1</td><td>DK1</td><td>CS240</td></tr>
          <tr><td>2</td><td>WEDNESDAY ( 08:00 AM-10:00 AM )</td><td>CS2403A</td><td>Lab</td><td>1</td><td>MK2</td><td>CS240</td></tr>
        </table>"#;
        let groups = parse_groups_html(html, "csc404");
        assert_eq!(groups.len(), 1);
        assert_eq!(groups[0].group, "CS2403A");
        assert_eq!(groups[0].sessions.len(), 2);
        assert_eq!(groups[0].sessions[0].start_min, 840);
        assert_eq!(groups[0].sessions[0].venue, "DK1");
        assert_eq!(groups[0].sessions[0].lecturer, "");
        assert_eq!(groups[0].sessions[1].session_type, "lab");
    }

    #[test]
    fn validates_matric_number() {
        assert!(is_valid_matric("2024123456"));
        assert!(!is_valid_matric("2024/abc"));
        assert!(!is_valid_matric("123"));
    }
}
