import {
  initFirebase,
  onAuthStateChanged,
  signInWithGoogle,
  signOutUser,
  normalizeLocalhostIfNeeded,
  handleFirestoreError,
  OperationType,
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  query,
  where,
  getDocs,
  onSnapshot,
  writeBatch,
} from './firebase.js';
import {
  COLOR_SWATCHES,
  DAY_NAMES,
  DAY_SHORT,
  HEX_PATTERN,
  SLUG_PATTERN,
  applyTheme,
  buildMergedUitmPlan,
  detectConflicts,
  escHtml,
  findNowAndNext,
  formatDuration,
  getActiveDays,
  getMalaysiaNow,
  getSampleSlots,
  hasOverlapWithExisting,
  hashColorForCode,
  minToTime12,
  minToTime24,
  normalizeSessionType,
  sanitizeHex,
  sanitizeHttpUrl,
  sanitizeSlug,
  slotMatchesParityAndDate,
  sourceCategory,
  sourceLabel,
  timeInputToMin,
} from './utils.js';

normalizeLocalhostIfNeeded();

const state = {
  db: null,
  auth: null,
  user: null,
  authReady: false,
  settingsLoaded: false,
  settings: {
    weekPreset: 'mon_fri',
    theme: 'system',
    timezone: 'Asia/Kuala_Lumpur',
    saveMatric: false,
    savedMatricNo: '',
    lastCampusCode: '',
    lastFacultyCode: '',
    lastUitmSyncAt: '',
    createdAt: '',
  },
  slots: [],
  mySites: [],
  activeTab: 'schedule',
  sourceFilter: 'all',
  parityFilter: 'all',
  viewMode: window.innerWidth < 768 ? 'agenda' : 'grid',
  selectedDay: 'all',
  editingSlotId: null,
  editingSlotColor: '#2563eb',
  siteAccentColor: '#2563eb',
  pendingMatricSlots: [],
  pendingSiteImport: null,
  campuses: [],
  faculties: [],
  subjects: [],
  unsubs: [],
};

const $ = (id) => document.getElementById(id);

function showToast(msg, isError = false) {
  const container = $('toastContainer');
  const el = document.createElement('div');
  el.className = `toast${isError ? ' error' : ''}`;
  el.textContent = msg;
  container.appendChild(el);
  setTimeout(() => el.remove(), 3800);
}

function activeSlots() {
  return state.user ? state.slots : getSampleSlots();
}

function switchTab(tab) {
  state.activeTab = tab;
  document.querySelectorAll('.tab-panel').forEach((p) => p.classList.add('hidden'));
  $(`tab-${tab}`)?.classList.remove('hidden');
  document.querySelectorAll('[data-tab]').forEach((btn) => {
    btn.classList.toggle('active', btn.getAttribute('data-tab') === tab);
  });
  if (tab === 'import') {
    ensureUitmMetadataLoaded();
  }
  if (tab === 'builder') {
    renderBuilder();
  }
  if (tab === 'settings') {
    renderSettings();
  }
}

async function ensureAuthenticated(reasonText) {
  if (state.user) return state.user;
  if (reasonText) showToast(reasonText);
  const user = await signInWithGoogle();
  return user;
}

function clearSubscriptions() {
  for (const fn of state.unsubs) {
    try {
      fn();
    } catch {
      // ignore
    }
  }
  state.unsubs = [];
}

function attachUserListeners(user) {
  clearSubscriptions();
  state.settingsLoaded = false;
  const db = state.db;

  // 1. Private user settings
  const settingsRef = doc(db, 'userSettings', user.uid);
  const unsubSettings = onSnapshot(
    settingsRef,
    (snap) => {
      state.settingsLoaded = true;
      if (snap.exists()) {
        state.settings = { ...state.settings, ...snap.data() };
        applyTheme(state.settings.theme || 'system');
      }
      renderSettings();
      renderMatricQuickResync();
      renderSchedule();
      renderBuilder();
    },
    (err) => handleFirestoreError(err, OperationType.GET, `userSettings/${user.uid}`)
  );

  // 2. Private slots (ownerId filter matches firestore.rules)
  const slotsQuery = query(collection(db, 'slots'), where('ownerId', '==', user.uid));
  const unsubSlots = onSnapshot(
    slotsQuery,
    (snap) => {
      state.slots = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      renderSchedule();
      renderBuilder();
    },
    (err) => handleFirestoreError(err, OperationType.LIST, 'slots')
  );

  // 3. User's published sites (ownerId filter matches firestore.rules)
  const sitesQuery = query(collection(db, 'publishedSites'), where('ownerId', '==', user.uid));
  const unsubSites = onSnapshot(
    sitesQuery,
    (snap) => {
      state.mySites = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      if (state.mySites.length > 0 && !$('siteSlugInput').dataset.dirty) {
        hydrateBuilderFromSite(state.mySites[0]);
      }
      renderBuilder();
    },
    (err) => handleFirestoreError(err, OperationType.LIST, 'publishedSites')
  );

  state.unsubs.push(unsubSettings, unsubSlots, unsubSites);
}

function renderAuthUI() {
  const authBtn = $('authBtn');
  const userPill = $('userPill');
  const guestBanner = $('guestBanner');

  if (state.user) {
    authBtn.classList.add('hidden');
    userPill.classList.remove('hidden');
    guestBanner.classList.add('hidden');
    const name = state.user.displayName || state.user.email?.split('@')[0] || 'Account';
    $('userName').textContent = name;
    const avatar = $('userAvatar');
    if (state.user.photoURL) {
      avatar.innerHTML = `<img src="${escHtml(state.user.photoURL)}" alt="" />`;
    } else {
      avatar.textContent = name.charAt(0).toUpperCase();
    }
  } else {
    authBtn.classList.remove('hidden');
    userPill.classList.add('hidden');
    guestBanner.classList.remove('hidden');
  }
  renderSettings();
  renderMatricQuickResync();
}

