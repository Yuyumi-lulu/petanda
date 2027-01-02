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
import com.petanda.app.data.GeneratedOption
import com.petanda.app.data.GeneratorCourseInput
import com.petanda.app.data.GroupBundle
import com.petanda.app.data.LocalStore
import com.petanda.app.data.NormalizedSlotItem
import com.petanda.app.data.NowNextResult
import com.petanda.app.data.PetandaServerApi
import com.petanda.app.data.ScheduleSlot
import com.petanda.app.data.ServerHealth
import com.petanda.app.data.SubjectItem
import com.petanda.app.data.UserSettings
import com.petanda.app.data.WallpaperOptions
import com.petanda.app.data.WallpaperRenderer
import com.petanda.app.data.getMalaysiaNow
import com.petanda.app.data.nowIsoUtc
import com.petanda.app.data.sampleSlots
import com.petanda.app.data.sanitizeHex
import com.petanda.app.data.sanitizeHttpUrl
import com.petanda.app.notifications.ReminderScheduler
import com.petanda.app.rust.PetandaNative
import com.petanda.app.widget.PetandaWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

private val COURSE_COLORS = listOf(
    "#3b5bff", "#0d9488", "#7c3aed", "#d97706",
    "#e11d48", "#0ea5e9", "#16a34a", "#db2777",
)

data class UiState(
    val user: FirebaseUser? = null,
    val slots: List<ScheduleSlot> = emptyList(),
    val showingSamples: Boolean = true,
    val settings: UserSettings = UserSettings(),
    val conflictReport: ConflictReport = ConflictReport(),
    val nowNext: NowNextResult = NowNextResult(),
    val activeTab: Int = 0, // 0=Schedule, 1=Generator, 2=Studio, 3=Settings
    val message: String? = null,
    val isError: Boolean = false,
    // Connection & UiTM state
    val serverHealth: ServerHealth? = null,
    val serverHealthChecking: Boolean = false,
    val icressStatus: String = "checking", // checking, up, down
    val campuses: List<Campus> = emptyList(),
    val faculties: List<Faculty> = emptyList(),
    val icressNotice: String? = null,
    val subjects: List<SubjectItem> = emptyList(),
    val groups: List<GroupBundle> = emptyList(),
    val selectedSubject: String = "",
    val pendingMatric: List<NormalizedSlotItem> = emptyList(),
    val lastFetchChannel: String? = null,
    // Timetable Generator pool
    val poolCourses: List<GeneratorCourseInput> = emptyList(),
    val generatorStrategy: String = "balanced",
    val includeExistingInSolver: Boolean = true,
    val generatedOptions: List<GeneratedOption> = emptyList(),
    val selectedOptionIndex: Int = 0,
    val generatorNotice: String? = null,
    // Wallpaper Studio
    val wallpaperOptions: WallpaperOptions = WallpaperOptions(),
    val busy: Boolean = false,
)

class PetandaViewModel(app: Application) : AndroidViewModel(app) {
    private val store = LocalStore(app)
    private val cloud = CloudSyncRepository()
    private val serverApi = PetandaServerApi()

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var uitmLoaded = false

