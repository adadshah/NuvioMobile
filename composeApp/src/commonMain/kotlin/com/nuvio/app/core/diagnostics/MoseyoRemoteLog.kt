package com.nuvio.app.core.diagnostics

import com.nuvio.app.core.build.AppVersionConfig
import com.nuvio.app.features.addons.httpRequestRaw
import com.nuvio.app.features.simkl.SimklPlatformClock
import com.nuvio.app.getPlatform
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.random.Random

/**
 * Moseyo: a few important app events (tracking sign-ins kept, lost, restored) sent to the same
 * log Claude reads for the web app (D1 "moseyo-web-logs" behind moseyo-web's /api/web-log),
 * so a problem like "Trakt signed me out" can be traced afterwards. No tokens are ever sent.
 */
object MoseyoRemoteLog {
    private const val ENDPOINT = "https://moseyo-web.kidsafe.workers.dev/api/web-log"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = SynchronizedObject()
    private val pending = mutableListOf<Line>()
    private var flushJob: Job? = null
    private val session = buildString { repeat(12) { append("abcdefghijklmnopqrstuvwxyz0123456789"[Random.nextInt(36)]) } }

    private data class Line(val t: Long, val level: String, val tag: String, val msg: String)

    fun info(tag: String, msg: String) = add("info", tag, msg)
    fun warn(tag: String, msg: String) = add("warn", tag, msg)

    private fun add(level: String, tag: String, msg: String) {
        val now = runCatching { SimklPlatformClock.nowEpochMs() }.getOrDefault(0L)
        synchronized(lock) {
            if (pending.size < 200) pending += Line(now, level, tag, msg.take(1400))
            if (flushJob?.isActive != true) {
                flushJob = scope.launch {
                    delay(4_000)
                    flush()
                }
            }
        }
    }

    private suspend fun flush() {
        val lines = synchronized(lock) { pending.toList().also { pending.clear() } }
        if (lines.isEmpty()) return
        val body = buildJsonObject {
            put("session", session)
            put("device", "phone-app ${runCatching { getPlatform().name }.getOrDefault("")}".take(150))
            put("build", AppVersionConfig.VERSION_NAME)
            putJsonArray("lines") {
                lines.forEach { line ->
                    addJsonObject {
                        put("t", line.t)
                        put("l", line.level)
                        put("g", line.tag)
                        put("m", line.msg)
                        put("r", "phone")
                    }
                }
            }
        }.toString()
        runCatching {
            httpRequestRaw(
                method = "POST",
                url = ENDPOINT,
                headers = mapOf("Content-Type" to "application/json", "X-Moseyo-Client" to "phone-app"),
                body = body,
            )
        }
    }
}
