package com.sana.racedash.data

/** Canonical profile IDs are independent of display codes, car numbers and factory lineage. */
enum class ProfileKind { DRIVER, CONSTRUCTOR }
data class ProfileIdentity(val id: String, val name: String, val code: String? = null)
data class CareerSeason(
    val year: Int, val position: Int? = null, val points: String? = null,
    val wins: Int? = null, val podiums: Int? = null, val qualifyingFirsts: Int? = null, val entries: Int? = null,
    val teams: List<ProfileIdentity> = emptyList(), val drivers: List<ProfileIdentity> = emptyList(),
    val completed: Boolean = true, val source: String = "legacy",
    val lapsLed: Int? = null, val substituteEntries: Int = 0
)
data class FactSource(val title: String, val url: String)
data class ProfileFact(val id: String, val title: String, val text: String, val detail: String? = null, val sources: List<FactSource>)
data class CareerProfile(
    val kind: ProfileKind, val identity: ProfileIdentity, val seasons: List<CareerSeason>,
    val facts: List<ProfileFact> = emptyList(), val coverageLabel: String,
    val complete: Boolean, val loading: Boolean = false, val message: String? = null, val active: Boolean = false,
    val retryable: Boolean = true
) {
    val championships get() = seasons.count { it.completed && it.position == 1 && (kind == ProfileKind.DRIVER || it.year >= 1958) }
    val bestChampionshipPosition get() = seasons.filter { it.completed && (kind == ProfileKind.DRIVER || it.year >= 1958) }.mapNotNull { it.position }.minOrNull()
    val wins get() = total { it.wins }
    val podiums get() = total { it.podiums }
    val qualifyingFirsts get() = total { it.qualifyingFirsts }
    private fun total(value: (CareerSeason) -> Int?): Int? = if (seasons.isEmpty() || seasons.any { value(it) == null }) null else seasons.sumOf { value(it)!! }
}
