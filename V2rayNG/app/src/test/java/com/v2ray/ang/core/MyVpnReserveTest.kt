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
}
