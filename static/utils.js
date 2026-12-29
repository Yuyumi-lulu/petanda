export const DAY_NAMES = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
export const DAY_SHORT = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

export const COLOR_SWATCHES = [
  '#2563eb',
  '#0ea5e9',
  '#0d9488',
  '#16a34a',
  '#65a30d',
  '#d97706',
  '#ea580c',
  '#dc2626',
  '#db2777',
  '#7c3aed',
  '#4f46e5',
  '#475569',
];

export const SLUG_PATTERN = /^[a-z0-9][a-z0-9-]{1,46}[a-z0-9]$/;
export const HEX_PATTERN = /^#[0-9a-fA-F]{6}$/;

export function hashColorForCode(code) {
  const s = String(code || 'CLASS').toUpperCase();
  let h = 0;
  for (let i = 0; i < s.length; i++) {
    h = (h * 31 + s.charCodeAt(i)) >>> 0;
  }
  return COLOR_SWATCHES[h % COLOR_SWATCHES.length];
}

export function sanitizeSlug(raw) {
  return String(raw || '')
    .toLowerCase()
    .trim()
    .replace(/[^a-z0-9-]+/g, '-')
    .replace(/-+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 48);
}

export function sanitizeHex(raw, fallback = '#2563eb') {
  const s = String(raw || '').trim();
  return HEX_PATTERN.test(s) ? s : fallback;
}

export function sanitizeHttpUrl(raw) {
  const s = String(raw || '').trim();
  if (!s) return '';
  if (/^https?:\/\//i.test(s)) return s;
  return '';
}

export function minToTime24(min) {
  const clamped = Math.max(0, Math.min(1440, Number(min) || 0));
  const h = Math.floor(clamped / 60);
  const m = clamped % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
}

export function minToTime12(min) {
  const clamped = Math.max(0, Math.min(1440, Number(min) || 0));
  const h24 = Math.floor(clamped / 60) % 24;
  const m = clamped % 60;
  const suf = h24 >= 12 ? 'PM' : 'AM';
  const h12 = h24 % 12 === 0 ? 12 : h24 % 12;
  return `${h12}:${String(m).padStart(2, '0')} ${suf}`;
}

export function timeInputToMin(value) {
  const m = String(value || '').match(/^(\d{1,2}):(\d{2})$/);
  if (!m) return null;
  const h = Number(m[1]);
  const mm = Number(m[2]);
  if (h === 24 && mm === 0) return 1440;
  if (h < 0 || h > 23 || mm < 0 || mm > 59) return null;
  return h * 60 + mm;
}

export function getDaysForPreset(preset) {
  if (preset === 'sun_thu') return [0, 1, 2, 3, 4];
  if (preset === 'full_week') return [1, 2, 3, 4, 5, 6, 0];
  return [1, 2, 3, 4, 5];
}

export function getActiveDays(preset, slots) {
  const days = [...getDaysForPreset(preset)];
  for (const s of slots || []) {
    const d = Number(s.day);
    if (d >= 0 && d <= 6 && !days.includes(d)) {
      days.push(d);
    }
  }
  return days;
}

export function getMalaysiaNow() {
  const now = new Date();
  const fmt = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Asia/Kuala_Lumpur',
    weekday: 'short',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  });
  const parts = {};
  for (const p of fmt.formatToParts(now)) {
    parts[p.type] = p.value;
  }
  const map = { Sun: 0, Mon: 1, Tue: 2, Wed: 3, Thu: 4, Fri: 5, Sat: 6 };
  const day = map[parts.weekday] ?? now.getDay();
  const hour = Number(parts.hour) % 24;
  const minute = Number(parts.minute);
  const dateStr = `${parts.year}-${parts.month}-${parts.day}`;
  const parity = getIsoWeekParity(Number(parts.year), Number(parts.month), Number(parts.day));
  return {
    day,
    minuteOfDay: hour * 60 + minute,
    dateStr,
    timeLabel: minToTime12(hour * 60 + minute),
    parity,
  };
}