function renderSchedule() {
  const all = activeSlots();
  const now = getMalaysiaNow();
  const { conflictIds, pairs } = detectConflicts(all);

  // Now / Next banner
  const { current, next, nextDayLabel } = findNowAndNext(all, now);
  const nowBanner = $('nowBanner');
  if (current) {
    nowBanner.innerHTML = `
      <div class="now-main">
        <div class="now-eyebrow"><span class="pulse-dot"></span> Happening Now</div>
        <div class="now-title">${escHtml(current.courseCode)}${current.title ? ' — ' + escHtml(current.title) : ''}</div>
        <div class="now-meta">${escHtml(minToTime12(current.startMin))} – ${escHtml(minToTime12(current.endMin))}${current.venue ? ' · ' + escHtml(current.venue) : ''}${current.lecturer ? ' · ' + escHtml(current.lecturer) : ''}</div>
      </div>
      <div class="now-clock">${escHtml(DAY_SHORT[now.day])} · ${escHtml(now.timeLabel)}<br/>MYT · ${escHtml(now.parity)} week</div>
    `;
  } else if (next) {
    nowBanner.innerHTML = `
      <div class="now-main">
        <div class="now-eyebrow">Next Class (${escHtml(nextDayLabel)})</div>
        <div class="now-title">${escHtml(next.courseCode)}${next.title ? ' — ' + escHtml(next.title) : ''}</div>
        <div class="now-meta">${escHtml(minToTime12(next.startMin))} – ${escHtml(minToTime12(next.endMin))}${next.venue ? ' · ' + escHtml(next.venue) : ''}</div>
      </div>
      <div class="now-clock">${escHtml(DAY_SHORT[now.day])} · ${escHtml(now.timeLabel)}<br/>MYT · ${escHtml(now.parity)} week</div>
    `;
  } else {
    nowBanner.innerHTML = `
      <div class="now-main">
        <div class="now-eyebrow">Petanda</div>
        <div class="now-title">Your schedule is empty</div>
        <div class="now-meta">Import classes from UiTM or add your own custom sessions.</div>
      </div>
      <div class="now-clock">${escHtml(DAY_SHORT[now.day])} · ${escHtml(now.timeLabel)}<br/>MYT · ${escHtml(now.parity)} week</div>
    `;
  }

  // Conflict banner
  const conflictBanner = $('conflictBanner');
  if (pairs.length > 0) {
    const sample = pairs
      .slice(0, 2)
      .map(([a, b]) => `${a.courseCode || a.title} & ${b.courseCode || b.title} (${DAY_SHORT[a.day]})`)
      .join(', ');
    conflictBanner.textContent = `⚠ ${pairs.length} time ${pairs.length === 1 ? 'clash' : 'clashes'} detected: ${sample}${pairs.length > 2 ? '…' : ''}`;
    conflictBanner.classList.remove('hidden');
  } else {
    conflictBanner.classList.add('hidden');
  }

  // Apply filters
  const filtered = all.filter((s) => {
    if (state.sourceFilter !== 'all' && sourceCategory(s.source) !== state.sourceFilter) {
      return false;
    }
    if (state.parityFilter !== 'all' && s.weekParity && s.weekParity !== 'all' && s.weekParity !== state.parityFilter) {
      return false;
    }
    return true;
  });

  // Update toolbar states
  document.querySelectorAll('#sourceFilterPills .pill').forEach((b) => {
    b.classList.toggle('active', b.getAttribute('data-source') === state.sourceFilter);
  });
  document.querySelectorAll('#viewModePills .pill').forEach((b) => {
    b.classList.toggle('active', b.getAttribute('data-view') === state.viewMode);
  });

  const days = getActiveDays(state.settings.weekPreset || 'mon_fri', filtered);
  const container = $('scheduleContainer');
  const dayFilterBar = $('dayFilterBar');

  if (state.viewMode === 'agenda') {
    dayFilterBar.classList.remove('hidden');
    dayFilterBar.innerHTML = '';
    const allPill = document.createElement('button');
    allPill.type = 'button';
    allPill.className = `pill ${state.selectedDay === 'all' ? 'active' : ''}`;
    allPill.textContent = 'All Days';
    allPill.addEventListener('click', () => {
      state.selectedDay = 'all';
      renderSchedule();
    });
    dayFilterBar.appendChild(allPill);
    for (const d of days) {
      const p = document.createElement('button');
      p.type = 'button';
      p.className = `pill ${state.selectedDay === String(d) ? 'active' : ''}`;
      p.textContent = DAY_SHORT[d];
      p.addEventListener('click', () => {
        state.selectedDay = String(d);
        renderSchedule();
      });
      dayFilterBar.appendChild(p);
    }

    const showDays = state.selectedDay === 'all' ? days : days.filter((d) => String(d) === state.selectedDay);
    const sections = showDays
      .map((d) => {
        const list = filtered
          .filter((s) => Number(s.day) === d)
          .sort((a, b) => a.startMin - b.startMin);
        const body = list.length
          ? list
              .map((s) => {
                const isConflict = conflictIds.has(s.id);
                const offToday = !slotMatchesParityAndDate(s, now.parity, now.dateStr) && d === now.day;
                return `
              <button type="button" class="agenda-card ${isConflict ? 'conflict' : ''}" data-slot-id="${escHtml(s.id)}" style="--slot-color:${sanitizeHex(s.color)};${offToday ? 'opacity:.62' : ''}">
                <div class="agenda-time">${escHtml(minToTime12(s.startMin))}<small>${escHtml(formatDuration(s.startMin, s.endMin))}</small></div>
                <div class="agenda-content">
                  <div class="agenda-head">
                    <strong>${escHtml(s.courseCode || 'EVENT')}</strong>
                    ${s.group ? `<span class="badge">${escHtml(s.group)}</span>` : ''}
                    <span class="badge">${escHtml(sourceLabel(s.source))}</span>
                    ${s.weekParity && s.weekParity !== 'all' ? `<span class="badge">${escHtml(s.weekParity)} wk</span>` : ''}
                    ${s.isPrivate ? '<span class="badge badge-warn">Private</span>' : ''}
                    ${isConflict ? '<span class="badge badge-danger">Clash</span>' : ''}
                  </div>
                  ${s.title ? `<div class="agenda-title">${escHtml(s.title)}</div>` : ''}
                  <div class="agenda-sub">
                    ${s.venue ? `<span>📍 ${escHtml(s.venue)}</span>` : ''}
                    ${s.lecturer ? `<span>👤 ${escHtml(s.lecturer)}</span>` : ''}
                    ${s.userLocked ? '<span>🔒 Locked</span>' : ''}
                  </div>
                </div>
              </button>`;
              })
              .join('')
          : `<div class="empty-state" style="padding:14px">No classes on ${escHtml(DAY_NAMES[d])}</div>`;
        return `<section class="agenda-section"><h3>${escHtml(DAY_NAMES[d])}${d === now.day ? ' <span class="badge badge-accent">Today</span>' : ''}</h3>${body}</section>`;
      })
      .join('');
    container.innerHTML = `<div class="agenda-list">${sections}</div>`;
  } else {
    dayFilterBar.classList.add('hidden');
    let minH = 8;
    let maxH = 18;
    for (const s of filtered) {
      if (s.startMin < s.endMin) {
        minH = Math.min(minH, Math.floor(s.startMin / 60));
        maxH = Math.max(maxH, Math.ceil(s.endMin / 60));
      }
    }
    minH = Math.min(minH, 22);
    maxH = Math.max(maxH, minH + 1);
    const pxPerH = 64;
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
        const list = filtered
          .filter((s) => Number(s.day) === d && s.startMin < s.endMin)
          .sort((a, b) => a.startMin - b.startMin);

        // Simple lane layout for overlapping blocks on the same day
        const lanes = [];
        const laidOut = list.map((s) => {
          let lane = lanes.findIndex((endMin) => endMin <= s.startMin);
          if (lane === -1) {
            lane = lanes.length;
            lanes.push(s.endMin);
          } else {
            lanes[lane] = s.endMin;
          }
          return { slot: s, lane };
        });

        const totalLanes = Math.max(1, lanes.length);
        const blocks = laidOut
          .map(({ slot: s, lane }) => {
            const top = ((s.startMin - minH * 60) / 60) * pxPerH;
            const height = Math.max(30, ((s.endMin - s.startMin) / 60) * pxPerH);
            const overlapsAny = conflictIds.has(s.id);
            const widthPct = overlapsAny ? 100 / totalLanes : 100;
            const leftStyle = overlapsAny ? `calc(${lane * widthPct}% + 3px)` : '4px';
            const widthStyle = overlapsAny ? `calc(${widthPct}% - 6px)` : 'calc(100% - 8px)';
            return `<button type="button" class="slot-block ${overlapsAny ? 'conflict' : ''}" data-slot-id="${escHtml(s.id)}" style="top:${top}px;height:${height}px;left:${leftStyle};width:${widthStyle};--slot-color:${sanitizeHex(s.color)}">
              <div class="slot-code"><span>${escHtml(s.courseCode || 'EVENT')}</span><span>${s.isPrivate ? '🔒' : ''}${s.weekParity === 'odd' ? ' O' : s.weekParity === 'even' ? ' E' : ''}</span></div>
              ${s.title ? `<div class="slot-name">${escHtml(s.title)}</div>` : ''}
              <div class="slot-meta">${escHtml(minToTime24(s.startMin))}${s.venue ? ' · ' + escHtml(s.venue) : ''}</div>
            </button>`;
          })
          .join('');

        let nowLine = '';
        if (d === now.day && now.minuteOfDay >= minH * 60 && now.minuteOfDay <= maxH * 60) {
          const y = ((now.minuteOfDay - minH * 60) / 60) * pxPerH;
          nowLine = `<div class="now-line" style="top:${y}px"></div>`;
        }

        return `<div class="day-col ${d === now.day ? 'today' : ''}" style="height:${totalH}px">${lines}${nowLine}${blocks}</div>`;
      })
      .join('');

    container.innerHTML = `
      <div class="grid-scroll">
        <div class="week-grid-head" style="grid-template-columns:${colTpl}"><div></div>${headCols}</div>
        <div class="week-grid-body" style="grid-template-columns:${colTpl}">
          <div class="time-col" style="height:${totalH}px">${ticks}</div>
          ${bodyCols}
        </div>
      </div>
    `;
  }

  container.querySelectorAll('[data-slot-id]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const id = btn.getAttribute('data-slot-id');
      const slot = activeSlots().find((s) => s.id === id);
      if (slot) openSlotDialog(slot);
    });
  });
}

