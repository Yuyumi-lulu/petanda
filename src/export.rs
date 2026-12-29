use crate::models::{ExportIcsRequest, ExportSiteRequest, ExportSlot};

fn html_escape(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for ch in input.chars() {
        match ch {
            '&' => out.push_str("&amp;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            '"' => out.push_str("&quot;"),
            '\'' => out.push_str("&#39;"),
            _ => out.push(ch),
        }
    }
    out
}

fn sanitize_hex_color(input: &str, fallback: &str) -> String {
    let s = input.trim();
    if s.len() == 7 && s.starts_with('#') && s[1..].chars().all(|c| c.is_ascii_hexdigit()) {
        s.to_string()
    } else {
        fallback.to_string()
    }
}

fn sanitize_url(input: &str) -> Option<String> {
    let s = input.trim();
    if s.is_empty() {
        return None;
    }
    let lower = s.to_ascii_lowercase();
    if lower.starts_with("https://") || lower.starts_with("http://") {
        Some(s.to_string())
    } else {
        None
    }
}

fn min_to_label(min: u16) -> String {
    let clamped = min.min(1440);
    let h = clamped / 60;
    let m = clamped % 60;
    format!("{:02}:{:02}", h, m)
}

fn min_to_12h(min: u16) -> String {
    let clamped = min.min(1440);
    let h24 = (clamped / 60) % 24;
    let m = clamped % 60;
    let suffix = if h24 >= 12 { "PM" } else { "AM" };
    let h12 = match h24 % 12 {
        0 => 12,
        n => n,
    };
    format!("{}:{:02} {}", h12, m, suffix)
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

fn day_short(day: u8) -> &'static str {
    match day {
        0 => "Sun",
        1 => "Mon",
        2 => "Tue",
        3 => "Wed",
        4 => "Thu",
        5 => "Fri",
        6 => "Sat",
        _ => "Mon",
    }
}

fn days_for_preset(preset: &str) -> Vec<u8> {
    match preset {
        "sun_thu" => vec![0, 1, 2, 3, 4],
        "full_week" => vec![1, 2, 3, 4, 5, 6, 0],
        _ => vec![1, 2, 3, 4, 5],
    }
}

fn safe_json_for_script<T: serde::Serialize>(val: &T) -> String {
    serde_json::to_string(val)
        .unwrap_or_else(|_| "[]".to_string())
        .replace('<', "\\u003c")
        .replace('>', "\\u003e")
        .replace('&', "\\u0026")
}

pub fn render_standalone_html(req: &ExportSiteRequest) -> String {
    let title = html_escape(&req.site_title);
    let subtitle = html_escape(&req.subtitle);
    let author = html_escape(&req.author_label);
    let accent = sanitize_hex_color(&req.accent_color, "#2563eb");
    let theme_attr = match req.theme_mode.as_str() {
        "dark" => "dark",
        "light" => "light",
        _ => "system",
    };

    let mut active_days = days_for_preset(&req.week_preset);
    for slot in &req.slots {
        if slot.day <= 6 && !active_days.contains(&slot.day) {
            active_days.push(slot.day);
        }
    }

    let mut min_hour: u16 = 8;
    let mut max_hour: u16 = 18;
    for slot in &req.slots {
        if slot.start_min < slot.end_min && slot.end_min <= 1440 {
            min_hour = min_hour.min(slot.start_min / 60);
            max_hour = max_hour.max((slot.end_min + 59) / 60);
        }
    }
    let min_hour = min_hour.min(22);
    let max_hour = max_hour.max(min_hour + 1).min(24);
    let hour_count = max_hour - min_hour;
    let px_per_hour: f64 = 64.0;
    let total_height = (hour_count as f64) * px_per_hour;

    let mut hour_labels = String::new();
    for h in min_hour..=max_hour {
        let top = ((h - min_hour) as f64) * px_per_hour;
        hour_labels.push_str(&format!(
            r#"<div class="time-tick" style="top:{top:.0}px">{:02}:00</div>"#,
            h
        ));
    }

    let mut header_cells = String::new();
    let mut day_columns = String::new();
    let mut filter_pills = String::from(r#"<button class="pill active" data-day="all">All</button>"#);
    let mut agenda_sections = String::new();

    for &d in &active_days {
        header_cells.push_str(&format!(r#"<div class="day-head">{}</div>"#, day_short(d)));
        filter_pills.push_str(&format!(
            r#"<button class="pill" data-day="{d}">{}</button>"#,
            day_short(d)
        ));

        let mut day_slots: Vec<&ExportSlot> = req
            .slots
            .iter()
            .filter(|s| s.day == d && s.start_min < s.end_min && s.end_min <= 1440)
            .collect();
        day_slots.sort_by_key(|s| (s.start_min, s.end_min));

        let mut col_blocks = String::new();
        for s in &day_slots {
            let color = sanitize_hex_color(&s.color, &accent);
            let top = ((s.start_min as f64) - (min_hour as f64 * 60.0)) / 60.0 * px_per_hour;
            let height = (((s.end_min - s.start_min) as f64) / 60.0 * px_per_hour).max(30.0);
            let code = html_escape(&s.course_code);
            let name = html_escape(&s.title);
            let grp = html_escape(&s.group);
            let venue = html_escape(&s.venue);
            let lec = html_escape(&s.lecturer);
            let notes = html_escape(&s.notes);
            let parity = html_escape(&s.week_parity);
            let time_range = format!("{} - {}", min_to_12h(s.start_min), min_to_12h(s.end_min));
            let link_html = sanitize_url(&s.meeting_url)
                .map(|u| {
                    format!(
                        r#"<a class="slot-link" href="{}" target="_blank" rel="noopener noreferrer">Open link</a>"#,
                        html_escape(&u)
                    )
                })
                .unwrap_or_default();
            let parity_badge = if s.week_parity == "odd" || s.week_parity == "even" {
                format!(r#"<span class="chip">{} wk</span>"#, parity)
            } else {
                String::new()
            };
            let tooltip_meta = safe_json_for_script(&serde_json::json!({
                "courseCode": s.course_code,
                "title": s.title,
                "group": s.group,
                "sessionType": s.session_type,
                "day": day_name(d),
                "time": time_range,
                "venue": s.venue,
                "lecturer": s.lecturer,
                "weekParity": s.week_parity,
                "startDate": s.start_date,
                "endDate": s.end_date,
                "notes": s.notes,
                "meetingUrl": sanitize_url(&s.meeting_url).unwrap_or_default(),
                "color": color,
            }));

            col_blocks.push_str(&format!(
                r#"<button type="button" class="slot" style="top:{top:.1}px;height:{height:.1}px;--slot-color:{color}" data-slot="{meta}">
                  <div class="slot-code">{code}{badge}</div>
                  <div class="slot-title">{name}</div>
                  <div class="slot-meta">{time}{venue_part}</div>
                </button>"#,
                meta = html_escape(&tooltip_meta),
                badge = if grp.is_empty() {
                    String::new()
                } else {
                    format!(r#" <span class="slot-grp">{}</span>"#, grp)
                },
                time = html_escape(&min_to_label(s.start_min)),
                venue_part = if venue.is_empty() {
                    String::new()
                } else {
                    format!(" · {}", venue)
                },
            ));
            let _ = (lec, notes, link_html, parity_badge);
        }

        let mut grid_lines = String::new();
        for h in 0..hour_count {
            let y = (h as f64) * px_per_hour;
            grid_lines.push_str(&format!(r#"<div class="hour-line" style="top:{y:.0}px"></div>"#));
        }

        day_columns.push_str(&format!(
            r#"<div class="day-col" style="height:{total_height:.0}px">{grid_lines}{col_blocks}</div>"#
        ));

        let mut agenda_cards = String::new();
        if day_slots.is_empty() {
            agenda_cards.push_str(r#"<div class="empty-day">No classes scheduled</div>"#);
        } else {
            for s in &day_slots {
                let color = sanitize_hex_color(&s.color, &accent);
                let code = html_escape(&s.course_code);
                let name = html_escape(&s.title);
                let grp = html_escape(&s.group);
                let venue = html_escape(&s.venue);
                let lec = html_escape(&s.lecturer);
                let notes = html_escape(&s.notes);
                let time_range = format!("{} – {}", min_to_12h(s.start_min), min_to_12h(s.end_min));
                let link_html = sanitize_url(&s.meeting_url)
                    .map(|u| {
                        format!(
                            r#"<a class="agenda-link" href="{}" target="_blank" rel="noopener noreferrer">Open class link ↗</a>"#,
                            html_escape(&u)
                        )
                    })
                    .unwrap_or_default();
                let parity_chip = match s.week_parity.as_str() {
                    "odd" => r#"<span class="chip">Odd weeks</span>"#,
                    "even" => r#"<span class="chip">Even weeks</span>"#,
                    _ => "",
                };
                agenda_cards.push_str(&format!(
                    r#"<article class="agenda-card" style="--slot-color:{color}">
                      <div class="agenda-time">{time}</div>
                      <div class="agenda-body">
                        <div class="agenda-top">
                          <strong>{code}</strong>{grp_html}{parity_chip}
                        </div>
                        <div class="agenda-title">{name}</div>
                        <div class="agenda-meta">{venue_html}{lec_html}</div>
                        {notes_html}
                        {link_html}
                      </div>
                    </article>"#,
                    time = html_escape(&time_range),
                    grp_html = if grp.is_empty() {
                        String::new()
                    } else {
                        format!(r#"<span class="chip">{}</span>"#, grp)
                    },
                    venue_html = if venue.is_empty() {
                        String::new()
                    } else {
                        format!(r#"<span>📍 {}</span>"#, venue)
                    },
                    lec_html = if lec.is_empty() {
                        String::new()
                    } else {
                        format!(r#"<span>👤 {}</span>"#, lec)
                    },
                    notes_html = if notes.is_empty() {
                        String::new()
                    } else {
                        format!(r#"<p class="agenda-notes">{}</p>"#, notes)
                    },
                ));
            }
        }

        agenda_sections.push_str(&format!(
            r#"<section class="agenda-day" data-day="{d}">
              <h2>{name}</h2>
              {agenda_cards}
            </section>"#,
            name = day_name(d)
        ));
    }

    let col_count = active_days.len().max(1);
    let author_html = if author.is_empty() {
        String::new()
    } else {
        format!(r#"<span class="author-badge">By {author}</span>"#)
    };
    let subtitle_html = if subtitle.is_empty() {
        String::new()
    } else {
        format!(r#"<p class="subtitle">{subtitle}</p>"#)
    };

    format!(
        r#"<!doctype html>
<html lang="en" data-theme="{theme_attr}">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>{title} — Petanda</title>
<style>
  :root {{
    --accent: {accent};
    --bg: #f7f8fa;
    --surface: #ffffff;
    --surface-2: #f1f5f9;
    --text: #0f172a;
    --muted: #64748b;
    --border: #e2e8f0;
    --shadow: 0 1px 3px rgba(15,23,42,.06);
  }}
  [data-theme="dark"] {{
    --bg: #0b1120;
    --surface: #111827;
    --surface-2: #1f2937;
    --text: #f1f5f9;
    --muted: #94a3b8;
    --border: #1e293b;
    --shadow: 0 1px 4px rgba(0,0,0,.35);
  }}
  @media (prefers-color-scheme: dark) {{
    [data-theme="system"] {{
      --bg: #0b1120;
      --surface: #111827;
      --surface-2: #1f2937;
      --text: #f1f5f9;
      --muted: #94a3b8;
      --border: #1e293b;
      --shadow: 0 1px 4px rgba(0,0,0,.35);
    }}
  }}
  * {{ box-sizing: border-box; }}
  body {{
    margin: 0;
    font-family: ui-sans-serif, -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    background: var(--bg);
    color: var(--text);
    line-height: 1.45;
  }}
  .wrap {{ max-width: 1180px; margin: 0 auto; padding: 24px 16px 48px; }}
  header {{
    display: flex; justify-content: space-between; align-items: flex-start; gap: 16px;
    padding-bottom: 20px; border-bottom: 1px solid var(--border); margin-bottom: 20px;
  }}
  h1 {{ margin: 0; font-size: 1.65rem; letter-spacing: -0.02em; }}
  .subtitle {{ margin: 6px 0 0; color: var(--muted); font-size: .95rem; }}
  .author-badge {{
    display: inline-block; margin-top: 8px; padding: 2px 10px; border-radius: 999px;
    background: color-mix(in srgb, var(--accent) 14%, transparent); color: var(--accent);
    font-size: .78rem; font-weight: 600;
  }}
  .theme-btn {{
    border: 1px solid var(--border); background: var(--surface); color: var(--text);
    padding: 8px 12px; border-radius: 10px; cursor: pointer; font-weight: 500;
    white-space: nowrap;
  }}
  .grid-card {{
    background: var(--surface); border: 1px solid var(--border); border-radius: 16px;
    overflow: hidden; box-shadow: var(--shadow);
  }}
  .grid-head {{
    display: grid; grid-template-columns: 64px repeat({col_count}, minmax(120px, 1fr));
    border-bottom: 1px solid var(--border); background: var(--surface-2);
  }}
  .day-head {{
    padding: 10px 8px; text-align: center; font-weight: 600; font-size: .85rem;
    border-left: 1px solid var(--border);
  }}
  .grid-body {{
    display: grid; grid-template-columns: 64px repeat({col_count}, minmax(120px, 1fr));
    position: relative;
  }}
  .time-col {{ position: relative; font-size: .72rem; color: var(--muted); }}
  .time-tick {{
    position: absolute; right: 8px; transform: translateY(-50%);
    font-variant-numeric: tabular-nums;
  }}
  .time-tick:first-child {{ transform: translateY(2px); }}
  .day-col {{ position: relative; border-left: 1px solid var(--border); }}
  .hour-line {{ position: absolute; left: 0; right: 0; border-top: 1px solid var(--border); opacity: .65; }}
  .slot {{
    position: absolute; left: 4px; right: 4px; padding: 6px 8px; border-radius: 10px;
    border: 1px solid color-mix(in srgb, var(--slot-color) 35%, transparent);
    border-left: 4px solid var(--slot-color);
    background: color-mix(in srgb, var(--slot-color) 12%, var(--surface));
    color: var(--text); text-align: left; cursor: pointer; overflow: hidden;
    display: flex; flex-direction: column; gap: 2px; font-family: inherit;
  }}
  .slot:hover {{ filter: brightness(0.98); }}
  .slot-code {{ font-size: .78rem; font-weight: 700; color: var(--slot-color); }}
  .slot-grp {{ font-weight: 500; opacity: .85; }}
  .slot-title {{ font-size: .76rem; font-weight: 500; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }}
  .slot-meta {{ font-size: .7rem; color: var(--muted); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }}
  .mobile-agenda {{ display: none; }}
  .pill-bar {{ display: flex; gap: 6px; overflow-x: auto; padding-bottom: 12px; }}
  .pill {{
    border: 1px solid var(--border); background: var(--surface); color: var(--text);
    padding: 6px 12px; border-radius: 999px; font-size: .82rem; font-weight: 500; cursor: pointer;
    white-space: nowrap;
  }}
  .pill.active {{ background: var(--accent); border-color: var(--accent); color: #fff; }}
  .agenda-day {{ margin-bottom: 18px; }}
  .agenda-day h2 {{ font-size: .95rem; margin: 0 0 8px; color: var(--muted); text-transform: uppercase; letter-spacing: .04em; }}
  .agenda-card {{
    display: flex; gap: 12px; background: var(--surface); border: 1px solid var(--border);
    border-left: 4px solid var(--slot-color); border-radius: 12px; padding: 12px;
    margin-bottom: 8px; box-shadow: var(--shadow);
  }}
  .agenda-time {{ min-width: 78px; font-size: .78rem; font-weight: 600; color: var(--slot-color); font-variant-numeric: tabular-nums; }}
  .agenda-body {{ flex: 1; min-width: 0; }}
  .agenda-top {{ display: flex; flex-wrap: wrap; align-items: center; gap: 6px; font-size: .88rem; }}
  .agenda-title {{ font-size: .9rem; margin-top: 2px; }}
  .agenda-meta {{ display: flex; flex-wrap: wrap; gap: 10px; font-size: .78rem; color: var(--muted); margin-top: 4px; }}
  .agenda-notes {{ margin: 6px 0 0; font-size: .8rem; color: var(--text); opacity: .88; }}
  .agenda-link {{ display: inline-block; margin-top: 6px; font-size: .8rem; color: var(--accent); font-weight: 600; text-decoration: none; }}
  .chip {{
    font-size: .7rem; padding: 1px 7px; border-radius: 999px;
    background: var(--surface-2); color: var(--muted); font-weight: 500;
  }}
  .empty-day {{ font-size: .85rem; color: var(--muted); padding: 10px 12px; background: var(--surface); border: 1px dashed var(--border); border-radius: 10px; }}
  dialog {{
    border: 1px solid var(--border); border-radius: 16px; background: var(--surface);
    color: var(--text); padding: 20px; width: min(420px, 92vw); box-shadow: 0 20px 50px rgba(0,0,0,.25);
  }}
  dialog::backdrop {{ background: rgba(15,23,42,.45); }}
  .dlg-row {{ font-size: .88rem; margin: 6px 0; color: var(--muted); }}
  .dlg-row strong {{ color: var(--text); }}
  .dlg-close {{
    margin-top: 14px; width: 100%; border: 0; background: var(--accent); color: #fff;
    padding: 10px; border-radius: 10px; font-weight: 600; cursor: pointer;
  }}
  footer {{ margin-top: 28px; text-align: center; font-size: .78rem; color: var(--muted); }}
  @media (max-width: 767px) {{
    .grid-card {{ display: none; }}
    .mobile-agenda {{ display: block; }}
    header {{ flex-direction: column; }}
  }}
</style>
</head>
<body>
  <div class="wrap">
    <header>
      <div>
        <h1>{title}</h1>
        {subtitle_html}
        {author_html}
      </div>
      <button id="themeToggle" class="theme-btn" type="button">Toggle theme</button>
    </header>

    <div class="grid-card">
      <div class="grid-head">
        <div></div>
        {header_cells}
      </div>
      <div class="grid-body">
        <div class="time-col" style="height:{total_height:.0}px">{hour_labels}</div>
        {day_columns}
      </div>
    </div>

    <div class="mobile-agenda">
      <div class="pill-bar" id="dayPills">{filter_pills}</div>
      {agenda_sections}
    </div>

    <footer>Exported from Petanda</footer>
  </div>

  <dialog id="slotModal">
    <div id="dlgBody"></div>
    <button type="button" class="dlg-close" id="dlgClose">Close</button>
  </dialog>

  <script>
  (() => {{
    const root = document.documentElement;
    document.getElementById('themeToggle').addEventListener('click', () => {{
      const cur = root.getAttribute('data-theme');
      const isDark = cur === 'dark' || (cur === 'system' && window.matchMedia('(prefers-color-scheme: dark)').matches);
      root.setAttribute('data-theme', isDark ? 'light' : 'dark');
    }});
    document.querySelectorAll('#dayPills .pill').forEach(btn => {{
      btn.addEventListener('click', () => {{
        document.querySelectorAll('#dayPills .pill').forEach(b => b.classList.remove('active'));
        btn.classList.add('active');
        const target = btn.getAttribute('data-day');
        document.querySelectorAll('.agenda-day').forEach(sec => {{
          sec.style.display = (target === 'all' || sec.getAttribute('data-day') === target) ? '' : 'none';
        }});
      }});
    }});
    const modal = document.getElementById('slotModal');
    const body = document.getElementById('dlgBody');
    const esc = (s) => String(s || '').replace(/[&<>"']/g, c => ({{'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}}[c]));
    document.querySelectorAll('.slot').forEach(el => {{
      el.addEventListener('click', () => {{
        const s = JSON.parse(el.getAttribute('data-slot') || '{{}}');
        const lines = [];
        lines.push('<h3 style="margin:0 0 8px;color:' + esc(s.color) + '">' + esc(s.courseCode) + (s.group ? ' · ' + esc(s.group) : '') + '</h3>');
        if (s.title) lines.push('<div class="dlg-row"><strong>' + esc(s.title) + '</strong></div>');
        lines.push('<div class="dlg-row"><strong>When:</strong> ' + esc(s.day) + ', ' + esc(s.time) + '</div>');
        if (s.venue) lines.push('<div class="dlg-row"><strong>Venue:</strong> ' + esc(s.venue) + '</div>');
        if (s.lecturer) lines.push('<div class="dlg-row"><strong>Lecturer:</strong> ' + esc(s.lecturer) + '</div>');
        if (s.weekParity && s.weekParity !== 'all') lines.push('<div class="dlg-row"><strong>Weeks:</strong> ' + esc(s.weekParity) + ' weeks</div>');
        if (s.notes) lines.push('<div class="dlg-row"><strong>Notes:</strong> ' + esc(s.notes) + '</div>');
        if (s.meetingUrl && /^https?:\/\//i.test(s.meetingUrl)) {{
          lines.push('<div class="dlg-row"><a style="color:var(--accent);font-weight:600" target="_blank" rel="noopener noreferrer" href="' + esc(s.meetingUrl) + '">Open class link ↗</a></div>');
        }}
        body.innerHTML = lines.join('');
        modal.showModal();
      }});
    }});
    document.getElementById('dlgClose').addEventListener('click', () => modal.close());
    modal.addEventListener('click', e => {{ if (e.target === modal) modal.close(); }});
  }})();
  </script>
</body>
</html>
"#
    )
}

fn ics_escape(input: &str) -> String {
    input
        .replace('\\', "\\\\")
        .replace('\r', "")
        .replace('\n', "\\n")
        .replace(';', "\\;")
        .replace(',', "\\,")
}

fn ics_byday(day: u8) -> &'static str {
    match day {
        0 => "SU",
        1 => "MO",
        2 => "TU",
        3 => "WE",
        4 => "TH",
        5 => "FR",
        6 => "SA",
        _ => "MO",
    }
}

fn parse_ymd(s: &str) -> Option<(i32, u32, u32)> {
    let parts: Vec<&str> = s.trim().split('-').collect();
    if parts.len() != 3 {
        return None;
    }
    let y = parts[0].parse::<i32>().ok()?;
    let m = parts[1].parse::<u32>().ok()?;
    let d = parts[2].parse::<u32>().ok()?;
    if (1970..=2100).contains(&y) && (1..=12).contains(&m) && (1..=31).contains(&d) {
        Some((y, m, d))
    } else {
        None
    }
}

// First matching day-of-week on or after anchor date (Sakamoto's algorithm for weekday)
fn day_of_week(y: i32, m: u32, d: u32) -> u8 {
    const T: [i32; 12] = [0, 3, 2, 5, 0, 3, 5, 1, 4, 6, 2, 4];
    let yr = if m < 3 { y - 1 } else { y };
    ((yr + yr / 4 - yr / 100 + yr / 400 + T[(m - 1) as usize] + d as i32) % 7) as u8
}

fn add_days(y: i32, m: u32, d: u32, add: u32) -> (i32, u32, u32) {
    let mut yy = y;
    let mut mm = m;
    let mut dd = d + add;
    loop {
        let leap = (yy % 4 == 0 && yy % 100 != 0) || (yy % 400 == 0);
        let dim = match mm {
            1 | 3 | 5 | 7 | 8 | 10 | 12 => 31,
            4 | 6 | 9 | 11 => 30,
            2 if leap => 29,
            2 => 28,
            _ => 30,
        };
        if dd <= dim {
            return (yy, mm, dd);
        }
        dd -= dim;
        mm += 1;
        if mm > 12 {
            mm = 1;
            yy += 1;
        }
    }
}

pub fn render_ics(req: &ExportIcsRequest) -> String {
    let mut out = String::new();
    out.push_str("BEGIN:VCALENDAR\r\n");
    out.push_str("VERSION:2.0\r\n");
    out.push_str("PRODID:-//Petanda//Timetable//EN\r\n");
    out.push_str("CALSCALE:GREGORIAN\r\n");
    out.push_str(&format!("X-WR-CALNAME:{}\r\n", ics_escape(&req.calendar_name)));
    out.push_str("X-WR-TIMEZONE:Asia/Kuala_Lumpur\r\n");
    out.push_str("BEGIN:VTIMEZONE\r\n");
    out.push_str("TZID:Asia/Kuala_Lumpur\r\n");
    out.push_str("BEGIN:STANDARD\r\n");
    out.push_str("TZOFFSETFROM:+0800\r\n");
    out.push_str("TZOFFSETTO:+0800\r\n");
    out.push_str("TZNAME:+08\r\n");
    out.push_str("DTSTART:19820101T000000\r\n");
    out.push_str("END:STANDARD\r\n");
    out.push_str("END:VTIMEZONE\r\n");

    for (idx, s) in req.slots.iter().enumerate() {
        if s.start_min >= s.end_min || s.end_min > 1440 || s.day > 6 {
            continue;
        }
        let anchor = parse_ymd(&s.start_date).unwrap_or((2026, 10, 5));
        let anchor_dow = day_of_week(anchor.0, anchor.1, anchor.2);
        let offset = ((s.day as i32 - anchor_dow as i32 + 7) % 7) as u32;
        let (sy, sm, sd) = add_days(anchor.0, anchor.1, anchor.2, offset);
        let sh = s.start_min / 60;
        let smin = s.start_min % 60;
        let eh = s.end_min / 60;
        let emin = s.end_min % 60;

        let summary = if s.course_code.is_empty() {
            s.title.clone()
        } else if s.title.is_empty() {
            s.course_code.clone()
        } else {
            format!("{} — {}", s.course_code, s.title)
        };

        let mut desc_parts = Vec::new();
        if !s.group.is_empty() {
            desc_parts.push(format!("Group: {}", s.group));
        }
        if !s.lecturer.is_empty() {
            desc_parts.push(format!("Lecturer: {}", s.lecturer));
        }
        if !s.notes.is_empty() {
            desc_parts.push(format!("Notes: {}", s.notes));
        }
        if let Some(u) = sanitize_url(&s.meeting_url) {
            desc_parts.push(format!("Link: {}", u));
        }

        let interval = match s.week_parity.as_str() {
            "odd" | "even" => 2,
            _ => 1,
        };
        let until_part = parse_ymd(&s.end_date)
            .map(|(ey, em, ed)| format!(";UNTIL={:04}{:02}{:02}T235959", ey, em, ed))
            .unwrap_or_default();

        out.push_str("BEGIN:VEVENT\r\n");
        out.push_str(&format!("UID:petanda-{}-{}-{:04}{:02}{:02}@petanda.app\r\n", idx, s.day, sy, sm, sd));
        out.push_str("DTSTAMP:20261229T000000Z\r\n");
        out.push_str(&format!("DTSTART;TZID=Asia/Kuala_Lumpur:{:04}{:02}{:02}T{:02}{:02}00\r\n", sy, sm, sd, sh, smin));
        out.push_str(&format!("DTEND;TZID=Asia/Kuala_Lumpur:{:04}{:02}{:02}T{:02}{:02}00\r\n", sy, sm, sd, eh, emin));
        out.push_str(&format!("RRULE:FREQ=WEEKLY;INTERVAL={};BYDAY={}{}\r\n", interval, ics_byday(s.day), until_part));
        out.push_str(&format!("SUMMARY:{}\r\n", ics_escape(&summary)));
        if !s.venue.is_empty() {
            out.push_str(&format!("LOCATION:{}\r\n", ics_escape(&s.venue)));
        }
        if !desc_parts.is_empty() {
            out.push_str(&format!("DESCRIPTION:{}\r\n", ics_escape(&desc_parts.join("\n"))));
        }
        out.push_str("END:VEVENT\r\n");
    }

    out.push_str("END:VCALENDAR\r\n");
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn standalone_html_escapes_xss_and_blocks_javascript_urls() {
        let req = ExportSiteRequest {
            site_title: "<script>alert(1)</script>CS240".into(),
            subtitle: "Sem <b>2026</b>".into(),
            author_label: "Ali".into(),
            accent_color: "red;background:url(x)".into(),
            theme_mode: "light".into(),
            week_preset: "mon_fri".into(),
            slots: vec![ExportSlot {
                course_code: "CSC404".into(),
                title: "<img src=x onerror=alert(2)>".into(),
                group: "CS2403A".into(),
                session_type: "lecture".into(),
                day: 1,
                start_min: 480,
                end_min: 600,
                venue: "DK1".into(),
                lecturer: "Dr. A".into(),
                week_parity: "odd".into(),
                start_date: "".into(),
                end_date: "".into(),
                color: "#2563eb".into(),
                notes: "Bring laptop".into(),
                meeting_url: "javascript:alert(3)".into(),
            }],
        };
        let html = render_standalone_html(&req);
        assert!(!html.contains("<script>alert(1)</script>"));
        assert!(!html.contains("<img src=x onerror=alert(2)>"));
        assert!(!html.contains("javascript:alert(3)"));
        assert!(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;CS240"));
        assert!(html.contains("--accent: #2563eb;"));
    }

    #[test]
    fn ics_generates_valid_weekly_events() {
        let req = ExportIcsRequest {
            calendar_name: "My UiTM Schedule".into(),
            slots: vec![ExportSlot {
                course_code: "ITT400".into(),
                title: "Intro to Data Comm".into(),
                group: "CS2513A".into(),
                session_type: "lecture".into(),
                day: 3,
                start_min: 840,
                end_min: 960,
                venue: "BK12".into(),
                lecturer: "Pn. Siti".into(),
                week_parity: "even".into(),
                start_date: "2026-10-05".into(),
                end_date: "2027-01-22".into(),
                color: "#0ea5e9".into(),
                notes: "Quiz week 6, bring calc".into(),
                meeting_url: "https://meet.example.com/itt400".into(),
            }],
        };
        let ics = render_ics(&req);
        assert!(ics.contains("BEGIN:VCALENDAR"));
        assert!(ics.contains("DTSTART;TZID=Asia/Kuala_Lumpur:20261007T140000"));
        assert!(ics.contains("DTEND;TZID=Asia/Kuala_Lumpur:20261007T160000"));
        assert!(ics.contains("RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=WE;UNTIL=20270122T235959"));
        assert!(ics.contains("Quiz week 6\\, bring calc"));
        assert!(ics.contains("END:VCALENDAR"));
    }
}
