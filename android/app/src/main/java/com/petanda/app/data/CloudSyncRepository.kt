package com.petanda.app.data

import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.tasks.await

class CloudSyncRepository {
    val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    // Named Firestore Enterprise database — never default
    val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(FirebaseApp.getInstance(), "petanda-db")
    }

    private var settingsReg: ListenerRegistration? = null
    private var slotsReg: ListenerRegistration? = null
    private var sitesReg: ListenerRegistration? = null

    fun currentUser(): FirebaseUser? = auth.currentUser

    suspend fun signInWithGoogleIdToken(idToken: String): FirebaseUser {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val result = auth.signInWithCredential(credential).await()
        return result.user ?: error("Google sign-in returned no user")
    }

    fun signOut() {
        detachListeners()
        auth.signOut()
    }

    fun attachListeners(
        uid: String,
        localSettings: () -> UserSettings,
        onSettings: (UserSettings) -> Unit,
        onSlots: (List<ScheduleSlot>) -> Unit,
        onSites: (List<PublishedSite>) -> Unit,
        onError: (String) -> Unit,
    ) {
        detachListeners()

        settingsReg = db.collection("userSettings").document(uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    onError("Sync settings error: ${err.localizedMessage}")
                    return@addSnapshotListener
                }
                if (snap != null && snap.exists()) {
                    val data = snap.data ?: return@addSnapshotListener
                    onSettings(UserSettings.fromMap(data, localSettings()))
                }
            }

        slotsReg = db.collection("slots")
            .whereEqualTo("ownerId", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    onError("Sync slots error: ${err.localizedMessage}")
                    return@addSnapshotListener
                }
                if (snap != null) {
                    val list = snap.documents.mapNotNull { doc ->
                        doc.data?.let { ScheduleSlot.fromMap(doc.id, it) }
                    }
                    onSlots(list)
                }
            }

        sitesReg = db.collection("publishedSites")
            .whereEqualTo("ownerId", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    onError("Sync websites error: ${err.localizedMessage}")
                    return@addSnapshotListener
                }
                if (snap != null) {
                    val list = snap.documents.mapNotNull { doc ->
                        doc.data?.let { PublishedSite.fromMap(it) }
                    }
                    onSites(list)
                }
            }
    }

    fun detachListeners() {
        settingsReg?.remove(); settingsReg = null
        slotsReg?.remove(); slotsReg = null
        sitesReg?.remove(); sitesReg = null
    }

    suspend fun upsertSlot(uid: String, slot: ScheduleSlot) {
        db.collection("slots").document(slot.id)
            .set(slot.toFirestoreMap(uid))
            .await()
    }

    suspend fun deleteSlot(slotId: String) {
        db.collection("slots").document(slotId).delete().await()
    }

    suspend fun applyMergeBatch(
        uid: String,
        toCreate: List<ScheduleSlot>,
        toUpdate: List<ScheduleSlot>,
        toDeleteIds: List<String>,
    ) {
        val nowIso = nowIsoUtc()
        data class Op(val kind: String, val slotId: String, val map: Map<String, Any>? = null)
        val ops = buildList {
            for (c in toCreate) {
                val id = c.id.ifEmpty { db.collection("slots").document().id }
                add(Op("set", id, c.copy(id = id, createdAt = nowIso, updatedAt = nowIso).toFirestoreMap(uid)))
            }
            for (u in toUpdate) {
                add(Op("set", u.id, u.copy(updatedAt = nowIso).toFirestoreMap(uid)))
            }
            for (delId in toDeleteIds) {
                add(Op("delete", delId))
            }
        }
        for (chunk in ops.chunked(400)) {
            val batch = db.batch()
            for (op in chunk) {
                val ref = db.collection("slots").document(op.slotId)
                if (op.kind == "set" && op.map != null) batch.set(ref, op.map)
                if (op.kind == "delete") batch.delete(ref)
            }
            batch.commit().await()
        }
    }

    suspend fun saveSettings(uid: String, settings: UserSettings) {
        val nowIso = nowIsoUtc()
        var existingCreated = settings.createdAt
        if (existingCreated.isEmpty()) {
            val snap = db.collection("userSettings").document(uid).get().await()
            if (snap.exists()) {
                existingCreated = snap.getString("createdAt") ?: ""
            }
        }
        val map = settings.copy(createdAt = existingCreated).toFirestoreMap(uid, nowIso)
        db.collection("userSettings").document(uid).set(map).await()
    }

    suspend fun publishSite(
        uid: String,
        site: PublishedSite,
        publicSlots: List<ScheduleSlot>,
    ) {
        val nowIso = nowIsoUtc()
        val siteRef = db.collection("publishedSites").document(site.slug)
        // Parent written first so child slot rules' exists()/get() see ownerId
        siteRef.set(site.toFirestoreMap(uid, nowIso)).await()

        val pubCol = siteRef.collection("slots")
        val oldSnap = pubCol.whereEqualTo("ownerId", uid).get().await()
        data class PubOp(
            val kind: String,
            val ref: com.google.firebase.firestore.DocumentReference,
            val data: Map<String, Any>? = null,
        )
        val ops = buildList {
            for (doc in oldSnap.documents) add(PubOp("delete", doc.reference))
            for (slot in publicSlots) {
                add(PubOp("set", pubCol.document(), slot.toPublicFirestoreMap(uid, nowIso)))
            }
        }
        for (chunk in ops.chunked(400)) {
            val batch = db.batch()
            for (op in chunk) {
                if (op.kind == "delete") batch.delete(op.ref)
                else if (op.data != null) batch.set(op.ref, op.data)
            }
            batch.commit().await()
        }
    }

    suspend fun fetchPublicSite(slug: String): Pair<PublishedSite, List<ScheduleSlot>> {
        val siteSnap = db.collection("publishedSites").document(slug).get().await()
        if (!siteSnap.exists()) error("Site /site/$slug not found or is private.")
        val meta = PublishedSite.fromMap(siteSnap.data ?: emptyMap())
        val slotsSnap = db.collection("publishedSites").document(slug)
            .collection("slots")
            .whereEqualTo("ownerId", meta.ownerId)
            .get()
            .await()
        val slots = slotsSnap.documents.mapNotNull { doc ->
            doc.data?.let { ScheduleSlot.fromMap(doc.id, it) }
        }
        return meta to slots
    }
}