function renderSwatches(containerId, selectedHex, onPick) {
  const el = $(containerId);
  if (!el) return;
  el.innerHTML = '';
  for (const hex of COLOR_SWATCHES) {
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = `swatch ${selectedHex.toLowerCase() === hex.toLowerCase() ? 'selected' : ''}`;
    btn.style.background = hex;
    btn.setAttribute('aria-label', hex);
    btn.addEventListener('click', () => {
      onPick(hex);
      renderSwatches(containerId, hex, onPick);
    });
    el.appendChild(btn);
  }
}

function openSlotDialog(slot = null, defaultSource = 'custom') {
  const isEdit = Boolean(slot && slot.id && !String(slot.id).startsWith('sample-'));
  state.editingSlotId = isEdit ? slot.id : null;
  $('slotDialogTitle').textContent = isEdit ? 'Edit Class / Event' : slot ? 'Sample Class (Sign in to save)' : 'Add Custom Class';
  $('slotFormError').classList.add('hidden');

  const srcBadge = $('slotSourceInfo');
  if (slot?.source) {
    srcBadge.textContent = `Source: ${sourceLabel(slot.source)}${slot.sourceRef ? ' · ' + slot.sourceRef : ''}`;
    srcBadge.classList.remove('hidden');
  } else {
    srcBadge.classList.add('hidden');
  }

  $('slotCourseCode').value = slot?.courseCode || '';
  $('slotGroup').value = slot?.group || '';
  $('slotTitle').value = slot?.title || '';
  $('slotType').value = slot?.sessionType || (defaultSource === 'custom' ? 'custom' : 'lecture');
  $('slotDay').value = String(slot?.day ?? 1);
  $('slotStart').value = minToTime24(slot?.startMin ?? 480);
  $('slotEnd').value = minToTime24(slot?.endMin ?? 600);
  $('slotVenue').value = slot?.venue || '';
  $('slotLecturer').value = slot?.lecturer || '';
  $('slotParity').value = slot?.weekParity || 'all';
  $('slotMeetingUrl').value = slot?.meetingUrl || '';
  $('slotStartDate').value = slot?.startDate || '';
  $('slotEndDate').value = slot?.endDate || '';
  $('slotNotes').value = slot?.notes || '';
  $('slotIsPrivate').checked = Boolean(slot?.isPrivate);
  $('slotUserLocked').checked = Boolean(slot?.userLocked);

  state.editingSlotColor = sanitizeHex(slot?.color || hashColorForCode(slot?.courseCode || 'NEW'));
  renderSwatches('slotColorSwatches', state.editingSlotColor, (hex) => {
    state.editingSlotColor = hex;
  });

  const delBtn = $('deleteSlotBtn');
  delBtn.classList.toggle('hidden', !isEdit);
  const linkBtn = $('slotOpenLinkBtn');
  const safeUrl = sanitizeHttpUrl(slot?.meetingUrl);
  if (safeUrl) {
    linkBtn.href = safeUrl;
    linkBtn.classList.remove('hidden');
  } else {
    linkBtn.classList.add('hidden');
  }

  $('slotForm').dataset.defaultSource = slot?.source || defaultSource;
  $('slotForm').dataset.sourceRef = slot?.sourceRef || 'My Site';
  $('slotForm').dataset.externalKey = slot?.externalKey || '';
  $('slotDialog').showModal();
}

async function saveSlotFromForm(ev) {
  ev.preventDefault();
  const errEl = $('slotFormError');
  errEl.classList.add('hidden');

  const startMin = timeInputToMin($('slotStart').value);
  const endMin = timeInputToMin($('slotEnd').value);
  if (startMin === null || endMin === null || startMin >= endMin) {
    errEl.textContent = 'End time must be after start time.';
    errEl.classList.remove('hidden');
    return;
  }
  const meetingUrlRaw = $('slotMeetingUrl').value.trim();
  const meetingUrl = meetingUrlRaw ? sanitizeHttpUrl(meetingUrlRaw) : '';
  if (meetingUrlRaw && !meetingUrl) {
    errEl.textContent = 'Class link must be a valid https:// or http:// URL.';
    errEl.classList.remove('hidden');
    return;
  }
  const startDate = $('slotStartDate').value.trim().slice(0, 10);
  const endDate = $('slotEndDate').value.trim().slice(0, 10);
  if (startDate && endDate && startDate > endDate) {
    errEl.textContent = 'End date must be on or after start date.';
    errEl.classList.remove('hidden');
    return;
  }

  const user = await ensureAuthenticated('Please sign in with Google to save your timetable.');
  if (!user) return;

  const nowIso = new Date().toISOString();
  const existing = state.editingSlotId
    ? state.slots.find((s) => s.id === state.editingSlotId)
    : null;

  const payload = {
    ownerId: user.uid,
    source: existing?.source || $('slotForm').dataset.defaultSource || 'custom',
    sourceRef: String(existing?.sourceRef || $('slotForm').dataset.sourceRef || 'My Site').slice(0, 120),
    externalKey: String(existing?.externalKey || $('slotForm').dataset.externalKey || '').slice(0, 200),
    courseCode: $('slotCourseCode').value.trim().toUpperCase().slice(0, 40),
    title: $('slotTitle').value.trim().slice(0, 140),
    group: $('slotGroup').value.trim().slice(0, 60),
    sessionType: normalizeSessionType($('slotType').value),
    day: Math.round(Number($('slotDay').value)),
    startMin: Math.round(startMin),
    endMin: Math.round(endMin),
    venue: $('slotVenue').value.trim().slice(0, 120),
    lecturer: $('slotLecturer').value.trim().slice(0, 140),
    weekParity: $('slotParity').value,
    startDate,
    endDate,
    color: sanitizeHex(state.editingSlotColor),
    notes: $('slotNotes').value.trim().slice(0, 1000),
    meetingUrl,
    isPrivate: Boolean($('slotIsPrivate').checked),
    userLocked: Boolean($('slotUserLocked').checked),
    createdAt: existing?.createdAt || nowIso,
    updatedAt: nowIso,
  };

  try {
    if (existing) {
      const ref = doc(state.db, 'slots', existing.id);
      await updateDoc(ref, payload);
      showToast('Class updated.');
    } else {
      const ref = doc(collection(state.db, 'slots'));
      await setDoc(ref, payload);
      showToast('Class added to your timetable.');
    }
    $('slotDialog').close();
  } catch (err) {
    handleFirestoreError(err, existing ? OperationType.UPDATE : OperationType.CREATE, 'slots');
  }
}