export function getIsoWeekParity(year, month, day) {
  const d = new Date(Date.UTC(year, month - 1, day));
  const dayNum = d.getUTCDay() || 7;
  d.setUTCDate(d.getUTCDate() + 4 - dayNum);
  const yearStart = new Date(Date.UTC(d.getUTCFullYear(), 0, 1));
  const weekNo = Math.ceil((((d - yearStart) / 86400000) + 1) / 7);
  return weekNo % 2 === 1 ? 'odd' : 'even';
}

function parityOverlaps(a, b) {
  const pa = a || 'all';
  const pb = b || 'all';
  if (pa === 'all' || pb === 'all') return true;
  return pa === pb;
}

function dateRangeOverlaps(aStart, aEnd, bStart, bEnd) {
  if (aEnd && bStart && aEnd < bStart) return false;
  if (bEnd && aStart && bEnd < aStart) return false;
  return true;
}

export function slotMatchesParityAndDate(slot, parity, dateStr) {
  if (slot.weekParity && slot.weekParity !== 'all' && parity && slot.weekParity !== parity) {
    return false;
  }
  if (dateStr) {
    if (slot.startDate && dateStr < slot.startDate) return false;
    if (slot.endDate && dateStr > slot.endDate) return false;
  }
  return true;
}

export function detectConflicts(slots) {
  const conflictIds = new Set();
  const pairs = [];
  const valid = (slots || []).filter((s) => s && s.startMin < s.endMin);

  for (let i = 0; i < valid.length; i++) {
    for (let j = i + 1; j < valid.length; j++) {
      const a = valid[i];
      const b = valid[j];
      if (Number(a.day) !== Number(b.day)) continue;
      if (!(a.startMin < b.endMin && b.startMin < a.endMin)) continue;
      if (!parityOverlaps(a.weekParity, b.weekParity)) continue;
      if (!dateRangeOverlaps(a.startDate, a.endDate, b.startDate, b.endDate)) continue;
      if (a.id) conflictIds.add(a.id);
      if (b.id) conflictIds.add(b.id);
      pairs.push([a, b]);
    }
  }
  return { conflictIds, pairs };
}

export function hasOverlapWithExisting(candidate, existingSlots) {
  for (const s of existingSlots || []) {
    if (Number(s.day) !== Number(candidate.day)) continue;
    if (!(candidate.startMin < s.endMin && s.startMin < candidate.endMin)) continue;
    if (!parityOverlaps(candidate.weekParity, s.weekParity)) continue;
    if (!dateRangeOverlaps(candidate.startDate, candidate.endDate, s.startDate, s.endDate)) continue;
    return s;
  }
  return null;
}

export function findNowAndNext(slots, myNow) {
  const todaySlots = (slots || [])
    .filter(
      (s) =>
        Number(s.day) === myNow.day &&
        s.startMin < s.endMin &&
        slotMatchesParityAndDate(s, myNow.parity, myNow.dateStr)
    )
    .sort((a, b) => a.startMin - b.startMin);

  const current =
    todaySlots.find((s) => s.startMin <= myNow.minuteOfDay && myNow.minuteOfDay < s.endMin) || null;
  const nextToday = todaySlots.find((s) => s.startMin > myNow.minuteOfDay) || null;

  if (current || nextToday) {
    return {
      current,
      next: nextToday,
      nextDayOffset: nextToday ? 0 : null,
      nextDayLabel: nextToday ? 'Today' : null,
    };
  }

  for (let offset = 1; offset <= 7; offset++) {
    const d = (myNow.day + offset) % 7;
    const dayMatches = (slots || [])
      .filter((s) => Number(s.day) === d && s.startMin < s.endMin)
      .sort((a, b) => a.startMin - b.startMin);
    if (dayMatches.length > 0) {
      return {
        current: null,
        next: dayMatches[0],
        nextDayOffset: offset,
        nextDayLabel: offset === 1 ? 'Tomorrow' : DAY_NAMES[d],
      };
    }
  }
  return { current: null, next: null, nextDayOffset: null, nextDayLabel: null };
}

