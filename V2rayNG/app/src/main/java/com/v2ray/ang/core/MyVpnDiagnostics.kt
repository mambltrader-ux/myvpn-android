package com.v2ray.ang.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A closed vocabulary for the app-scoped status reply. No profile data is sent. */
internal enum class MyVpnRoute(val wire: String) {
    SINGLE("single"), MANUAL("manual"), CHECKING("checking"),
    MAIN("main"), RESERVE("reserve"), ONLY_MAIN("only-main"),
    ONLY_RESERVE("only-reserve"), DOWN("down");

    companion object {
        const val STATUS = 246L
        fun parse(wire: String?): MyVpnRoute? = entries.firstOrNull { it.wire == wire }
    }
}

/** Main-thread only. A timeout occupies its own slot and is never the best latency. */
internal class MyVpnPulse {
    companion object {
        const val LIMIT = 12
    }

    private val values = ArrayDeque<Long>(LIMIT)
    val samples: List<Long> get() = values.toList()
    val replies: Int get() = values.count { it >= 0 }
    val best: Long? get() = values.filter { it >= 0 }.minOrNull()

    fun record(ms: Long) {
        if (values.size == LIMIT) values.removeFirst()
        values.addLast(ms)
    }

    fun clear() = values.clear()
}

/** One foreground session. Never carry failed requests across networks or a manual change. */
internal class MyVpnRecovery {
    private var network: Long? = null
    private var lastAttempt: Long? = null
    private var firstFailure = 0L
    private var failures = 0

    fun clear() {
        network = null
        lastAttempt = null
        failures = 0
    }

    fun shouldTest(enabled: Boolean, networkId: Long?, replied: Boolean, now: Long): Boolean {
        if (!enabled || networkId == null || replied) {
            clear()
            return false
        }
        if (networkId != network) {
            clear()
            network = networkId
        }
        if (failures == 0) firstFailure = now
        failures++
        if (failures < 3 || now - firstFailure < 10_000L) return false
        if (lastAttempt?.let { now - it < 60_000L } == true) return false
        lastAttempt = now
        return true
    }

    companion object {
        fun canSwitch(expected: Long, actual: Long?, originalRecovered: Boolean,
                      alternativePassed: Boolean, active: Boolean): Boolean =
            expected == actual && !originalRecovered && alternativePassed && active
    }
}

/** A single deadline covers all destinations. A slow destination cannot hide an earlier reply. */
internal object MyVpnReachability {
    suspend fun measure(
        urls: List<String>,
        budget: Long = 5500L,
        stagger: Long = 450L,
        request: suspend (String) -> Long
    ): Long = withTimeoutOrNull(budget) {
        coroutineScope {
            if (urls.isEmpty()) return@coroutineScope -1L
            val winner = CompletableDeferred<Long>()
            val jobs = urls.mapIndexed { i, url ->
                launch {
                    delay(stagger * i)
                    val value = request(url)
                    if (value >= 0) winner.complete(value)
                }
            }
            val outstanding = java.util.concurrent.atomic.AtomicInteger(jobs.size)
            jobs.forEach { job ->
                job.invokeOnCompletion {
                    if (outstanding.decrementAndGet() == 0) winner.complete(-1L)
                }
            }
            try {
                winner.await()
            } finally {
                jobs.forEach { it.cancel() }
            }
        }
    } ?: -1L

    fun quickest(ids: Set<String>, delays: Map<String, Long>): String? =
        ids.filter { (delays[it] ?: -1L) >= 0 }.minByOrNull { delays.getValue(it) }
}