async function deleteCurrentSlot() {
  if (!state.editingSlotId || !state.user) return;
  try {
    await deleteDoc(doc(state.db, 'slots', state.editingSlotId));
    $('slotDialog').close();
    showToast('Class deleted.');
  } catch (err) {
    handleFirestoreError(err, OperationType.DELETE, `slots/${state.editingSlotId}`);
  }
}

// ---------- UiTM Import ----------
let uitmMetaLoaded = false;

async function ensureUitmMetadataLoaded() {
  if (uitmMetaLoaded) return;
  uitmMetaLoaded = true;

  // Health check
  fetch('/api/uitm/health')
    .then((r) => r.json())
    .then((d) => {
      const badge = $('icressHealthBadge');
      if (d.up) {
        badge.textContent = 'iCRESS Online';
        badge.className = 'badge badge-ok';
      } else {
        badge.textContent = 'iCRESS Unreachable';
        badge.className = 'badge badge-warn';
      }
    })
    .catch(() => {
      const badge = $('icressHealthBadge');
      badge.textContent = 'iCRESS Offline';
      badge.className = 'badge badge-warn';
    });

  try {
    const [campRes, facRes] = await Promise.all([
      fetch('/api/uitm/campuses').then((r) => r.json()),
      fetch('/api/uitm/faculties').then((r) => r.json()),
    ]);
    state.campuses = campRes.items || [];
    state.faculties = facRes.items || [];

    const campusSel = $('campusSelect');
    campusSel.innerHTML = state.campuses
      .map(
        (c) =>
          `<option value="${escHtml(c.code)}" data-needs-faculty="${c.needs_faculty ? '1' : '0'}">${escHtml(c.code)} — ${escHtml(c.fullname)}</option>`
      )
      .join('');
    if (state.settings.lastCampusCode) {
      campusSel.value = state.settings.lastCampusCode;
    }

    const facSel = $('facultySelect');
    facSel.innerHTML =
      `<option value="">All / Select faculty...</option>` +
      state.faculties
        .map((f) => `<option value="${escHtml(f.code)}">${escHtml(f.code)} — ${escHtml(f.fullname)}</option>`)
        .join('');
    if (state.settings.lastFacultyCode) {
      facSel.value = state.settings.lastFacultyCode;
    }

    if (campRes.fallback && campRes.notice) {
      $('icressNotice').textContent = campRes.notice;
      $('icressNotice').classList.remove('hidden');
    }
    toggleFacultyVisibility();
  } catch {
    $('icressNotice').textContent = 'Could not load UiTM campus list right now.';
    $('icressNotice').classList.remove('hidden');
  }
}

function toggleFacultyVisibility() {
  const sel = $('campusSelect');
  const opt = sel.options[sel.selectedIndex];
  const needs = opt?.getAttribute('data-needs-faculty') === '1';
  $('facultyField').style.opacity = needs ? '1' : '0.65';
}

function renderMatricQuickResync() {
  const row = $('quickResyncRow');
  if (state.user && state.settings.saveMatric && state.settings.savedMatricNo) {
    const masked = state.settings.savedMatricNo.replace(/.(?=.{4})/g, '•');
    $('savedMatricLabel').textContent = `Saved matric ${masked} ready for 1-click re-sync.`;
    row.classList.remove('hidden');
    $('saveMatricToggle').checked = true;
  } else {
    row.classList.add('hidden');
  }
}

async function fetchMatricSchedule(matricNo) {
  const cleaned = String(matricNo || '').trim();
  const statusEl = $('matricStatus');
  const previewEl = $('matricPreview');
  previewEl.innerHTML = '';

  if (!/^[0-9]{6,16}$/.test(cleaned)) {
    statusEl.innerHTML = `<div class="alert-bar alert-danger">Enter a valid 6–16 digit UiTM matric number.</div>`;
    return;
  }

  statusEl.innerHTML = `<div class="alert-bar alert-info">Fetching your registered UiTM timetable…</div>`;

  try {
    const res = await fetch('/api/uitm/matric', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ matric_no: cleaned }),
    });
    const data = await res.json();
    if (!res.ok) {
      statusEl.innerHTML = `<div class="alert-bar alert-warn">${escHtml(data.error || 'Could not fetch timetable.')}</div>`;
      return;
    }

    state.pendingMatricSlots = data.items || [];
    statusEl.innerHTML = `<div class="alert-bar alert-ok">Found ${state.pendingMatricSlots.length} class sessions from UiTM MyStudent.</div>`;

    const cards = state.pendingMatricSlots
      .map(
        (s) => `
      <div class="mini-card">
        <div class="mini-card-head">
          <span>${escHtml(s.course_code)}</span>
          <span class="badge">${escHtml(DAY_SHORT[s.day])}</span>
        </div>
        <div class="mini-card-meta">${escHtml(s.title || s.group || '')}</div>
        <div class="mini-card-meta">${escHtml(minToTime12(s.start_min))} – ${escHtml(minToTime12(s.end_min))}${s.venue ? ' · ' + escHtml(s.venue) : ''}</div>
      </div>`
      )
      .join('');

    previewEl.innerHTML = `
      <div class="list-grid">${cards}</div>
      <div class="row-actions" style="margin-top:14px">
        <button id="mergeMatricBtn" class="btn btn-primary" type="button">Merge into My Schedule</button>
      </div>
    `;

    $('mergeMatricBtn').addEventListener('click', () => mergeMatricIntoFirestore(cleaned));
  } catch {
    statusEl.innerHTML = `<div class="alert-bar alert-danger">Network error while contacting UiTM timetable feed.</div>`;
  }
}

async function mergeMatricIntoFirestore(matricNo) {
  const user = await ensureAuthenticated('Sign in with Google to save your UiTM classes.');
  if (!user) return;

  const plan = buildMergedUitmPlan(state.slots, state.pendingMatricSlots, 'uitm_matric', 'MyStudent');
  const nowIso = new Date().toISOString();

  try {
    const ops = [];
    for (const item of plan.toCreate) {
      ops.push({ type: 'set', ref: doc(collection(state.db, 'slots')), data: { ...item, ownerId: user.uid, createdAt: nowIso, updatedAt: nowIso } });
    }
    for (const upd of plan.toUpdate) {
      ops.push({ type: 'update', ref: doc(state.db, 'slots', upd.id), data: { ...upd.patch, updatedAt: nowIso } });
    }
    for (const del of plan.toDelete) {
      ops.push({ type: 'delete', ref: doc(state.db, 'slots', del.id) });
    }

    for (let i = 0; i < ops.length; i += 400) {
      const batch = writeBatch(state.db);
      for (const op of ops.slice(i, i + 400)) {
        if (op.type === 'set') batch.set(op.ref, op.data);
        if (op.type === 'update') batch.update(op.ref, op.data);
        if (op.type === 'delete') batch.delete(op.ref);
      }
      await batch.commit();
    }

    // Save optional matric preference
    const shouldSave = Boolean($('saveMatricToggle').checked);
    await saveUserSettingsPatch({
      saveMatric: shouldSave,
      savedMatricNo: shouldSave ? matricNo : '',
      lastUitmSyncAt: nowIso,
    });

    showToast(
      `Synced UiTM timetable (+${plan.toCreate.length} new, ${plan.toUpdate.length} updated, ${plan.preservedCount} locked preserved).`
    );
    $('matricPreview').innerHTML = '';
    switchTab('schedule');
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, 'slots');
  }
}

