package com.sana.racedash

import com.sana.racedash.data.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ProgressionDataTest {
    private val race = CatalogRace(RaceIdentity(1950,1), "British Grand Prix", LocalDate.of(1950,5,13), CatalogCircuit(null,"Silverstone","","UK"), RaceCatalogSource.KAGGLE_LEGACY,true,sourceRaceId=1)
    private fun payload(points: String = "4.5") = JSONObject("""{"season":1950,"progression":{"schemaVersion":1,"constructorsContested":false,"drivers":[{"id":"farina","name":"Nino Farina"}],"constructors":[],"rounds":[{"round":1,"sourceRaceId":1,"drivers":[["farina",2,"$points"]],"constructors":[]}]}}""")
    @Test fun fractionalOfficialPointsAndRankSurviveWithoutRerankingOrZeroFill() {
        val parsed = parseLegacyProgression(CatalogSeason(1950,listOf(race)),payload(),ProgressionCategory.DRIVERS)
        assertEquals("4.5",parsed.series.single().points.single().points)
        assertEquals(2,parsed.series.single().points.single().position)
        assertEquals(4.5f,parsed.series.single().points.single().points.toFloat())
        assertTrue(parsed.completed)
    }
    @Test fun constructorsWereNotContestedAndForeignReferencesFail() {
        val season=CatalogSeason(1950,listOf(race))
        assertFalse(parseLegacyProgression(season,payload(),ProgressionCategory.CONSTRUCTORS).contested)
        assertThrows(IllegalArgumentException::class.java) { parseLegacyProgression(season,payload().also { it.getJSONObject("progression").getJSONArray("rounds").getJSONObject(0).put("sourceRaceId",9) },ProgressionCategory.DRIVERS) }
    }
    @Test fun currentPointsUseBffSnapshotNotGainedAndNeverInventEarlierPositions() {
        val currentRace=race.copy(identity=RaceIdentity(2026,1),source=RaceCatalogSource.BFF,sourceRaceId=null)
        val resolver=ProfileIdentityResolver(listOf(ProfileIdentity("farina","Nino Farina")),emptyList())
        val entry=ChampionshipSwingEntry("FAR","Nino Farina","Team",100.0,125.5,999.0,hasSnapshot=true)
        val championship=SeasonChampionship(2026,false,listOf(ChampionshipStanding("farina",2,"Nino Farina",points="125.5")),emptyList(),snapshotRound=1)
        val parsed=currentDriverProgression(CatalogSeason(2026,listOf(currentRace)),mapOf(1 to RoundResults(championshipSwing=ChampionshipSwingData(listOf(entry)))),championship,resolver)
        assertEquals("125.5",parsed.series.single().points.single().points)
        assertEquals(2,parsed.series.single().points.single().position)
        assertFalse(parsed.completed)
        val invalid=currentDriverProgression(CatalogSeason(2026,listOf(currentRace)),mapOf(1 to RoundResults(championshipSwing=ChampionshipSwingData(listOf(entry.copy(hasSnapshot=false))))),championship,resolver)
        assertTrue(invalid.series.isEmpty())
    }
    @Test fun bundledFinalAndIntermediateValuesAndDroppedScoresReachChartData() {
        fun load(year: Int, category: ProgressionCategory): ChampionshipProgression {
            val data=JSONObject(java.io.File("src/main/assets/historical/$year.json").readText())
            val manifest=JSONObject(java.io.File("src/main/assets/historical/seasons.json").readText())
            return parseLegacyProgression(parseLegacySeason(year,manifest,data),data,category)
        }
        for ((year,id,expected) in listOf(Triple(1993,"prost","99"),Triple(2013,"vettel","397"),Triple(2022,"max_verstappen","454"))) {
            assertEquals(expected,load(year,ProgressionCategory.DRIVERS).series.first { it.identity.id==id }.points.last().points)
        }
        assertEquals("67",load(1993,ProgressionCategory.DRIVERS).series.first { it.identity.id=="prost" }.points.first { it.round==9 }.points)
        assertEquals("168",load(1993,ProgressionCategory.CONSTRUCTORS).series.first().points.last().points)
        assertEquals("596",load(2013,ProgressionCategory.CONSTRUCTORS).series.first().points.last().points)
        assertEquals("759",load(2022,ProgressionCategory.CONSTRUCTORS).series.first().points.last().points)
        assertFalse(load(1950,ProgressionCategory.CONSTRUCTORS).contested)
        assertTrue(load(1958,ProgressionCategory.CONSTRUCTORS).series.isNotEmpty())
        assertEquals("90",load(1988,ProgressionCategory.DRIVERS).series.first().points.last().points)
        val fractional=load(1984,ProgressionCategory.DRIVERS).series.first { it.identity.id=="prost" }.points.last()
        assertEquals("71.5",fractional.points)
        assertEquals(71.5f,fractional.points.toFloat())
    }
    @Test fun currentOrderUsesBffOfficialPositionAndMissingHistoricalRankIsExplicit() {
        val resolver=ProfileIdentityResolver(listOf(ProfileIdentity("farina","Nino Farina")),emptyList())
        val currentRace=race.copy(identity=RaceIdentity(2026,1),source=RaceCatalogSource.BFF)
        val order=bffProgressionOrder(2026,listOf(DashboardStanding(2,125.5f,"Nino","Farina","team","Team","FAR")),false)
        assertNull(order.snapshotRound)
        val point=ChampionshipSwingEntry("FAR","Nino Farina","Team",999.0,125.5,999.0,hasSnapshot=true)
        val progression=currentDriverProgression(CatalogSeason(2026,listOf(currentRace)),mapOf(1 to RoundResults(championshipSwing=ChampionshipSwingData(listOf(point)))),order,resolver)
        assertEquals("125.5",progression.series.single().points.single().points)
        assertNull(progression.series.single().points.single().position)
        assertNull(progression.message)
        // Once the season is complete, the last round ends on the corrected classification.
        val final=currentDriverProgression(CatalogSeason(2026,listOf(currentRace)),mapOf(1 to RoundResults(championshipSwing=ChampionshipSwingData(listOf(point.copy(pointsCurrent=127.5))))),order.copy(completed=true),resolver)
        assertEquals("125.5",final.series.single().points.single().points)
        assertEquals(2,final.series.single().points.single().position)
    }

}
