package com.v2ray.ang.core

import android.content.Context
import android.net.VpnService
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.CoreConfigContext
import com.v2ray.ang.dto.entities.ProfileEntry
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.BalancerStrategyType
import com.v2ray.ang.enums.CoreResolvedType
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.enums.NetworkType
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.util.LogUtil

/** Transient plan for a MyVPN subscription. Does not create, edit or persist user profiles. */
internal object MyVpnReserve {
    private const val AUTO = "myvpn.entryAuto.v1"

    fun enabled(context: Context): Boolean {
        // Read the old UI preference only as a migration default until the first change.
        val legacy = context.getSharedPreferences("myvpn_ui", Context.MODE_PRIVATE)
            .getBoolean("jam_auto", true)
        return MmkvManager.decodeSettingsBool(AUTO, legacy)
    }

    fun setEnabled(value: Boolean): Boolean = MmkvManager.encodeSettings(AUTO, value)

    private fun node(entry: ProfileEntry): MyVpnEntryRules.Node? {
        val p = entry.profile
        if (p.configType != EConfigType.VLESS || p.network != NetworkType.TCP.type ||
            p.security != AppConfig.REALITY || p.insecure == true || p.password.isNullOrBlank() ||
            p.publicKey.isNullOrBlank() || p.sni.isNullOrBlank() || p.server.isNullOrBlank()
        ) return null
        val normalized = p.duplicateIdentity().copy(server = null, serverPort = null)
        return MyVpnEntryRules.Node(
            entry.guid, p.subscriptionId, p.remarks, p.server, p.serverPort?.toIntOrNull() ?: 0, normalized
        )
    }

    internal fun match(main: ProfileEntry, entries: List<ProfileEntry>): ProfileEntry? {
        val guid = MyVpnEntryRules.reserve(node(main) ?: return null, entries.mapNotNull(::node))
            ?: return null
        return entries.singleOrNull { it.guid == guid }
    }

    /** Selection for first import only. The importer stores parsed links in reverse order. */
    internal fun initialSelection(profiles: Map<String, ProfileItem>): String? {
        val first = profiles.values.firstOrNull() ?: return null
        if (!MyVpnEntryRules.manualReserve(first.remarks)) return null
        val records = profiles.map { ProfileEntry(it.key, it.value) }
        return records.asReversed().firstOrNull {
            it.profile.subscriptionId == first.subscriptionId && match(it, records) != null
        }?.guid
    }

    fun siblings(main: ProfileEntry): List<ProfileEntry> {
        val p = main.profile
        if (p.configType != EConfigType.VLESS || p.subscriptionId.isEmpty() ||
            p.password.isNullOrBlank() || p.security != AppConfig.REALITY
        ) return emptyList()
        val subscription = MmkvManager.decodeSubscription(p.subscriptionId) ?: return emptyList()
        if (!subscription.enabled || !MyVpnEntryRules.ownsSubscription(subscription.url) ||
            !subscription.nextProfile.isNullOrBlank() || !subscription.prevProfile.isNullOrBlank()
        ) return emptyList()
        val guids = MmkvManager.decodeServerList(p.subscriptionId)
        if (main.guid !in guids) return emptyList()
        return guids.distinct().mapNotNull { id ->
            val other = MmkvManager.decodeServerConfig(id) ?: return@mapNotNull null
            if (other.configType != EConfigType.VLESS || p.subscriptionId != other.subscriptionId ||
                other.security != AppConfig.REALITY || other.password != p.password ||
                !MyVpnEntryRules.sameCountry(p.remarks, other.remarks)
            ) return@mapNotNull null
            ProfileEntry(id, other)
        }
    }

    internal fun plan(original: CoreConfigContext): CoreConfigContext {
        // No changes to clipboard export, speed tests, proxy-only, root or custom routing groups.
        if (original.context !is VpnService || original.isCustom ||
            !SettingsManager.isVpnMode() || SettingsManager.isRootMode()
        ) return original
        val primary = original.resolvedOutbounds.singleOrNull() ?: return original
        if (primary.tag != AppConfig.TAG_PROXY || primary.resolvedType != CoreResolvedType.NORMAL ||
            primary.resolvedEntries.singleOrNull()?.guid != primary.entry.guid ||
            !MyVpnEntryRules.base(primary.entry.profile.remarks)
        ) return original
        return try {
            if (!enabled(original.context)) return original
            val second = match(primary.entry, siblings(primary.entry)) ?: return original
            val selection = primary.entry.copy(profile = primary.entry.profile.copy(
                policyGroupType = BalancerStrategyType.LEAST_PING.policyGroupTypeValue
            ))
            val group = primary.copy(
                entry = selection,
                resolvedType = CoreResolvedType.POLICYGROUP,
                resolvedEntries = listOf(primary.entry, second)
            )
            original.copy(resolvedOutbounds = listOf(group))
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "MyVPN VPN reserve lookup failed for ${original.guid}", e)
            original
        }
    }
}
