package com.v2ray.ang.core

import android.content.Context
import android.net.Uri
import android.net.VpnService
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.RulesetItem
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.handler.AngConfigManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.helper.MessageHelper
import kotlinx.coroutines.runBlocking
import libv2ray.CoreCallbackHandler
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Runs in the disposable reserve-check AVD. No account, live subscription or VPN permission. */
@RunWith(AndroidJUnit4::class)
class MyVpnReserveDeviceTest {
    private val group = "entry-compatibility-test"
    private val country = "🇳🇱 Нидерланды"

    // Exercise the runtime configuration path without claiming the emulator's VPN interface.
    private class RuntimeContext(context: Context) : VpnService() {
        init {
            attachBaseContext(context)
        }
    }

    private fun link(host: String, title: String): String {
        val key = Base64.encodeToString(ByteArray(32) { (it + 1).toByte() },
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        return "vless://00000000-0000-4000-8000-000000000033@$host:18443" +
            "?encryption=none&security=reality&type=tcp&sni=entry.example.org&fp=chrome" +
            "&pbk=$key&sid=abcd&flow=xtls-rprx-vision#${Uri.encode(title)}"
    }

    private fun importLinks(maintenance: Boolean) {
        val title = if (maintenance) "$country · техработы" else country
        val links = listOf(link("127.0.0.2", title), link("127.0.0.3", "$title · Резерв"))
        val encoded = Base64.encodeToString(links.joinToString("\n").toByteArray(), Base64.NO_WRAP)
        assertEquals(2, AngConfigManager.importBatchConfig(encoded, group, false).first)
    }

    private fun config(context: Context, guid: String): JSONObject {
        val result = CoreConfigManager.getV2rayConfig(context, guid)
        assertTrue("Config assembly failed", result.status)
        return JSONObject(result.content)
    }

    private fun assertSingle(config: JSONObject) {
        val first = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals(AppConfig.TAG_PROXY, first.getString("tag"))
        assertTrue(config.optJSONObject("observatory") == null)
        assertEquals(0, config.getJSONObject("routing").optJSONArray("balancers")?.length() ?: 0)
    }

    private fun checkNative(pair: JSONObject) {
        // Keep the generated VLESS outbounds, REALITY parameters, routing and leastPing selection.
        // On this disconnected AVD the only destinations and the probe target are loopback.
        val isolated = JSONObject(pair.toString()).put("inbounds", JSONArray())
        isolated.getJSONObject("observatory").put("probeUrl", "http://127.0.0.1:18080/check#myvpn-204")
        val statuses = java.util.concurrent.LinkedBlockingQueue<String>()
        val core = CoreNativeManager.newCoreController(object : CoreCallbackHandler {
            override fun startup() = 0L
            override fun shutdown() = 0L
            override fun onEmitStatus(l: Long, s: String?): Long {
                if (l == 246L && s != null) statuses.offer(s)
                return 0L
            }
        })
        try {
            core.startLoop(isolated.toString(), 0)
            assertTrue("Bundled Xray could not start the pair", core.isRunning)
            assertEquals("checking", statuses.poll(2, java.util.concurrent.TimeUnit.SECONDS))
            // Both synthetic loopback endpoints are closed on this emulator.
            assertEquals("down", statuses.poll(15, java.util.concurrent.TimeUnit.SECONDS))
        } finally {
            core.stopLoop()
        }
        assertFalse(core.isRunning)
    }

    @Test
    fun importSelectRefreshAndStartNativeCore() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.packageName == "ru.myvpn.app.v247.reservecheck")
        assumeTrue(InstrumentationRegistry.getArguments().getString("myvpnAvd") == "true")
        check(MmkvManager.decodeAllServerList().isEmpty())
        assertEquals(false, runBlocking { MessageHelper.queryOwnVpn(context) })
        CoreNativeManager.initCoreEnv(context)
        SettingsManager.initAssets(context, context.assets)
        MmkvManager.encodeSettings(AppConfig.PREF_MODE, AppConfig.VPN)
        MmkvManager.encodeSettings(AppConfig.PREF_USE_HEV_TUNNEL, true)
        MmkvManager.encodeSettings(AppConfig.PREF_OUTBOUND_DOMAIN_RESOLVE_METHOD, "0")
        MmkvManager.encodeRoutingRulesets(mutableListOf(
            RulesetItem(id = "local", domain = listOf("domain:local.example"), outboundTag = AppConfig.TAG_DIRECT)
        ))
        val runtime = RuntimeContext(context)
        MmkvManager.encodeSubscription(group, SubscriptionItem(
            url = "https://mysvyaz05.ru/s/offline_test?reserve=1", autoUpdate = false
        ))
        try {
            importLinks(false)
            val main = requireNotNull(MmkvManager.getSelectServer())
            assertEquals(country, MmkvManager.decodeServerConfig(main)?.remarks)
            val backup = MmkvManager.decodeServerList(group).single { it != main }
            assertTrue(MyVpnReserve.setEnabled(true))
            val pair = config(runtime, main)
            val outbounds = pair.getJSONArray("outbounds")
            val primary = outbounds.getJSONObject(0)
            val secondary = outbounds.getJSONObject(1)
            assertEquals("127.0.0.2", primary.getJSONObject("settings").getString("address"))
            assertEquals("127.0.0.3", secondary.getJSONObject("settings").getString("address"))
            val routing = pair.getJSONObject("routing")
            val balancers = routing.getJSONArray("balancers")
            assertEquals(1, balancers.length())
            val balancer = balancers.getJSONObject(0)
            assertEquals("leastPing", balancer.getJSONObject("strategy").getString("type"))
            assertEquals(primary.getString("tag"), balancer.getString("fallbackTag"))
            val selector = balancer.getJSONArray("selector").getString(0)
            assertTrue(primary.getString("tag").startsWith(selector))
            assertTrue(secondary.getString("tag").startsWith(selector))
            val probes = pair.getJSONObject("observatory")
            assertEquals(selector, probes.getJSONArray("subjectSelector").getString(0))
            assertEquals("30s", probes.getString("probeInterval"))
            assertTrue(probes.getBoolean("enableConcurrency"))
            assertTrue(primary.getString("tag").startsWith("proxy-proxy-1-"))
            assertTrue(secondary.getString("tag").startsWith("proxy-proxy-2-"))
            assertTrue(probes.getString("probeUrl").endsWith("#myvpn-204"))
            val rules = routing.getJSONArray("rules")
            assertEquals(balancer.getString("tag"), rules.getJSONObject(rules.length() - 1).getString("balancerTag"))
            assertTrue((0 until rules.length()).any {
                rules.getJSONObject(it).optString("outboundTag") == AppConfig.TAG_DIRECT
            })
            checkNative(pair)
            assertSingle(config(context, main))
            assertSingle(config(runtime, backup))
            assertTrue(MyVpnReserve.setEnabled(false))
            assertSingle(config(runtime, main))
            assertTrue(MyVpnReserve.setEnabled(true))
            assertFalse(MmkvManager.selectIfCurrent(backup, main, group))
            assertFalse(MmkvManager.selectIfCurrent(main, backup, "wrong-group"))
            assertTrue(MmkvManager.selectIfCurrent(main, backup, group))
            importLinks(true)
            val refreshed = requireNotNull(MmkvManager.getSelectServer())
            assertTrue(refreshed != backup)
            assertEquals("$country · техработы · Резерв", MmkvManager.decodeServerConfig(refreshed)?.remarks)
            assertSingle(config(runtime, refreshed))
            assertFalse(MmkvManager.selectIfCurrent(backup, main, group))

            // Use the panel's order and two distinct country credentials at one endpoint.
            val de = link("127.0.0.2", "🇩🇪 Германия").replace("000000000033@", "000000000044@")
            val payload = listOf(link("127.0.0.2", country), de).joinToString("\n")
            assertEquals(2, AngConfigManager.importBatchConfig(payload, group, false).first)
            val chosen = requireNotNull(MmkvManager.getSelectServer())
            assertEquals(country, MmkvManager.decodeServerConfig(chosen)?.remarks)
            val candidate = requireNotNull(MyVpnReserve.otherExit(chosen))
            assertEquals("🇩🇪 Германия", candidate.profile.remarks)
            assertTrue(MmkvManager.selectIfCurrent(chosen, candidate.guid, group))
            assertEquals(candidate.guid, MmkvManager.getSelectServer())
        } finally {
            MmkvManager.removeSubscription(group)
        }
    }
}