async function loadIcressSubjects() {
  const campus = $('campusSelect').value;
  const faculty = $('facultySelect').value;
  const out = $('subjectsResult');
  $('groupsResult').innerHTML = '';
  if (!campus) return;
  out.innerHTML = `<div class="empty-state">Loading courses from UiTM iCRESS…</div>`;

  try {
    const res = await fetch(
      `/api/uitm/subjects?campus=${encodeURIComponent(campus)}&faculty=${encodeURIComponent(faculty)}`
    );
    const data = await res.json();
    if (!res.ok) {
      out.innerHTML = `<div class="alert-bar alert-warn">${escHtml(data.error || 'Could not load courses.')}</div>`;
      return;
    }
    state.subjects = data.items || [];
    renderSubjectList();
  } catch {
    out.innerHTML = `<div class="alert-bar alert-danger">Could not reach UiTM iCRESS right now.</div>`;
  }
}

function renderSubjectList() {
  const q = $('subjectSearchInput').value.trim().toUpperCase();
  const list = state.subjects.filter((s) => !q || s.subject.toUpperCase().includes(q)).slice(0, 60);
  const out = $('subjectsResult');
  if (list.length === 0) {
    out.innerHTML = `<div class="empty-state">No courses matched.</div>`;
    return;
  }
  out.innerHTML = `<div class="pill-group">${list
    .map(
      (s) =>
        `<button type="button" class="pill" data-sub-path="${escHtml(s.path)}" data-sub-name="${escHtml(s.subject)}">${escHtml(s.subject)}</button>`
    )
    .join('')}</div>`;
  out.querySelectorAll('[data-sub-path]').forEach((btn) => {
    btn.addEventListener('click', () => {
      loadIcressGroups(btn.getAttribute('data-sub-path'), btn.getAttribute('data-sub-name'));
    });
  });
}

async function loadIcressGroups(path, subject) {
  const out = $('groupsResult');
  out.innerHTML = `<div class="empty-state">Loading groups for ${escHtml(subject)}…</div>`;
  try {
    const res = await fetch(
      `/api/uitm/groups?path=${encodeURIComponent(path)}&subject=${encodeURIComponent(subject)}`
    );
    const data = await res.json();
    if (!res.ok) {
      out.innerHTML = `<div class="alert-bar alert-warn">${escHtml(data.error || 'Could not load groups.')}</div>`;
      return;
    }
    const groups = data.items || [];
    if (groups.length === 0) {
      out.innerHTML = `<div class="empty-state">No class groups published for ${escHtml(subject)}.</div>`;
      return;
    }
    const current = activeSlots();
    const cards = groups
      .map((g, idx) => {
        const hasClash = g.sessions.some((s) =>
          hasOverlapWithExisting(
            { day: s.day, startMin: s.start_min, endMin: s.end_min, weekParity: 'all' },
            current
          )
        );
        const lines = g.sessions
          .map(
            (s) =>
              `<div class="mini-card-meta">${escHtml(DAY_SHORT[s.day])} ${escHtml(minToTime12(s.start_min))}–${escHtml(minToTime12(s.end_min))}${s.venue ? ' · ' + escHtml(s.venue) : ''}</div>`
          )
          .join('');
        return `
        <div class="mini-card">
          <div class="mini-card-head">
            <span>${escHtml(subject)} · ${escHtml(g.group)}</span>
            ${hasClash ? '<span class="badge badge-danger">Clash</span>' : '<span class="badge badge-ok">Fits</span>'}
          </div>
          ${lines}
          <button type="button" class="btn btn-primary btn-sm" data-add-group="${idx}" style="margin-top:6px">Add Group</button>
        </div>`;
      })
      .join('');
    out.innerHTML = `<h3 style="margin:0 0 10px;font-size:.95rem">${escHtml(subject)} — Choose a Group</h3><div class="list-grid">${cards}</div>`;
    out.querySelectorAll('[data-add-group]').forEach((btn) => {
      btn.addEventListener('click', () => addIcressGroup(groups[Number(btn.getAttribute('data-add-group'))], subject));
    });
  } catch {
    out.innerHTML = `<div class="alert-bar alert-danger">Could not fetch class groups.</div>`;
  }
}

async function addIcressGroup(bundle, subject) {
  const user = await ensureAuthenticated('Sign in with Google to add UiTM classes.');
  if (!user) return;
  const plan = buildMergedUitmPlan(state.slots, bundle.sessions, 'uitm_icress', `${subject} (${bundle.group})`);
  const nowIso = new Date().toISOString();
  try {
    const batch = writeBatch(state.db);
    for (const item of plan.toCreate) {
      batch.set(doc(collection(state.db, 'slots')), {
        ...item,
        ownerId: user.uid,
        createdAt: nowIso,
        updatedAt: nowIso,
      });
    }
    for (const upd of plan.toUpdate) {
      batch.update(doc(state.db, 'slots', upd.id), { ...upd.patch, updatedAt: nowIso });
    }
    await batch.commit();
    await saveUserSettingsPatch({
      lastCampusCode: $('campusSelect').value.slice(0, 24),
      lastFacultyCode: $('facultySelect').value.slice(0, 24),
      lastUitmSyncAt: nowIso,
    });
    showToast(`Added ${subject} ${bundle.group} (${plan.toCreate.length} new, ${plan.toUpdate.length} updated).`);
    switchTab('schedule');
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, 'slots');
  }
}

// ---------- Import from Classmate's /site/{slug} ----------
function extractSlugInput(raw) {
  const s = String(raw || '').trim();
  const match = s.match(/\/site\/([a-zA-Z0-9-]+)/);
  return sanitizeSlug(match ? match[1] : s);
}

async function previewClassmateSite(rawSlug) {
  const slug = extractSlugInput(rawSlug);
  const out = $('siteImportResult');
  if (!SLUG_PATTERN.test(slug)) {
    out.innerHTML = `<div class="alert-bar alert-danger">Enter a valid site slug (e.g. cs240-3a).</div>`;
    return;
  }
  out.innerHTML = `<div class="empty-state">Loading /site/${escHtml(slug)}…</div>`;
  try {
    const siteSnap = await getDoc(doc(state.db, 'publishedSites', slug));
    if (!siteSnap.exists()) {
      out.innerHTML = `<div class="alert-bar alert-warn">No public website found at /site/${escHtml(slug)}.</div>`;
      return;
    }
    const meta = siteSnap.data();
    if (!meta.allowImport && meta.ownerId !== state.user?.uid) {
      out.innerHTML = `<div class="alert-bar alert-warn">The owner of /site/${escHtml(slug)} has disabled classmate importing.</div>`;
      return;
    }
    const slotsQuery = query(
      collection(state.db, 'publishedSites', slug, 'slots'),
      where('ownerId', '==', meta.ownerId)
    );
    const slotSnap = await getDocs(slotsQuery);
    const slots = slotSnap.docs.map((d) => ({ id: d.id, ...d.data() }));
    state.pendingSiteImport = { slug, meta, slots };

    const cards = slots
      .slice(0, 20)
      .map(
        (s) => `
      <div class="mini-card">
        <div class="mini-card-head"><span>${escHtml(s.courseCode || 'EVENT')}</span><span class="badge">${escHtml(DAY_SHORT[s.day])}</span></div>
        <div class="mini-card-meta">${escHtml(s.title || '')}</div>
        <div class="mini-card-meta">${escHtml(minToTime12(s.startMin))}–${escHtml(minToTime12(s.endMin))}${s.venue ? ' · ' + escHtml(s.venue) : ''}</div>
      </div>`
      )
      .join('');
    out.innerHTML = `
      <div class="alert-bar alert-ok">Found <strong>${escHtml(meta.siteTitle)}</strong> (${slots.length} sessions)</div>
      <div class="list-grid">${cards}</div>
      <div class="row-actions" style="margin-top:12px">
        <button id="mergeSiteImportBtn" class="btn btn-primary" type="button">Import All into My Schedule</button>
      </div>
    `;
    $('mergeSiteImportBtn').addEventListener('click', importPendingSite);
  } catch (err) {
    out.innerHTML = `<div class="alert-bar alert-warn">Could not load /site/${escHtml(slug)} (it may be private or not exist).</div>`;
    console.warn(err);
  }
}

