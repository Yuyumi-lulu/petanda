package com.petanda.app.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseUser
import com.petanda.app.data.Campus
import com.petanda.app.data.CloudSyncRepository
import com.petanda.app.data.ConflictReport
import com.petanda.app.data.DAY_NAMES
import com.petanda.app.data.Faculty
import com.petanda.app.data.GroupBundle
import com.petanda.app.data.LocalStore
import com.petanda.app.data.NormalizedSlotItem
import com.petanda.app.data.NowNextResult
import com.petanda.app.data.PublishedSite
import com.petanda.app.data.ScheduleSlot
import com.petanda.app.data.SubjectItem
import com.petanda.app.data.UserSettings
import com.petanda.app.data.getMalaysiaNow
import com.petanda.app.data.isValidSlug
import com.petanda.app.data.nowIsoUtc
import com.petanda.app.data.sampleSlots
import com.petanda.app.data.sanitizeHex
import com.petanda.app.data.sanitizeHttpUrl
import com.petanda.app.data.sanitizeSlug
import com.petanda.app.notifications.ReminderScheduler
import com.petanda.app.rust.PetandaNative
import com.petanda.app.widget.PetandaWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class UiState(
    val user: FirebaseUser? = null,
    val slots: List<ScheduleSlot> = emptyList(),
    val showingSamples: Boolean = true,
    val settings: UserSettings = UserSettings(),
    val site: PublishedSite = PublishedSite(siteTitle = "My Petanda Timetable"),
    val mySites: List<PublishedSite> = emptyList(),
    val conflictReport: ConflictReport = ConflictReport(),
    val nowNext: NowNextResult = NowNextResult(),
    val activeTab: Int = 0, // 0=Schedule, 1=UiTM, 2=My Site, 3=Settings
    val message: String? = null,
    val isError: Boolean = false,
    // UiTM Import state
    val icressStatus: String = "checking", // checking, up, down
    val campuses: List<Campus> = emptyList(),
    val faculties: List<Faculty> = emptyList(),
    val icressNotice: String? = null,
    val subjects: List<SubjectItem> = emptyList(),
    val groups: List<GroupBundle> = emptyList(),
    val selectedSubject: String = "",
    val pendingMatric: List<NormalizedSlotItem> = emptyList(),
    val pendingSiteSlug: String = "",
    val pendingSiteMeta: PublishedSite? = null,
    val pendingSiteSlots: List<ScheduleSlot> = emptyList(),
    val busy: Boolean = false,
)

class PetandaViewModel(app: Application) : AndroidViewModel(app) {
    private val store = LocalStore(app)
    private val cloud = CloudSyncRepository()

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var uitmLoaded = false

    init {
        val localSlots = store.loadSlots()
        val localSettings = store.loadSettings()
        val localSite = store.loadSite()
        val initialSlots = if (localSlots.isEmpty()) sampleSlots() else localSlots
        _state.update {
            it.copy(
                slots = initialSlots,
                showingSamples = localSlots.isEmpty(),
                settings = localSettings,
                site = if (localSite.siteTitle.isEmpty()) it.site.copy(slug = localSite.slug) else localSite,
                user = runCatching { cloud.currentUser() }.getOrNull(),
            )
        }
        recomputeDerived(initialSlots)
        runCatching {
            cloud.currentUser()?.let { attachCloud(it.uid) }
        }
        refreshWidgetAndAlarms()
    }

