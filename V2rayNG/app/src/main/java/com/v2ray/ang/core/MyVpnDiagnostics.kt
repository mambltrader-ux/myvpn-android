package com.v2ray.ang.core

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