async function importPendingSite() {
  if (!state.pendingSiteImport) return;
  const user = await ensureAuthenticated('Sign in with Google to import this timetable.');
  if (!user) return;
  const { slug, slots } = state.pendingSiteImport;
  const normalized = slots.map((s) => ({
    course_code: s.courseCode || '',
    title: s.title || '',
    group: s.group || '',
    session_type: s.sessionType || 'lecture',
    day: Number(s.day),
    start_min: Number(s.startMin),
    end_min: Number(s.endMin),
    venue: s.venue || '',
    lecturer: s.lecturer || '',
    external_key: `site|${slug}|${s.id}`,
    source_ref: `/site/${slug}`,
  }));
  const plan = buildMergedUitmPlan(state.slots, normalized, 'imported_site', `/site/${slug}`);
  const nowIso = new Date().toISOString();
  try {
    const batch = writeBatch(state.db);
    for (const item of plan.toCreate) {
      batch.set(doc(collection(state.db, 'slots')), {
        ...item,
        ownerId: user.uid,
        createdAt: nowIso,
        updatedAt: nowIso,
      });
    }
    for (const upd of plan.toUpdate) {
      batch.update(doc(state.db, 'slots', upd.id), { ...upd.patch, updatedAt: nowIso });
    }
    await batch.commit();
    showToast(`Imported ${plan.toCreate.length} new and updated ${plan.toUpdate.length} sessions from /site/${slug}.`);
    state.pendingSiteImport = null;
    $('importSiteBanner').classList.add('hidden');
    switchTab('schedule');
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, 'slots');
  }
}

// ---------- Builder (My Website /site/{slug}) ----------
function hydrateBuilderFromSite(site) {
  $('siteSlugInput').value = site.slug || '';
  $('siteTitleInput').value = site.siteTitle || '';
  $('siteSubtitleInput').value = site.subtitle || '';
  $('siteAuthorInput').value = site.authorLabel || '';
  $('siteThemeSelect').value = site.themeMode || 'system';
  $('siteWeekPresetSelect').value = site.weekPreset || 'mon_fri';
  $('sitePublishModeSelect').value = site.publishMode || 'merged';
  $('siteAllowImport').checked = Boolean(site.allowImport);
  $('siteIsPublished').checked = Boolean(site.isPublished);
  state.siteAccentColor = sanitizeHex(site.accentColor || '#2563eb');
}

function getEligiblePublicSlots() {
  const mode = $('sitePublishModeSelect').value || 'merged';
  const all = activeSlots();
  const privateHidden = all.filter((s) => s.isPrivate).length;
  const customCount = all.filter((s) => s.source === 'custom').length;
  const eligible = all.filter((s) => {
    if (s.isPrivate) return false;
    if (mode === 'custom_only' && s.source !== 'custom') return false;
    return true;
  });
  return { eligible, privateHidden, customCount };
}

function renderBuilder() {
  renderSwatches('siteAccentSwatches', state.siteAccentColor, (hex) => {
    state.siteAccentColor = hex;
    renderBuilder();
  });

  const slug = sanitizeSlug($('siteSlugInput').value);
  $('previewUrlLabel').textContent = slug ? `/site/${slug}` : '/site/your-slug';

  const { eligible, privateHidden, customCount } = getEligiblePublicSlots();
  $('pubCountPublic').textContent = String(eligible.length);
  $('pubCountPrivate').textContent = String(privateHidden);
  $('pubCountCustom').textContent = String(customCount);

  const siteTitle = $('siteTitleInput').value.trim() || 'My Petanda Timetable';
  const subtitle = $('siteSubtitleInput').value.trim() || 'Weekly classes & events';
  const previewRows = eligible
    .slice(0, 5)
    .map(
      (s) =>
        `<div style="display:flex;justify-content:space-between;padding:6px 0;border-bottom:1px solid var(--border);font-size:.82rem">
          <span><strong style="color:${sanitizeHex(s.color)}">${escHtml(s.courseCode || 'EVENT')}</strong> ${escHtml(s.title || '')}</span>
          <span style="color:var(--muted)">${escHtml(DAY_SHORT[s.day])} ${escHtml(minToTime24(s.startMin))}</span>
        </div>`
    )
    .join('');

  $('builderPreview').innerHTML = `
    <div style="border-left:4px solid ${sanitizeHex(state.siteAccentColor)};padding-left:10px;margin-bottom:10px">
      <div style="font-weight:750;font-size:1rem">${escHtml(siteTitle)}</div>
      <div style="font-size:.8rem;color:var(--muted)">${escHtml(subtitle)}</div>
    </div>
    ${previewRows || '<div style="font-size:.82rem;color:var(--muted)">No public classes selected yet.</div>'}
  `;

  // Existing published link
  const existing = state.mySites.find((s) => s.slug === slug) || state.mySites[0];
  const linkBox = $('publishedLinkBox');
  if (existing) {
    const fullUrl = `${window.location.origin}/site/${existing.slug}`;
    $('publishedUrlText').textContent = fullUrl;
    $('openSiteUrlLink').href = `/site/${encodeURIComponent(existing.slug)}`;
    linkBox.classList.remove('hidden');
  } else {
    linkBox.classList.add('hidden');
  }

  // Custom classes quick list
  const customSlots = activeSlots().filter((s) => s.source === 'custom');
  const listEl = $('customClassesList');
  if (customSlots.length === 0) {
    listEl.innerHTML = `<div class="empty-state" style="padding:14px">No custom classes yet. Click "+ Add Custom Class" to build your own.</div>`;
  } else {
    listEl.innerHTML = customSlots
      .map(
        (s) => `
      <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;padding:8px 0;border-bottom:1px solid var(--border)">
        <div style="min-width:0">
          <div style="font-weight:650;font-size:.88rem">${escHtml(s.courseCode || 'EVENT')} ${s.isPrivate ? '<span class="badge badge-warn">Private</span>' : ''}</div>
          <div style="font-size:.78rem;color:var(--muted)">${escHtml(DAY_SHORT[s.day])} · ${escHtml(minToTime12(s.startMin))}–${escHtml(minToTime12(s.endMin))}${s.venue ? ' · ' + escHtml(s.venue) : ''}</div>
        </div>
        <button type="button" class="btn btn-sm" data-edit-custom="${escHtml(s.id)}">Edit</button>
      </div>`
      )
      .join('');
    listEl.querySelectorAll('[data-edit-custom]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const s = activeSlots().find((x) => x.id === btn.getAttribute('data-edit-custom'));
        if (s) openSlotDialog(s);
      });
    });
  }
}