    init {
        val localSlots = store.loadSlots()
        val localSettings = store.loadSettings()
        val localPool = store.loadGeneratorPool()
        val localWallpaper = store.loadWallpaperOptions().let {
            if (it.weekPreset != localSettings.weekPreset && it.title == "My Timetable") {
                it.copy(weekPreset = localSettings.weekPreset)
            } else it
        }
        val initialSlots = if (localSlots.isEmpty()) sampleSlots() else localSlots
        _state.update {
            it.copy(
                slots = initialSlots,
                showingSamples = localSlots.isEmpty(),
                settings = localSettings,
                poolCourses = localPool,
                wallpaperOptions = localWallpaper,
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
            checkServerHealth(silent = true)
        }
        if (index == 3 && _state.value.serverHealth == null) {
            checkServerHealth(silent = true)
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
                onSites = { _ -> },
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
        _state.update { it.copy(user = null) }
        toast("Signed out. Your offline schedule stays on this device.")
    }

    // ---------- Slot CRUD ----------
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
            courseCode = draft.courseCode.trim().uppercase(Locale.ROOT).take(40),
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
                    .onFailure { toast("Saved locally (sync pending): ${it.localizedMessage}", true) }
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
                    .onFailure { toast("Deleted locally (sync error): ${it.localizedMessage}", true) }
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
                    .onFailure { toast("Saved locally (sync error): ${it.localizedMessage}", true) }
            }
        }
    }

    // ---------- Dual-path helpers (Auto / Server / Device) ----------
    private suspend fun <T> dualCall(
        preferServer: Boolean,
        serverCall: suspend () -> Result<T>,
        deviceCall: suspend () -> Result<T>,
    ): Pair<Result<T>, String> {
        val mode = _state.value.settings.connectionMode
        return when (mode) {
            "server" -> serverCall() to "server"
            "device" -> deviceCall() to "device"
            else -> {
                if (preferServer) {
                    val first = serverCall()
                    if (first.isSuccess) first to "server"
                    else {
                        val second = deviceCall()
                        if (second.isSuccess) second to "device" else first to "server"
                    }
                } else {
                    val first = deviceCall()
                    if (first.isSuccess) first to "device"
                    else {
                        val second = serverCall()
                        if (second.isSuccess) second to "server" else first to "device"
                    }
                }
            }
        }
    }

    fun checkServerHealth(silent: Boolean = false) {
        viewModelScope.launch {
            _state.update { it.copy(serverHealthChecking = true) }
            val h = serverApi.health()
            _state.update { it.copy(serverHealth = h, serverHealthChecking = false) }
            if (!silent) {
                if (h.ok) toast("Server online (v${h.version} · ${h.latencyMs}ms).")
                else toast("Server unreachable: ${h.error ?: "offline"}. On-device mode still works.", true)
            }
        }
    }

    fun loadUitmMetadata() {
        uitmLoaded = true
        viewModelScope.launch {
            _state.update { it.copy(icressStatus = "checking") }
            val (res, _) = dualCall(
                preferServer = false,
                serverCall = { serverApi.uitmHealth() },
                deviceCall = { PetandaNative.uitmHealth() },
            )
            res.onSuccess { obj ->
                _state.update { it.copy(icressStatus = if (obj.optBoolean("up")) "up" else "down") }
            }.onFailure {
                _state.update { it.copy(icressStatus = "down") }
            }
        }
        viewModelScope.launch {
            val (campRes, _) = dualCall(
                preferServer = false,
                serverCall = { serverApi.uitmCampuses() },
                deviceCall = { PetandaNative.uitmCampuses() },
            )
            campRes.onSuccess { obj ->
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
            val (facRes, _) = dualCall(
                preferServer = false,
                serverCall = { serverApi.uitmFaculties() },
                deviceCall = { PetandaNative.uitmFaculties() },
            )
            facRes.onSuccess { obj ->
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

    // ---------- Matric Auto-Fetch ----------
    fun fetchMatric(matricNo: String) {
        val cleaned = matricNo.trim()
        if (!Regex("^[0-9]{6,16}$").matches(cleaned)) {
            toast("Enter a valid 6–16 digit UiTM matric number.", true)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, pendingMatric = emptyList()) }
            val (res, channel) = dualCall(
                preferServer = true,
                serverCall = { serverApi.uitmMatric(cleaned) },
                deviceCall = { PetandaNative.uitmMatric(cleaned) },
            )
            res.onSuccess { arr ->
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        add(NormalizedSlotItem.fromJson(arr.getJSONObject(i)))
                    }
                }
                _state.update { it.copy(busy = false, pendingMatric = list, lastFetchChannel = channel) }
                toast("Found ${list.size} sessions from MyStudent.")
            }.onFailure {
                _state.update { st -> st.copy(busy = false) }
                toast(it.localizedMessage ?: "Could not fetch matric timetable.", true)
            }
        }
    }

    fun mergePendingMatric(saveMatric: Boolean, matricNo: String) {
        val items = _state.value.pendingMatric
        if (items.isEmpty()) return
        applyMerge(items, "uitm_matric", "MyStudent")
        updateSettings(
            _state.value.settings.copy(
                saveMatric = saveMatric,
                savedMatricNo = if (saveMatric) matricNo.trim() else "",
                lastUitmSyncAt = nowIsoUtc(),
            )
        )
        _state.update { it.copy(pendingMatric = emptyList(), activeTab = 0) }
    }

    // ---------- iCRESS Browser & Generator Pool ----------
    fun loadSubjects(campus: String, faculty: String, courseQuery: String = "") {
        if (campus.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, subjects = emptyList(), groups = emptyList()) }
            val (res, channel) = dualCall(
                preferServer = false,
                serverCall = { serverApi.uitmSubjects(campus, faculty, courseQuery.trim()) },
                deviceCall = { PetandaNative.uitmSubjects(campus, faculty, courseQuery.trim()) },
            )
            res.onSuccess { arr ->
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(SubjectItem(o.optString("subject"), o.optString("path")))
                    }
                }
                _state.update { it.copy(busy = false, subjects = list, lastFetchChannel = channel) }
                updateSettings(_state.value.settings.copy(lastCampusCode = campus, lastFacultyCode = faculty))
                if (list.isEmpty()) toast("No subjects returned for that selection. Try entering a course code.")
            }.onFailure {
                _state.update { st -> st.copy(busy = false) }
                toast(it.localizedMessage ?: "Could not load subjects.", true)
            }
        }
    }

    fun loadGroups(subject: SubjectItem) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, selectedSubject = subject.subject, groups = emptyList()) }
            val (res, channel) = dualCall(
                preferServer = false,
                serverCall = { serverApi.uitmGroups(subject.path, subject.subject) },
                deviceCall = { PetandaNative.uitmGroups(subject.path, subject.subject) },
            )
            res.onSuccess { arr ->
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
                _state.update { it.copy(busy = false, groups = list, lastFetchChannel = channel) }
            }.onFailure {
                _state.update { st -> st.copy(busy = false) }
                toast(it.localizedMessage ?: "Could not load groups.", true)
            }
        }
    }

    fun addIcressGroupDirectly(subject: String, bundle: GroupBundle) {
        applyMerge(bundle.sessions, "uitm_icress", "$subject (${bundle.group})")
        updateSettings(_state.value.settings.copy(lastUitmSyncAt = nowIsoUtc()))
        _state.update { it.copy(activeTab = 0) }
    }

    fun addLoadedSubjectToPool() {
        val code = _state.value.selectedSubject.trim().uppercase(Locale.ROOT)
        val groups = _state.value.groups
        if (code.isBlank() || groups.isEmpty()) return
        val title = groups.firstOrNull()?.sessions?.firstOrNull()?.title ?: ""
        val entry = GeneratorCourseInput(courseCode = code, title = title, groups = groups)
        val next = _state.value.poolCourses.filterNot { it.courseCode.equals(code, true) } + entry
        store.saveGeneratorPool(next)
        _state.update { it.copy(poolCourses = next, generatedOptions = emptyList(), selectedOptionIndex = 0) }
        toast("Added $code (${groups.size} groups) to generator pool.")
    }

    fun addCustomCourseToPool(
        courseCode: String,
        title: String,
        groupLabel: String,
        day: Int,
        startMin: Int,
        endMin: Int,
        venue: String,
        lecturer: String,
        sessionType: String,
    ) {
        val code = courseCode.trim().uppercase(Locale.ROOT)
        if (code.isBlank()) {
            toast("Enter a course code first.", true)
            return
        }
        if (startMin >= endMin) {
            toast("End time must be after start time.", true)
            return
        }
        val groupName = groupLabel.trim().ifEmpty { "Option ${(_state.value.poolCourses.find { it.courseCode.equals(code, true) }?.groups?.size ?: 0) + 1}" }
        val raw = JSONObject().apply {
            put("course_code", code)
            put("title", title.trim().ifEmpty { code })
            put("group", groupName)
            put("session_type", sessionType)
            put("day", day.coerceIn(0, 6))
            put("start_min", startMin)
            put("end_min", endMin)
            put("venue", venue.trim())
            put("lecturer", lecturer.trim())
            put("external_key", "gen|$code|$groupName|$day|$startMin")
            put("source", "custom")
            put("source_ref", "Generator")
        }
        val newGroup = GroupBundle(groupName, listOf(NormalizedSlotItem.fromJson(raw)))
        val existingCourse = _state.value.poolCourses.find { it.courseCode.equals(code, true) }
        val updatedCourse = if (existingCourse != null) {
            val filteredGroups = existingCourse.groups.filterNot { it.group.equals(groupName, true) }
            existingCourse.copy(
                title = title.trim().ifEmpty { existingCourse.title },
                groups = filteredGroups + newGroup,
            )
        } else {
            GeneratorCourseInput(courseCode = code, title = title.trim().ifEmpty { code }, groups = listOf(newGroup))
        }
        val next = _state.value.poolCourses.filterNot { it.courseCode.equals(code, true) } + updatedCourse
        store.saveGeneratorPool(next)
        _state.update { it.copy(poolCourses = next, generatedOptions = emptyList(), selectedOptionIndex = 0) }
        toast("Added $code ($groupName) to generator pool.")
    }

    fun removeCourseFromPool(courseCode: String) {
        val next = _state.value.poolCourses.filterNot { it.courseCode.equals(courseCode, true) }
        store.saveGeneratorPool(next)
        _state.update { it.copy(poolCourses = next, generatedOptions = emptyList(), selectedOptionIndex = 0) }
    }

    fun clearGeneratorPool() {
        store.saveGeneratorPool(emptyList())
        _state.update { it.copy(poolCourses = emptyList(), generatedOptions = emptyList(), selectedOptionIndex = 0, generatorNotice = null) }
    }

    fun loadSampleGeneratorPool() {
        fun slot(code: String, title: String, grp: String, day: Int, s: Int, e: Int, venue: String, type: String = "lecture"): NormalizedSlotItem {
            val raw = JSONObject().apply {
                put("course_code", code)
                put("title", title)
                put("group", grp)
                put("session_type", type)
                put("day", day)
                put("start_min", s)
                put("end_min", e)
                put("venue", venue)
                put("lecturer", "")
                put("external_key", "sample-gen|$code|$grp|$day|$s")
                put("source", "uitm_icress")
                put("source_ref", "Generator Sample")
            }
            return NormalizedSlotItem.fromJson(raw)
        }
        val samplePool = listOf(
            GeneratorCourseInput(
                courseCode = "ISP560",
                title = "Machine Learning",
                groups = listOf(
                    GroupBundle("CS2594A", listOf(slot("ISP560", "Machine Learning", "CS2594A", 1, 480, 600, "MK3"))),
                    GroupBundle("CS2594B", listOf(slot("ISP560", "Machine Learning", "CS2594B", 2, 600, 720, "BK28"))),
                    GroupBundle("CS2594C", listOf(slot("ISP560", "Machine Learning", "CS2594C", 3, 840, 960, "DK2"))),
                ),
            ),
            GeneratorCourseInput(
                courseCode = "ISP568",
                title = "Intelligent Systems",
                groups = listOf(
                    GroupBundle("CS2594A", listOf(slot("ISP568", "Intelligent Systems", "CS2594A", 1, 600, 720, "BK12"))),
                    GroupBundle("CS2594B", listOf(slot("ISP568", "Intelligent Systems", "CS2594B", 2, 600, 720, "BK14"))),
                    GroupBundle("CS2594C", listOf(slot("ISP568", "Intelligent Systems", "CS2594C", 3, 600, 720, "BK16"))),
                ),
            ),
            GeneratorCourseInput(
                courseCode = "LCC500",
                title = "English for Academic",
                groups = listOf(
                    GroupBundle("E01", listOf(slot("LCC500", "English for Academic", "E01", 1, 840, 960, "BK28", "tutorial"))),
                    GroupBundle("E02", listOf(slot("LCC500", "English for Academic", "E02", 2, 840, 960, "BK11", "tutorial"))),
                    GroupBundle("E03", listOf(slot("LCC500", "English for Academic", "E03", 4, 540, 660, "BK20", "tutorial"))),
                ),
            ),
        )
        store.saveGeneratorPool(samplePool)
        _state.update { it.copy(poolCourses = samplePool, generatedOptions = emptyList(), selectedOptionIndex = 0, generatorNotice = null) }
        toast("Loaded 3 sample courses. Tap Generate!")
    }

    fun setGeneratorStrategy(strategy: String) {
        _state.update { it.copy(generatorStrategy = strategy) }
    }

    fun setIncludeExistingInSolver(include: Boolean) {
        _state.update { it.copy(includeExistingInSolver = include) }
    }

    fun selectGeneratedOption(index: Int) {
        val count = _state.value.generatedOptions.size
        if (count == 0) return
        _state.update { it.copy(selectedOptionIndex = index.coerceIn(0, count - 1)) }
    }

    fun generateTimetables() {
        val pool = _state.value.poolCourses
        if (pool.isEmpty()) {
            toast("Add at least one course to the pool first.", true)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, generatedOptions = emptyList(), selectedOptionIndex = 0, generatorNotice = null) }
            val existingForSolver = if (_state.value.includeExistingInSolver && !_state.value.showingSamples) {
                val poolCodes = pool.map { it.courseCode.uppercase(Locale.ROOT) }.toSet()
                _state.value.slots.filter { it.userLocked || it.courseCode.uppercase(Locale.ROOT) !in poolCodes }
            } else emptyList()

            val reqJson = JSONObject().apply {
                put("courses", JSONArray().apply { pool.forEach { put(it.toJson()) } })
                put("existingSlots", JSONArray(ScheduleSlot.listToJson(existingForSolver)))
                put("strategy", _state.value.generatorStrategy)
                put("maxResults", 20)
            }.toString()

            val (res, _) = dualCall(
                preferServer = false,
                serverCall = { serverApi.generateTimetables(reqJson) },
                deviceCall = { PetandaNative.generateTimetables(reqJson) },
            )
            res.onSuccess { arr ->
                val list = buildList {
                    for (i in 0 until arr.length()) add(GeneratedOption.fromJson(arr.getJSONObject(i)))
                }
                _state.update {
                    it.copy(
                        busy = false,
                        generatedOptions = list,
                        selectedOptionIndex = 0,
                        generatorNotice = if (list.isEmpty()) {
                            "No clash-free combinations found. Try adding more group options or unchecking existing classes."
                        } else null,
                    )
                }
                if (list.isNotEmpty()) toast("Generated ${list.size} clash-free option${if (list.size == 1) "" else "s"}!")
            }.onFailure {
                _state.update { st -> st.copy(busy = false) }
                toast(it.localizedMessage ?: "Failed to generate timetables.", true)
            }
        }
    }

    fun applyGeneratedOption(option: GeneratedOption) {
        val nowIso = nowIsoUtc()
        val uid = _state.value.user?.uid ?: ""
        val existingById = if (_state.value.showingSamples) {
            emptyMap()
        } else {
            _state.value.slots.associateBy { it.id }
        }

        val keptExisting = mutableListOf<ScheduleSlot>()
        val newlyGeneratedRaw = mutableListOf<ScheduleSlot>()
        for (s in option.slots) {
            val orig = existingById[s.id]
            if (orig != null) {
                keptExisting.add(orig)
            } else {
                newlyGeneratedRaw.add(s)
            }
        }

        val colorMap = mutableMapOf<String, String>()
        newlyGeneratedRaw.map { it.courseCode.uppercase(Locale.ROOT) }.distinct().forEachIndexed { idx, code ->
            colorMap[code] = COURSE_COLORS[idx % COURSE_COLORS.size]
        }

        val newlyGenerated = newlyGeneratedRaw.map { s ->
            s.copy(
                id = UUID.randomUUID().toString(),
                ownerId = uid,
                source = if (s.source.isBlank()) "custom" else s.source,
                sourceRef = if (s.sourceRef.isBlank()) "Generator" else s.sourceRef,
                color = colorMap[s.courseCode.uppercase(Locale.ROOT)] ?: s.color,
                createdAt = nowIso,
                updatedAt = nowIso,
            )
        }

        val keptIds = keptExisting.map { it.id }.toSet()
        val deletedIds = if (!_state.value.showingSamples) {
            _state.value.slots.filterNot { it.id in keptIds }.map { it.id }
        } else emptyList()

        val next = keptExisting + newlyGenerated
        store.saveSlots(next)
        _state.update { it.copy(slots = next, showingSamples = false, activeTab = 0) }
        recomputeDerived(next)
        refreshWidgetAndAlarms()

        if (uid.isNotEmpty()) {
            viewModelScope.launch {
                runCatching { cloud.applyMergeBatch(uid, newlyGenerated, emptyList(), deletedIds) }
                    .onFailure { toast("Applied locally (sync error): ${it.localizedMessage}", true) }
            }
        }
        toast("Applied Option ${option.rank} (${newlyGenerated.size} generated, ${keptExisting.size} kept).")
    }

    private fun applyMerge(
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
                val idx = (existing.size + i) % COURSE_COLORS.size
                add(
                    s.copy(
                        id = UUID.randomUUID().toString(),
                        ownerId = uid,
                        color = COURSE_COLORS[idx],
                        createdAt = nowIso,
                        updatedAt = nowIso,
                    )
                )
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
                    .onFailure { toast("Merged locally (sync error): ${it.localizedMessage}", true) }
            }
        }
        toast("Synced (+${toCreate.size} new, ${updateMap.size} updated, $preserved locked preserved).")
    }

    // ---------- Wallpaper Studio & Exports ----------
    fun updateWallpaperOptions(opts: WallpaperOptions) {
        store.saveWallpaperOptions(opts)
        _state.update { it.copy(wallpaperOptions = opts) }
    }

    fun saveWallpaperToGallery() {
        val ctx = getApplication<Application>()
        val slots = _state.value.slots
        val opts = _state.value.wallpaperOptions
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val result = withContext(Dispatchers.Default) {
                val bmp = WallpaperRenderer.render(slots, opts, 1080, 2400)
                val stamp = System.currentTimeMillis() / 1000
                WallpaperRenderer.saveToGallery(ctx, bmp, "petanda-schedule-$stamp.png").also { bmp.recycle() }
            }
            _state.update { it.copy(busy = false) }
            result.onSuccess {
                toast("Saved wallpaper to Pictures/Petanda!")
            }.onFailure {
                toast("Could not save wallpaper: ${it.localizedMessage}", true)
            }
        }
    }

    fun shareWallpaperPng() {
        val ctx = getApplication<Application>()
        val slots = _state.value.slots
        val opts = _state.value.wallpaperOptions
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val file = withContext(Dispatchers.Default) {
                val bmp = WallpaperRenderer.render(slots, opts, 1080, 2400)
                WallpaperRenderer.writeCachePng(ctx, bmp, "petanda-timetable.png").also { bmp.recycle() }
            }
            _state.update { it.copy(busy = false) }
            shareFile(file, "image/png", "Share Timetable Wallpaper")
        }
    }

    fun shareIcs() {
        viewModelScope.launch {
            val slotsArr = JSONArray().apply {
                _state.value.slots.forEach { put(it.toExportJson()) }
            }
            val req = JSONObject().apply {
                put("calendar_name", _state.value.wallpaperOptions.title.ifEmpty { "Petanda Timetable" })
                put("slots", slotsArr)
            }
            PetandaNative.exportIcs(req.toString())
                .onSuccess { ics ->
                    shareCacheTextFile("petanda-timetable.ics", "text/calendar", ics)
                }
                .onFailure { toast("Could not generate .ics: ${it.localizedMessage}", true) }
        }
    }

    fun exportBackupJson() {
        val json = store.exportBackupJson(
            slots = _state.value.slots,
            settings = _state.value.settings,
            pool = _state.value.poolCourses,
            wallpaperOpts = _state.value.wallpaperOptions,
        )
        shareCacheTextFile("petanda-backup.json", "application/json", json)
    }

    fun importBackupJson(raw: String) {
        store.importBackupJson(raw)
            .onSuccess { bundle ->
                store.saveSlots(bundle.slots)
                val nextSettings = bundle.settings ?: _state.value.settings
                store.saveSettings(nextSettings)
                val nextPool = bundle.generatorPool ?: _state.value.poolCourses
                store.saveGeneratorPool(nextPool)
                val nextWallpaper = bundle.wallpaperOptions ?: _state.value.wallpaperOptions
                store.saveWallpaperOptions(nextWallpaper)
                _state.update {
                    it.copy(
                        slots = bundle.slots,
                        showingSamples = bundle.slots.isEmpty(),
                        settings = nextSettings,
                        poolCourses = nextPool,
                        wallpaperOptions = nextWallpaper,
                        activeTab = 0,
                    )
                }
                recomputeDerived(bundle.slots)
                refreshWidgetAndAlarms()
                toast("Restored ${bundle.slots.size} classes from backup!")
            }
            .onFailure {
                toast("Invalid backup JSON: ${it.localizedMessage}", true)
            }
    }

    private fun shareCacheTextFile(fileName: String, mime: String, content: String) {
        val ctx = getApplication<Application>()
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeText(content)
        shareFile(file, mime, "Share $fileName")
    }

    private fun shareFile(file: File, mime: String, title: String) {
        val ctx = getApplication<Application>()
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(chooser)
    }

    override fun onCleared() {
        cloud.detachListeners()
        super.onCleared()
    }
}
