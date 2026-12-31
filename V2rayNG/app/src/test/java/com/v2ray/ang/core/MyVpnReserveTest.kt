package com.v2ray.ang.core

import com.v2ray.ang.dto.entities.ProfileEntry
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.ProfileReplacement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class MyVpnReserveTest {
    private val base = ProfileItem(
        configType = EConfigType.VLESS, network = "tcp", security = "reality",
        remarks = "🇳🇱 Нидерланды", subscriptionId = "sub-a",
        server = "first.example.org", serverPort = "443",
        sni = "site.example.org", password = "test-a", publicKey = "sample", shortId = "01"
    )
    private val reserve = base.copy(
        server = "second.example.org", serverPort = "8443",
        remarks = base.remarks + " · Резерв", description = "second", addedTime = 0L
    )

    @Test
    fun pureEntryRules() {
        MyVpnEntryChecks.runChecks()
    }

    @Test
    fun matchesOnlySameAccountCountryAndTransport() {
        val main = ProfileEntry("main", base)
        assertEquals("reserve", MyVpnReserve.match(main, listOf(ProfileEntry("reserve", reserve)))?.guid)
        for (other in listOf(
            reserve.copy(network = "xhttp"), reserve.copy(password = "test-b"),
            reserve.copy(publicKey = "unrelated"), reserve.copy(shortId = "02"),
            reserve.copy(sni = "other.example.org"), reserve.copy(subscriptionId = "sub-b"),
            reserve.copy(flow = "other"), reserve.copy(insecure = true),
            reserve.copy(remarks = "🇩🇪 Германия · Резерв"), reserve.copy(server = base.server),
            reserve.copy(security = "tls"), reserve.copy(configType = EConfigType.VMESS)
        )) {
            assertNull(MyVpnReserve.match(main, listOf(ProfileEntry("second", other))))
        }
    }

    @Test
    fun ambiguousReservesAreNeverGrouped() {
        val entries = listOf(ProfileEntry("one", reserve), ProfileEntry("two", reserve.copy(server = "another.example.org")))
        assertNull(MyVpnReserve.match(ProfileEntry("main", base), entries))
    }

    @Test
    fun directNetherlandsIsSelectableAfterCleaningAndOnFirstImport() {
        val direct = base.copy(remarks = "🇳🇱 Нидерланды · Напрямую", server = "nl.example.org")
        val only = mapOf("nl" to direct)
        val both = linkedMapOf("nl" to direct, "old" to base)
        assertEquals("nl", ProfileReplacement.findSelectedReplacement(only, null, null, true))
        assertEquals("nl", ProfileReplacement.findSelectedReplacement(both, null, null, true))
        assertEquals("old", ProfileReplacement.findSelectedReplacement(both, "previous", base, true))
        assertEquals("nl", ProfileReplacement.findSelectedReplacement(only, "previous", base, true))
        assertEquals("nl", ProfileReplacement.findSelectedReplacement(both, "previous", direct, true))
        assertNull(ProfileReplacement.findSelectedReplacement(only, "old", base.copy(subscriptionId = "sub-b"), true))
        assertNull(ProfileReplacement.findSelectedReplacement(only, "old", base.copy(remarks = "🇩🇪 Германия"), true))
        assertNull(ProfileReplacement.findSelectedReplacement(only, "other", null, true))
    }

    @Test
    fun firstImportPreservesManualChoiceAndLegacyOrdering() {
        val reversed = linkedMapOf("r" to reserve, "p" to base)
        assertEquals("p", ProfileReplacement.findSelectedReplacement(reversed, null, null, myVpnGroup = true))
        assertEquals("r", ProfileReplacement.findSelectedReplacement(reversed, null, null))
        assertEquals("r", ProfileReplacement.findSelectedReplacement(reversed, "old", reserve, myVpnGroup = true))
        assertNull(ProfileReplacement.findSelectedReplacement(reversed, "other-sub", null, myVpnGroup = true))
    }

    @Test
    fun maintenanceChangesDoNotChooseAnotherTransport() {
        val old = base.copy(remarks = base.remarks + " · техработы")
        val alternate = base.copy(remarks = base.remarks + " · белый список", sni = "other.example.org")
        assertEquals("base", ProfileReplacement.findSelectedReplacement(
            linkedMapOf("alternate" to alternate, "base" to base), "prior", old, myVpnGroup = true
        ))
    }

    @Test
    fun replacementDoesNotCrossSubscriptionsOrCountriesWhenHostIsShared() {
        val other = base.copy(remarks = "🇩🇪 Германия", password = "test-b")
        val unrelated = base.copy(subscriptionId = "sub-b")
        val candidates = linkedMapOf("other" to other, "unrelated" to unrelated)
        assertNull(ProfileReplacement.findSelectedReplacement(candidates, "prior", reserve, myVpnGroup = true))
        candidates["main"] = base
        assertEquals("main", ProfileReplacement.findSelectedReplacement(candidates, "prior", reserve, myVpnGroup = true))
        candidates["reserve"] = reserve.copy(password = "rotated", remarks = reserve.remarks + " · техработы")
        assertEquals("reserve", ProfileReplacement.findSelectedReplacement(candidates, "prior", reserve, myVpnGroup = true))
    }

    @Test
    fun duplicateNamesAfterAddressChangeRequireAUniqueTransport() {
        val moved = base.copy(remarks = "нидерланды", server = "moved.example.org")
        val candidates = linkedMapOf("other" to moved.copy(password = "test-b"), "moved" to moved)
        assertEquals("moved", ProfileReplacement.findSelectedReplacement(candidates, "old", base, true))
        candidates["ambiguous"] = moved.copy(server = "another.example.org")
        assertNull(ProfileReplacement.findSelectedReplacement(candidates, "old", base, true))
    }

    @Test
    fun pulseIsBoundedAndDoesNotCountTimeoutsAsFast() {
        val pulse = MyVpnPulse()
        pulse.record(-1)
        assertNull(pulse.best)
        pulse.record(0)
        repeat(MyVpnPulse.LIMIT - 2) { pulse.record(60) }
        assertEquals(11, pulse.replies)
        assertEquals(0L, pulse.best)
        pulse.record(12)
        pulse.record(-1)
        assertEquals(12L, pulse.best)
        assertEquals(12, pulse.samples.size)
        assertEquals(-1L, pulse.samples.last())
        pulse.clear()
        assertEquals(0, pulse.samples.size)
        assertNull(pulse.best)
    }

    @Test
    fun routeReportsAreRestrictedToKnownRoles() {
        for (route in MyVpnRoute.entries) assertEquals(route, MyVpnRoute.parse(route.wire))
        assertEquals(MyVpnRoute.ONLY_RESERVE, MyVpnRoute.parse("only-reserve"))
        assertNull(MyVpnRoute.parse("https://example.org"))
        assertNull(MyVpnRoute.parse(null))
    }

    @Test
    fun firstImportWithBrokenPairNeverPicksTheBottomReserve() {
        val alternate = base.copy(remarks = "🇩🇪 Германия · антиглушилка", network = "xhttp")
        val lone = reserve.copy(remarks = "🇩🇪 Германия · техработы · Резерв")
        val batch = linkedMapOf("r" to lone, "xh" to alternate, "p" to base)
        assertEquals("p", ProfileReplacement.findSelectedReplacement(batch, null, null, true))
        assertEquals("xh", MyVpnReserve.initialSelection(batch - "p"))
        assertNull(MyVpnReserve.initialSelection(mapOf("r" to lone)))
        assertEquals("🇩🇪 Германия · Резерв", MyVpnEntryRules.label(lone.remarks))
    }

    @Test
    fun failoverIsSameModeAndSameAccountOnly() {
        for (mode in listOf("", " · антиглушилка", " · белый список")) {
            val p = base.copy(remarks = base.remarks + mode, network = if (mode.contains("анти")) "xhttp" else "tcp")
            val q = p.copy(remarks = "🇩🇪 Германия · техработы" + mode, password = "test-b")
            val main = ProfileEntry("source", p)
            val exit = ProfileEntry("target", q)
            assertEquals(exit, MyVpnReserve.alternate(main, listOf(main, exit)))
            assertEquals(main, MyVpnReserve.alternate(exit, listOf(main, exit)))
            assertNull(MyVpnReserve.alternate(main, listOf(exit, exit.copy(guid = "duplicate"))))
            for (invalid in listOf(q.copy(subscriptionId = "sub-b"), q.copy(password = p.password),
                    q.copy(remarks = "🇩🇪 Германия · Резерв"), q.copy(insecure = true),
                    q.copy(security = "tls"), q.copy(server = "other.example.org"),
                    q.copy(remarks = "🇩🇪 Германия" + if (mode.isEmpty()) " · белый список" else ""))) {
                assertNull(MyVpnReserve.alternate(main, listOf(ProfileEntry("candidate", invalid))))
            }
        }
        assertNull(MyVpnReserve.alternate(ProfileEntry("manual", reserve),
            listOf(ProfileEntry("b", reserve.copy(remarks = "🇩🇪 Германия · Резерв", password = "test-b")))))
    }

    @Test
    fun noSwitchAfterRecoveryOrDuringHandover() {
        val state = MyVpnRecovery()
        fun sample(t: Long, id: Long? = 1L, pass: Boolean = false, on: Boolean = true) =
            state.shouldTest(on, id, pass, t)
        check(!sample(0) && !sample(5000) && !sample(9999))
        check(sample(10000) && !sample(15000) && sample(70000))
        check(!sample(75000, pass = true))
        check(!sample(80000) && !sample(85000) && !sample(90000, 2))
        check(!sample(95000, 2) && !sample(100000, null))
        check(!sample(110000) && !sample(115000) && !sample(120000, on = false))
        check(!sample(125000) && !sample(130000) && sample(135000))
        check(MyVpnRecovery.canSwitch(1, 1, false, true, true))
        check(!MyVpnRecovery.canSwitch(1, 2, false, true, true))
        check(!MyVpnRecovery.canSwitch(1, 1, true, true, true))
        check(!MyVpnRecovery.canSwitch(1, 1, false, false, true))
        check(!MyVpnRecovery.canSwitch(1, 1, false, true, false))
    }

    @Test
    fun slowFirstDestinationCannotMaskAReply() {
        kotlinx.coroutines.runBlocking {
            var cancelled = false
            val answer = MyVpnReachability.measure(listOf("slow", "ok"), 2000, 5) { url ->
                if (url == "slow") {
                    try {
                        kotlinx.coroutines.awaitCancellation()
                    } finally {
                        cancelled = true
                    }
                }
                72L
            }
            assertEquals(72L, answer)
            assertEquals(true, cancelled)
        }
    }

    @Test
    fun wholeCheckHasOneDeadlineAndRequiresSuccess() {
        kotlinx.coroutines.runBlocking {
            val urls = listOf("first", "second")
            assertEquals(-1L, MyVpnReachability.measure(urls, 50, 1) { kotlinx.coroutines.awaitCancellation() })
            assertEquals(-1L, MyVpnReachability.measure(urls, 2000, 0) { -1L })
            assertEquals(-1L, MyVpnReachability.measure(emptyList()) { 0L })
            assertEquals(0L, MyVpnReachability.measure(urls, 2000, 0) { if (it == "first") -1L else 0L })
        }
    }

    @Test
    fun autoOnlyRanksSuccessfulRequestedProfiles() {
        val group = setOf("main", "de", "nl", "missing")
        val bad = mapOf("main" to -1L, "outside" to 1L)
        assertNull(MyVpnReachability.quickest(group, bad))
        assertNull(MyVpnReachability.quickest(group, emptyMap()))
        val good = bad + mapOf("de" to 120L, "nl" to 280L)
        assertEquals("de", MyVpnReachability.quickest(group, good))
        assertEquals("nl", MyVpnReachability.quickest(group, good + ("nl" to 0L)))
    }
}