async function publishWebsite() {
  const user = await ensureAuthenticated('Sign in with Google to publish your timetable website.');
  if (!user) return;

  const statusEl = $('builderStatus');
  statusEl.innerHTML = '';

  const slug = sanitizeSlug($('siteSlugInput').value);
  $('siteSlugInput').value = slug;
  if (!SLUG_PATTERN.test(slug)) {
    statusEl.innerHTML = `<div class="alert-bar alert-danger">Slug must be 3–48 lowercase letters, numbers, or hyphens (e.g. cs240-3a).</div>`;
    return;
  }

  const siteTitle = $('siteTitleInput').value.trim() || 'Petanda Timetable';
  const siteRef = doc(state.db, 'publishedSites', slug);
  const existingMeta = state.mySites.find((s) => s.slug === slug) || null;

  const nowIso = new Date().toISOString();
  const siteDoc = {
    ownerId: user.uid,
    slug,
    siteTitle: siteTitle.slice(0, 80),
    subtitle: $('siteSubtitleInput').value.trim().slice(0, 200),
    authorLabel: $('siteAuthorInput').value.trim().slice(0, 60),
    accentColor: sanitizeHex(state.siteAccentColor),
    themeMode: $('siteThemeSelect').value,
    weekPreset: $('siteWeekPresetSelect').value,
    publishMode: $('sitePublishModeSelect').value,
    allowImport: Boolean($('siteAllowImport').checked),
    isPublished: Boolean($('siteIsPublished').checked),
    createdAt: existingMeta?.createdAt || nowIso,
    updatedAt: nowIso,
  };

  try {
    // Write site parent first so rules exists()/get() see ownerId for child slot writes
    try {
      await setDoc(siteRef, siteDoc);
    } catch (writeErr) {
      if (writeErr?.code === 'permission-denied' || String(writeErr?.message || '').toLowerCase().includes('permission')) {
        statusEl.innerHTML = `<div class="alert-bar alert-danger">The address /site/${escHtml(slug)} is already taken. Try another slug.</div>`;
        return;
      }
      throw writeErr;
    }

    const { eligible } = getEligiblePublicSlots();
    const pubSlotsCol = collection(state.db, 'publishedSites', slug, 'slots');
    const oldSnap = await getDocs(query(pubSlotsCol, where('ownerId', '==', user.uid)));

    const ops = [];
    for (const d of oldSnap.docs) {
      ops.push({ type: 'delete', ref: d.ref });
    }
    for (const s of eligible) {
      const sd = String(s.startDate || '').slice(0, 10);
      const ed = String(s.endDate || '').slice(0, 10);
      ops.push({
        type: 'set',
        ref: doc(pubSlotsCol),
        data: {
          ownerId: user.uid,
          courseCode: String(s.courseCode || '').slice(0, 40),
          title: String(s.title || '').slice(0, 140),
          group: String(s.group || '').slice(0, 60),
          sessionType: normalizeSessionType(s.sessionType),
          day: Math.max(0, Math.min(6, Math.round(Number(s.day)))),
          startMin: Math.max(0, Math.min(1439, Math.round(Number(s.startMin)))),
          endMin: Math.max(1, Math.min(1440, Math.round(Number(s.endMin)))),
          venue: String(s.venue || '').slice(0, 120),
          lecturer: String(s.lecturer || '').slice(0, 140),
          weekParity: ['all', 'odd', 'even'].includes(s.weekParity) ? s.weekParity : 'all',
          startDate: sd && ed && sd > ed ? '' : sd,
          endDate: sd && ed && sd > ed ? '' : ed,
          color: sanitizeHex(s.color),
          notes: String(s.notes || '').slice(0, 1000),
          meetingUrl: sanitizeHttpUrl(s.meetingUrl),
          source: ['uitm_matric', 'uitm_icress', 'custom', 'imported_site'].includes(s.source) ? s.source : 'custom',
          createdAt: nowIso,
          updatedAt: nowIso,
        },
      });
    }

    for (let i = 0; i < ops.length; i += 400) {
      const batch = writeBatch(state.db);
      for (const op of ops.slice(i, i + 400)) {
        if (op.type === 'delete') batch.delete(op.ref);
        if (op.type === 'set') batch.set(op.ref, op.data);
      }
      await batch.commit();
    }

    statusEl.innerHTML = `<div class="alert-bar alert-ok">Published! Live at <a href="/site/${encodeURIComponent(slug)}" target="_blank" rel="noopener noreferrer"><strong>/site/${escHtml(slug)}</strong></a> (${eligible.length} public sessions).</div>`;
    showToast(`Website /site/${slug} published.`);
    renderBuilder();
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, `publishedSites/${slug}`);
  }
}

