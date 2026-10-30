package com.sana.racedash.data

/** Each point is an official post-race championship snapshot, never a cumulative result sum. */
enum class ProgressionCategory { DRIVERS, CONSTRUCTORS }
data class ProgressionRound(val round: Int, val name: String)
data class ProgressionPoint(val round: Int, val points: String, val position: Int?)
data class ProgressionSeries(val identity: ProfileIdentity, val points: List<ProgressionPoint>)
data class ChampionshipProgression(
    val season: Int, val category: ProgressionCategory, val rounds: List<ProgressionRound>,
    val series: List<ProgressionSeries>, val completed: Boolean, val contested: Boolean = true,
    val message: String? = null
)