export function sourceLabel(source) {
  switch (source) {
    case 'uitm_matric':
      return 'UiTM · MyStudent';
    case 'uitm_icress':
      return 'UiTM · iCRESS';
    case 'imported_site':
      return 'Imported Site';
    default:
      return 'Custom';
  }
}

export function sourceCategory(source) {
  if (source === 'uitm_matric' || source === 'uitm_icress') return 'uitm';
  if (source === 'imported_site') return 'imported';
  return 'custom';
}

export function buildMergedUitmPlan(existingSlots, incomingNormalized, sourceKey, sourceRef) {
  const existingByExt = new Map();
  const matchedExistingIds = new Set();

  for (const s of existingSlots) {
    if (s.source === sourceKey && s.externalKey) {
      existingByExt.set(s.externalKey, s);
    }
  }

  const toCreate = [];
  const toUpdate = [];
  const toDelete = [];
  let preservedCount = 0;

  for (const inc of incomingNormalized) {
    const extKey = inc.external_key || inc.externalKey || '';
    const existing = existingByExt.get(extKey);
    if (existing) {
      matchedExistingIds.add(existing.id);
      if (existing.userLocked) {
        preservedCount++;
        continue;
      }
      toUpdate.push({
        id: existing.id,
        patch: {
          courseCode: String(inc.course_code ?? inc.courseCode ?? existing.courseCode ?? '').slice(0, 40),
          title: String(inc.title || existing.title || '').slice(0, 140),
          group: String(inc.group ?? existing.group ?? '').slice(0, 60),
          sessionType: normalizeSessionType(inc.session_type ?? inc.sessionType ?? existing.sessionType),
          day: Math.max(0, Math.min(6, Math.round(Number(inc.day)))),
          startMin: Math.max(0, Math.min(1439, Math.round(Number(inc.start_min ?? inc.startMin)))),
          endMin: Math.max(1, Math.min(1440, Math.round(Number(inc.end_min ?? inc.endMin)))),
          venue: String(inc.venue ?? existing.venue ?? '').slice(0, 120),
          lecturer: String(inc.lecturer ?? existing.lecturer ?? '').slice(0, 140),
          sourceRef: String(sourceRef || inc.source_ref || existing.sourceRef || '').slice(0, 120),
        },
      });
    } else {
      toCreate.push({
        source: sourceKey,
        sourceRef: String(sourceRef || inc.source_ref || '').slice(0, 120),
        externalKey: String(extKey || '').slice(0, 200),
        courseCode: String(inc.course_code ?? inc.courseCode ?? '').slice(0, 40),
        title: String(inc.title || '').slice(0, 140),
        group: String(inc.group || '').slice(0, 60),
        sessionType: normalizeSessionType(inc.session_type ?? inc.sessionType),
        day: Math.max(0, Math.min(6, Math.round(Number(inc.day)))),
        startMin: Math.max(0, Math.min(1439, Math.round(Number(inc.start_min ?? inc.startMin)))),
        endMin: Math.max(1, Math.min(1440, Math.round(Number(inc.end_min ?? inc.endMin)))),
        venue: String(inc.venue || '').slice(0, 120),
        lecturer: String(inc.lecturer || '').slice(0, 140),
        weekParity: 'all',
        startDate: '',
        endDate: '',
        color: hashColorForCode(inc.course_code ?? inc.courseCode ?? inc.title),
        notes: '',
        meetingUrl: '',
        isPrivate: false,
        userLocked: false,
      });
    }
  }

  // Only prune stale slots when syncing full matric timetable; iCRESS adds per-course groups
  if (sourceKey === 'uitm_matric') {
    for (const s of existingSlots) {
      if (s.source === sourceKey && !matchedExistingIds.has(s.id) && !s.userLocked) {
        toDelete.push(s);
      } else if (s.source === sourceKey && !matchedExistingIds.has(s.id) && s.userLocked) {
        preservedCount++;
      }
    }
  }

  return { toCreate, toUpdate, toDelete, preservedCount };
}

