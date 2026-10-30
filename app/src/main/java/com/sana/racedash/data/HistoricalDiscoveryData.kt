package com.sana.racedash.data

/**
 * Small hand-curated lists. Ids are canonical catalog ids from the bundled 1950–2022 archive; notes state only facts that
 * the archive itself shows (margins, grid slot, laps, points) or that follow from its official final standings
 * ([champion] is the standings' driverRef, checked against them in tests). Never sum race points to find a title decider.
 */
internal data class Curated(val raceId: String, val note: String, val champion: String? = null)

internal val CLASSIC_RACES = listOf(
    Curated("1950-01-gp", "First round of the first World Championship season; Farina won."),
    Curated("1971-09-gp", "Gethin beat Peterson by 0.01 s."),
    Curated("1982-13-gp", "De Angelis beat Rosberg by 0.05 s."),
    Curated("1984-06-gp", "Stopped after 31 laps; Prost won and took half points."),
    Curated("1988-12-gp", "Ferrari finished 1–2: Berger won, Alboreto second."),
    Curated("1992-06-gp", "Senna beat Mansell by 0.2 s."),
    Curated("1996-07-gp", "Schumacher’s first win for Ferrari."),
    Curated("2002-16-gp", "Barrichello beat Schumacher by 0.011 s."),
    Curated("2005-18-gp", "Räikkönen won from 17th on the grid."),
    Curated("2011-07-gp", "Button won a race that lasted more than four hours."),
)

private fun finale(raceId: String, surname: String, champion: String) = Curated(raceId, "$surname took the title in the final round.", champion)
private fun clinch(raceId: String, surname: String, champion: String) = Curated(raceId, "$surname clinched the title with one round left.", champion)

internal val TITLE_DECIDERS = listOf(
    finale("1964-10-gp", "Surtees", "surtees"),
    finale("1974-15-gp", "Fittipaldi", "emerson_fittipaldi"),
    finale("1976-16-gp", "Hunt", "hunt"),
    finale("1981-15-gp", "Piquet", "piquet"),
    finale("1982-16-gp", "Rosberg", "keke_rosberg"),
    finale("1983-15-gp", "Piquet", "piquet"),
    finale("1984-16-gp", "Lauda", "lauda"),
    finale("1986-16-gp", "Prost", "prost"),
    clinch("1988-15-gp", "Senna", "senna"),
    clinch("1989-15-gp", "Prost", "prost"),
    clinch("1990-15-gp", "Senna", "senna"),
    finale("1994-16-gp", "Schumacher", "michael_schumacher"),
    finale("1999-16-gp", "Häkkinen", "hakkinen"),
    finale("2007-17-gp", "Räikkönen", "raikkonen"),
    finale("2008-18-gp", "Hamilton", "hamilton"),
    finale("2010-19-gp", "Vettel", "vettel"),
    finale("2012-20-gp", "Vettel", "vettel"),
    finale("2016-21-gp", "Rosberg", "rosberg"),
    finale("2021-22-gp", "Verstappen", "max_verstappen"),
)

/** One line of context per curated race, so an On This Day hit on a curated race reads the same everywhere. */
internal val CURATED_NOTES: Map<String, String> = (CLASSIC_RACES + TITLE_DECIDERS).associate { it.raceId to it.note }
