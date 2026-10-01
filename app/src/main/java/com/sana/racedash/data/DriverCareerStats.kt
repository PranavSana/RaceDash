package com.sana.racedash.data

data class DriverCareerInfo(
    val debutYear: Int,
    val championships: Int
)

val DRIVER_CAREER_STATS: Map<String, DriverCareerInfo> = mapOf(
    "NOR" to DriverCareerInfo(debutYear = 2019, championships = 1),
    "PIA" to DriverCareerInfo(debutYear = 2023, championships = 0),
    "HAM" to DriverCareerInfo(debutYear = 2007, championships = 7),
    "LEC" to DriverCareerInfo(debutYear = 2018, championships = 0),
    "VER" to DriverCareerInfo(debutYear = 2015, championships = 4),
    "HAD" to DriverCareerInfo(debutYear = 2025, championships = 0),
    "RUS" to DriverCareerInfo(debutYear = 2019, championships = 0),
    "ANT" to DriverCareerInfo(debutYear = 2025, championships = 0),
    "ALO" to DriverCareerInfo(debutYear = 2001, championships = 2),
    "STR" to DriverCareerInfo(debutYear = 2017, championships = 0),
    "ALB" to DriverCareerInfo(debutYear = 2019, championships = 0),
    "SAI" to DriverCareerInfo(debutYear = 2015, championships = 0),
    "HUL" to DriverCareerInfo(debutYear = 2010, championships = 0),
    "BOR" to DriverCareerInfo(debutYear = 2025, championships = 0),
    "GAS" to DriverCareerInfo(debutYear = 2017, championships = 0),
    "COL" to DriverCareerInfo(debutYear = 2024, championships = 0),
    "OCO" to DriverCareerInfo(debutYear = 2016, championships = 0),
    "BEA" to DriverCareerInfo(debutYear = 2024, championships = 0),
    "LAW" to DriverCareerInfo(debutYear = 2023, championships = 0),
    "LIN" to DriverCareerInfo(debutYear = 2026, championships = 0),
    "PER" to DriverCareerInfo(debutYear = 2011, championships = 0),
    "BOT" to DriverCareerInfo(debutYear = 2013, championships = 0),
    "TSU" to DriverCareerInfo(debutYear = 2021, championships = 0)
)
