package com.v2ray.ang.handler

import com.v2ray.ang.core.MyVpnEntryRules
import com.v2ray.ang.core.MyVpnReserve
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.extension.isGroupType

internal object ProfileReplacement {

    /**
     * Finds the profile that should become selected after publishing a replacement batch.
     * MyVPN prefers its direct entry on first import. Other groups keep their prior import order.
     */
    fun findSelectedReplacement(
        profiles: Map<String, ProfileItem>,
        currentSelection: String?,
        selectedProfile: ProfileItem?,
        myVpnGroup: Boolean = false,
    ): String? {
        if (profiles.isEmpty()) return null
        if (currentSelection.isNullOrBlank()) {
            if (myVpnGroup) return MyVpnReserve.initialSelection(profiles)
            return profiles.keys.first()
        }
        if (selectedProfile == null) return null

        if (myVpnGroup && !selectedProfile.configType.isGroupType()) {
            // Different exits often share a host and port. Never use those fields as country IDs.
            val sameCountry = profiles.entries.filter { (_, candidate) ->
                candidate.subscriptionId == selectedProfile.subscriptionId &&
                    candidate.configType == selectedProfile.configType &&
                    MyVpnEntryRules.sameCountry(candidate.remarks, selectedProfile.remarks)
            }
            val matching = sameCountry.filter { (_, candidate) ->
                MyVpnEntryRules.sameVariant(candidate.remarks, selectedProfile.remarks)
            }
            // A cleaned NL subscription can drop every old variant, leaving only Direct.
            if (matching.isEmpty()) {
                sameCountry.singleOrNull { MyVpnEntryRules.directNetherlands(it.value.remarks) }
                    ?.let { return it.key }
            }
            val options = matching.ifEmpty { sameCountry.filter { MyVpnEntryRules.base(it.value.remarks) } }
            options.singleOrNull()?.let { return it.key }
            val identity = selectedProfile.duplicateIdentity()
            options.singleOrNull { it.value.duplicateIdentity() == identity }?.let { return it.key }
            // If the host changed, require a unique match on the remaining connection fields.
            if (selectedProfile.password.isNullOrBlank()) return null
            val transport = identity.copy(server = null, serverPort = null)
            return options.singleOrNull {
                it.value.duplicateIdentity().copy(server = null, serverPort = null) == transport
            }?.key
        }

        if (selectedProfile.remarks.isNotBlank()) {
            profiles.entries.firstOrNull { (_, candidate) ->
                isSameText(candidate.remarks, selectedProfile.remarks) &&
                        isSameText(candidate.server, selectedProfile.server) &&
                        isSameText(candidate.serverPort, selectedProfile.serverPort) &&
                        isSameText(candidate.password, selectedProfile.password)
            }?.key?.let { return it }

            profiles.entries.firstOrNull { (_, candidate) ->
                isSameText(candidate.remarks, selectedProfile.remarks)
            }?.key?.let { return it }
        }

        profiles.entries.firstOrNull { (_, candidate) ->
            isSameText(candidate.server, selectedProfile.server) &&
                    isSameText(candidate.serverPort, selectedProfile.serverPort) &&
                    isSameText(candidate.password, selectedProfile.password)
        }?.key?.let { return it }

        profiles.entries.firstOrNull { (_, candidate) ->
            isSameText(candidate.server, selectedProfile.server) &&
                    isSameText(candidate.serverPort, selectedProfile.serverPort)
        }?.key?.let { return it }

        profiles.entries.firstOrNull { (_, candidate) ->
            isSameText(candidate.server, selectedProfile.server)
        }?.key?.let { return it }

        return profiles.keys.firstOrNull()
    }

    /**
     * Finds replaced payloads that are safe to remove.
     *
     * A null cross-group reference set means that at least one raw group index could not
     * be read. In that case deletion fails closed.
     */
    fun findRemovablePayloads(
        replacedServers: Collection<String>,
        replacementServers: Set<String>,
        protectedServer: String?,
        serversReferencedByOtherGroups: Set<String>?,
    ): Set<String> {
        if (serversReferencedByOtherGroups == null) return emptySet()

        return replacedServers.filterTo(linkedSetOf()) { guid ->
            guid != protectedServer &&
                    guid !in replacementServers &&
                    guid !in serversReferencedByOtherGroups
        }
    }

    /**
     * Finds the replaced group profiles that stay in the replaced group index.
     *
     * Groups are kept so that groups created by hand survive a subscription update. A group
     * that the batch imports again (same type and remarks) is dropped: share links such as
     * v2rayn:// create it with a new GUID on every update, so keeping it would add a copy.
     */
    fun findKeptGroups(
        replacedProfiles: Map<String, ProfileItem?>,
        profiles: Collection<ProfileItem>,
    ): List<String> {
        val importedGroups = profiles
            .filter { it.configType.isGroupType() }
            .mapTo(hashSetOf()) { it.configType to it.remarks }

        return replacedProfiles.filter { (_, profile) ->
            profile != null &&
                    profile.configType.isGroupType() &&
                    (profile.configType to profile.remarks) !in importedGroups
        }.keys.toList()
    }

    private fun isSameText(left: String?, right: String?): Boolean {
        if (left.isNullOrBlank() || right.isNullOrBlank()) return false
        return left.trim().equals(right.trim(), ignoreCase = true)
    }
}