    fun selectTab(index: Int) {
        _state.update { it.copy(activeTab = index) }
        if (index == 1 && !uitmLoaded) {
            loadUitmMetadata()
        }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null, isError = false) }
    }

    private fun toast(msg: String, isError: Boolean = false) {
        _state.update { it.copy(message = msg, isError = isError) }
    }

    private fun refreshWidgetAndAlarms() {
        val ctx = getApplication<Application>()
        runCatching { PetandaWidgetProvider.updateAll(ctx) }
        runCatching { ReminderScheduler.scheduleNext(ctx) }
    }

    private fun recomputeDerived(slots: List<ScheduleSlot>) {
        val json = ScheduleSlot.listToJson(slots)
        val conflicts = PetandaNative.detectConflictsSync(json).getOrNull()?.let { obj ->
            val idsArr = obj.optJSONArray("conflictIds") ?: JSONArray()
            val ids = buildSet {
                for (i in 0 until idsArr.length()) add(idsArr.getString(i))
            }
            val pairsArr = obj.optJSONArray("pairs") ?: JSONArray()
            val summary = buildString {
                val lim = minOf(pairsArr.length(), 2)
                for (i in 0 until lim) {
                    val p = pairsArr.getJSONObject(i)
                    if (i > 0) append(", ")
                    append("${p.optString("aLabel")} & ${p.optString("bLabel")} (${DAY_NAMES.getOrElse(p.optInt("day")) { "" }.take(3)})")
                }
                if (pairsArr.length() > 2) append("…")
            }
            ConflictReport(conflictIds = ids, summary = summary, pairCount = pairsArr.length())
        } ?: ConflictReport()

        val now = getMalaysiaNow()
        val nowNext = PetandaNative.findNowAndNextSync(
            slotsJson = json,
            day = now.day,
            minuteOfDay = now.minuteOfDay,
            parity = now.parity,
            dateStr = now.dateStr,
        ).getOrNull()?.let { obj ->
            NowNextResult(
                current = obj.optJSONObject("current")?.let { ScheduleSlot.fromJson(it) },
                next = obj.optJSONObject("next")?.let { ScheduleSlot.fromJson(it) },
                nextDayOffset = if (obj.isNull("nextDayOffset")) null else obj.optInt("nextDayOffset"),
                nextDayLabel = if (obj.isNull("nextDayLabel")) null else obj.optString("nextDayLabel"),
            )
        } ?: NowNextResult()

        _state.update { it.copy(conflictReport = conflicts, nowNext = nowNext) }
    }

    fun refreshNowNext() {
        recomputeDerived(_state.value.slots)
        refreshWidgetAndAlarms()
    }

    private fun attachCloud(uid: String) {
        runCatching {
            cloud.attachListeners(
                uid = uid,
                localSettings = { _state.value.settings },
                onSettings = { s ->
                    store.saveSettings(s)
                    _state.update { it.copy(settings = s) }
                    refreshWidgetAndAlarms()
                },
                onSlots = { remote ->
                    store.saveSlots(remote)
                    _state.update { it.copy(slots = remote, showingSamples = false) }
                    recomputeDerived(remote)
                    refreshWidgetAndAlarms()
                },
                onSites = { sites ->
                    _state.update { st ->
                        val nextSite = if (st.site.slug.isEmpty() && sites.isNotEmpty()) sites.first() else st.site
                        store.saveSite(nextSite)
                        st.copy(mySites = sites, site = nextSite)
                    }
                },
                onError = { err -> toast(err, true) },
            )
        }.onFailure {
            toast("Cloud sync unavailable: ${it.localizedMessage}", true)
        }
    }

    fun signInWithIdToken(idToken: String) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            runCatching { cloud.signInWithGoogleIdToken(idToken) }
                .onSuccess { user ->
                    _state.update { it.copy(user = user, busy = false) }
                    attachCloud(user.uid)
                    toast("Signed in as ${user.displayName ?: user.email}.")
                }
                .onFailure {
                    _state.update { st -> st.copy(busy = false) }
                    toast("Google Sign-In failed: ${it.localizedMessage}", true)
                }
        }
    }

    fun reportAuthError(msg: String) {
        toast(msg, true)
    }

    fun signOut() {
        runCatching { cloud.signOut() }
        _state.update { it.copy(user = null, mySites = emptyList()) }
        toast("Signed out. Your offline schedule stays on this device.")
    }

    fun saveSlot(draft: ScheduleSlot) {
        val cleanUrl = sanitizeHttpUrl(draft.meetingUrl)
        if (draft.meetingUrl.isNotBlank() && cleanUrl.isEmpty()) {
            toast("Class link must be a valid https:// or http:// URL.", true)
            return
        }
        if (draft.startMin >= draft.endMin) {
            toast("End time must be after start time.", true)
            return
        }
        if (draft.startDate.isNotEmpty() && draft.endDate.isNotEmpty() && draft.startDate > draft.endDate) {
            toast("End date must be on or after start date.", true)
            return
        }

        val currentList = if (_state.value.showingSamples) emptyList() else _state.value.slots
        val isNew = draft.id.isBlank() || draft.id.startsWith("sample-")
        val nowIso = nowIsoUtc()
        val finalSlot = draft.copy(
            id = if (isNew) UUID.randomUUID().toString() else draft.id,
            ownerId = _state.value.user?.uid ?: "",
            courseCode = draft.courseCode.trim().uppercase().take(40),
            title = draft.title.trim().take(140),
            group = draft.group.trim().take(60),
            venue = draft.venue.trim().take(120),
            lecturer = draft.lecturer.trim().take(140),
            color = sanitizeHex(draft.color),
            notes = draft.notes.trim().take(1000),
            meetingUrl = cleanUrl,
            createdAt = if (isNew) nowIso else draft.createdAt.ifEmpty { nowIso },
            updatedAt = nowIso,
        )

        val nextList = if (isNew) {
            currentList + finalSlot
        } else {
            currentList.map { if (it.id == finalSlot.id) finalSlot else it }
        }
        store.saveSlots(nextList)
        _state.update { it.copy(slots = nextList, showingSamples = false) }
        recomputeDerived(nextList)
        refreshWidgetAndAlarms()

        val uid = _state.value.user?.uid
        if (uid != null) {
            viewModelScope.launch {
                runCatching { cloud.upsertSlot(uid, finalSlot) }
                    .onFailure { toast("Saved locally (cloud sync pending): ${it.localizedMessage}", true) }
            }
        }
        toast(if (isNew) "Class added." else "Class updated.")
    }

    fun deleteSlot(slotId: String) {
        if (slotId.startsWith("sample-")) {
            val next = _state.value.slots.filterNot { it.id == slotId }
            _state.update { it.copy(slots = next) }
            recomputeDerived(next)
            return
        }
        val next = _state.value.slots.filterNot { it.id == slotId }
        store.saveSlots(next)
        _state.update { it.copy(slots = next) }
        recomputeDerived(next)
        refreshWidgetAndAlarms()

        if (_state.value.user != null) {
            viewModelScope.launch {
                runCatching { cloud.deleteSlot(slotId) }
                    .onFailure { toast("Deleted locally (cloud sync error): ${it.localizedMessage}", true) }
            }
        }
        toast("Class deleted.")
    }

    fun updateSettings(updated: UserSettings) {
        val clean = updated.copy(
            savedMatricNo = if (updated.saveMatric) updated.savedMatricNo else "",
            updatedAt = nowIsoUtc(),
        )
        store.saveSettings(clean)
        _state.update { it.copy(settings = clean) }
        refreshWidgetAndAlarms()

        val uid = _state.value.user?.uid
        if (uid != null) {
            viewModelScope.launch {
                runCatching { cloud.saveSettings(uid, clean) }
                    .onFailure { toast("Saved locally (cloud error): ${it.localizedMessage}", true) }
            }
        }
    }

    // ---------- UiTM via Embedded Rust JNI ----------
    fun loadUitmMetadata() {
        uitmLoaded = true
        viewModelScope.launch {
            _state.update { it.copy(icressStatus = "checking") }
            PetandaNative.uitmHealth()
                .onSuccess { obj ->
                    _state.update { it.copy(icressStatus = if (obj.optBoolean("up")) "up" else "down") }
                }
                .onFailure {
                    _state.update { it.copy(icressStatus = "down") }
                }
        }
        viewModelScope.launch {
            PetandaNative.uitmCampuses().onSuccess { obj ->
                val arr = obj.optJSONArray("items") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val c = arr.getJSONObject(i)
                        add(Campus(c.optString("code"), c.optString("fullname"), c.optBoolean("needs_faculty")))
                    }
                }
                _state.update {
                    it.copy(
                        campuses = list,
                        icressNotice = if (obj.optBoolean("fallback") && !obj.isNull("notice")) obj.optString("notice") else null,
                    )
                }
            }
            PetandaNative.uitmFaculties().onSuccess { obj ->
                val arr = obj.optJSONArray("items") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val f = arr.getJSONObject(i)
                        add(Faculty(f.optString("code"), f.optString("fullname")))
                    }
                }
                _state.update { it.copy(faculties = list) }
            }
        }
    }

    fun fetchMatric(matricNo: String) {
        val cleaned = matricNo.trim()
        if (!Regex("^[0-9]{6,16}$").matches(cleaned)) {
            toast("Enter a valid 6–16 digit UiTM matric number.", true)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, pendingMatric = emptyList()) }
            PetandaNative.uitmMatric(cleaned)
                .onSuccess { arr ->
                    val list = buildList {
                        for (i in 0 until arr.length()) {
                            add(NormalizedSlotItem.fromJson(arr.getJSONObject(i)))
                        }
                    }
                    _state.update { it.copy(busy = false, pendingMatric = list) }
                    toast("Found ${list.size} sessions from UiTM MyStudent.")
                }
                .onFailure {
                    _state.update { st -> st.copy(busy = false) }
                    toast(it.localizedMessage ?: "Could not fetch matric timetable.", true)
                }
        }
    }

    fun mergePendingMatric(saveMatric: Boolean, matricNo: String) {
        val items = _state.value.pendingMatric
        if (items.isEmpty()) return
        applyRustMerge(items, "uitm_matric", "MyStudent")
        updateSettings(
            _state.value.settings.copy(
                saveMatric = saveMatric,
                savedMatricNo = if (saveMatric) matricNo.trim() else "",
                lastUitmSyncAt = nowIsoUtc(),
            )
        )
        _state.update { it.copy(pendingMatric = emptyList(), activeTab = 0) }
    }

    fun loadSubjects(campus: String, faculty: String) {
        if (campus.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, subjects = emptyList(), groups = emptyList()) }
            PetandaNative.uitmSubjects(campus, faculty)
                .onSuccess { arr ->
                    val list = buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            add(SubjectItem(o.optString("subject"), o.optString("path")))
                        }
                    }
                    _state.update { it.copy(busy = false, subjects = list) }
                    updateSettings(_state.value.settings.copy(lastCampusCode = campus, lastFacultyCode = faculty))
                }
                .onFailure {
                    _state.update { st -> st.copy(busy = false) }
                    toast(it.localizedMessage ?: "Could not load subjects.", true)
                }
        }
    }

    fun loadGroups(subject: SubjectItem) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, selectedSubject = subject.subject, groups = emptyList()) }
            PetandaNative.uitmGroups(subject.path, subject.subject)
                .onSuccess { arr ->
                    val list = buildList {
                        for (i in 0 until arr.length()) {
                            val g = arr.getJSONObject(i)
                            val sessionsArr = g.optJSONArray("sessions") ?: JSONArray()
                            val sessions = buildList {
                                for (j in 0 until sessionsArr.length()) {
                                    add(NormalizedSlotItem.fromJson(sessionsArr.getJSONObject(j)))
                                }
                            }
                            add(GroupBundle(g.optString("group"), sessions))
                        }
                    }
                    _state.update { it.copy(busy = false, groups = list) }
                }
                .onFailure {
                    _state.update { st -> st.copy(busy = false) }
                    toast(it.localizedMessage ?: "Could not load groups.", true)
                }
        }
    }

    fun addIcressGroup(subject: String, bundle: GroupBundle) {
        applyRustMerge(bundle.sessions, "uitm_icress", "$subject (${bundle.group})")
        updateSettings(_state.value.settings.copy(lastUitmSyncAt = nowIsoUtc()))
        _state.update { it.copy(activeTab = 0) }
    }

    fun handleIncomingSiteSlug(slug: String) {
        val clean = sanitizeSlug(slug)
        if (!isValidSlug(clean)) return
        _state.update { it.copy(activeTab = 1, pendingSiteSlug = clean) }
        previewClassmateSite(clean)
    }

    fun previewClassmateSite(rawInput: String) {
        val extracted = Regex("/site/([a-zA-Z0-9-]+)").find(rawInput)?.groupValues?.get(1) ?: rawInput
        val slug = sanitizeSlug(extracted)
        if (!isValidSlug(slug)) {
            toast("Enter a valid site slug (e.g. cs240-3a).", true)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, pendingSiteMeta = null, pendingSiteSlots = emptyList()) }
            runCatching { cloud.fetchPublicSite(slug) }
                .onSuccess { (meta, slots) ->
                    _state.update {
                        it.copy(
                            busy = false,
                            pendingSiteSlug = slug,
                            pendingSiteMeta = meta,
                            pendingSiteSlots = slots,
                        )
                    }
                }
                .onFailure {
                    _state.update { st -> st.copy(busy = false) }
                    toast(it.localizedMessage ?: "Site not found or private.", true)
                }
        }
    }

    fun importPendingSite() {
        val slug = _state.value.pendingSiteSlug
        val slots = _state.value.pendingSiteSlots
        if (slots.isEmpty()) return
        val normalized = slots.map { s ->
            val raw = JSONObject().apply {
                put("course_code", s.courseCode)
                put("title", s.title)
                put("group", s.group)
                put("session_type", s.sessionType)
                put("day", s.day)
                put("start_min", s.startMin)
                put("end_min", s.endMin)
                put("venue", s.venue)
                put("lecturer", s.lecturer)
                put("external_key", "site|$slug|${s.id}")
                put("source", "imported_site")
                put("source_ref", "/site/$slug")
            }
            NormalizedSlotItem.fromJson(raw)
        }
        applyRustMerge(normalized, "imported_site", "/site/$slug")
        _state.update { it.copy(pendingSiteMeta = null, pendingSiteSlots = emptyList(), activeTab = 0) }
    }

    private fun applyRustMerge(
        incoming: List<NormalizedSlotItem>,
        sourceKey: String,
        sourceRef: String,
    ) {
        val existing = if (_state.value.showingSamples) emptyList() else _state.value.slots
        val incArr = JSONArray().apply { incoming.forEach { put(it.rawJson) } }
        val planObj = PetandaNative.mergeUitmSync(
            existingJson = ScheduleSlot.listToJson(existing),
            incomingJson = incArr.toString(),
            sourceKey = sourceKey,
            sourceRef = sourceRef,
        ).getOrElse {
            toast("Merge error: ${it.localizedMessage}", true)
            return
        }

        val nowIso = nowIsoUtc()
        val uid = _state.value.user?.uid ?: ""
        val toCreateArr = planObj.optJSONArray("toCreate") ?: JSONArray()
        val toCreate = buildList {
            for (i in 0 until toCreateArr.length()) {
                val s = ScheduleSlot.fromJson(toCreateArr.getJSONObject(i))
                add(s.copy(id = UUID.randomUUID().toString(), ownerId = uid, createdAt = nowIso, updatedAt = nowIso))
            }
        }
        val toUpdateArr = planObj.optJSONArray("toUpdate") ?: JSONArray()
        val updateMap = mutableMapOf<String, ScheduleSlot>()
        for (i in 0 until toUpdateArr.length()) {
            val p = toUpdateArr.getJSONObject(i)
            val id = p.getString("id")
            val ex = existing.find { it.id == id } ?: continue
            updateMap[id] = ex.copy(
                courseCode = p.optString("courseCode", ex.courseCode),
                title = p.optString("title", ex.title),
                group = p.optString("group", ex.group),
                sessionType = p.optString("sessionType", ex.sessionType),
                day = p.optInt("day", ex.day),
                startMin = p.optInt("startMin", ex.startMin),
                endMin = p.optInt("endMin", ex.endMin),
                venue = p.optString("venue", ex.venue),
                lecturer = p.optString("lecturer", ex.lecturer),
                sourceRef = p.optString("sourceRef", ex.sourceRef),
                updatedAt = nowIso,
            )
        }
        val toDeleteArr = planObj.optJSONArray("toDeleteIds") ?: JSONArray()
        val toDeleteIds = buildList {
            for (i in 0 until toDeleteArr.length()) add(toDeleteArr.getString(i))
        }
        val preserved = planObj.optInt("preservedCount", 0)

        val next = existing
            .filterNot { it.id in toDeleteIds }
            .map { updateMap[it.id] ?: it } + toCreate

        store.saveSlots(next)
        _state.update { it.copy(slots = next, showingSamples = false) }
        recomputeDerived(next)
        refreshWidgetAndAlarms()

        if (uid.isNotEmpty()) {
            viewModelScope.launch {
                runCatching { cloud.applyMergeBatch(uid, toCreate, updateMap.values.toList(), toDeleteIds) }
                    .onFailure { toast("Merged locally (cloud sync error): ${it.localizedMessage}", true) }
            }
        }
        toast("Synced (+${toCreate.size} new, ${updateMap.size} updated, $preserved locked preserved).")
    }

    // ---------- Website Builder (/site/{slug}) ----------
    fun updateSiteDraft(site: PublishedSite) {
        store.saveSite(site)
        _state.update { it.copy(site = site) }
    }

    fun getEligiblePublicSlots(site: PublishedSite = _state.value.site): List<ScheduleSlot> {
        return _state.value.slots.filter { s ->
            !s.isPrivate && (site.publishMode != "custom_only" || s.source == "custom")
        }
    }

    fun publishSite() {
        val uid = _state.value.user?.uid
        if (uid == null) {
            toast("Sign in with Google on the Settings tab to publish /site/{slug} live.", true)
            return
        }
        val slug = sanitizeSlug(_state.value.site.slug)
        if (!isValidSlug(slug)) {
            toast("Slug must be 3–48 lowercase letters, numbers, or hyphens.", true)
            return
        }
        val existingMeta = _state.value.mySites.find { it.slug == slug }
        val finalSite = _state.value.site.copy(
            ownerId = uid,
            slug = slug,
            siteTitle = _state.value.site.siteTitle.trim().ifEmpty { "Petanda Timetable" },
            createdAt = existingMeta?.createdAt ?: _state.value.site.createdAt,
        )
        val publicSlots = getEligiblePublicSlots(finalSite)
        viewModelScope.launch {
            _state.update { it.copy(busy = true, site = finalSite) }
            runCatching { cloud.publishSite(uid, finalSite, publicSlots) }
                .onSuccess {
                    store.saveSite(finalSite)
                    _state.update { it.copy(busy = false) }
                    toast("Published! Live at /site/$slug (${publicSlots.size} sessions).")
                }
                .onFailure {
                    _state.update { st -> st.copy(busy = false) }
                    val msg = it.localizedMessage ?: "Publish failed"
                    toast(
                        if (msg.contains("PERMISSION_DENIED", true)) "Slug /site/$slug may already be taken."
                        else msg,
                        true,
                    )
                }
        }
    }

    // ---------- Rust Exports + Android Share Sheet ----------
    fun shareStandaloneHtml() {
        viewModelScope.launch {
            val site = _state.value.site
            val slotsArr = JSONArray().apply {
                getEligiblePublicSlots(site).forEach { put(it.toExportJson()) }
            }
            val req = JSONObject().apply {
                put("site_title", site.siteTitle.ifEmpty { "Petanda Timetable" })
                put("subtitle", site.subtitle)
                put("author_label", site.authorLabel)
                put("accent_color", sanitizeHex(site.accentColor))
                put("theme_mode", site.themeMode)
                put("week_preset", site.weekPreset)
                put("slots", slotsArr)
            }
            PetandaNative.exportHtml(req.toString())
                .onSuccess { html ->
                    shareCacheFile(
                        fileName = "${sanitizeSlug(site.slug).ifEmpty { "petanda" }}-timetable.html",
                        mime = "text/html",
                        content = html,
                    )
                }
                .onFailure { toast("Could not generate HTML: ${it.localizedMessage}", true) }
        }
    }

    fun shareIcs() {
        viewModelScope.launch {
            val slotsArr = JSONArray().apply {
                _state.value.slots.forEach { put(it.toExportJson()) }
            }
            val req = JSONObject().apply {
                put("calendar_name", _state.value.site.siteTitle.ifEmpty { "Petanda Timetable" })
                put("slots", slotsArr)
            }
            PetandaNative.exportIcs(req.toString())
                .onSuccess { ics ->
                    shareCacheFile("petanda-timetable.ics", "text/calendar", ics)
                }
                .onFailure { toast("Could not generate .ics: ${it.localizedMessage}", true) }
        }
    }

    private fun shareCacheFile(fileName: String, mime: String, content: String) {
        val ctx = getApplication<Application>()
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeText(content)
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share $fileName").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(chooser)
    }

    override fun onCleared() {
        cloud.detachListeners()
        super.onCleared()
    }
}
