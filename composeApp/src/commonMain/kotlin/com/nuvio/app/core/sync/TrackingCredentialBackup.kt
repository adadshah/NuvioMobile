package com.nuvio.app.core.sync

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.isAnonymous
import com.nuvio.app.core.diagnostics.MoseyoRemoteLog
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.features.mdblist.MdbListTracker
import com.nuvio.app.features.mdblist.PlatformMdbListAuthPersistence
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.simkl.SimklAuthRepository
import com.nuvio.app.features.simkl.SimklAuthStorage
import com.nuvio.app.features.simkl.SimklPlatformClock
import com.nuvio.app.features.trakt.TraktAuthRepository
import com.nuvio.app.features.trakt.TraktAuthState
import com.nuvio.app.features.trakt.TraktAuthStorage
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Keeps each profile's Trakt, Simkl and MDBList sign-ins on the Moseyo backend, so a phone that
 * loses them (an app update, a reinstall) gets them back by itself, like the other saved settings.
 *
 * - A sign-in is saved whenever it is made or renewed.
 * - It is removed only when the viewer disconnects, or when the provider rejects it for good.
 * - When the phone has no sign-in for a provider but the backend has one, it is put back.
 *
 * Backend: table `tracking_credentials` and RPCs `sync_pull_tracking_credentials`,
 * `sync_push_tracking_credential` and `sync_delete_tracking_credential` (see moseyo-backend SQL).
 */
object TrackingCredentialBackup {
    const val TRAKT = "trakt"
    const val SIMKL = "simkl"
    const val MDBLIST = "mdblist"

    private val log = Logger.withTag("TrackingCredentialBackup")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = SynchronizedObject()

    /** What the backend is known to hold, per "profile:provider". */
    private val known = mutableMapOf<String, String>()
    private var observeJob: Job? = null
    private var restoring = false

    /** Sign-ins already put back once after a rejection this run, per "profile:provider:hash". */
    private val retried = mutableSetOf<String>()

    @OptIn(FlowPreview::class)
    fun startObserving() {
        if (observeJob?.isActive == true) return
        observeJob = scope.launch {
            combine(
                TraktAuthRepository.uiState,
                SimklAuthRepository.uiState,
                MdbListTracker.store.state,
            ) { _, _, _ -> Unit }
                .debounce(1_000)
                .collect { runCatching { pushChanged(ProfileRepository.activeProfileId) } }
        }
    }

    fun clearAccountState() {
        observeJob?.cancel()
        observeJob = null
        synchronized(lock) {
            known.clear()
            retried.clear()
        }
    }

    /** The viewer disconnected [provider]: the backend copy goes too. */
    fun forget(provider: String, profileId: Int = ProfileRepository.activeProfileId) {
        MoseyoRemoteLog.info("tracking", "$provider: disconnected by the viewer (profile $profileId), backup removed")
        synchronized(lock) { known.remove(key(profileId, provider)) }
        scope.launch {
            runCatching { deleteRemote(profileId, provider) }
                .onFailure { log.w { "Could not remove $provider backup: ${it.message}" } }
        }
    }

    /**
     * The provider rejected the sign-in held as [deadPayload]. The backend copy is never deleted
     * straight away (a single bad answer, or another device that already renewed the sign-in,
     * used to wipe it for good):
     * - backend holds a different (newer) sign-in -> put that one back;
     * - backend holds the same one and it was not retried yet this run -> put it back once;
     * - it was already retried and rejected again -> it is really dead: remove the backup.
     */
    fun onRejected(provider: String, profileId: Int, deadPayload: String?) {
        MoseyoRemoteLog.warn(
            "tracking",
            "$provider: rejected by the provider (profile $profileId, had sign-in=${deadPayload != null})",
        )
        if (deadPayload == null) return
        scope.launch {
            // Let the provider finish clearing its own copy first.
            delay(3_000)
            val remote = runCatching { pullRows(profileId) }.getOrNull()
                ?.firstOrNull { it.provider == provider }?.payload
            if (remote == null) {
                MoseyoRemoteLog.warn("tracking", "$provider: no backup on the server to put back")
                return@launch
            }
            val retryKey = "${key(profileId, provider)}:${remote.hashCode()}"
            val firstRetry = synchronized(lock) { retried.add(retryKey) }
            if (remote != deadPayload || firstRetry) {
                if (ProfileRepository.activeProfileId != profileId) return@launch
                if (localPayload(profileId, provider) != null) return@launch
                restoring = true
                val ok = try { restore(profileId, provider, remote) } finally { restoring = false }
                synchronized(lock) { known[key(profileId, provider)] = remote }
                MoseyoRemoteLog.info(
                    "tracking",
                    "$provider: put back from the server after rejection " +
                        "(newer=${remote != deadPayload}, ok=$ok)",
                )
            } else {
                MoseyoRemoteLog.warn("tracking", "$provider: rejected again after putting it back; backup removed")
                forgetQuietly(provider, profileId)
            }
        }
    }

    private fun forgetQuietly(provider: String, profileId: Int) {
        synchronized(lock) { known.remove(key(profileId, provider)) }
        scope.launch { runCatching { deleteRemote(profileId, provider) } }
    }

    private suspend fun pullRows(profileId: Int): List<TrackingCredentialRow> =
        SupabaseProvider.client.postgrest
            .rpc("sync_pull_tracking_credentials", buildJsonObject { put("p_profile_id", profileId) })
            .decodeList<TrackingCredentialRow>()

