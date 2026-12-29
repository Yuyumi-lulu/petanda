import {
  initFirebase,
  onAuthStateChanged,
  doc,
  getDoc,
  collection,
  query,
  where,
  getDocs,
  handleFirestoreError,
  OperationType,
} from './firebase.js';
import {
  DAY_NAMES,
  DAY_SHORT,
  applyTheme,
  escHtml,
  findNowAndNext,
  formatDuration,
  getActiveDays,
  getMalaysiaNow,
  minToTime12,
  minToTime24,
  sanitizeHex,
  sanitizeHttpUrl,
} from './utils.js';

const slug = decodeURIComponent(window.location.pathname.replace(/^\/site\//, '').split('/')[0] || '').toLowerCase();

let siteMeta = null;
let siteSlots = [];
let viewMode = window.innerWidth < 768 ? 'agenda' : 'grid';
let selectedDay = 'all';

const els = {
  loading: document.getElementById('siteLoading'),
  error: document.getElementById('siteError'),
  errorText: document.getElementById('siteErrorText'),
  content: document.getElementById('siteContent'),
  title: document.getElementById('pubSiteTitle'),
  subtitle: document.getElementById('pubSiteSubtitle'),
  author: document.getElementById('pubSiteAuthor'),
  count: document.getElementById('pubSiteCount'),
  importBtn: document.getElementById('importIntoPetandaBtn'),
  downloadBtn: document.getElementById('downloadOfflineHtmlBtn'),
  nowBanner: document.getElementById('siteNowBanner'),
  dayPills: document.getElementById('siteDayPills'),
  container: document.getElementById('siteScheduleContainer'),
  themeToggle: document.getElementById('siteThemeToggle'),
  dialog: document.getElementById('publicSlotDialog'),
  dlgTitle: document.getElementById('pubDlgTitle'),
  dlgBody: document.getElementById('pubDlgBody'),
  dlgLink: document.getElementById('pubDlgLink'),
  dlgClose: document.getElementById('pubDlgClose'),
  dlgDone: document.getElementById('pubDlgDone'),
};

function showError(msg) {
  els.loading.classList.add('hidden');
  els.content.classList.add('hidden');
  els.errorText.textContent = msg;
  els.error.classList.remove('hidden');
}

function renderNowBanner() {
  const now = getMalaysiaNow();
  const { current, next, nextDayLabel } = findNowAndNext(siteSlots, now);
  if (current) {
    els.nowBanner.innerHTML = `
      <div class="now-main">
        <div class="now-eyebrow"><span class="pulse-dot"></span> Happening Now</div>
        <div class="now-title">${escHtml(current.courseCode)}${current.title ? ' — ' + escHtml(current.title) : ''}</div>
        <div class="now-meta">${escHtml(minToTime12(current.startMin))} – ${escHtml(minToTime12(current.endMin))}${current.venue ? ' · ' + escHtml(current.venue) : ''}</div>
      </div>
      <div class="now-clock">${escHtml(DAY_SHORT[now.day])} · ${escHtml(now.timeLabel)}<br/>MYT · ${escHtml(now.parity)} week</div>
    `;
  } else if (next) {
    els.nowBanner.innerHTML = `
      <div class="now-main">
        <div class="now-eyebrow">Next Class (${escHtml(nextDayLabel)})</div>
        <div class="now-title">${escHtml(next.courseCode)}${next.title ? ' — ' + escHtml(next.title) : ''}</div>
        <div class="now-meta">${escHtml(minToTime12(next.startMin))} – ${escHtml(minToTime12(next.endMin))}${next.venue ? ' · ' + escHtml(next.venue) : ''}</div>
      </div>
      <div class="now-clock">${escHtml(DAY_SHORT[now.day])} · ${escHtml(now.timeLabel)}<br/>MYT · ${escHtml(now.parity)} week</div>
    `;
  } else {
    els.nowBanner.innerHTML = `
      <div class="now-main">
        <div class="now-eyebrow">Petanda</div>
        <div class="now-title">No upcoming classes published yet</div>
      </div>
      <div class="now-clock">${escHtml(DAY_SHORT[now.day])} · ${escHtml(now.timeLabel)} MYT</div>
    `;
  }
}

function renderSchedule() {
  const days = getActiveDays(siteMeta?.weekPreset || 'mon_fri', siteSlots);
  const now = getMalaysiaNow();

  els.dayPills.innerHTML = '';
  const allBtn = document.createElement('button');
  allBtn.type = 'button';
  allBtn.className = `pill ${selectedDay === 'all' ? 'active' : ''}`;
  allBtn.textContent = 'All Days';
  allBtn.addEventListener('click', () => {
    selectedDay = 'all';
    renderSchedule();
  });
  els.dayPills.appendChild(allBtn);

  for (const d of days) {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = `pill ${selectedDay === String(d) ? 'active' : ''}`;
    b.textContent = DAY_SHORT[d];
    b.addEventListener('click', () => {
      selectedDay = String(d);
      renderSchedule();
    });
    els.dayPills.appendChild(b);
  }

  document.querySelectorAll('[data-site-view]').forEach((btn) => {
    btn.classList.toggle('active', btn.getAttribute('data-site-view') === viewMode);
  });

  if (viewMode === 'agenda') {
    els.dayPills.classList.remove('hidden');
    const targetDays = selectedDay === 'all' ? days : days.filter((d) => String(d) === selectedDay);
    const html = targetDays
      .map((d) => {
        const list = siteSlots
          .filter((s) => Number(s.day) === d)
          .sort((a, b) => a.startMin - b.startMin);
        const cards = list.length
          ? list
              .map(
                (s) => `
            <button type="button" class="agenda-card" data-pub-id="${escHtml(s.id)}" style="--slot-color:${sanitizeHex(s.color)}">
              <div class="agenda-time">${escHtml(minToTime12(s.startMin))}<small>${escHtml(formatDuration(s.startMin, s.endMin))}</small></div>
              <div class="agenda-content">
                <div class="agenda-head">
                  <strong>${escHtml(s.courseCode || 'EVENT')}</strong>
                  ${s.group ? `<span class="badge">${escHtml(s.group)}</span>` : ''}
                  ${s.weekParity && s.weekParity !== 'all' ? `<span class="badge">${escHtml(s.weekParity)} wk</span>` : ''}
                </div>
                ${s.title ? `<div class="agenda-title">${escHtml(s.title)}</div>` : ''}
                <div class="agenda-sub">
                  ${s.venue ? `<span>📍 ${escHtml(s.venue)}</span>` : ''}
                  ${s.lecturer ? `<span>👤 ${escHtml(s.lecturer)}</span>` : ''}
                </div>
              </div>
            </button>`
              )
              .join('')
          : `<div class="empty-state" style="padding:14px">No classes on ${escHtml(DAY_NAMES[d])}</div>`;
        return `<section class="agenda-section"><h3>${escHtml(DAY_NAMES[d])}${d === now.day ? ' <span class="badge badge-accent">Today</span>' : ''}</h3>${cards}</section>`;
      })
      .join('');
    els.container.innerHTML = `<div class="agenda-list">${html}</div>`;
  } else {
    els.dayPills.classList.add('hidden');
    let minH = 8;
    let maxH = 18;
    for (const s of siteSlots) {
      if (s.startMin < s.endMin) {
        minH = Math.min(minH, Math.floor(s.startMin / 60));
        maxH = Math.max(maxH, Math.ceil(s.endMin / 60));
      }
    }
    minH = Math.min(minH, 22);
    maxH = Math.max(maxH, minH + 1);
    const pxPerH = 62;
    const totalH = (maxH - minH) * pxPerH;
    const colTpl = `60px repeat(${days.length}, minmax(130px, 1fr))`;

    let ticks = '';
    let lines = '';
    for (let h = minH; h <= maxH; h++) {
      const y = (h - minH) * pxPerH;
      ticks += `<div class="time-tick" style="top:${y}px">${String(h).padStart(2, '0')}:00</div>`;
      if (h < maxH) lines += `<div class="hour-line" style="top:${y}px"></div>`;
    }

    const headCols = days
      .map((d) => `<div class="day-head ${d === now.day ? 'today' : ''}">${DAY_SHORT[d]}</div>`)
      .join('');
    const bodyCols = days
      .map((d) => {
        const list = siteSlots.filter((s) => Number(s.day) === d).sort((a, b) => a.startMin - b.startMin);
        const blocks = list
          .map((s) => {
            const top = ((s.startMin - minH * 60) / 60) * pxPerH;
            const height = Math.max(30, ((s.endMin - s.startMin) / 60) * pxPerH);
            const color = sanitizeHex(s.color);
            return `<button type="button" class="slot-block" data-pub-id="${escHtml(s.id)}" style="top:${top}px;height:${height}px;left:4px;right:4px;--slot-color:${color}">
              <div class="slot-code"><span>${escHtml(s.courseCode || 'EVENT')}</span>${s.group ? `<span style="font-weight:500;opacity:.85">${escHtml(s.group)}</span>` : ''}</div>
              ${s.title ? `<div class="slot-name">${escHtml(s.title)}</div>` : ''}
              <div class="slot-meta">${escHtml(minToTime24(s.startMin))}${s.venue ? ' · ' + escHtml(s.venue) : ''}</div>
            </button>`;
          })
          .join('');
        return `<div class="day-col ${d === now.day ? 'today' : ''}" style="height:${totalH}px">${lines}${blocks}</div>`;
      })
      .join('');

    els.container.innerHTML = `
      <div class="grid-scroll">
        <div class="week-grid-head" style="grid-template-columns:${colTpl}"><div></div>${headCols}</div>
        <div class="week-grid-body" style="grid-template-columns:${colTpl}">
          <div class="time-col" style="height:${totalH}px">${ticks}</div>
          ${bodyCols}
        </div>
      </div>
    `;
  }

  els.container.querySelectorAll('[data-pub-id]').forEach((el) => {
    el.addEventListener('click', () => {
      const slot = siteSlots.find((s) => s.id === el.getAttribute('data-pub-id'));
      if (slot) openSlotDetail(slot);
    });
  });
}

function openSlotDetail(slot) {
  els.dlgTitle.textContent = `${slot.courseCode || 'Event'}${slot.group ? ' · ' + slot.group : ''}`;
  const rows = [];
  if (slot.title) rows.push(`<p style="margin:0 0 10px;font-weight:600;font-size:1rem">${escHtml(slot.title)}</p>`);
  rows.push(`<p style="margin:6px 0;color:var(--muted)"><strong>When:</strong> ${escHtml(DAY_NAMES[slot.day])}, ${escHtml(minToTime12(slot.startMin))} – ${escHtml(minToTime12(slot.endMin))}</p>`);
  if (slot.venue) rows.push(`<p style="margin:6px 0;color:var(--muted)"><strong>Venue:</strong> ${escHtml(slot.venue)}</p>`);
  if (slot.lecturer) rows.push(`<p style="margin:6px 0;color:var(--muted)"><strong>Lecturer:</strong> ${escHtml(slot.lecturer)}</p>`);
  if (slot.weekParity && slot.weekParity !== 'all') rows.push(`<p style="margin:6px 0;color:var(--muted)"><strong>Weeks:</strong> ${escHtml(slot.weekParity)} weeks</p>`);
  if (slot.startDate || slot.endDate) rows.push(`<p style="margin:6px 0;color:var(--muted)"><strong>Dates:</strong> ${escHtml(slot.startDate || '—')} to ${escHtml(slot.endDate || '—')}</p>`);
  if (slot.notes) rows.push(`<p style="margin:10px 0 0;padding:10px;background:var(--surface-2);border-radius:10px;font-size:.88rem">${escHtml(slot.notes)}</p>`);
  els.dlgBody.innerHTML = rows.join('');

  const safeUrl = sanitizeHttpUrl(slot.meetingUrl);
  if (safeUrl) {
    els.dlgLink.href = safeUrl;
    els.dlgLink.classList.remove('hidden');
  } else {
    els.dlgLink.classList.add('hidden');
  }
  els.dialog.showModal();
}

async function loadPublicSite() {
  if (!slug) {
    showError('Missing website address.');
    return;
  }

  try {
    const { db, auth } = await initFirebase();
    await new Promise((resolve) => {
      const unsub = onAuthStateChanged(auth, () => {
        unsub();
        resolve();
      });
    });

    const siteRef = doc(db, 'publishedSites', slug);
    let siteSnap;
    try {
      siteSnap = await getDoc(siteRef);
    } catch (err) {
      if (String(err?.message || '').toLowerCase().includes('permission')) {
        showError('This timetable website does not exist or is currently private.');
        return;
      }
      handleFirestoreError(err, OperationType.GET, `publishedSites/${slug}`);
    }

    if (!siteSnap.exists()) {
      showError(`No Petanda website found at /site/${slug}.`);
      return;
    }

    siteMeta = siteSnap.data();
    document.documentElement.style.setProperty('--accent', sanitizeHex(siteMeta.accentColor));
    applyTheme(siteMeta.themeMode || 'system');
    document.title = `${siteMeta.siteTitle || slug} — Petanda`;

    els.title.textContent = siteMeta.siteTitle || slug;
    els.subtitle.textContent = siteMeta.subtitle || '';
    if (siteMeta.authorLabel) {
      els.author.textContent = `By ${siteMeta.authorLabel}`;
      els.author.classList.remove('hidden');
    }
    if (siteMeta.allowImport) {
      els.importBtn.href = `/?importSite=${encodeURIComponent(slug)}`;
      els.importBtn.classList.remove('hidden');
    }

    let slotSnap;
    try {
      const slotsQuery = query(
        collection(db, 'publishedSites', slug, 'slots'),
        where('ownerId', '==', siteMeta.ownerId)
      );
      slotSnap = await getDocs(slotsQuery);
    } catch (err) {
      handleFirestoreError(err, OperationType.LIST, `publishedSites/${slug}/slots`);
    }
    siteSlots = slotSnap.docs.map((d) => ({ id: d.id, ...d.data() }));
    els.count.textContent = `${siteSlots.length} ${siteSlots.length === 1 ? 'session' : 'sessions'}`;

    els.loading.classList.add('hidden');
    els.content.classList.remove('hidden');
    renderNowBanner();
    renderSchedule();
  } catch (err) {
    console.error(err);
    showError('Could not load this timetable website right now.');
  }
}

document.querySelectorAll('[data-site-view]').forEach((btn) => {
  btn.addEventListener('click', () => {
    viewMode = btn.getAttribute('data-site-view');
    renderSchedule();
  });
});

els.themeToggle.addEventListener('click', () => {
  const cur = document.documentElement.getAttribute('data-theme');
  const isDark =
    cur === 'dark' || (cur === 'system' && window.matchMedia('(prefers-color-scheme: dark)').matches);
  applyTheme(isDark ? 'light' : 'dark');
});

els.downloadBtn.addEventListener('click', async () => {
  if (!siteMeta) return;
  try {
    const res = await fetch('/api/export/html', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        site_title: siteMeta.siteTitle || 'Petanda Timetable',
        subtitle: siteMeta.subtitle || '',
        author_label: siteMeta.authorLabel || '',
        accent_color: sanitizeHex(siteMeta.accentColor),
        theme_mode: siteMeta.themeMode || 'system',
        week_preset: siteMeta.weekPreset || 'mon_fri',
        slots: siteSlots.map((s) => ({
          course_code: s.courseCode || '',
          title: s.title || '',
          group: s.group || '',
          session_type: s.sessionType || 'lecture',
          day: Number(s.day),
          start_min: Number(s.startMin),
          end_min: Number(s.endMin),
          venue: s.venue || '',
          lecturer: s.lecturer || '',
          week_parity: s.weekParity || 'all',
          start_date: s.startDate || '',
          end_date: s.endDate || '',
          color: sanitizeHex(s.color),
          notes: s.notes || '',
          meeting_url: s.meetingUrl || '',
        })),
      }),
    });
    if (!res.ok) throw new Error('Export failed');
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${slug || 'petanda'}-timetable.html`;
    a.click();
    URL.revokeObjectURL(url);
  } catch {
    alert('Could not download standalone HTML right now.');
  }
});

els.dlgClose.addEventListener('click', () => els.dialog.close());
els.dlgDone.addEventListener('click', () => els.dialog.close());
els.dialog.addEventListener('click', (e) => {
  if (e.target === els.dialog) els.dialog.close();
});

loadPublicSite();
