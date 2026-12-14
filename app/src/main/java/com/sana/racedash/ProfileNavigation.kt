package com.sana.racedash

import com.sana.racedash.data.DriverProfile
import com.sana.racedash.data.ProfileIdentity
import com.sana.racedash.data.ProfileIdentityResolver
import com.sana.racedash.data.ProfileKind
import com.sana.racedash.data.RoundResults

/** Acronyms are season-local. Resolve them to names before creating a durable route. */
internal fun driverRouteName(
    value: String,
    season: Int,
    drivers: List<DashboardStanding>,
    profiles: Map<String, DriverProfile>
): String {
    drivers.firstOrNull { it.driverCode.equals(value, true) }?.let {
        "${it.firstName} ${it.lastName}".trim().takeIf(String::isNotBlank)?.let { name -> return name }
    }
    profiles[value.uppercase()]?.fullName?.takeIf(String::isNotBlank)?.let { return it }
    if (season == 2026) get2026Drivers().firstOrNull { it.code.equals(value, true) }?.let {
        return "${it.firstName} ${it.lastName}"
    }
    return value
}

/** Works before driverProfiles is published and when a substitute is only in the race results. */
internal fun ProfileIdentityResolver.liveProfile(
    kind: ProfileKind,
    id: String,
    drivers: List<DashboardStanding>,
    teams: List<String>,
    profiles: Collection<DriverProfile>,
    rounds: Collection<RoundResults>
): ProfileIdentity? {
    if (kind == ProfileKind.CONSTRUCTOR) {
        val names = teams.asSequence() + profiles.asSequence().map { it.teamName } +
            drivers.asSequence().map { it.constructorName } +
            rounds.asSequence().flatMap { it.raceResults }.map { it.team }
        return names.filter(String::isNotBlank).distinct().map(::constructor).firstOrNull { it.id == id }
    }
    val candidates = drivers.asSequence().map { "${it.firstName} ${it.lastName}".trim() to it.driverCode } +
        profiles.asSequence().map { it.fullName to it.code } +
        rounds.asSequence().flatMap { it.raceResults }.map { it.driverName to it.driverCode } +
        rounds.asSequence().flatMap { it.qualiResults }.map { it.driverName to it.driverCode }
    return candidates.filter { it.first.isNotBlank() }.distinct().map { (name, code) ->
        val identity = driver(name)
        identity.copy(code = code.takeIf { it.isNotBlank() && it != "UNK" } ?: identity.code)
    }.firstOrNull { it.id == id }
}