    /** Puts back any sign-in the phone lost but the backend still has. Returns true if any was. */
    suspend fun restoreIfMissing(profileId: Int): Boolean {
        if (AuthRepository.state.value.isAnonymous) return false
        if (ProfileRepository.activeProfileId != profileId) return false
        val rows = try {
            pullRows(profileId)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Throwable) {
            log.w { "Could not read tracking sign-in backups: ${error.message}" }
            MoseyoRemoteLog.warn("tracking", "could not read backups: ${error.message?.take(200)}")
            return false
        }
        if (ProfileRepository.activeProfileId != profileId) return false
        var restored = false
        restoring = true
        try {
            for (row in rows) {
                synchronized(lock) { known[key(profileId, row.provider)] = row.payload }
                if (localPayload(profileId, row.provider) != null) continue
                if (restore(profileId, row.provider, row.payload)) {
                    log.i { "Restored ${row.provider} sign-in for profile $profileId from the backend" }
                    MoseyoRemoteLog.info("tracking", "${row.provider}: restored from the server (profile $profileId)")
                    restored = true
                }
            }
        } finally {
            restoring = false
        }
        return restored
    }

    private suspend fun pushChanged(profileId: Int) {
        if (restoring || AuthRepository.state.value.isAnonymous) return
        for (provider in listOf(TRAKT, SIMKL, MDBLIST)) {
            val payload = localPayload(profileId, provider) ?: continue
            val k = key(profileId, provider)
            if (synchronized(lock) { known[k] } == payload) continue
            try {
                SupabaseProvider.client.postgrest.rpc(
                    "sync_push_tracking_credential",
                    buildJsonObject {
                        put("p_profile_id", profileId)
                        put("p_provider", provider)
                        put("p_payload", payload)
                    },
                )
                synchronized(lock) { known[k] = payload }
                MoseyoRemoteLog.info("tracking", "$provider: sign-in saved to the server (profile $profileId)")
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                log.w { "Could not save $provider sign-in backup: ${error.message}" }
                MoseyoRemoteLog.warn("tracking", "$provider: could not save backup: ${error.message?.take(200)}")
            }
        }
    }

    private suspend fun deleteRemote(profileId: Int, provider: String) {
        SupabaseProvider.client.postgrest.rpc(
            "sync_delete_tracking_credential",
            buildJsonObject {
                put("p_profile_id", profileId)
                put("p_provider", provider)
            },
        )
    }

    /** The phone's own signed-in copy for [provider], or null when it is not signed in. */
    internal fun localPayload(profileId: Int, provider: String): String? = when (provider) {
        TRAKT -> TraktAuthStorage.loadPayload(profileId)?.trim()?.takeIf { payload ->
            runCatching { json.decodeFromString<TraktAuthState>(payload).isAuthenticated }.getOrDefault(false)
        }
        SIMKL -> if (ProfileRepository.activeProfileId != profileId) {
            null
        } else {
            SimklAuthStorage.loadAccessToken()?.takeIf(String::isNotBlank)?.let { token ->
                json.encodeToString(
                    SimklBackup.serializer(),
                    SimklBackup(metadata = SimklAuthStorage.loadMetadataPayload().orEmpty(), accessToken = token),
                )
            }
        }
        MDBLIST -> PlatformMdbListAuthPersistence.read(profileId)?.takeIf { payload ->
            payload.contains("\"refreshToken\"") && MdbListTracker.store.state.value.let { state ->
                state.scope.profileId != profileId || state.isAuthenticated
            }
        }
        else -> null
    }

    private fun restore(profileId: Int, provider: String, payload: String): Boolean = runCatching {
        when (provider) {
            TRAKT -> {
                val state = json.decodeFromString<TraktAuthState>(payload)
                if (!state.isAuthenticated) return@runCatching false
                TraktAuthStorage.savePayload(profileId, payload)
                TraktAuthRepository.onProfileChanged(profileId)
                true
            }
            SIMKL -> {
                val backup = json.decodeFromString<SimklBackup>(payload)
                if (backup.accessToken.isBlank() || backup.isExpired()) return@runCatching false
                SimklAuthStorage.saveMetadataPayload(backup.metadata)
                SimklAuthStorage.saveAccessToken(backup.accessToken)
                SimklAuthRepository.onProfileChanged()
                true
            }
            MDBLIST -> {
                PlatformMdbListAuthPersistence.write(profileId, payload)
                MdbListTracker.store.reload(profileId)
                true
            }
            else -> false
        }
    }.onFailure { log.w { "Could not restore $provider sign-in: ${it.message}" } }.getOrDefault(false)

    private fun key(profileId: Int, provider: String) = "$profileId:$provider"

    @Serializable
    private data class TrackingCredentialRow(
        @SerialName("provider") val provider: String,
        @SerialName("payload") val payload: String,
    )

    @Serializable
    private data class SimklBackup(
        val metadata: String,
        val accessToken: String,
    ) {
        fun isExpired(): Boolean {
            val expiresAt = Regex("\"tokenExpiresAtEpochMs\"\\s*:\\s*(\\d+)").find(metadata)
                ?.groupValues?.get(1)?.toLongOrNull() ?: return false
            return SimklPlatformClock.nowEpochMs() >= expiresAt
        }
    }
}