export function normalizeSessionType(raw) {
  const s = String(raw || '').toLowerCase();
  if (['lecture', 'tutorial', 'lab', 'exam', 'custom'].includes(s)) return s;
  return 'lecture';
}

export function escHtml(str) {
  return String(str ?? '').replace(/[&<>"']/g, (c) => ({
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;',
  }[c]));
}

export function getSampleSlots() {
  return [
    {
      id: 'sample-1',
      source: 'uitm_icress',
      sourceRef: 'Sample UiTM',
      externalKey: 'sample|CSC404|1',
      courseCode: 'CSC404',
      title: 'Programming II',
      group: 'CS2403A',
      sessionType: 'lecture',
      day: 1,
      startMin: 480,
      endMin: 600,
      venue: 'DK1',
      lecturer: 'Dr. Aminah Hassan',
      weekParity: 'all',
      startDate: '',
      endDate: '',
      color: '#2563eb',
      notes: 'Sample UiTM class — import your real timetable from UiTM Import.',
      meetingUrl: '',
      isPrivate: false,
      userLocked: false,
    },
    {
      id: 'sample-2',
      source: 'uitm_icress',
      sourceRef: 'Sample UiTM',
      externalKey: 'sample|ITT400|1',
      courseCode: 'ITT400',
      title: 'Intro to Data Comm & Networking',
      group: 'CS2403A',
      sessionType: 'lab',
      day: 2,
      startMin: 600,
      endMin: 720,
      venue: 'MK4',
      lecturer: 'En. Hakim Razak',
      weekParity: 'all',
      startDate: '',
      endDate: '',
      color: '#0d9488',
      notes: 'Bring laptop with Packet Tracer.',
      meetingUrl: '',
      isPrivate: false,
      userLocked: false,
    },
    {
      id: 'sample-3',
      source: 'custom',
      sourceRef: 'My Site',
      externalKey: '',
      courseCode: 'STUDY',
      title: 'Group FYP Discussion',
      group: 'Team B',
      sessionType: 'custom',
      day: 3,
      startMin: 840,
      endMin: 930,
      venue: 'Perpustakaan PTAR',
      lecturer: '',
      weekParity: 'odd',
      startDate: '',
      endDate: '',
      color: '#7c3aed',
      notes: 'Review wireframe slides before sprint meeting.',
      meetingUrl: '',
      isPrivate: true,
      userLocked: false,
    },
    {
      id: 'sample-4',
      source: 'uitm_matric',
      sourceRef: 'Sample UiTM',
      externalKey: 'sample|MAT421|1',
      courseCode: 'MAT421',
      title: 'Calculus I',
      group: 'CS2403A',
      sessionType: 'tutorial',
      day: 4,
      startMin: 540,
      endMin: 660,
      venue: 'BK203',
      lecturer: 'Pn. Noraini Salleh',
      weekParity: 'all',
      startDate: '',
      endDate: '',
      color: '#d97706',
      notes: '',
      meetingUrl: '',
      isPrivate: false,
      userLocked: false,
    },
  ];
}

export function applyTheme(theme) {
  const root = document.documentElement;
  if (theme === 'dark' || theme === 'light') {
    root.setAttribute('data-theme', theme);
  } else {
    root.setAttribute('data-theme', 'system');
  }
}

export function formatDuration(startMin, endMin) {
  const diff = Math.max(0, endMin - startMin);
  const h = Math.floor(diff / 60);
  const m = diff % 60;
  if (h > 0 && m > 0) return `${h}h ${m}m`;
  if (h > 0) return `${h}h`;
  return `${m}m`;
}