// ---------- Exports ----------
async function downloadStandaloneHtml() {
  const { eligible } = getEligiblePublicSlots();
  const payload = {
    site_title: $('siteTitleInput').value.trim() || 'Petanda Timetable',
    subtitle: $('siteSubtitleInput').value.trim() || '',
    author_label: $('siteAuthorInput').value.trim() || '',
    accent_color: sanitizeHex(state.siteAccentColor),
    theme_mode: $('siteThemeSelect').value || state.settings.theme || 'system',
    week_preset: $('siteWeekPresetSelect').value || state.settings.weekPreset || 'mon_fri',
    slots: eligible.map((s) => ({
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
  };

  try {
    const res = await fetch('/api/export/html', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    });
    if (!res.ok) throw new Error('Export failed');
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${sanitizeSlug($('siteSlugInput').value) || 'petanda'}-timetable.html`;
    a.click();
    URL.revokeObjectURL(url);
    showToast('Standalone HTML downloaded.');
  } catch {
    showToast('Could not generate standalone HTML.', true);
  }
}

async function downloadIcs() {
  const slots = activeSlots();
  try {
    const res = await fetch('/api/export/ics', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        calendar_name: $('siteTitleInput').value.trim() || 'Petanda Timetable',
        slots: slots.map((s) => ({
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
    a.download = 'petanda-timetable.ics';
    a.click();
    URL.revokeObjectURL(url);
    showToast('Calendar (.ics) downloaded.');
  } catch {
    showToast('Could not export .ics file.', true);
  }
}

// ---------- Settings ----------
function renderSettings() {
  $('settingsWeekPreset').value = state.settings.weekPreset || 'mon_fri';
  $('settingsTheme').value = state.settings.theme || 'system';
  $('settingsClearMatricBtn').classList.toggle('hidden', !(state.user && state.settings.saveMatric && state.settings.savedMatricNo));

  if (state.user) {
    $('settingsAccountInfo').textContent = `Signed in as ${state.user.displayName || ''} (${state.user.email || ''}).`;
    $('settingsSignInBtn').classList.add('hidden');
    $('settingsSignOutBtn').classList.remove('hidden');
  } else {
    $('settingsAccountInfo').textContent = 'Not signed in. Sign in to sync your timetable across all devices.';
    $('settingsSignInBtn').classList.remove('hidden');
    $('settingsSignOutBtn').classList.add('hidden');
  }
}

async function saveUserSettingsPatch(patch) {
  if (!state.user) return;
  const settingsRef = doc(state.db, 'userSettings', state.user.uid);
  if (!state.settingsLoaded) {
    try {
      const snap = await getDoc(settingsRef);
      if (snap.exists()) {
        state.settings = { ...state.settings, ...snap.data() };
      }
      state.settingsLoaded = true;
    } catch (err) {
      handleFirestoreError(err, OperationType.GET, `userSettings/${state.user.uid}`);
    }
  }
  const nowIso = new Date().toISOString();
  const next = {
    ownerId: state.user.uid,
    weekPreset: patch.weekPreset ?? state.settings.weekPreset ?? 'mon_fri',
    theme: patch.theme ?? state.settings.theme ?? 'system',
    timezone: 'Asia/Kuala_Lumpur',
    saveMatric: Boolean(patch.saveMatric ?? state.settings.saveMatric ?? false),
    savedMatricNo: String(patch.savedMatricNo ?? state.settings.savedMatricNo ?? '').slice(0, 24),
    lastCampusCode: String(patch.lastCampusCode ?? state.settings.lastCampusCode ?? '').slice(0, 24),
    lastFacultyCode: String(patch.lastFacultyCode ?? state.settings.lastFacultyCode ?? '').slice(0, 24),
    lastUitmSyncAt: String(patch.lastUitmSyncAt ?? state.settings.lastUitmSyncAt ?? '').slice(0, 40),
    createdAt: state.settings.createdAt || nowIso,
    updatedAt: nowIso,
  };
  if (!next.saveMatric) next.savedMatricNo = '';
  try {
    await setDoc(settingsRef, next);
    state.settings = next;
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, `userSettings/${state.user.uid}`);
  }
}

// ---------- Wire Events ----------
function wireEvents() {
  document.querySelectorAll('[data-tab]').forEach((btn) => {
    btn.addEventListener('click', () => switchTab(btn.getAttribute('data-tab')));
  });

  $('authBtn').addEventListener('click', () => signInWithGoogle());
  $('guestSignInBtn').addEventListener('click', () => signInWithGoogle());
  $('settingsSignInBtn').addEventListener('click', () => signInWithGoogle());
  $('userPill').addEventListener('click', () => switchTab('settings'));
  $('settingsSignOutBtn').addEventListener('click', async () => {
    await signOutUser();
    showToast('Signed out.');
  });

  $('quickThemeBtn').addEventListener('click', () => {
    const cur = document.documentElement.getAttribute('data-theme');
    const isDark =
      cur === 'dark' || (cur === 'system' && window.matchMedia('(prefers-color-scheme: dark)').matches);
    const next = isDark ? 'light' : 'dark';
    applyTheme(next);
    state.settings.theme = next;
    if (state.user) saveUserSettingsPatch({ theme: next });
  });

  document.querySelectorAll('#sourceFilterPills .pill').forEach((btn) => {
    btn.addEventListener('click', () => {
      state.sourceFilter = btn.getAttribute('data-source');
      renderSchedule();
    });
  });

  $('parityFilter').addEventListener('change', (e) => {
    state.parityFilter = e.target.value;
    renderSchedule();
  });

  document.querySelectorAll('#viewModePills .pill').forEach((btn) => {
    btn.addEventListener('click', () => {
      state.viewMode = btn.getAttribute('data-view');
      renderSchedule();
    });
  });

  $('addSlotBtn').addEventListener('click', () => openSlotDialog(null, 'custom'));
  $('builderAddCustomBtn').addEventListener('click', () => openSlotDialog(null, 'custom'));
  $('slotDialogClose').addEventListener('click', () => $('slotDialog').close());
  $('cancelSlotBtn').addEventListener('click', () => $('slotDialog').close());
  $('slotForm').addEventListener('submit', saveSlotFromForm);
  $('deleteSlotBtn').addEventListener('click', deleteCurrentSlot);

  // Import subtabs
  document.querySelectorAll('#importSubtabs .pill').forEach((btn) => {
    btn.addEventListener('click', () => {
      document.querySelectorAll('#importSubtabs .pill').forEach((b) => b.classList.remove('active'));
      btn.classList.add('active');
      const target = btn.getAttribute('data-subtab');
      ['matric', 'icress', 'site'].forEach((k) => {
        $(`subtab-${k}`).classList.toggle('hidden', k !== target);
      });
    });
  });

  $('fetchMatricBtn').addEventListener('click', () => fetchMatricSchedule($('matricInput').value));
  $('resyncMatricBtn').addEventListener('click', () => {
    if (state.settings.savedMatricNo) {
      $('matricInput').value = state.settings.savedMatricNo;
      fetchMatricSchedule(state.settings.savedMatricNo);
    }
  });
  $('forgetMatricBtn').addEventListener('click', async () => {
    await saveUserSettingsPatch({ saveMatric: false, savedMatricNo: '' });
    $('matricInput').value = '';
    $('saveMatricToggle').checked = false;
    showToast('Saved matric number cleared.');
  });

  $('campusSelect').addEventListener('change', toggleFacultyVisibility);
  $('loadSubjectsBtn').addEventListener('click', loadIcressSubjects);
  $('subjectSearchInput').addEventListener('input', renderSubjectList);
  $('previewSiteBtn').addEventListener('click', () => previewClassmateSite($('importSlugInput').value));

  // Builder inputs live preview
  ['siteSlugInput', 'siteTitleInput', 'siteSubtitleInput', 'siteAuthorInput', 'siteThemeSelect', 'siteWeekPresetSelect', 'sitePublishModeSelect'].forEach((id) => {
    $(id).addEventListener('input', () => {
      $('siteSlugInput').dataset.dirty = '1';
      renderBuilder();
    });
    $(id).addEventListener('change', () => {
      $('siteSlugInput').dataset.dirty = '1';
      renderBuilder();
    });
  });
  $('publishSiteBtn').addEventListener('click', publishWebsite);
  $('exportHtmlBtn').addEventListener('click', downloadStandaloneHtml);
  $('exportIcsBtn').addEventListener('click', downloadIcs);
  $('copySiteUrlBtn').addEventListener('click', async () => {
    const text = $('publishedUrlText').textContent;
    try {
      await navigator.clipboard.writeText(text);
      showToast('Site link copied.');
    } catch {
      showToast('Could not copy link automatically.', true);
    }
  });

  // Settings
  $('saveSettingsBtn').addEventListener('click', async () => {
    const weekPreset = $('settingsWeekPreset').value;
    const theme = $('settingsTheme').value;
    applyTheme(theme);
    state.settings.weekPreset = weekPreset;
    state.settings.theme = theme;
    renderSchedule();
    if (state.user) {
      await saveUserSettingsPatch({ weekPreset, theme });
      showToast('Preferences saved & synced.');
    } else {
      showToast('Preview updated. Sign in to sync preferences.');
    }
  });
  $('settingsExportIcsBtn').addEventListener('click', downloadIcs);
  $('settingsExportHtmlBtn').addEventListener('click', downloadStandaloneHtml);
  $('settingsClearMatricBtn').addEventListener('click', async () => {
    await saveUserSettingsPatch({ saveMatric: false, savedMatricNo: '' });
    showToast('Saved matric number cleared.');
  });

  // Incoming ?importSite=slug banner
  const params = new URLSearchParams(window.location.search);
  const incomingSlug = params.get('importSite');
  if (incomingSlug) {
    const clean = sanitizeSlug(incomingSlug);
    $('importSiteText').textContent = `Ready to import timetable from /site/${clean}.`;
    $('importSiteBanner').classList.remove('hidden');
    $('confirmImportSiteBtn').addEventListener('click', () => {
      switchTab('import');
      document.querySelector('[data-subtab="site"]').click();
      $('importSlugInput').value = clean;
      previewClassmateSite(clean);
    });
    $('dismissImportSiteBtn').addEventListener('click', () => {
      $('importSiteBanner').classList.add('hidden');
    });
  }

  // Offline indicator
  const updateOnline = () => {
    $('offlineBadge').classList.toggle('hidden', navigator.onLine);
  };
  window.addEventListener('online', updateOnline);
  window.addEventListener('offline', updateOnline);
  updateOnline();

  // Refresh "Now / Next" banner every minute
  setInterval(() => {
    if (state.activeTab === 'schedule') renderSchedule();
  }, 60000);
}

async function boot() {
  wireEvents();
  renderAuthUI();
  renderSchedule();
  renderBuilder();

  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('/sw.js').catch(() => {});
  }

  try {
    const { db, auth } = await initFirebase();
    state.db = db;
    state.auth = auth;

    onAuthStateChanged(auth, (user) => {
      state.user = user;
      state.authReady = true;
      if (user) {
        attachUserListeners(user);
      } else {
        clearSubscriptions();
        state.settingsLoaded = false;
        state.settings = {
          weekPreset: 'mon_fri',
          theme: 'system',
          timezone: 'Asia/Kuala_Lumpur',
          saveMatric: false,
          savedMatricNo: '',
          lastCampusCode: '',
          lastFacultyCode: '',
          lastUitmSyncAt: '',
          createdAt: '',
        };
        state.slots = [];
        state.mySites = [];
      }
      renderAuthUI();
      renderSchedule();
      renderBuilder();
    });
  } catch (err) {
    console.warn('Cloud sync unavailable:', err);
    showToast('Offline preview mode — cloud sync unavailable right now.', true);
  }
}

boot();
